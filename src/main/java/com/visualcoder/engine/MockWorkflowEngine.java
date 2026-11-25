package com.visualcoder.engine;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.visualcoder.exception.WorkflowException;
import com.visualcoder.model.BlockType;
import com.visualcoder.model.Connection;
import com.visualcoder.model.ExecutionContext;
import com.visualcoder.model.ExecutionResult;
import com.visualcoder.model.ExecutionSnapshot;
import com.visualcoder.model.Workflow;
import com.visualcoder.model.WorkflowNode;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Mock execution engine designed exclusively for Frontend testing and UI demonstration.
 * Simulates workflow execution and creates immutable time-travel snapshots.
 *
 * NOTE: All responses and execution metrics are clearly labeled as [MOCK EXECUTION].
 * The backend developer will implement the real WorkflowEngine using Java HttpClient.
 */
public class MockWorkflowEngine implements WorkflowEngine {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private final long stepDelayMs;
    private volatile String baseUrl = UrlResolver.DEFAULT_BASE_URL;

    @Override
    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl == null ? "" : baseUrl;
    }

    private String joinUrl(String url) {
        try {
            return UrlResolver.join(baseUrl, url);
        } catch (com.visualcoder.exception.WorkflowException ex) {
            return url;
        }
    }

    public MockWorkflowEngine() {
        this(250); // Small realistic delay for UI animation and responsiveness
    }

    public MockWorkflowEngine(long stepDelayMs) {
        this.stepDelayMs = stepDelayMs;
    }

    @Override
    public ExecutionResult execute(Workflow workflow) throws WorkflowException {
        return execute(workflow, null);
    }

    @Override
    public ExecutionResult execute(Workflow workflow, Consumer<ExecutionSnapshot> stepListener) throws WorkflowException {
        if (workflow == null) {
            throw new WorkflowException("Workflow cannot be null");
        }

        WorkflowValidator.validateOrThrow(workflow);

        long startTime = System.currentTimeMillis();
        List<ExecutionSnapshot> snapshots = new ArrayList<>();
        ExecutionContext context = new ExecutionContext();

        List<WorkflowNode> executionOrder = determineExecutionOrder(workflow);
        if (executionOrder.isEmpty()) {
            return ExecutionResult.success(Collections.emptyList(), 0);
        }

        int stepNumber = 1;
        Integer lastHttpStatus = null;
        String lastResponseBody = null;
        boolean overallSuccess = true;

        for (WorkflowNode node : executionOrder) {
            if (stepDelayMs > 0) {
                try {
                    Thread.sleep(stepDelayMs);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new WorkflowException("Workflow execution was interrupted", e);
                }
            }

            ExecutionSnapshot snapshot;
            try {
                snapshot = executeNode(node, stepNumber, context, lastHttpStatus, lastResponseBody);
            } catch (Exception e) {
                snapshot = ExecutionSnapshot.builder()
                        .stepNumber(stepNumber)
                        .nodeId(node.getId())
                        .blockType(node.getType())
                        .status("FAILED")
                        .message("[MOCK EXECUTION] Step failed with exception: " + e.getMessage())
                        .error(e.getMessage())
                        .variables(context.getVariables())
                        .timestamp(System.currentTimeMillis())
                        .build();
                overallSuccess = false;
            }

            snapshots.add(snapshot);

            if (snapshot.getHttpStatus() != null) {
                lastHttpStatus = snapshot.getHttpStatus();
            }
            if (snapshot.getResponseBody() != null && !snapshot.getResponseBody().isEmpty()) {
                lastResponseBody = snapshot.getResponseBody();
            }

            if (stepListener != null) {
                stepListener.accept(snapshot);
            }

            if (!snapshot.isSuccess()) {
                overallSuccess = false;
                // Halt on failure
                break;
            }

            stepNumber++;
        }

        long duration = System.currentTimeMillis() - startTime;
        return new ExecutionResult(overallSuccess, snapshots, duration);
    }

    private ExecutionSnapshot executeNode(
            WorkflowNode node,
            int stepNumber,
            ExecutionContext context,
            Integer lastHttpStatus,
            String lastResponseBody) {

        BlockType type = node.getType();
        if (type == null) {
            return ExecutionSnapshot.builder()
                    .stepNumber(stepNumber)
                    .nodeId(node.getId())
                    .status("FAILED")
                    .message("[MOCK EXECUTION] Unknown node block type")
                    .variables(context.getVariables())
                    .build();
        }

        switch (type) {
            case REQUEST -> {
                String rawUrl = node.getConfigValue("url", "https://api.example.com");
                String method = node.getConfigValue("method", "GET").toUpperCase();
                String resolvedUrl = joinUrl(context.resolvePlaceholders(rawUrl));
                String headers = context.resolvePlaceholders(node.getConfigValue("headers", ""));
                String rawBody = node.getConfigValue("body", "");
                String resolvedBody = context.resolvePlaceholders(rawBody);

                String requestInfo = String.format("%s %s\nHeaders: %s\nBody: %s",
                        method, resolvedUrl, headers.isEmpty() ? "(none)" : headers,
                        resolvedBody.isEmpty() ? "(empty)" : resolvedBody);

                int mockStatus = 200;
                String responseBody;

                if (resolvedUrl.contains("/api/login")) {
                    responseBody = """
                            {
                              "_comment": "[MOCK EXECUTION - SIMULATED RESPONSE]",
                              "token": "mock-token-123",
                              "userId": 101,
                              "role": "admin",
                              "expiresIn": 3600
                            }""";
                } else if (resolvedUrl.contains("/api/orders")) {
                    responseBody = """
                            {
                              "_comment": "[MOCK EXECUTION - SIMULATED RESPONSE]",
                              "userId": 101,
                              "orders": [
                                {
                                  "orderId": 1,
                                  "item": "Laptop",
                                  "price": 1299.99,
                                  "status": "Delivered"
                                },
                                {
                                  "orderId": 2,
                                  "item": "Keyboard",
                                  "price": 89.50,
                                  "status": "Processing"
                                }
                              ]
                            }""";
                } else if (resolvedUrl.contains("/api/users")) {
                    responseBody = """
                            {
                              "_comment": "[MOCK EXECUTION - SIMULATED RESPONSE]",
                              "userId": 101,
                              "name": "Alex Developer",
                              "email": "alex@example.com",
                              "department": "Engineering"
                            }""";
                } else {
                    responseBody = String.format("""
                            {
                              "_comment": "[MOCK EXECUTION - SIMULATED RESPONSE]",
                              "method": "%s",
                              "url": "%s",
                              "status": "OK",
                              "timestamp": %d
                            }""", method, resolvedUrl, System.currentTimeMillis());
                }

                return ExecutionSnapshot.builder()
                        .stepNumber(stepNumber)
                        .nodeId(node.getId())
                        .blockType(BlockType.REQUEST)
                        .status("SUCCESS")
                        .message(String.format("[MOCK EXECUTION] %s %s -> HTTP %d OK", method, resolvedUrl, mockStatus))
                        .httpStatus(mockStatus)
                        .requestInfo(requestInfo)
                        .responseBody(responseBody)
                        .variables(context.getVariables())
                        .timestamp(System.currentTimeMillis())
                        .build();
            }

            case ASSERT_STATUS -> {
                String expectedStr = node.getConfigValue("expectedStatus", "200").trim();
                int expectedStatus = 200;
                try {
                    expectedStatus = Integer.parseInt(expectedStr);
                } catch (NumberFormatException ignored) {
                }

                int actualStatus = lastHttpStatus != null ? lastHttpStatus : 200;
                boolean matched = (actualStatus == expectedStatus);

                String msg = matched ?
                        String.format("[MOCK EXECUTION] Check Response Passed: Expected %d, Actual was %d", expectedStatus, actualStatus) :
                        String.format("[MOCK EXECUTION] Check Response Failed: Expected %d, but got %d", expectedStatus, actualStatus);

                return ExecutionSnapshot.builder()
                        .stepNumber(stepNumber)
                        .nodeId(node.getId())
                        .blockType(BlockType.ASSERT_STATUS)
                        .status(matched ? "SUCCESS" : "FAILED")
                        .message(msg)
                        .httpStatus(actualStatus)
                        .requestInfo("Assertion check: HTTP status == " + expectedStatus)
                        .responseBody(lastResponseBody != null ? lastResponseBody : "")
                        .variables(context.getVariables())
                        .timestamp(System.currentTimeMillis())
                        .error(matched ? null : "HTTP status assertion failed")
                        .build();
            }

            case EXTRACT_JSON -> {
                String path = node.getConfigValue("jsonPath", "userId").trim();
                String varName = node.getConfigValue("variableName", "userId").trim();
                Object extractedValue = null;

                if (lastResponseBody != null && !lastResponseBody.isEmpty()) {
                    try {
                        JsonNode root = OBJECT_MAPPER.readTree(lastResponseBody);
                        extractedValue = extractValueByPath(root, path);
                    } catch (Exception ignored) {
                    }
                }

                if (extractedValue == null) {
                    return ExecutionSnapshot.builder()
                            .stepNumber(stepNumber)
                            .nodeId(node.getId())
                            .blockType(BlockType.EXTRACT_JSON)
                            .status("FAILED")
                            .message(String.format("[MOCK EXECUTION] Extract failed: path '%s' was not found in the response", path))
                            .error("JSON path '" + path + "' not found in response")
                            .requestInfo(String.format("Grab '%s' and remember it as '%s'", path, varName))
                            .responseBody(lastResponseBody != null ? lastResponseBody : "")
                            .variables(context.getVariables())
                            .timestamp(System.currentTimeMillis())
                            .build();
                }

                context.setVariable(varName, extractedValue);

                String msg = String.format("[MOCK EXECUTION] Extracted '%s' = %s (stored into variable context)",
                        varName, extractedValue);

                return ExecutionSnapshot.builder()
                        .stepNumber(stepNumber)
                        .nodeId(node.getId())
                        .blockType(BlockType.EXTRACT_JSON)
                        .status("SUCCESS")
                        .message(msg)
                        .requestInfo(String.format("Grab '%s' and remember it as '%s'", path, varName))
                        .responseBody(lastResponseBody != null ? lastResponseBody : "")
                        .variables(context.getVariables())
                        .timestamp(System.currentTimeMillis())
                        .build();
            }

            default -> {
                return ExecutionSnapshot.builder()
                        .stepNumber(stepNumber)
                        .nodeId(node.getId())
                        .status("FAILED")
                        .message("[MOCK EXECUTION] Unsupported block type: " + type)
                        .variables(context.getVariables())
                        .build();
            }
        }
    }

    private Object extractValueByPath(JsonNode root, String path) {
        if (root == null || path == null || path.isEmpty()) return null;
        // Clean leading slash or dot
        String cleanPath = path.replaceAll("^[$]", "").replaceAll("^[/.]", "");
        String[] parts = cleanPath.split("[/.]");
        JsonNode current = root;

        for (String part : parts) {
            if (part.contains("[") && part.endsWith("]")) {
                int bracketIdx = part.indexOf('[');
                String fieldName = part.substring(0, bracketIdx);
                int arrayIdx = Integer.parseInt(part.substring(bracketIdx + 1, part.length() - 1));
                if (!fieldName.isEmpty()) {
                    current = current.path(fieldName);
                }
                current = current.path(arrayIdx);
            } else {
                current = current.path(part);
            }
            if (current.isMissingNode() || current.isNull()) {
                return null;
            }
        }

        if (current.isNumber()) {
            return current.numberValue();
        } else if (current.isBoolean()) {
            return current.booleanValue();
        } else if (current.isTextual()) {
            return current.textValue();
        } else {
            return current.toString();
        }
    }

    /**
     * Determines topological execution order based on directed connections.
     * Nodes with no incoming connections act as starting roots.
     */
    public List<WorkflowNode> determineExecutionOrder(Workflow workflow) {
        List<WorkflowNode> nodes = workflow.getNodes();
        if (nodes.isEmpty()) return Collections.emptyList();

        Map<String, WorkflowNode> nodeMap = new LinkedHashMap<>();
        for (WorkflowNode n : nodes) {
            nodeMap.put(n.getId(), n);
        }

        Map<String, List<String>> adj = new LinkedHashMap<>();
        Map<String, Integer> inDegree = new LinkedHashMap<>();

        for (WorkflowNode n : nodes) {
            adj.put(n.getId(), new ArrayList<>());
            inDegree.put(n.getId(), 0);
        }

        for (Connection c : workflow.getConnections()) {
            if (nodeMap.containsKey(c.getSourceId()) && nodeMap.containsKey(c.getTargetId())) {
                adj.get(c.getSourceId()).add(c.getTargetId());
                inDegree.put(c.getTargetId(), inDegree.get(c.getTargetId()) + 1);
            }
        }

        Queue<String> queue = new LinkedList<>();
        // Add all nodes with 0 in-degree
        for (WorkflowNode n : nodes) {
            if (inDegree.get(n.getId()) == 0) {
                queue.add(n.getId());
            }
        }

        List<WorkflowNode> ordered = new ArrayList<>();
        Set<String> visited = new HashSet<>();

        while (!queue.isEmpty()) {
            String currId = queue.poll();
            if (visited.add(currId)) {
                WorkflowNode node = nodeMap.get(currId);
                if (node != null) {
                    ordered.add(node);
                }
                for (String neighbor : adj.getOrDefault(currId, Collections.emptyList())) {
                    inDegree.put(neighbor, inDegree.get(neighbor) - 1);
                    if (inDegree.get(neighbor) == 0) {
                        queue.add(neighbor);
                    }
                }
            }
        }

        // Add any remaining unconnected nodes in original order
        for (WorkflowNode n : nodes) {
            if (!visited.contains(n.getId())) {
                ordered.add(n);
                visited.add(n.getId());
            }
        }

        return ordered;
    }
}
