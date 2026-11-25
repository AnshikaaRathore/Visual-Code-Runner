package com.visualcoder.util;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.visualcoder.model.BlockType;
import com.visualcoder.model.Connection;
import com.visualcoder.model.Workflow;
import com.visualcoder.model.WorkflowNode;

import java.io.File;
import java.io.IOException;

/**
 * Utility factory for creating standard and sample workflows,
 * as well as JSON serialization / deserialization.
 */
public class WorkflowFactory {

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .enable(SerializationFeature.INDENT_OUTPUT)
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    /**
     * Creates the standard College Project Demo Workflow specified in Section 9:
     * 1. POST /api/login
     * 2. Assert status code = 200
     * 3. Extract userId from JSON response
     * 4. GET /api/orders/{userId}
     * 5. Assert status code = 200
     */
    public static Workflow createSampleWorkflow() {
        Workflow workflow = new Workflow();

        // 1. POST /api/login
        WorkflowNode loginNode = new WorkflowNode(BlockType.REQUEST, 60, 160);
        loginNode.setConfigValue("name", "1. User Login");
        loginNode.setConfigValue("method", "POST");
        loginNode.setConfigValue("url", "http://localhost:8080/api/login");
        loginNode.setConfigValue("headers", "Content-Type: application/json\nAccept: application/json");
        loginNode.setConfigValue("body", "{\n  \"username\": \"testuser\",\n  \"password\": \"password123\"\n}");
        workflow.addNode(loginNode);

        // 2. Assert status = 200
        WorkflowNode assertLoginNode = new WorkflowNode(BlockType.ASSERT_STATUS, 360, 160);
        assertLoginNode.setConfigValue("name", "2. Assert Login OK");
        assertLoginNode.setConfigValue("expectedStatus", "200");
        assertLoginNode.setConfigValue("description", "Validate HTTP status is 200 OK");
        workflow.addNode(assertLoginNode);

        // 3. Extract userId from response
        WorkflowNode extractNode = new WorkflowNode(BlockType.EXTRACT_JSON, 660, 160);
        extractNode.setConfigValue("name", "3. Extract User ID");
        extractNode.setConfigValue("jsonPath", "$.userId");
        extractNode.setConfigValue("variableName", "userId");
        extractNode.setConfigValue("description", "Extract userId from login JSON response");
        workflow.addNode(extractNode);

        // 4. GET /api/orders/{userId}
        WorkflowNode ordersNode = new WorkflowNode(BlockType.REQUEST, 960, 160);
        ordersNode.setConfigValue("name", "4. Get Orders");
        ordersNode.setConfigValue("method", "GET");
        ordersNode.setConfigValue("url", "http://localhost:8080/api/orders/{userId}");
        // Only Accept is sent: the 5-step demo extracts userId, not a token, and the engine
        // refuses to send a request that still contains an unresolved {{token}} placeholder.
        ordersNode.setConfigValue("headers", "Accept: application/json");
        ordersNode.setConfigValue("body", "");
        workflow.addNode(ordersNode);

        // 5. Assert status = 200
        WorkflowNode assertOrdersNode = new WorkflowNode(BlockType.ASSERT_STATUS, 1260, 160);
        assertOrdersNode.setConfigValue("name", "5. Assert Orders OK");
        assertOrdersNode.setConfigValue("expectedStatus", "200");
        assertOrdersNode.setConfigValue("description", "Validate HTTP status is 200 OK");
        workflow.addNode(assertOrdersNode);

        // Connect nodes sequentially
        workflow.addConnection(new Connection(loginNode.getId(), assertLoginNode.getId()));
        workflow.addConnection(new Connection(assertLoginNode.getId(), extractNode.getId()));
        workflow.addConnection(new Connection(extractNode.getId(), ordersNode.getId()));
        workflow.addConnection(new Connection(ordersNode.getId(), assertOrdersNode.getId()));

        return workflow;
    }

    /**
     * Creates a new blank node of a given type at specified canvas coordinates.
     */
    public static WorkflowNode createNode(BlockType type, double x, double y) {
        WorkflowNode node = new WorkflowNode(type, x, y);
        switch (type) {
            case REQUEST -> {
                node.setConfigValue("name", "HTTP Request");
                node.setConfigValue("method", "GET");
                node.setConfigValue("url", "http://localhost:8080/api/users/101");
                node.setConfigValue("headers", "Accept: application/json");
                node.setConfigValue("body", "");
            }
            case ASSERT_STATUS -> {
                node.setConfigValue("name", "Assert Status");
                node.setConfigValue("expectedStatus", "200");
                node.setConfigValue("description", "Validate HTTP status is 200 OK");
            }
            case EXTRACT_JSON -> {
                node.setConfigValue("name", "Extract JSON");
                node.setConfigValue("jsonPath", "$.userId");
                node.setConfigValue("variableName", "userId");
                node.setConfigValue("description", "Extract field from JSON");
            }
        }
        return node;
    }

    public static String toJson(Workflow workflow) throws IOException {
        return MAPPER.writeValueAsString(workflow);
    }

    public static Workflow fromJson(String json) throws IOException {
        return MAPPER.readValue(json, Workflow.class);
    }

    public static void saveToFile(Workflow workflow, File file) throws IOException {
        MAPPER.writeValue(file, workflow);
    }

    public static Workflow loadFromFile(File file) throws IOException {
        return MAPPER.readValue(file, Workflow.class);
    }
}
