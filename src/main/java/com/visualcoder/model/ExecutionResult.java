package com.visualcoder.model;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Result of executing a complete workflow.
 * Holds summary status, total duration, and immutable execution snapshots.
 * Shared contract between Frontend and Backend.
 */
public final class ExecutionResult {
    private final boolean success;
    private final List<ExecutionSnapshot> snapshots;
    private final long duration;

    @JsonCreator
    public ExecutionResult(
            @JsonProperty("success") boolean success,
            @JsonProperty("snapshots") List<ExecutionSnapshot> snapshots,
            @JsonProperty("duration") long duration) {
        this.success = success;
        this.snapshots = snapshots != null ?
                Collections.unmodifiableList(new ArrayList<>(snapshots)) :
                Collections.emptyList();
        this.duration = duration;
    }

    public boolean isSuccess() {
        return success;
    }

    public List<ExecutionSnapshot> getSnapshots() {
        return snapshots;
    }

    public long getDuration() {
        return duration;
    }

    public int getStepCount() {
        return snapshots.size();
    }

    public ExecutionSnapshot getSnapshotAt(int index) {
        if (index >= 0 && index < snapshots.size()) {
            return snapshots.get(index);
        }
        return null;
    }

    public static ExecutionResult failure(List<ExecutionSnapshot> snapshots, long duration) {
        return new ExecutionResult(false, snapshots, duration);
    }

    public static ExecutionResult success(List<ExecutionSnapshot> snapshots, long duration) {
        return new ExecutionResult(true, snapshots, duration);
    }

    @Override
    public String toString() {
        return "ExecutionResult{" +
                "success=" + success +
                ", steps=" + snapshots.size() +
                ", duration=" + duration + "ms" +
                '}';
    }
}
