package com.visualcoder.engine;

import com.visualcoder.exception.WorkflowException;
import com.visualcoder.model.BlockType;
import com.visualcoder.model.ExecutionContext;
import com.visualcoder.model.ExecutionResult;
import com.visualcoder.model.ExecutionSnapshot;
import com.visualcoder.model.Workflow;
import com.visualcoder.model.WorkflowNode;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * The real workflow execution engine.
 *
 * <p>Responsibilities:
 * <ol>
 *   <li>Validate the workflow ({@link WorkflowValidator}).</li>
 *   <li>Compute the execution order from the connection graph (topological sort).</li>
 *   <li>Execute each block in order against a per-run {@link ExecutionContext}.</li>
 *   <li>Emit one immutable {@link ExecutionSnapshot} after every executed block.</li>
 *   <li>Halt on the first failed block and return the complete history.</li>
 * </ol>
 *
 * <p>HTTP Request blocks perform real network calls through {@link HttpRequestExecutor}.
 * Nothing in this class is simulated. Execution is cancellable: the engine checks the
 * thread interrupt flag between blocks, so a JavaFX {@code Task.cancel(true)} stops it.
 *
 * <p>Snapshot statuses used: {@code SUCCESS}, {@code FAILED}, {@code CANCELLED}.
 * The UI treats only {@code SUCCESS} as a passing step.
 */
public class RealWorkflowEngine implements WorkflowEngine {

    public static final String STATUS_SUCCESS = "SUCCESS";
    public static final String STATUS_FAILED = "FAILED";
    public static final String STATUS_CANCELLED = "CANCELLED";

    /** Default per request timeout when a REQUEST block does not configure timeoutMs. */
    private static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(15);

    private final HttpRequestExecutor httpExecutor;
    private volatile String baseUrl = UrlResolver.DEFAULT_BASE_URL;

    public RealWorkflowEngine() {
        this(new HttpRequestExecutor());
    }

    public RealWorkflowEngine(HttpRequestExecutor httpExecutor) {
        this.httpExecutor = httpExecutor != null ? httpExecutor : new HttpRequestExecutor();
    }

    @Override
    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl == null ? "" : baseUrl;
    }

    @Override
    public ExecutionResult execute(Workflow workflow) throws WorkflowException {
        return execute(workflow, null);
    }

    @Override
    public ExecutionResult execute(Workflow workflow, Consumer<ExecutionSnapshot> stepListener)
            throws WorkflowException {

        if (workflow == null) {
            throw new WorkflowException("Workflow cannot be null.");
        }

        // Validation problems are fatal: nothing is executed and nothing is sent.
        WorkflowValidator.validateOrThrow(workflow);
        List<WorkflowNode> order = WorkflowValidator.determineExecutionOrder(workflow);

        long start = System.currentTimeMillis();
        List<ExecutionSnapshot> snapshots = new ArrayList<>();
        ExecutionContext context = new ExecutionContext(); // isolated per run
        boolean overallSuccess = true;
        int stepNumber = 1;

        for (WorkflowNode node : order) {
            if (Thread.currentThread().isInterrupted()) {
                snapshots.add(ExecutionSnapshot.builder()
                        .stepNumber(stepNumber)
                        .nodeId(node.getId())
                        .blockType(node.getType())
                        .status(STATUS_CANCELLED)
                        .message("Execution cancelled before this block ran.")
                        .variables(context.getVariables())
                        .timestamp(System.currentTimeMillis())
                        .build());
                overallSuccess = false;
                break;
            }

            context.setCurrentStep(stepNumber);
            ExecutionSnapshot snapshot = executeNode(node, stepNumber, context);
            snapshots.add(snapshot);

            if (stepListener != null) {
                stepListener.accept(snapshot);
            }

            if (!STATUS_SUCCESS.equals(snapshot.getStatus())) {
                overallSuccess = false;
                break; // failure policy: halt the workflow on the first failing block
            }
            stepNumber++;
        }

        long duration = System.currentTimeMillis() - start;
        return new ExecutionResult(overallSuccess, snapshots, duration);
    }

    /** Dispatches one block and converts any failure into a FAILED snapshot. */
    private ExecutionSnapshot executeNode(WorkflowNode node, int stepNumber, ExecutionContext context) {
        BlockType type = node.getType();
        try {
            if (type == null) {
                throw new WorkflowException("Block has no type and cannot be executed.");
            }
            return switch (type) {
                case REQUEST -> executeRequest(node, stepNumber, context);
                case ASSERT_STATUS -> executeAssertStatus(node, stepNumber, context);
                case EXTRACT_JSON -> executeExtractJson(node, stepNumber, context);
            };
        } catch (WorkflowException ex) {
            return failureSnapshot(node, stepNumber, context, ex.getMessage(), ex.getMessage());
        } catch (RuntimeException ex) {
            String detail = ex.getClass().getSimpleName()
                    + (ex.getMessage() != null ? ": " + ex.getMessage() : "");
            return failureSnapshot(node, stepNumber, context,
                    "Unexpected error while executing " + node.getName() + " - " + detail, detail);
        }
    }

    // ------------------------------------------------------------------
    // REQUEST
    // ------------------------------------------------------------------

    private ExecutionSnapshot executeRequest(WorkflowNode node, int stepNumber, ExecutionContext context)
            throws WorkflowException {

        String method = node.getConfigValue("method", "GET").trim().toUpperCase(Locale.ROOT);
        String rawUrl = node.getConfigValue("url", "");
        String rawHeaders = node.getConfigValue("headers", "");
        String rawBody = node.getConfigValue("body", "");

        // Variable substitution happens in the URL, the headers and the body.
        String url = UrlResolver.join(baseUrl, VariableResolver.resolveStrict(rawUrl, context, "request URL"));
        String headers = VariableResolver.resolveStrict(rawHeaders, context, "request headers");
        String body = VariableResolver.resolveStrict(rawBody, context, "request body");

        Duration timeout = parseTimeout(node.getConfigValue("timeoutMs", ""));

        HttpResponseData response = httpExecutor.execute(method, url, headers, body, timeout);

        String requestInfo = response.toRequestInfo();
        context.recordHttpExchange(response.getMethod(), response.getUrl(),
                response.getStatusCode(), response.getResponseBody(), requestInfo);

        String message = String.format("%s %s responded HTTP %d in %d ms (%d bytes)",
                response.getMethod(), response.getUrl(), response.getStatusCode(),
                response.getDurationMs(), response.getResponseBody().length());

        // The request block succeeds whenever the exchange completed. Whether the status
        // code is acceptable is the job of an Assert Status block.
        return ExecutionSnapshot.builder()
                .stepNumber(stepNumber)
                .nodeId(node.getId())
                .blockType(BlockType.REQUEST)
                .status(STATUS_SUCCESS)
                .message(message)
                .httpStatus(response.getStatusCode())
                .durationMs(response.getDurationMs())
                .requestInfo(requestInfo)
                .responseBody(response.getResponseBody())
                .variables(context.getVariables())
                .timestamp(System.currentTimeMillis())
                .build();
    }

    private Duration parseTimeout(String raw) throws WorkflowException {
        if (raw == null || raw.isBlank()) {
            return DEFAULT_TIMEOUT;
        }
        try {
            long millis = Long.parseLong(raw.trim());
            if (millis <= 0) {
                throw new WorkflowException("timeoutMs must be greater than zero, got " + raw);
            }
            return Duration.ofMillis(millis);
        } catch (NumberFormatException ex) {
            throw new WorkflowException("timeoutMs is not a number: " + raw, ex);
        }
    }

    // ------------------------------------------------------------------
    // ASSERT_STATUS
    // ------------------------------------------------------------------

    private ExecutionSnapshot executeAssertStatus(WorkflowNode node, int stepNumber, ExecutionContext context)
            throws WorkflowException {

        String rawExpected = node.getConfigValue("expectedStatus", "").trim();
        int expected;
        try {
            expected = Integer.parseInt(rawExpected);
        } catch (NumberFormatException ex) {
            throw new WorkflowException("Status should be a number, got " + rawExpected + ".", ex);
        }

        if (!context.hasHttpResponse()) {
            throw new WorkflowException("Check Response has nothing to check. "
                    + "Connect a Send Request block before it.");
        }

        int actual = context.getLastHttpStatus();
        boolean passed = actual == expected;
        String description = node.getConfigValue("description", "").trim();

        String message = passed
                ? String.format("Assertion PASSED: expected HTTP %d and received HTTP %d.", expected, actual)
                : String.format("Assertion FAILED: expected HTTP %d but received HTTP %d.", expected, actual);
        if (!description.isEmpty()) {
            message = message + " (" + description + ")";
        }

        String requestInfo = "Assertion: HTTP status == " + expected
                + "\nChecked against: " + context.getLastRequestMethod() + " " + context.getLastRequestUrl()
                + "\nActual status: HTTP " + actual
                + "\nResult: " + (passed ? "PASSED" : "FAILED");

        return ExecutionSnapshot.builder()
                .stepNumber(stepNumber)
                .nodeId(node.getId())
                .blockType(BlockType.ASSERT_STATUS)
                .status(passed ? STATUS_SUCCESS : STATUS_FAILED)
                .message(message)
                .httpStatus(actual)
                .requestInfo(requestInfo)
                .responseBody(context.getLastResponseBody())
                .variables(context.getVariables())
                .timestamp(System.currentTimeMillis())
                .error(passed ? null
                        : String.format("Expected HTTP %d but received HTTP %d.", expected, actual))
                .build();
    }

    // ------------------------------------------------------------------
    // EXTRACT_JSON
    // ------------------------------------------------------------------

    private ExecutionSnapshot executeExtractJson(WorkflowNode node, int stepNumber, ExecutionContext context)
            throws WorkflowException {

        String path = node.getConfigValue("jsonPath", "").trim();
        String variableName = node.getConfigValue("variableName", "").trim();

        if (path.isEmpty()) {
            throw new WorkflowException("Grab Value has no field to grab set.");
        }
        if (variableName.isEmpty()) {
            throw new WorkflowException("Grab Value has no name to remember the value as.");
        }
        if (!context.hasHttpResponse()) {
            throw new WorkflowException("Grab Value has no response to read from. "
                    + "Connect a Send Request block before it.");
        }

        // Throws with a descriptive message when the path is missing: never a silent null.
        Object value = JsonPathExtractor.extract(context.getLastResponseBody(), path);
        context.setVariable(variableName, value);

        String message = String.format("Grabbed %s = %s and remembered it as %s.",
                path, value, variableName);

        String requestInfo = "Extraction path: " + path
                + "\nDestination variable: " + variableName
                + "\nExtracted value: " + value
                + "\nValue type: " + (value != null ? value.getClass().getSimpleName() : "null")
                + "\nSource response: " + context.getLastRequestMethod() + " " + context.getLastRequestUrl();

        String description = node.getConfigValue("description", "").trim();
        if (!description.isEmpty()) {
            requestInfo = requestInfo + "\nDescription: " + description;
        }

        return ExecutionSnapshot.builder()
                .stepNumber(stepNumber)
                .nodeId(node.getId())
                .blockType(BlockType.EXTRACT_JSON)
                .status(STATUS_SUCCESS)
                .message(message)
                .httpStatus(context.getLastHttpStatus())
                .requestInfo(requestInfo)
                .responseBody(context.getLastResponseBody())
                .variables(context.getVariables())
                .timestamp(System.currentTimeMillis())
                .build();
    }

    // ------------------------------------------------------------------

    /**
     * Builds a FAILED snapshot.
     *
     * <p>For an ASSERT or EXTRACT block the HTTP exchange it was inspecting is attached, since
     * that is exactly what the user needs to debug. For a REQUEST block that never completed
     * there is no exchange of its own, so the previous block's response is deliberately left
     * out rather than shown as if it belonged to this step.
     */
    private ExecutionSnapshot failureSnapshot(WorkflowNode node, int stepNumber, ExecutionContext context,
                                              String message, String error) {
        boolean attachLastExchange = node.getType() != BlockType.REQUEST;

        return ExecutionSnapshot.builder()
                .stepNumber(stepNumber)
                .nodeId(node.getId())
                .blockType(node.getType())
                .status(STATUS_FAILED)
                .message(message)
                .httpStatus(attachLastExchange ? context.getLastHttpStatus() : null)
                .requestInfo(attachLastExchange && context.getLastRequestInfo() != null
                        ? context.getLastRequestInfo()
                        : "Block failed before an HTTP exchange was recorded.\n" + message)
                .responseBody(attachLastExchange && context.getLastResponseBody() != null
                        ? context.getLastResponseBody()
                        : "")
                .variables(context.getVariables())
                .timestamp(System.currentTimeMillis())
                .error(error)
                .build();
    }
}
