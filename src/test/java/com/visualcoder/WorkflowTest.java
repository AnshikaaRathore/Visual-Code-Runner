package com.visualcoder;

import com.visualcoder.model.BlockType;
import com.visualcoder.model.Connection;
import com.visualcoder.model.ExecutionContext;
import com.visualcoder.model.Workflow;
import com.visualcoder.model.WorkflowNode;
import com.visualcoder.util.WorkflowFactory;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;

public class WorkflowTest {

    @Test
    public void testWorkflowNodeCreationAndDefaults() {
        WorkflowNode node = new WorkflowNode(BlockType.REQUEST, 100, 200);
        assertNotNull(node.getId());
        assertEquals(BlockType.REQUEST, node.getType());
        assertEquals(100, node.getX());
        assertEquals(200, node.getY());
        assertEquals("GET", node.getConfigValue("method", null));
    }

    @Test
    public void testWorkflowConnections() {
        Workflow workflow = new Workflow();
        WorkflowNode n1 = new WorkflowNode(BlockType.REQUEST, 0, 0);
        WorkflowNode n2 = new WorkflowNode(BlockType.ASSERT_STATUS, 200, 0);

        workflow.addNode(n1);
        workflow.addNode(n2);
        workflow.addConnection(new Connection(n1.getId(), n2.getId()));

        assertEquals(2, workflow.getNodes().size());
        assertEquals(1, workflow.getConnections().size());

        // Removing node should also remove connected wire
        workflow.removeNodeById(n1.getId());
        assertEquals(1, workflow.getNodes().size());
        assertEquals(0, workflow.getConnections().size());
    }

    @Test
    public void testSampleWorkflowStructure() {
        Workflow sample = WorkflowFactory.createSampleWorkflow();
        assertNotNull(sample);
        assertEquals(5, sample.getNodes().size(), "Sample workflow should have 5 nodes");
        assertEquals(4, sample.getConnections().size(), "Sample workflow should have 4 sequential connections");

        assertEquals(BlockType.REQUEST, sample.getNodes().get(0).getType());
        assertEquals(BlockType.ASSERT_STATUS, sample.getNodes().get(1).getType());
        assertEquals(BlockType.EXTRACT_JSON, sample.getNodes().get(2).getType());
        assertEquals(BlockType.REQUEST, sample.getNodes().get(3).getType());
        assertEquals(BlockType.ASSERT_STATUS, sample.getNodes().get(4).getType());
    }

    @Test
    public void testWorkflowJsonSerialization() throws IOException {
        Workflow sample = WorkflowFactory.createSampleWorkflow();
        String json = WorkflowFactory.toJson(sample);
        assertNotNull(json);
        assertTrue(json.contains("POST"));
        assertTrue(json.contains("/api/login"));

        Workflow deserialized = WorkflowFactory.fromJson(json);
        assertNotNull(deserialized);
        assertEquals(5, deserialized.getNodes().size());
        assertEquals(4, deserialized.getConnections().size());
    }

    @Test
    public void testExecutionContextPlaceholders() {
        ExecutionContext ctx = new ExecutionContext();
        ctx.setVariable("userId", 101);
        ctx.setVariable("token", "secret-token-xyz");

        String resolved = ctx.resolvePlaceholders("https://api.example.com/orders/{userId}?token={{token}}");
        assertEquals("https://api.example.com/orders/101?token=secret-token-xyz", resolved);
    }
}
