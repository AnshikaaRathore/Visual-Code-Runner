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
        List<ValidationError> errors = validate(workflow);
        if (!errors.isEmpty()) {
            StringBuilder sb = new StringBuilder("Workflow validation failed:");
            for (ValidationError error : errors) {
                sb.append("\n  - ").append(error.message());
            }
            throw new WorkflowException(sb.toString());
        }
    }

    private static void add(List<ValidationError> errors, String message, String... nodeIds) {
        errors.add(new ValidationError(message, List.of(nodeIds)));
    }

    /**
     * Returns the validation problems, each with the ids of the blocks it concerns; empty means
     * the workflow is runnable. Pure graph analysis: nothing is executed and no I/O happens, so
     * it is cheap enough to call on every edit.
     */
    public static List<ValidationError> validate(Workflow workflow) {
        List<ValidationError> errors = new ArrayList<>();

        if (workflow == null) {
            add(errors, "Workflow is null.");
            return errors;
        }
        List<WorkflowNode> nodes = workflow.getNodes();
        if (nodes == null || nodes.isEmpty()) {
            add(errors, "Workflow contains no blocks. Drag blocks from the palette onto the canvas.");
            return errors;
        }

        // --- Node level checks -------------------------------------------------
        Set<String> seenIds = new HashSet<>();
        Map<String, WorkflowNode> nodeMap = new LinkedHashMap<>();

        for (WorkflowNode node : nodes) {
            if (node == null) {
                add(errors, "Workflow contains a null block.");
                continue;
            }
            String id = node.getId();
            if (id == null || id.isBlank()) {
                add(errors, "Block " + describe(node) + " has no id.");
                continue;
            }
            if (!seenIds.add(id)) {
                add(errors, "Duplicate block id " + id + ". Every block must have a unique id.", id);
                continue;
            }
            nodeMap.put(id, node);

            if (node.getType() == null) {
                add(errors, "Block " + describe(node) + " has no block type.", id);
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
                add(errors, "Workflow contains a null connection.");
                continue;
            }
            String source = c.getSourceId();
            String target = c.getTargetId();

            if (source == null || target == null) {
                add(errors, "Connection with a missing endpoint (source=" + source + ", target=" + target + ").");
                continue;
            }
            if (source.equals(target)) {
                add(errors, label(nodeMap.get(source), source) + " is connected to itself.", source);
                continue;
            }
            if (!nodeMap.containsKey(source)) {
                add(errors, "Connection references a source block that does not exist: " + source + ".");
                continue;
            }
            if (!nodeMap.containsKey(target)) {
                add(errors, "Connection references a target block that does not exist: " + target + ".");
                continue;
            }
            if (!seenEdges.add(source + "->" + target)) {
                add(errors, "Duplicate connection between " + label(nodeMap.get(source), source)
                        + " and " + label(nodeMap.get(target), target) + ".", source, target);
                continue;
            }
            validConnections.add(c);
            outDegree.merge(source, 1, Integer::sum);
            inDegree.merge(target, 1, Integer::sum);
        }

        // --- Branching (unsupported in the MVP) -------------------------------
        for (Map.Entry<String, Integer> e : outDegree.entrySet()) {
            if (e.getValue() > 1) {
                add(errors, label(nodeMap.get(e.getKey()), e.getKey()) + " has " + e.getValue()
                        + " outgoing connections. Branching workflows are not supported yet; keep a single path.",
                        e.getKey());
            }
        }
        for (Map.Entry<String, Integer> e : inDegree.entrySet()) {
            if (e.getValue() > 1) {
                add(errors, label(nodeMap.get(e.getKey()), e.getKey()) + " has " + e.getValue()
                        + " incoming connections. Merging workflows are not supported yet; keep a single path.",
                        e.getKey());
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
                    && inDegree.get(node.getId()) > 0
                    && !hasUpstreamRequest(node.getId(), parents, nodeMap)) {
                add(errors, label(node, node.getId()) + " is not connected to any Request (no upstream Request "
                        + "block). Connect it after a Request block so there is a response to work on.",
                        node.getId());
            }
        }

        // --- Cycles ------------------------------------------------------------
        List<String> cycle = findCycle(nodeMap.keySet(), validConnections);
        if (cycle != null) {
            add(errors, "Workflow contains a cycle: " + describeCycle(cycle, nodeMap)
                    + ". Remove a connection so execution can terminate.", cycle.toArray(new String[0]));
        }

        // --- Starting blocks ---------------------------------------------------
        // Exactly one start is allowed, and it must be a Request. The best Request start (longest
        // chain, then canvas order) stays unflagged; every other start is flagged by name.
        if (cycle == null) {
            Map<String, List<String>> children = new HashMap<>();
            for (Connection c : validConnections) {
                children.computeIfAbsent(c.getSourceId(), k -> new ArrayList<>()).add(c.getTargetId());
            }
            String keep = null;
            int keepLength = -1;
            for (String id : nodeMap.keySet()) {
                if (inDegree.get(id) == 0 && nodeMap.get(id).getType() == BlockType.REQUEST) {
                    int length = chainLength(id, children);
                    if (length > keepLength) {
                        keep = id;
                        keepLength = length;
                    }
                }
            }
            for (String id : nodeMap.keySet()) {
                if (inDegree.get(id) == 0 && !id.equals(keep)) {
                    add(errors, label(nodeMap.get(id), id) + " has no incoming wire. "
                            + "Connect it after a previous step.", id);
                }
            }
        }

        // --- Variables must be extracted before use ---------------------------------
        if (cycle == null) {
            errors.addAll(checkVariables(workflow));
        }

        return errors;
    }

    /**
     * For every {var} or {{var}} in a Request's URL, headers or body, an Extract block with that
     * variableName must come earlier in the execution order.
     */
    private static List<ValidationError> checkVariables(Workflow workflow) {
        List<ValidationError> errors = new ArrayList<>();
        List<WorkflowNode> order;
        try {
            order = determineExecutionOrder(workflow);
        } catch (WorkflowException ex) {
            return errors; // a cycle is reported separately
        }
        Set<String> extracted = new HashSet<>();
        for (WorkflowNode node : order) {
            if (node.getType() == BlockType.REQUEST) {
                Set<String> used = new LinkedHashSet<>();
                for (String field : new String[]{"url", "headers", "body"}) {
                    used.addAll(VariableResolver.findPlaceholders(node.getConfigValue(field, "")));
                }
                for (String name : used) {
                    if (!extracted.contains(name)) {
                        add(errors, "'" + node.getName() + "' uses {" + name + "} before it is extracted",
                                node.getId());
                    }
                }
            } else if (node.getType() == BlockType.EXTRACT_JSON) {
                String variable = node.getConfigValue("variableName", "").trim();
                if (!variable.isEmpty()) {
                    extracted.add(variable);
                }
            }
        }
        return errors;
    }

    /** Per block type configuration requirements. */
    private static List<ValidationError> validateNodeConfig(WorkflowNode node) {
        List<ValidationError> errors = new ArrayList<>();
        String name = label(node, node.getId());
        String id = node.getId();
        BlockType type = node.getType();

        switch (type) {
            case REQUEST -> {
                String url = node.getConfigValue("url", "").trim();
                if (url.isEmpty()) {
                    add(errors, name + ": the request URL is empty.", id);
                }
                String method = node.getConfigValue("method", "").trim().toUpperCase(Locale.ROOT);
                if (method.isEmpty()) {
                    add(errors, name + ": no HTTP method selected.", id);
                } else if (!HttpRequestExecutor.SUPPORTED_METHODS.contains(method)) {
                    add(errors, name + ": unsupported HTTP method " + method + ". Supported: "
                            + HttpRequestExecutor.SUPPORTED_METHODS + ".", id);
                }
                String timeout = node.getConfigValue("timeoutMs", "").trim();
                if (!timeout.isEmpty() && !isPositiveInteger(timeout)) {
                    add(errors, name + ": timeoutMs must be a positive whole number of milliseconds, got "
                            + timeout + ".", id);
                }
            }
            case ASSERT_STATUS -> {
                String expected = node.getConfigValue("expectedStatus", "").trim();
                if (expected.isEmpty()) {
                    add(errors, name + ": no expected HTTP status code configured.", id);
                } else if (!isValidStatusCode(expected)) {
                    add(errors, name + ": Expected status must be a number between 100 and 599, got "
                            + expected + ".", id);
                }
            }
            case EXTRACT_JSON -> {
                if (node.getConfigValue("jsonPath", "").trim().isEmpty()) {
                    add(errors, name + ": no JSON extraction path configured.", id);
                }
                if (node.getConfigValue("variableName", "").trim().isEmpty()) {
                    add(errors, name + ": no destination variable name configured.", id);
                }
            }
            default -> add(errors, name + ": unsupported block type " + type + ".", id);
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

    /** Number of blocks reachable from {@code startId}, itself included. */
    private static int chainLength(String startId, Map<String, List<String>> children) {
        Deque<String> stack = new ArrayDeque<>(List.of(startId));
        Set<String> seen = new HashSet<>();
        while (!stack.isEmpty()) {
            String id = stack.pop();
            if (seen.add(id)) {
                stack.addAll(children.getOrDefault(id, List.of()));
            }
        }
        return seen.size();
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
        String kind = switch (node.getType() == null ? BlockType.REQUEST : node.getType()) {
            case REQUEST -> "Request";
            case ASSERT_STATUS -> "Assert Status";
            case EXTRACT_JSON -> "Extract";
        };
        return kind + " '" + node.getName() + "'";
    }

    private static String describe(WorkflowNode node) {
        if (node == null) {
            return "(null)";
        }
        return node.getName() + " [" + node.getType() + "]";
    }
}
