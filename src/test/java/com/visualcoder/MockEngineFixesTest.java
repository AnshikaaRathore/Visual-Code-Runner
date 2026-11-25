package com.visualcoder;

import com.visualcoder.engine.MockWorkflowEngine;
import com.visualcoder.exception.WorkflowException;
import com.visualcoder.model.BlockType;
import com.visualcoder.model.Connection;
import com.visualcoder.model.ExecutionResult;
import com.visualcoder.model.Workflow;
import com.visualcoder.model.WorkflowNode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MockEngineFixesTest {

    private static WorkflowNode request(String url) {
        WorkflowNode n = new WorkflowNode(BlockType.REQUEST, 0, 0);
        n.setConfigValue("method", "GET");
        n.setConfigValue("url", url);
        return n;
    }

    private static WorkflowNode extract(String path, String var) {
        WorkflowNode n = new WorkflowNode(BlockType.EXTRACT_JSON, 0, 0);
        n.setConfigValue("jsonPath", path);
        n.setConfigValue("variableName", var);
        return n;
    }

    @Test
    void missingWireIsRejectedByValidator() {
        Workflow wf = new Workflow();
        wf.addNode(request("http://x/api/login"));
        wf.addNode(extract("userId", "userId")); // not connected
        assertThrows(WorkflowException.class, () -> new MockWorkflowEngine(0).execute(wf));
    }

    @Test
    void nonexistentExtractPathFails() throws WorkflowException {
        Workflow wf = new Workflow();
        WorkflowNode req = request("http://x/api/login");
        WorkflowNode ext = extract("does.not.exist", "foo");
        wf.addNode(req);
        wf.addNode(ext);
        wf.addConnection(new Connection(req.getId(), ext.getId()));
        ExecutionResult result = new MockWorkflowEngine(0).execute(wf);
        assertFalse(result.isSuccess());
        assertEquals("FAILED", result.getSnapshotAt(1).getStatus());
        assertNull(result.getSnapshotAt(1).getVariables().get("foo"));
    }

    @Test
    void headersAreSubstituted() throws WorkflowException {
        Workflow wf = new Workflow();
        WorkflowNode login = request("http://x/api/login");
        WorkflowNode ext = extract("token", "token");
        WorkflowNode next = request("http://x/api/users");
        next.setConfigValue("headers", "Authorization: Bearer {token}");
        wf.addNode(login);
        wf.addNode(ext);
        wf.addNode(next);
        wf.addConnection(new Connection(login.getId(), ext.getId()));
        wf.addConnection(new Connection(ext.getId(), next.getId()));
        ExecutionResult result = new MockWorkflowEngine(0).execute(wf);
        assertTrue(result.isSuccess());
        assertTrue(result.getSnapshotAt(2).getRequestInfo().contains("Bearer mock-token-123"));
    }

    @Test
    void mockEngineNeverExecutesInvalidWorkflow() {
        Workflow wf = new Workflow();
        wf.addNode(request("http://x/api/orders/{userId}")); // used before extracted
        java.util.List<Object> steps = new java.util.ArrayList<>();
        WorkflowException ex = assertThrows(WorkflowException.class,
                () -> new MockWorkflowEngine(0).execute(wf, steps::add));
        assertTrue(ex.getMessage().contains("uses {userId} before it is extracted"), ex.getMessage());
        assertTrue(steps.isEmpty(), "No step may run for an invalid workflow");
    }
}
