package com.visualcoder.model;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Immutable snapshot of workflow state at a specific execution step.
 * Crucial for Time-Travel Debugging.
 * Shared contract between Frontend and Backend.
 */
public final class ExecutionSnapshot {
    private final int stepNumber;
    private final String nodeId;
    private final BlockType blockType;
    private final String status;
    private final String message;
    private final Integer httpStatus;
    /** Time the block took, when known (HTTP requests); null otherwise. */
    private final Long durationMs;
    private final String requestInfo;
    private final String responseBody;
    private final Map<String, Object> variables;
    private final long timestamp;
    private final String error;

    @JsonCreator
    public ExecutionSnapshot(
            @JsonProperty("stepNumber") int stepNumber,
            @JsonProperty("nodeId") String nodeId,
            @JsonProperty("blockType") BlockType blockType,
            @JsonProperty("status") String status,
            @JsonProperty("message") String message,
            @JsonProperty("httpStatus") Integer httpStatus,
            @JsonProperty("requestInfo") String requestInfo,
            @JsonProperty("responseBody") String responseBody,
            @JsonProperty("variables") Map<String, Object> variables,
            @JsonProperty("timestamp") long timestamp,
            @JsonProperty("error") String error,
            @JsonProperty("durationMs") Long durationMs) {
        this.stepNumber = stepNumber;
        this.nodeId = nodeId;
        this.blockType = blockType;
        this.status = status != null ? status : "UNKNOWN";
        this.message = message != null ? message : "";
        this.httpStatus = httpStatus;
        this.requestInfo = requestInfo != null ? requestInfo : "";
        this.responseBody = responseBody != null ? responseBody : "";
        this.variables = variables != null ? Collections.unmodifiableMap(deepCopyMap(variables)) : Collections.emptyMap();
        this.timestamp = timestamp > 0 ? timestamp : System.currentTimeMillis();
        this.error = error;
        this.durationMs = durationMs;
    }

    private static Map<String, Object> deepCopyMap(Map<String, Object> original) {
        Map<String, Object> copy = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : original.entrySet()) {
            copy.put(entry.getKey(), entry.getValue());
        }
        return copy;
    }

    public int getStepNumber() {
        return stepNumber;
    }

    public String getNodeId() {
        return nodeId;
    }

    public BlockType getBlockType() {
        return blockType;
    }

    public String getStatus() {
        return status;
    }

    public String getMessage() {
        return message;
    }

    public Long getDurationMs() {
        return durationMs;
    }

    public Integer getHttpStatus() {
        return httpStatus;
    }

    public String getRequestInfo() {
        return requestInfo;
    }

    public String getResponseBody() {
        return responseBody;
    }

    public Map<String, Object> getVariables() {
        return variables;
    }

    public long getTimestamp() {
        return timestamp;
    }

    public String getError() {
        return error;
    }

    public boolean isSuccess() {
        return "SUCCESS".equalsIgnoreCase(status);
    }

    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {
        private int stepNumber;
        private String nodeId;
        private BlockType blockType;
        private String status = "SUCCESS";
        private String message = "";
        private Integer httpStatus;
        private String requestInfo = "";
        private String responseBody = "";
        private Map<String, Object> variables = new LinkedHashMap<>();
        private long timestamp = System.currentTimeMillis();
        private String error;
        private Long durationMs;

        public Builder stepNumber(int stepNumber) {
            this.stepNumber = stepNumber;
            return this;
        }

        public Builder nodeId(String nodeId) {
            this.nodeId = nodeId;
            return this;
        }

        public Builder blockType(BlockType blockType) {
            this.blockType = blockType;
            return this;
        }

        public Builder status(String status) {
            this.status = status;
            return this;
        }

        public Builder message(String message) {
            this.message = message;
            return this;
        }

        public Builder httpStatus(Integer httpStatus) {
            this.httpStatus = httpStatus;
            return this;
        }

        public Builder requestInfo(String requestInfo) {
            this.requestInfo = requestInfo;
            return this;
        }

        public Builder responseBody(String responseBody) {
            this.responseBody = responseBody;
            return this;
        }

        public Builder variables(Map<String, Object> variables) {
            this.variables = variables != null ? new LinkedHashMap<>(variables) : new LinkedHashMap<>();
            return this;
        }

        public Builder timestamp(long timestamp) {
            this.timestamp = timestamp;
            return this;
        }

        public Builder error(String error) {
            this.error = error;
            return this;
        }

        public Builder durationMs(Long durationMs) {
            this.durationMs = durationMs;
            return this;
        }

        public ExecutionSnapshot build() {
            return new ExecutionSnapshot(
                    stepNumber,
                    nodeId,
                    blockType,
                    status,
                    message,
                    httpStatus,
                    requestInfo,
                    responseBody,
                    variables,
                    timestamp,
                    error,
                    durationMs
            );
        }
    }

    @Override
    public String toString() {
        return "ExecutionSnapshot{" +
                "step=" + stepNumber +
                ", node='" + nodeId + '\'' +
                ", type=" + blockType +
                ", status='" + status + '\'' +
                ", httpStatus=" + httpStatus +
                '}';
    }
}
