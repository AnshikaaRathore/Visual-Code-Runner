package com.visualcoder.engine;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Immutable record of a single real HTTP request/response exchange.
 *
 * Produced by {@link HttpRequestExecutor} and consumed by {@link RealWorkflowEngine}
 * when it builds an {@link com.visualcoder.model.ExecutionSnapshot}.
 */
public final class HttpResponseData {

    private final String method;
    private final String url;
    private final Map<String, String> requestHeaders;
    private final String requestBody;
    private final int statusCode;
    private final Map<String, List<String>> responseHeaders;
    private final String responseBody;
    private final long durationMs;

    public HttpResponseData(String method,
                            String url,
                            Map<String, String> requestHeaders,
                            String requestBody,
                            int statusCode,
                            Map<String, List<String>> responseHeaders,
                            String responseBody,
                            long durationMs) {
        this.method = method;
        this.url = url;
        this.requestHeaders = requestHeaders != null
                ? Collections.unmodifiableMap(new LinkedHashMap<>(requestHeaders))
                : Collections.emptyMap();
        this.requestBody = requestBody != null ? requestBody : "";
        this.statusCode = statusCode;
        this.responseHeaders = responseHeaders != null
                ? Collections.unmodifiableMap(new LinkedHashMap<>(responseHeaders))
                : Collections.emptyMap();
        this.responseBody = responseBody != null ? responseBody : "";
        this.durationMs = durationMs;
    }

    public String getMethod() { return method; }
    public String getUrl() { return url; }
    public Map<String, String> getRequestHeaders() { return requestHeaders; }
    public String getRequestBody() { return requestBody; }
    public int getStatusCode() { return statusCode; }
    public Map<String, List<String>> getResponseHeaders() { return responseHeaders; }
    public String getResponseBody() { return responseBody; }
    public long getDurationMs() { return durationMs; }

    /** Content-Type of the response, or an empty string when absent. */
    public String getContentType() {
        for (Map.Entry<String, List<String>> e : responseHeaders.entrySet()) {
            if ("content-type".equalsIgnoreCase(e.getKey())
                    && e.getValue() != null && !e.getValue().isEmpty()) {
                return e.getValue().get(0);
            }
        }
        return "";
    }

    /**
     * Human readable request description stored in the snapshot's requestInfo field
     * so the UI "Request Details" tab can show exactly what was sent.
     */
    public String toRequestInfo() {
        StringBuilder sb = new StringBuilder();
        sb.append(method).append(' ').append(url).append('\n');
        sb.append("Headers: ");
        if (requestHeaders.isEmpty()) {
            sb.append("(none)");
        } else {
            sb.append('\n');
            requestHeaders.forEach((k, v) -> sb.append("  ").append(k).append(": ").append(v).append('\n'));
        }
        sb.append('\n');
        sb.append("Body: ").append(requestBody.isEmpty() ? "(empty)" : "\n" + requestBody).append('\n');
        sb.append("\n--- Response ---\n");
        sb.append("HTTP ").append(statusCode).append('\n');
        if (!getContentType().isEmpty()) {
            sb.append("Content-Type: ").append(getContentType()).append('\n');
        }
        sb.append("Elapsed: ").append(durationMs).append(" ms");
        return sb.toString();
    }

    @Override
    public String toString() {
        return "HttpResponseData{" + method + " " + url + " -> HTTP " + statusCode
                + " in " + durationMs + "ms}";
    }
}
