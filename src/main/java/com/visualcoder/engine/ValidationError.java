package com.visualcoder.engine;

import java.util.List;

/**
 * One workflow validation problem: a readable message plus the ids of the blocks it is about
 * (empty when the problem concerns the workflow as a whole).
 */
public record ValidationError(String message, List<String> nodeIds) {

    public ValidationError {
        nodeIds = nodeIds == null ? List.of() : List.copyOf(nodeIds);
    }

    @Override
    public String toString() {
        return message;
    }
}
