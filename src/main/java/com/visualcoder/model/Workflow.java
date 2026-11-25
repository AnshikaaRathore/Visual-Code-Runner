package com.visualcoder.model;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Represents the complete workflow graph consisting of nodes and directed connections.
 * Shared contract between Frontend and Backend.
 */
public class Workflow {
    private List<WorkflowNode> nodes;
    private List<Connection> connections;

    public Workflow() {
        this.nodes = new ArrayList<>();
        this.connections = new ArrayList<>();
    }

    @JsonCreator
    public Workflow(
            @JsonProperty("nodes") List<WorkflowNode> nodes,
            @JsonProperty("connections") List<Connection> connections) {
        this.nodes = nodes != null ? new ArrayList<>(nodes) : new ArrayList<>();
        this.connections = connections != null ? new ArrayList<>(connections) : new ArrayList<>();
    }

    public List<WorkflowNode> getNodes() {
        return nodes;
    }

    public void setNodes(List<WorkflowNode> nodes) {
        this.nodes = nodes != null ? new ArrayList<>(nodes) : new ArrayList<>();
    }

    public List<Connection> getConnections() {
        return connections;
    }

    public void setConnections(List<Connection> connections) {
        this.connections = connections != null ? new ArrayList<>(connections) : new ArrayList<>();
    }

    public void addNode(WorkflowNode node) {
        if (node != null && !nodes.contains(node)) {
            nodes.add(node);
        }
    }

    public boolean removeNode(WorkflowNode node) {
        if (node == null) return false;
        return removeNodeById(node.getId());
    }

    public boolean removeNodeById(String nodeId) {
        if (nodeId == null) return false;
        // Remove associated connections first
        connections.removeIf(c -> nodeId.equals(c.getSourceId()) || nodeId.equals(c.getTargetId()));
        return nodes.removeIf(n -> nodeId.equals(n.getId()));
    }

    public void addConnection(Connection connection) {
        if (connection != null &&
                connection.getSourceId() != null &&
                connection.getTargetId() != null &&
                !connection.getSourceId().equals(connection.getTargetId()) &&
                !connections.contains(connection)) {
            connections.add(connection);
        }
    }

    public boolean removeConnection(Connection connection) {
        return connections.remove(connection);
    }

    public boolean removeConnection(String sourceId, String targetId) {
        return connections.removeIf(c ->
                Objects.equals(c.getSourceId(), sourceId) &&
                Objects.equals(c.getTargetId(), targetId));
    }

    public Optional<WorkflowNode> findNodeById(String id) {
        if (id == null) return Optional.empty();
        return nodes.stream()
                .filter(n -> id.equals(n.getId()))
                .findFirst();
    }

    public List<Connection> getOutgoingConnections(String nodeId) {
        if (nodeId == null) return Collections.emptyList();
        return connections.stream()
                .filter(c -> nodeId.equals(c.getSourceId()))
                .collect(Collectors.toList());
    }

    public List<Connection> getIncomingConnections(String nodeId) {
        if (nodeId == null) return Collections.emptyList();
        return connections.stream()
                .filter(c -> nodeId.equals(c.getTargetId()))
                .collect(Collectors.toList());
    }

    public void clear() {
        nodes.clear();
        connections.clear();
    }
}
