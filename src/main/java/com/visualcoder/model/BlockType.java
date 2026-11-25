package com.visualcoder.model;

/**
 * Enumeration of available workflow block types.
 * Shared contract between Frontend and Backend.
 */
public enum BlockType {
    REQUEST("HTTP Request", "Configure and send an HTTP request"),
    ASSERT_STATUS("Assert Status Code", "Validate response HTTP status code"),
    EXTRACT_JSON("Extract JSON Value", "Extract a value from JSON response using path");

    private final String displayName;
    private final String description;

    BlockType(String displayName, String description) {
        this.displayName = displayName;
        this.description = description;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getDescription() {
        return description;
    }
}
