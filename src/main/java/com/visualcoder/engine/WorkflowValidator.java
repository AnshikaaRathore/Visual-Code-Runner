package com.visualcoder.engine;

import com.visualcoder.exception.WorkflowException;
import com.visualcoder.model.BlockType;
import com.visualcoder.model.Connection;
import com.visualcoder.model.Workflow;
import com.visualcoder.model.WorkflowNode;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Validates a workflow graph and computes its execution order.
 *
 * <p>The MVP executes a single directed path: every node is visited exactly once, in the
 * order the connections describe. Branching (a node with more than one outgoing or incoming
 * connection) is rejected with an explicit validation error rather than executed in an
 * unpredictable order. Cycles are rejected, so execution can never loop forever.
 *
 * <p>Nodes with no connections at all are allowed (a single-node workflow runs on its own),
 * but a graph that splits into several disconnected chains is rejected because the relative
 * order of those chains would be arbitrary.
 */
public final class WorkflowValidator {

    private WorkflowValidator() {
    }

    /** Throws a {@link WorkflowException} listing every problem found, or returns quietly. */
    public static void validateOrThrow(Workflow workflow) throws WorkflowException {
        List<String> errors = validate(workflow);
        if (!errors.isEmpty()) {
            StringBuilder sb = new StringBuilder("Workflow validation failed:");
            for (String error : errors) {
                sb.append("\n  - ").append(error);
            }
            throw new WorkflowException(sb.toString());
        }
    }

    /** Returns a list of human readable validation problems; empty means the workflow is runnable. */
    public static List<String> validate(Workflow workflow) {
        List<String> errors = new ArrayList<>();

        if (workflow == null) {
            errors.add("Workflow is null.");
            return errors;
        }
        List<WorkflowNode> nodes = workflow.getNodes();
        if (nodes == null || nodes.isEmpty()) {
            errors.add("Workflow contains no blocks. Drag blocks from the palette onto the canvas.");
            return errors;
        }

        // --- Node level checks -------------------------------------------------
        Set<String> seenIds = new HashSet<>();
        Map<String, WorkflowNode> nodeMap = new LinkedHashMap<>();

        for (WorkflowNode node : nodes) {
            if (node == null) {
                errors.add("Workflow contains a null block.");
                continue;
            }
            String id = node.getId();
            if (id == null || id.isBlank()) {
                errors.add("Block " + describe(node) + " has no id.");
                continue;
            }
            if (!seenIds.add(id)) {
                errors.add("Duplicate block id " + id + ". Every block must have a unique id.");
                continue;
            }
            nodeMap.put(id, node);

            if (node.getType() == null) {
                errors.add("Block " + describe(node) + " has no block type.");
                continue;
            }
            errors.addAll(validateNodeConfig(node));
        }

        // --- Connection level checks ------------------------------------------
        List<Connection> connections = workflow.getConnections() != null
                ? workflow.getConnections() : List.<Connection>of();

        Map<String, Integer> outDegree = new HashMap<>();
        Map<String, Integer> inDegree = new HashMap<>();
        for (String id : nodeMap.keySet()) {
            outDegree.put(id, 0);
            inDegree.put(id, 0);
        }

        Set<String> seenEdges = new HashSet<>();
        List<Connection> validConnections = new ArrayList<>();

        for (Connection c : connections) {
            if (c == null) {
                errors.add("Workflow contains a null connection.");
                continue;
            }
            String source = c.getSourceId();
            String target = c.getTargetId();

            if (source == null || target == null) {
                errors.add("Connection with a missing endpoint (source=" + source + ", target=" + target + ").");
                continue;
            }
            if (source.equals(target)) {
                errors.add("Block " + label(nodeMap.get(source), source) + " is connected to itself.");
                continue;
            }
            if (!nodeMap.containsKey(source)) {
                errors.add("Connection references a source block that does not exist: " + source + ".");
                continue;
            }
            if (!nodeMap.containsKey(target)) {
                errors.add("Connection references a target block that does not exist: " + target + ".");
                continue;
            }
            if (!seenEdges.add(source + "->" + target)) {
                errors.add("Duplicate connection between " + label(nodeMap.get(source), source)
                        + " and " + label(nodeMap.get(target), target) + ".");
                continue;
            }
            validConnections.add(c);
            outDegree.merge(source, 1, Integer::sum);
            inDegree.merge(target, 1, Integer::sum);
        }

        // --- Branching (unsupported in the MVP) -------------------------------
        for (Map.Entry<String, Integer> e : outDegree.entrySet()) {
            if (e.getValue() > 1) {
                errors.add("Block " + label(nodeMap.get(e.getKey()), e.getKey()) + " has " + e.getValue()
                        + " outgoing connections. Branching workflows are not supported yet; keep a single path.");
            }
        }
        for (Map.Entry<String, Integer> e : inDegree.entrySet()) {
            if (e.getValue() > 1) {
                errors.add("Block " + label(nodeMap.get(e.getKey()), e.getKey()) + " has " + e.getValue()
                        + " incoming connections. Merging workflows are not supported yet; keep a single path.");
            }
        }

        // --- Assert / Extract need an upstream Request ---------------------------
        Map<String, List<String>> parents = new HashMap<>();
        for (Connection c : validConnections) {
            parents.computeIfAbsent(c.getTargetId(), k -> new ArrayList<>()).add(c.getSourceId());
        }
        for (WorkflowNode node : nodeMap.values()) {
            BlockType t = node.getType();
            if ((t == BlockType.ASSERT_STATUS || t == BlockType.EXTRACT_JSON)
                    && !hasUpstreamRequest(node.getId(), parents, nodeMap)) {
                errors.add("Block " + label(node, node.getId()) + " (" + t + ") has no upstream Request block. "
                        + "Connect it after a Request block so there is a response to work on.");
            }
        }

        // --- Cycles ------------------------------------------------------------
        List<String> cycle = findCycle(nodeMap.keySet(), validConnections);
        if (cycle != null) {
            errors.add("Workflow contains a cycle: " + describeCycle(cycle, nodeMap)
                    + ". Remove a connection so execution can terminate.");
        }

        // --- Single path requirement -------------------------------------------
        if (cycle == null && nodeMap.size() > 1) {
            long roots = inDegree.entrySet().stream().filter(e -> e.getValue() == 0).count();
            if (roots > 1) {
                errors.add("Workflow has " + roots + " disconnected starting blocks. Connect the blocks into one "
                        + "path so the execution order is unambiguous.");
            }
        }

        return errors;
    }

    /** Per block type configuration requirements. */
    private static List<String> validateNodeConfig(WorkflowNode node) {
        List<String> errors = new ArrayList<>();
        String name = label(node, node.getId());
        BlockType type = node.getType();

        switch (type) {
            case REQUEST -> {
                String url = node.getConfigValue("url", "").trim();
                if (url.isEmpty()) {
                    errors.add(name + ": the request URL is empty.");
                }
                String method = node.getConfigValue("method", "").trim().toUpperCase(Locale.ROOT);
                if (method.isEmpty()) {
                    errors.add(name + ": no HTTP method selected.");
                } else if (!HttpRequestExecutor.SUPPORTED_METHODS.contains(method)) {
                    errors.add(name + ": unsupported HTTP method " + method + ". Supported: "
                            + HttpRequestExecutor.SUPPORTED_METHODS + ".");
                }
                String timeout = node.getConfigValue("timeoutMs", "").trim();
                if (!timeout.isEmpty() && !isPositiveInteger(timeout)) {
                    errors.add(name + ": timeoutMs must be a positive whole number of milliseconds, got " + timeout + ".");
                }
            }
            case ASSERT_STATUS -> {
                String expected = node.getConfigValue("expectedStatus", "").trim();
                if (expected.isEmpty()) {
                    errors.add(name + ": no expected HTTP status code configured.");
                } else if (!isValidStatusCode(expected)) {
                    errors.add(name + ": Expected status must be a number between 100 and 599, got " + expected + ".");
                }
            }
            case EXTRACT_JSON -> {
                if (node.getConfigValue("jsonPath", "").trim().isEmpty()) {
                    errors.add(name + ": no JSON extraction path configured.");
                }
                if (node.getConfigValue("variableName", "").trim().isEmpty()) {
                    errors.add(name + ": no destination variable name configured.");
                }
            }
            default -> errors.add(name + ": unsupported block type " + type + ".");
        }
        return errors;
    }

    /**
     * Computes the execution order with Kahn topological sorting.
     *
     * @throws WorkflowException if the graph contains a cycle
     */
    public static List<WorkflowNode> determineExecutionOrder(Workflow workflow) throws WorkflowException {
        if (workflow == null || workflow.getNodes() == null || workflow.getNodes().isEmpty()) {
            return List.of();
        }

        Map<String, WorkflowNode> nodeMap = new LinkedHashMap<>();
        for (WorkflowNode n : workflow.getNodes()) {
            if (n != null && n.getId() != null) {
                nodeMap.put(n.getId(), n);
            }
        }

        Map<String, List<String>> adjacency = new LinkedHashMap<>();
        Map<String, Integer> inDegree = new LinkedHashMap<>();
        for (String id : nodeMap.keySet()) {
            adjacency.put(id, new ArrayList<>());
            inDegree.put(id, 0);
        }

        Set<String> seenEdges = new HashSet<>();
        if (workflow.getConnections() != null) {
            for (Connection c : workflow.getConnections()) {
                if (c == null || c.getSourceId() == null || c.getTargetId() == null) {
                    continue;
                }
                if (!nodeMap.containsKey(c.getSourceId()) || !nodeMap.containsKey(c.getTargetId())) {
                    continue;
                }
                if (!seenEdges.add(c.getSourceId() + "->" + c.getTargetId())) {
                    continue;
                }
                adjacency.get(c.getSourceId()).add(c.getTargetId());
                inDegree.merge(c.getTargetId(), 1, Integer::sum);
            }
        }

        // Seed with roots, keeping the canvas order for determinism.
        Deque<String> queue = new ArrayDeque<>();
        for (String id : nodeMap.keySet()) {
            if (inDegree.get(id) == 0) {
                queue.addLast(id);
            }
        }

        List<WorkflowNode> ordered = new ArrayList<>();
        Set<String> visited = new LinkedHashSet<>();

        while (!queue.isEmpty()) {
            String id = queue.pollFirst();
            if (!visited.add(id)) {
                continue;
            }
            ordered.add(nodeMap.get(id));
            for (String next : adjacency.getOrDefault(id, List.of())) {
                int remaining = inDegree.merge(next, -1, Integer::sum);
                if (remaining == 0) {
                    queue.addLast(next);
                }
            }
        }

        if (ordered.size() != nodeMap.size()) {
            Set<String> unreached = new LinkedHashSet<>(nodeMap.keySet());
            unreached.removeAll(visited);
            throw new WorkflowException("Workflow contains a cycle involving block(s) "
                    + describeCycle(new ArrayList<>(unreached), nodeMap)
                    + ". Execution order cannot be determined.");
        }

        return ordered;
    }

    /** Returns the ids forming a cycle, or null when the graph is acyclic. */
    private static List<String> findCycle(Set<String> nodeIds, List<Connection> connections) {
        Map<String, List<String>> adjacency = new LinkedHashMap<>();
        Map<String, Integer> inDegree = new LinkedHashMap<>();
        for (String id : nodeIds) {
            adjacency.put(id, new ArrayList<>());
            inDegree.put(id, 0);
        }
        for (Connection c : connections) {
            adjacency.get(c.getSourceId()).add(c.getTargetId());
            inDegree.merge(c.getTargetId(), 1, Integer::sum);
        }

        Deque<String> queue = new ArrayDeque<>();
        inDegree.forEach((id, degree) -> {
            if (degree == 0) {
                queue.addLast(id);
            }
        });

        int processed = 0;
        Set<String> removed = new HashSet<>();
        while (!queue.isEmpty()) {
            String id = queue.pollFirst();
            if (!removed.add(id)) {
                continue;
            }
            processed++;
            for (String next : adjacency.get(id)) {
                if (inDegree.merge(next, -1, Integer::sum) == 0) {
                    queue.addLast(next);
                }
            }
        }

        if (processed == nodeIds.size()) {
            return null;
        }
        List<String> inCycle = new ArrayList<>();
        for (String id : nodeIds) {
            if (!removed.contains(id)) {
                inCycle.add(id);
            }
        }
        return inCycle;
    }

    private static String describeCycle(List<String> ids, Map<String, WorkflowNode> nodeMap) {
        List<String> labels = new ArrayList<>();
        for (String id : ids) {
            labels.add(label(nodeMap.get(id), id));
        }
        return String.join(" -> ", labels);
    }

    private static boolean isDigits(String text) {
        if (text == null || text.isEmpty()) {
            return false;
        }
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch < '0' || ch > '9') {
                return false;
            }
        }
        return true;
    }

    /** True for a positive whole number; never throws, even beyond long range. */
    private static boolean isPositiveInteger(String text) {
        return isDigits(text) && !text.replaceFirst("^0+", "").isEmpty();
    }

    /** True only for 100-599; never throws, even for huge or non-numeric input. */
    private static boolean isValidStatusCode(String text) {
        if (!isDigits(text) || text.length() > 9) {
            return false;
        }
        int code = Integer.parseInt(text);
        return code >= 100 && code <= 599;
    }

    private static boolean hasUpstreamRequest(String startId, Map<String, List<String>> parents,
                                              Map<String, WorkflowNode> nodeMap) {
        Deque<String> stack = new ArrayDeque<>(parents.getOrDefault(startId, List.of()));
        Set<String> seen = new HashSet<>();
        while (!stack.isEmpty()) {
            String id = stack.pop();
            if (!seen.add(id)) {
                continue;
            }
            WorkflowNode n = nodeMap.get(id);
            if (n != null && n.getType() == BlockType.REQUEST) {
                return true;
            }
            stack.addAll(parents.getOrDefault(id, List.of()));
        }
        return false;
    }

    private static String label(WorkflowNode node, String fallbackId) {
        if (node == null) {
            return fallbackId != null ? fallbackId : "(unknown block)";
        }
        return node.getName();
    }

    private static String describe(WorkflowNode node) {
        if (node == null) {
            return "(null)";
        }
        return node.getName() + " [" + node.getType() + "]";
    }
}
