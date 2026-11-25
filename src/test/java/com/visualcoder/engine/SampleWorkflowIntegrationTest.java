package com.visualcoder.engine;

import com.visualcoder.model.ExecutionResult;
import com.visualcoder.model.ExecutionSnapshot;
import com.visualcoder.model.Workflow;
import com.visualcoder.server.LocalApiServer;
import com.visualcoder.util.WorkflowFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.ServerSocket;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Integration test for the exact workflow the application loads at startup, executed by the
 * exact engine the Run Workflow button uses, against the local API on its default port 8080.
 *
 * <p>This is the automated equivalent of pressing Run Workflow in the UI. It therefore also
 * verifies the shipped sample configuration (URLs, credentials, extraction path) and not only
 * the engine internals.
 */
class SampleWorkflowIntegrationTest {

    private LocalApiServer server;

    @BeforeEach
    void startServer() throws IOException {
        Assumptions.assumeTrue(isPortFree(LocalApiServer.DEFAULT_PORT),
                "Port " + LocalApiServer.DEFAULT_PORT + " is occupied on this machine; skipping.");
        server = new LocalApiServer(LocalApiServer.DEFAULT_PORT);
        server.start();
    }

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop();
        }
    }

    private static boolean isPortFree(int port) {
        try (ServerSocket socket = new ServerSocket(port)) {
            return socket.getLocalPort() == port;
        } catch (IOException ex) {
            return false;
        }
    }

    @Test
    @DisplayName("The shipped sample workflow passes 5/5 steps against the local API on port 8080")
    void shippedSampleWorkflowPasses() throws Exception {
        Workflow workflow = WorkflowFactory.createSampleWorkflow();

        // Same pre-flight check the Run Workflow button performs.
        List<ValidationError> problems = WorkflowValidator.validate(workflow);
        assertTrue(problems.isEmpty(), "Sample workflow failed validation: " + problems);

        List<ExecutionSnapshot> live = new ArrayList<>();
        ExecutionResult result = new RealWorkflowEngine().execute(workflow, live::add);

        assertEquals(5, result.getStepCount(), "Expected 5 snapshots: " + result.getSnapshots());
        assertEquals(5, live.size(), "The UI listener must receive every step live");
        assertTrue(result.isSuccess(), "Sample workflow should pass. Snapshots: " + result.getSnapshots());

        long passed = result.getSnapshots().stream().filter(ExecutionSnapshot::isSuccess).count();
        assertEquals(5, passed, "Expected 5 successful steps");

        // The variable extracted at step 3 must have been substituted into step 4.
        assertEquals(101, result.getSnapshotAt(2).getVariables().get("userId"));
        assertTrue(result.getSnapshotAt(3).getRequestInfo().contains("/api/orders/101"),
                result.getSnapshotAt(3).getRequestInfo());
        assertTrue(result.getSnapshotAt(3).getResponseBody().contains("Laptop"));

        // Time travel: the earliest snapshot still shows the state it had at the time.
        assertTrue(result.getSnapshotAt(0).getVariables().isEmpty(),
                "Step 1 ran before any variable existed");
    }
}
