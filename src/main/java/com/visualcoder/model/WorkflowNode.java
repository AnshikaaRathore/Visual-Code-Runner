package com.visualcoder.model;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Represents a single configurable step/block in the visual workflow canvas.
 * Shared contract between Frontend and Backend.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class WorkflowNode {
    private String id;
    private BlockType type;
    private double x;
    private double y;
    private Map<String, String> config;

    public WorkflowNode() {
        this(UUID.randomUUID().toString(), BlockType.REQUEST, 0.0, 0.0);
    }

    public WorkflowNode(BlockType type, double x, double y) {
        this(UUID.randomUUID().toString(), type, x, y);
    }

    @JsonCreator
    public WorkflowNode(
            @JsonProperty("id") String id,
            @JsonProperty("type") BlockType type,
            @JsonProperty("x") double x,
            @JsonProperty("y") double y) {
        this.id = id != null ? id : UUID.randomUUID().toString();
        this.type = type != null ? type : BlockType.REQUEST;
        this.x = x;
        this.y = y;
        this.config = new LinkedHashMap<>();
        initDefaultConfig();
    }

    private void initDefaultConfig() {
        if (this.type == null) return;
        switch (this.type) {
            case REQUEST -> {
                config.putIfAbsent("name", "HTTP Request");
                config.putIfAbsent("method", "GET");
                config.putIfAbsent("url", "http://localhost:8080/api/users/101");
                config.putIfAbsent("headers", "Content-Type: application/json");
                config.putIfAbsent("body", "");
            }
            case ASSERT_STATUS -> {
                config.putIfAbsent("name", "Assert Status");
                config.putIfAbsent("expectedStatus", "200");
                config.putIfAbsent("description", "Validate HTTP status is 200 OK");
            }
            case EXTRACT_JSON -> {
                config.putIfAbsent("name", "Extract JSON");
                config.putIfAbsent("jsonPath", "$.userId");
                config.putIfAbsent("variableName", "userId");
                config.putIfAbsent("description", "Extract field from JSON response");
            }
        }
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public BlockType getType() {
        return type;
    }

    public void setType(BlockType type) {
        this.type = type;
    }

    public double getX() {
        return x;
    }

    public void setX(double x) {
        this.x = x;
    }

    public double getY() {
        return y;
    }

    public void setY(double y) {
        this.y = y;
    }

    public Map<String, String> getConfig() {
        return config;
    }

    public void setConfig(Map<String, String> config) {
        this.config = config != null ? new LinkedHashMap<>(config) : new LinkedHashMap<>();
    }

    public String getConfigValue(String key, String defaultValue) {
        return config.getOrDefault(key, defaultValue);
    }

    public void setConfigValue(String key, String value) {
        if (value == null) {
            config.remove(key);
        } else {
            config.put(key, value);
        }
    }

    @JsonIgnore
    public String getName() {
        return config.getOrDefault("name", type != null ? type.getDisplayName() : "Node");
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof WorkflowNode that)) return false;
        return Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }

    @Override
    public String toString() {
        return "WorkflowNode{" +
                "id='" + id + '\'' +
                ", type=" + type +
                ", x=" + x +
                ", y=" + y +
                ", config=" + config +
                '}';
    }
}
