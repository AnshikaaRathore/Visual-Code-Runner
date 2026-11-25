package com.visualcoder;

import com.visualcoder.engine.MockWorkflowEngine;
import com.visualcoder.exception.WorkflowException;
import com.visualcoder.model.ExecutionResult;
import com.visualcoder.model.ExecutionSnapshot;
import com.visualcoder.model.Workflow;
import com.visualcoder.util.WorkflowFactory;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class MockWorkflowEngineTest {

    @Test
    public void testExecuteSampleWorkflow() throws WorkflowException {
        MockWorkflowEngine engine = new MockWorkflowEngine(0); // 0ms delay for instant test
        Workflow sample = WorkflowFactory.createSampleWorkflow();

        List<ExecutionSnapshot> liveSnapshots = new ArrayList<>();
        ExecutionResult result = engine.execute(sample, liveSnapshots::add);

        assertNotNull(result);
        assertTrue(result.isSuccess(), "Sample workflow should execute successfully");
        assertEquals(5, result.getStepCount(), "Should have exactly 5 execution snapshots");
        assertEquals(5, liveSnapshots.size(), "Live listener should have received 5 snapshots");

        // Verify Step 1: Login
        ExecutionSnapshot s1 = result.getSnapshotAt(0);
        assertEquals(1, s1.getStepNumber());
        assertEquals("SUCCESS", s1.getStatus());
        assertEquals(200, s1.getHttpStatus());
        assertTrue(s1.getResponseBody().contains("mock-token-123"));
        assertTrue(s1.getResponseBody().contains("101"));

        // Verify Step 2: Check Response 200
        ExecutionSnapshot s2 = result.getSnapshotAt(1);
        assertEquals(2, s2.getStepNumber());
        assertTrue(s2.isSuccess());

        // Verify Step 3: Extract userId
        ExecutionSnapshot s3 = result.getSnapshotAt(2);
        assertEquals(3, s3.getStepNumber());
        assertTrue(s3.isSuccess());
        assertEquals(101, s3.getVariables().get("userId"));

        // Verify Step 4: Orders request with resolved userId
        ExecutionSnapshot s4 = result.getSnapshotAt(3);
        assertEquals(4, s4.getStepNumber());
        assertTrue(s4.isSuccess());
        assertTrue(s4.getRequestInfo().contains("101"), "Request URL should have resolved {userId} to 101");
        assertTrue(s4.getResponseBody().contains("Laptop"));

        // Verify Step 5: Assert Orders 200
        ExecutionSnapshot s5 = result.getSnapshotAt(4);
        assertEquals(5, s5.getStepNumber());
        assertTrue(s5.isSuccess());
    }

    @Test
    public void testSnapshotImmutability() throws WorkflowException {
        MockWorkflowEngine engine = new MockWorkflowEngine(0);
        Workflow sample = WorkflowFactory.createSampleWorkflow();
        ExecutionResult result = engine.execute(sample);

        ExecutionSnapshot s3 = result.getSnapshotAt(2);
        assertThrows(UnsupportedOperationException.class, () -> {
            s3.getVariables().put("maliciousKey", "corrupt");
        }, "Snapshot variables map must be immutable");
    }
}
