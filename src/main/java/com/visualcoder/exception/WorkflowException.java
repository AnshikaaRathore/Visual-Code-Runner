package com.visualcoder.exception;

/**
 * Checked exception thrown during workflow validation or execution failures.
 * Shared contract between Frontend and Backend.
 */
public class WorkflowException extends Exception {
    private final String nodeId;

    public WorkflowException(String message) {
        super(message);
        this.nodeId = null;
    }

    public WorkflowException(String message, Throwable cause) {
        super(message, cause);
        this.nodeId = null;
    }

    public WorkflowException(String nodeId, String message) {
        super(message);
        this.nodeId = nodeId;
    }

    public WorkflowException(String nodeId, String message, Throwable cause) {
        super(message, cause);
        this.nodeId = nodeId;
    }

    public String getNodeId() {
        return nodeId;
    }
}
