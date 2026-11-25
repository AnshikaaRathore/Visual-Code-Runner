package com.visualcoder.engine;

import com.visualcoder.exception.WorkflowException;
import com.visualcoder.model.ExecutionResult;
import com.visualcoder.model.ExecutionSnapshot;
import com.visualcoder.model.Workflow;

import java.util.function.Consumer;

/**
 * Main engine interface for executing workflows.
 * The backend developer will implement this interface for real HTTP execution.
 * Shared contract between Frontend and Backend.
 */
public interface WorkflowEngine {

    /** Base URL prepended to request addresses that start with "/". Default: ignored. */
    default void setBaseUrl(String baseUrl) {
    }

    /**
     * Executes the provided workflow synchronously or sequentially.
     *
     * @param workflow the workflow to execute
     * @return ExecutionResult containing status, snapshots, and execution duration
     * @throws WorkflowException if execution or validation encounters a fatal error
     */
    ExecutionResult execute(Workflow workflow) throws WorkflowException;

    /**
     * Optional execution method with step-level snapshot listener for live UI updates.
     * Defaults to calling standard execute().
     */
    default ExecutionResult execute(Workflow workflow, Consumer<ExecutionSnapshot> stepListener) throws WorkflowException {
        return execute(workflow);
    }
}
