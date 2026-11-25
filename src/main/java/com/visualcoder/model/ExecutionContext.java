package com.visualcoder.model;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Execution context carrying state and extracted runtime variables across workflow steps.
 * Shared contract between Frontend and Backend.
 */
public class ExecutionContext {
    private final Map<String, Object> variables;
    private static final Pattern PLACEHOLDER_PATTERN = Pattern.compile("\\{\\{([a-zA-Z0-9_.-]+)\\}\\}|\\{([a-zA-Z0-9_.-]+)\\}");

    /*
     * Transient per-run execution state (added for the real backend engine).
     * These fields hold the result of the most recent HTTP Request block so that the
     * ASSERT_STATUS and EXTRACT_JSON blocks can operate on it. They are NOT serialized:
     * historical state lives in the immutable ExecutionSnapshot list, not here.
     * A fresh ExecutionContext is created for every run, so nothing leaks between runs.
     */
    private Integer lastHttpStatus;
    private String lastResponseBody;
    private String lastRequestInfo;
    private String lastRequestUrl;
    private String lastRequestMethod;
    private int currentStep;

    public ExecutionContext() {
        this.variables = new LinkedHashMap<>();
    }

    @JsonCreator
    public ExecutionContext(@JsonProperty("variables") Map<String, Object> variables) {
        this.variables = variables != null ? new LinkedHashMap<>(variables) : new LinkedHashMap<>();
    }

    public ExecutionContext(ExecutionContext other) {
        this.variables = other != null ? new LinkedHashMap<>(other.variables) : new LinkedHashMap<>();
    }

    public Map<String, Object> getVariables() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(variables));
    }

    public void setVariable(String name, Object value) {
        if (name != null && !name.trim().isEmpty()) {
            variables.put(name.trim(), value);
        }
    }

    public Object getVariable(String name) {
        return variables.get(name);
    }

    public boolean hasVariable(String name) {
        return variables.containsKey(name);
    }

    public void removeVariable(String name) {
        variables.remove(name);
    }

    public void clear() {
        variables.clear();
        lastHttpStatus = null;
        lastResponseBody = null;
        lastRequestInfo = null;
        lastRequestUrl = null;
        lastRequestMethod = null;
        currentStep = 0;
    }

    // ------------------------------------------------------------------
    // Latest HTTP exchange (used by ASSERT_STATUS and EXTRACT_JSON blocks)
    // ------------------------------------------------------------------

    @JsonIgnore
    public Integer getLastHttpStatus() {
        return lastHttpStatus;
    }

    @JsonIgnore
    public String getLastResponseBody() {
        return lastResponseBody;
    }

    @JsonIgnore
    public String getLastRequestInfo() {
        return lastRequestInfo;
    }

    @JsonIgnore
    public String getLastRequestUrl() {
        return lastRequestUrl;
    }

    @JsonIgnore
    public String getLastRequestMethod() {
        return lastRequestMethod;
    }

    @JsonIgnore
    public boolean hasHttpResponse() {
        return lastHttpStatus != null;
    }

    /** Records the outcome of an HTTP Request block so later blocks can inspect it. */
    public void recordHttpExchange(String method, String url, Integer httpStatus,
                                   String responseBody, String requestInfo) {
        this.lastRequestMethod = method;
        this.lastRequestUrl = url;
        this.lastHttpStatus = httpStatus;
        this.lastResponseBody = responseBody;
        this.lastRequestInfo = requestInfo;
    }

    @JsonIgnore
    public int getCurrentStep() {
        return currentStep;
    }

    public void setCurrentStep(int currentStep) {
        this.currentStep = currentStep;
    }

    /**
     * Resolves variables embedded in strings like "{userId}" or "{{userId}}".
     */
    public String resolvePlaceholders(String input) {
        if (input == null || input.isEmpty() || variables.isEmpty()) {
            return input;
        }

        Matcher matcher = PLACEHOLDER_PATTERN.matcher(input);
        StringBuilder sb = new StringBuilder();
        while (matcher.find()) {
            String key = matcher.group(1) != null ? matcher.group(1) : matcher.group(2);
            if (variables.containsKey(key)) {
                Object val = variables.get(key);
                matcher.appendReplacement(sb, Matcher.quoteReplacement(String.valueOf(val)));
            } else {
                matcher.appendReplacement(sb, Matcher.quoteReplacement(matcher.group(0)));
            }
        }
        matcher.appendTail(sb);
        return sb.toString();
    }

    @Override
    public String toString() {
        return "ExecutionContext{variables=" + variables + "}";
    }
}
