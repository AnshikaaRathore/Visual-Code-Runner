package com.visualcoder.model;

/**
 * Enumeration of available workflow block types.
 * Shared contract between Frontend and Backend.
 */
public enum BlockType {
    REQUEST("Send Request", "Send a request to a web address"),
    ASSERT_STATUS("Check Response", "Check that the response status is what you expect"),
    EXTRACT_JSON("Grab Value", "Grab a value from the response and remember it");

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
