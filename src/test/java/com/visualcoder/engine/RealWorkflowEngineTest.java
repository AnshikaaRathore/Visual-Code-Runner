package com.visualcoder.engine;

import com.visualcoder.exception.WorkflowException;
import com.visualcoder.model.BlockType;
import com.visualcoder.model.Connection;
import com.visualcoder.model.ExecutionResult;
import com.visualcoder.model.ExecutionSnapshot;
import com.visualcoder.model.Workflow;
import com.visualcoder.model.WorkflowNode;
import com.visualcoder.server.LocalApiServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.ServerSocket;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * End to end tests for the real engine, running against the bundled local test API.
 */
class RealWorkflowEngineTest {

    private static LocalApiServer server;
    private static String base;
    private final RealWorkflowEngine engine = new RealWorkflowEngine();

    @BeforeAll
    static void startServer() throws IOException {
        int port;
        try (ServerSocket socket = new ServerSocket(0)) {
            port = socket.getLocalPort();
        }
        server = new LocalApiServer(port);
        server.start();
        base = server.getBaseUrl();
    }

    @AfterAll
    static void stopServer() {
        if (server != null) {
            server.stop();
        }
    }

    // ------------------------------------------------------------------
    // Builders
    // ------------------------------------------------------------------

    private static WorkflowNode requestNode(String name, String method, String url, String body) {
        WorkflowNode node = new WorkflowNode(BlockType.REQUEST, 0, 0);
        node.setConfigValue("name", name);
        node.setConfigValue("method", method);
        node.setConfigValue("url", url);
        node.setConfigValue("headers", "Content-Type: application/json\nAccept: application/json");
        node.setConfigValue("body", body == null ? "" : body);
        return node;
    }

    private static WorkflowNode assertNode(String name, String expectedStatus) {
        WorkflowNode node = new WorkflowNode(BlockType.ASSERT_STATUS, 0, 0);
        node.setConfigValue("name", name);
        node.setConfigValue("expectedStatus", expectedStatus);
        node.setConfigValue("description", "");
        return node;
    }

    private static WorkflowNode extractNode(String name, String path, String variable) {
        WorkflowNode node = new WorkflowNode(BlockType.EXTRACT_JSON, 0, 0);
        node.setConfigValue("name", name);
        node.setConfigValue("jsonPath", path);
        node.setConfigValue("variableName", variable);
        node.setConfigValue("description", "");
        return node;
    }

    private static Workflow chain(WorkflowNode... nodes) {
        Workflow wf = new Workflow();
        for (WorkflowNode node : nodes) {
            wf.addNode(node);
        }
        for (int i = 0; i < nodes.length - 1; i++) {
            wf.addConnection(new Connection(nodes[i].getId(), nodes[i + 1].getId()));
        }
        return wf;
    }

    /** The five step demo workflow from the project specification. */
    private static Workflow fiveStepWorkflow(String base) {
        return chain(
                requestNode("1. Login", "POST", base + "/api/login",
                        "{\"username\":\"testuser\",\"password\":\"password123\"}"),
                assertNode("2. Assert Login OK", "200"),
                extractNode("3. Extract User ID", "$.userId", "userId"),
                requestNode("4. Get Orders", "GET", base + "/api/orders/{userId}", ""),
                assertNode("5. Assert Orders OK", "200"));
    }

    // ------------------------------------------------------------------
    // Happy path
    // ------------------------------------------------------------------

    @Test
    @DisplayName("The five step demo workflow passes end to end with 5 snapshots")
    void fiveStepWorkflowSucceeds() throws Exception {
        ExecutionResult result = engine.execute(fiveStepWorkflow(base));

        assertTrue(result.isSuccess(), "Workflow should pass. Snapshots: " + result.getSnapshots());
        assertEquals(5, result.getStepCount());
        assertEquals(5, result.getSnapshots().stream().filter(ExecutionSnapshot::isSuccess).count());
        assertTrue(result.getDuration() >= 0);

        List<ExecutionSnapshot> snaps = result.getSnapshots();

        // Step numbers are sequential and in order.
        for (int i = 0; i < snaps.size(); i++) {
            assertEquals(i + 1, snaps.get(i).getStepNumber());
        }

        // Step 1: real login call
        assertEquals(BlockType.REQUEST, snaps.get(0).getBlockType());
        assertEquals(200, snaps.get(0).getHttpStatus());
        assertTrue(snaps.get(0).getResponseBody().contains("mock-token-123"));

        // Step 2: assertion passed
        assertEquals(BlockType.ASSERT_STATUS, snaps.get(1).getBlockType());
        assertTrue(snaps.get(1).getMessage().contains("Assertion PASSED"), snaps.get(1).getMessage());

        // Step 3: extraction stored userId
        assertEquals(BlockType.EXTRACT_JSON, snaps.get(2).getBlockType());
        assertEquals(101, snaps.get(2).getVariables().get("userId"));

        // Step 4: the extracted variable was substituted into the URL
        assertEquals(BlockType.REQUEST, snaps.get(3).getBlockType());
        assertTrue(snaps.get(3).getRequestInfo().contains("/api/orders/101"), snaps.get(3).getRequestInfo());
        assertEquals(200, snaps.get(3).getHttpStatus());
        assertTrue(snaps.get(3).getResponseBody().contains("Laptop"));

        // Step 5: final assertion passed
        assertEquals(200, snaps.get(4).getHttpStatus());
        assertTrue(snaps.get(4).isSuccess());
    }

    @Test
    @DisplayName("A step listener receives one snapshot per executed block, in order")
    void stepListenerReceivesEverySnapshot() throws Exception {
        List<Integer> seen = new ArrayList<>();
        ExecutionResult result = engine.execute(fiveStepWorkflow(base),
                snapshot -> seen.add(snapshot.getStepNumber()));

        assertEquals(List.of(1, 2, 3, 4, 5), seen);
        assertEquals(5, result.getStepCount());
    }

    // ------------------------------------------------------------------
    // Failure scenarios
    // ------------------------------------------------------------------

    @Test
    @DisplayName("Invalid login: the request succeeds with 401 and the assertion fails, halting execution")
    void invalidLoginFailsAssertion() throws Exception {
        Workflow wf = chain(
                requestNode("Login", "POST", base + "/api/login",
                        "{\"username\":\"testuser\",\"password\":\"wrong\"}"),
                assertNode("Assert 200", "200"),
                extractNode("Extract", "$.userId", "userId"));

        ExecutionResult result = engine.execute(wf);

        assertFalse(result.isSuccess());
        assertEquals(2, result.getStepCount(), "Execution must halt at the failed assertion");
        assertEquals(401, result.getSnapshotAt(0).getHttpStatus());
        assertTrue(result.getSnapshotAt(0).isSuccess(), "The HTTP exchange itself completed");

        ExecutionSnapshot failed = result.getSnapshotAt(1);
        assertEquals("FAILED", failed.getStatus());
        assertEquals("Expected HTTP 200 but received HTTP 401.", failed.getError());
        assertTrue(failed.getMessage().contains("Assertion FAILED"), failed.getMessage());
    }

    @Test
    @DisplayName("A missing user returns 404 and the assertion records the mismatch")
    void missingUserFailsAssertion() throws Exception {
        Workflow wf = chain(
                requestNode("Missing user", "GET", base + "/api/users/999", ""),
                assertNode("Assert 200", "200"));

        ExecutionResult result = engine.execute(wf);
        assertFalse(result.isSuccess());
        assertEquals(404, result.getSnapshotAt(0).getHttpStatus());
        assertTrue(result.getSnapshotAt(1).getError().contains("received HTTP 404"));
    }

    @Test
    @DisplayName("An asserted status that does not match is reported, even for a 2xx expectation")
    void incorrectExpectedStatus() throws Exception {
        Workflow wf = chain(
                requestNode("Login", "POST", base + "/api/login",
                        "{\"username\":\"testuser\",\"password\":\"password123\"}"),
                assertNode("Assert 201", "201"));

        ExecutionResult result = engine.execute(wf);
        assertFalse(result.isSuccess());
        assertEquals("Expected HTTP 201 but received HTTP 200.", result.getSnapshotAt(1).getError());
    }

    @Test
    @DisplayName("An invalid extraction path produces a FAILED snapshot with a real error message")
    void invalidExtractionPath() throws Exception {
        Workflow wf = chain(
                requestNode("Login", "POST", base + "/api/login",
                        "{\"username\":\"testuser\",\"password\":\"password123\"}"),
                extractNode("Extract", "$.nope.missing", "value"));

        ExecutionResult result = engine.execute(wf);

        assertFalse(result.isSuccess());
        ExecutionSnapshot failed = result.getSnapshotAt(1);
        assertEquals("FAILED", failed.getStatus());
        assertNotNull(failed.getError());
        assertTrue(failed.getError().contains("nope"), failed.getError());
        assertFalse(failed.getVariables().containsKey("value"), "Nothing may be stored on failure");
    }

    @Test
    @DisplayName("An undefined variable in a URL fails the step instead of sending a broken request")
    void undefinedVariableFailsStep() throws Exception {
        Workflow wf = chain(
                requestNode("Orders", "GET", base + "/api/orders/{userId}", ""),
                assertNode("Assert 200", "200"));

        ExecutionResult result = engine.execute(wf);

        assertFalse(result.isSuccess());
        assertEquals(1, result.getStepCount());
        assertTrue(result.getSnapshotAt(0).getError().contains("userId"), result.getSnapshotAt(0).getError());
        assertTrue(result.getSnapshotAt(0).getError().contains("Undefined variable"));
    }

    @Test
    @DisplayName("Assert and extract blocks with no preceding request fail with guidance")
    void blocksWithoutPrecedingRequest() throws Exception {
        // Validation now rejects these before execution, naming the block.
        WorkflowException assertEx = assertThrows(WorkflowException.class,
                () -> engine.execute(chain(assertNode("Assert", "200"))));
        assertTrue(assertEx.getMessage().contains("Assert") && assertEx.getMessage().contains("upstream Request"));

        WorkflowException extractEx = assertThrows(WorkflowException.class,
                () -> engine.execute(chain(extractNode("Extract", "$.userId", "userId"))));
        assertTrue(extractEx.getMessage().contains("Extract") && extractEx.getMessage().contains("upstream Request"));
    }

    @Test
    @DisplayName("A connection failure is recorded as a failed step, not a crash")
    void connectionFailureIsRecorded() throws Exception {
        int closedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            closedPort = socket.getLocalPort();
        }
        Workflow wf = chain(requestNode("Dead", "GET", "http://localhost:" + closedPort + "/api/users/101", ""));

        ExecutionResult result = engine.execute(wf);
        assertFalse(result.isSuccess());
        assertEquals("FAILED", result.getSnapshotAt(0).getStatus());
        assertNotNull(result.getSnapshotAt(0).getError());
    }

    @Test
    @DisplayName("Validation failures throw before anything is executed")
    void validationThrowsBeforeExecution() {
        assertThrows(WorkflowException.class, () -> engine.execute(new Workflow()));
        assertThrows(WorkflowException.class, () -> engine.execute(null));

        Workflow cyclic = new Workflow();
        WorkflowNode a = assertNode("A", "200");
        WorkflowNode b = assertNode("B", "200");
        cyclic.addNode(a);
        cyclic.addNode(b);
        cyclic.addConnection(new Connection(a.getId(), b.getId()));
        cyclic.addConnection(new Connection(b.getId(), a.getId()));

        WorkflowException ex = assertThrows(WorkflowException.class, () -> engine.execute(cyclic));
        assertTrue(ex.getMessage().contains("cycle"), ex.getMessage());
    }

    // ------------------------------------------------------------------
    // Snapshot and time-travel guarantees
    // ------------------------------------------------------------------

    @Test
    @DisplayName("Each snapshot keeps the variable state as it was at that step")
    void snapshotsPreserveHistoricalVariableState() throws Exception {
        Workflow wf = chain(
                requestNode("1. Login", "POST", base + "/api/login",
                        "{\"username\":\"testuser\",\"password\":\"password123\"}"),
                extractNode("2. Extract token", "$.token", "token"),
                extractNode("3. Extract userId", "$.userId", "userId"));

        ExecutionResult result = engine.execute(wf);
        assertTrue(result.isSuccess(), result.getSnapshots().toString());

        // Step 1 ran before anything was extracted.
        assertTrue(result.getSnapshotAt(0).getVariables().isEmpty());
        // Step 2 saw only the token.
        assertEquals(Map.of("token", "mock-token-123"), result.getSnapshotAt(1).getVariables());
        // Step 3 saw both.
        assertEquals(2, result.getSnapshotAt(2).getVariables().size());
        assertEquals(101, result.getSnapshotAt(2).getVariables().get("userId"));

        // Later execution did not mutate the earlier snapshot.
        assertFalse(result.getSnapshotAt(1).getVariables().containsKey("userId"));
    }

    @Test
    @DisplayName("Snapshot variable maps and the snapshot list are immutable")
    void snapshotsAreImmutable() throws Exception {
        ExecutionResult result = engine.execute(fiveStepWorkflow(base));

        ExecutionSnapshot snapshot = result.getSnapshotAt(2);
        assertThrows(UnsupportedOperationException.class,
                () -> snapshot.getVariables().put("injected", "x"));
        assertThrows(UnsupportedOperationException.class,
                () -> result.getSnapshots().add(snapshot));
    }

    @Test
    @DisplayName("Each run gets a fresh context, so variables never leak between runs")
    void contextIsIsolatedPerRun() throws Exception {
        Workflow wf = chain(
                requestNode("Login", "POST", base + "/api/login",
                        "{\"username\":\"testuser\",\"password\":\"password123\"}"),
                extractNode("Extract", "$.userId", "userId"));

        ExecutionResult first = engine.execute(wf);
        assertTrue(first.isSuccess());
        assertEquals(101, first.getSnapshotAt(1).getVariables().get("userId"));

        // The first step of a second run must start with no variables at all.
        ExecutionResult second = engine.execute(wf);
        assertTrue(second.getSnapshotAt(0).getVariables().isEmpty(),
                "Variables leaked from the previous run: " + second.getSnapshotAt(0).getVariables());
    }

    @Test
    @DisplayName("Execution order is taken from the connection graph, not the node list")
    void executionFollowsConnectionOrder() throws Exception {
        WorkflowNode login = requestNode("1. Login", "POST", base + "/api/login",
                "{\"username\":\"testuser\",\"password\":\"password123\"}");
        WorkflowNode extract = extractNode("2. Extract", "$.userId", "userId");
        WorkflowNode orders = requestNode("3. Orders", "GET", base + "/api/orders/{userId}", "");

        Workflow wf = new Workflow();
        // Deliberately reversed insertion order.
        wf.addNode(orders);
        wf.addNode(extract);
        wf.addNode(login);
        wf.addConnection(new Connection(login.getId(), extract.getId()));
        wf.addConnection(new Connection(extract.getId(), orders.getId()));

        ExecutionResult result = engine.execute(wf);

        assertTrue(result.isSuccess(), result.getSnapshots().toString());
        assertEquals(login.getId(), result.getSnapshotAt(0).getNodeId());
        assertEquals(extract.getId(), result.getSnapshotAt(1).getNodeId());
        assertEquals(orders.getId(), result.getSnapshotAt(2).getNodeId());
    }
}
