package com.visualcoder.engine;

import com.visualcoder.exception.WorkflowException;
import com.visualcoder.model.BlockType;
import com.visualcoder.model.Connection;
import com.visualcoder.model.Workflow;
import com.visualcoder.model.WorkflowNode;
import com.visualcoder.util.WorkflowFactory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorkflowValidatorTest {

    private static WorkflowNode request(String name, String url) {
        WorkflowNode node = new WorkflowNode(BlockType.REQUEST, 0, 0);
        node.setConfigValue("name", name);
        node.setConfigValue("method", "GET");
        node.setConfigValue("url", url);
        return node;
    }

    private static WorkflowNode assertStatus(String name, String expected) {
        WorkflowNode node = new WorkflowNode(BlockType.ASSERT_STATUS, 0, 0);
        node.setConfigValue("name", name);
        node.setConfigValue("expectedStatus", expected);
        return node;
    }

    @Test
    @DisplayName("The bundled 5-step sample workflow validates cleanly")
    void sampleWorkflowIsValid() {
        List<ValidationError> errors = WorkflowValidator.validate(WorkflowFactory.createSampleWorkflow());
        assertTrue(errors.isEmpty(), "Unexpected validation errors: " + errors);
    }

    @Test
    @DisplayName("Execution order follows the connections, not the node list order")
    void executionOrderFollowsConnections() throws Exception {
        Workflow wf = new Workflow();
        WorkflowNode a = request("A", "http://localhost:8080/api/users/101");
        WorkflowNode b = assertStatus("B", "200");
        WorkflowNode c = assertStatus("C", "200");

        // Added out of order on purpose: c, a, b
        wf.addNode(c);
        wf.addNode(a);
        wf.addNode(b);
        wf.addConnection(new Connection(a.getId(), b.getId()));
        wf.addConnection(new Connection(b.getId(), c.getId()));

        List<WorkflowNode> order = WorkflowValidator.determineExecutionOrder(wf);
        assertEquals(List.of("A", "B", "C"), order.stream().map(WorkflowNode::getName).toList());
    }

    @Test
    @DisplayName("An empty workflow is rejected")
    void emptyWorkflow() {
        List<ValidationError> errors = WorkflowValidator.validate(new Workflow());
        assertEquals(1, errors.size());
        assertTrue(errors.get(0).message().contains("no blocks"), errors.toString());
    }

    @Test
    @DisplayName("A connection referencing a missing node is reported")
    void invalidConnection() {
        Workflow wf = new Workflow();
        WorkflowNode a = request("A", "http://localhost:8080/api/users/101");
        wf.addNode(a);
        wf.addConnection(new Connection(a.getId(), "does-not-exist"));

        List<ValidationError> errors = WorkflowValidator.validate(wf);
        assertTrue(errors.stream().anyMatch(e -> e.message().contains("does-not-exist")), errors.toString());
    }

    @Test
    @DisplayName("A cycle is detected by validation and by the ordering pass")
    void cycleDetection() {
        Workflow wf = new Workflow();
        WorkflowNode a = assertStatus("A", "200");
        WorkflowNode b = assertStatus("B", "200");
        wf.addNode(a);
        wf.addNode(b);
        wf.addConnection(new Connection(a.getId(), b.getId()));
        wf.addConnection(new Connection(b.getId(), a.getId()));

        assertTrue(WorkflowValidator.validate(wf).stream().anyMatch(e -> e.message().contains("cycle")),
                WorkflowValidator.validate(wf).toString());

        WorkflowException ex = assertThrows(WorkflowException.class,
                () -> WorkflowValidator.determineExecutionOrder(wf));
        assertTrue(ex.getMessage().contains("cycle"), ex.getMessage());
    }

    @Test
    @DisplayName("Branching is rejected with a meaningful message rather than executed")
    void branchingRejected() {
        Workflow wf = new Workflow();
        WorkflowNode a = request("A", "http://localhost:8080/api/users/101");
        WorkflowNode b = assertStatus("B", "200");
        WorkflowNode c = assertStatus("C", "200");
        wf.addNode(a);
        wf.addNode(b);
        wf.addNode(c);
        wf.addConnection(new Connection(a.getId(), b.getId()));
        wf.addConnection(new Connection(a.getId(), c.getId()));

        assertTrue(WorkflowValidator.validate(wf).stream()
                        .anyMatch(e -> e.message().contains("outgoing connections")),
                WorkflowValidator.validate(wf).toString());
    }

    @Test
    @DisplayName("Disconnected blocks are rejected because their order would be arbitrary")
    void disconnectedBlocksRejected() {
        Workflow wf = new Workflow();
        wf.addNode(request("A", "http://localhost:8080/api/users/101"));
        wf.addNode(request("B", "http://localhost:8080/api/users/102"));

        assertTrue(WorkflowValidator.validate(wf).stream()
                        .anyMatch(e -> e.message().contains("Request 'B' has no incoming wire")),
                WorkflowValidator.validate(wf).toString());
    }

    @Test
    @DisplayName("Missing and invalid block configuration is reported per block")
    void missingConfiguration() {
        Workflow wf = new Workflow();

        WorkflowNode noUrl = new WorkflowNode(BlockType.REQUEST, 0, 0);
        noUrl.setConfigValue("name", "No URL");
        noUrl.setConfigValue("url", "");
        wf.addNode(noUrl);

        List<ValidationError> errors = WorkflowValidator.validate(wf);
        assertTrue(errors.stream().anyMatch(e -> e.message().contains("web address is empty")), errors.toString());

        Workflow wf2 = new Workflow();
        WorkflowNode badMethod = request("Bad method", "http://localhost:8080/x");
        badMethod.setConfigValue("method", "PATCH");
        wf2.addNode(badMethod);
        assertTrue(WorkflowValidator.validate(wf2).stream()
                .anyMatch(e -> e.message().contains("unsupported HTTP method")), WorkflowValidator.validate(wf2).toString());

        Workflow wf3 = new Workflow();
        wf3.addNode(assertStatus("Bad status", "two hundred"));
        assertTrue(WorkflowValidator.validate(wf3).stream()
                .anyMatch(e -> e.message().contains("should be a number")), WorkflowValidator.validate(wf3).toString());

        Workflow wf4 = new Workflow();
        WorkflowNode extract = new WorkflowNode(BlockType.EXTRACT_JSON, 0, 0);
        extract.setConfigValue("name", "No path");
        extract.setConfigValue("jsonPath", "");
        extract.setConfigValue("variableName", "");
        wf4.addNode(extract);
        List<ValidationError> errors4 = WorkflowValidator.validate(wf4);
        assertTrue(errors4.stream().anyMatch(e -> e.message().contains("field to grab")), errors4.toString());
        assertTrue(errors4.stream().anyMatch(e -> e.message().contains("name to remember")), errors4.toString());
    }

    @Test
    @DisplayName("Duplicate block ids are rejected")
    void duplicateIds() {
        Workflow wf = new Workflow();
        WorkflowNode a = assertStatus("A", "200");
        WorkflowNode b = assertStatus("B", "200");
        b.setId(a.getId());
        // Bypass Workflow.addNode equality handling by setting the list directly.
        wf.setNodes(List.of(a, b));

        assertTrue(WorkflowValidator.validate(wf).stream().anyMatch(e -> e.message().contains("Duplicate block id")),
                WorkflowValidator.validate(wf).toString());
    }

    private static List<ValidationError> errorsFor(WorkflowNode... nodes) {
        Workflow wf = new Workflow();
        for (WorkflowNode n : nodes) {
            wf.addNode(n);
        }
        for (int i = 0; i + 1 < nodes.length; i++) {
            wf.addConnection(new Connection(nodes[i].getId(), nodes[i + 1].getId()));
        }
        return WorkflowValidator.validate(wf);
    }

    @Test
    @DisplayName("Huge or non-numeric expected status gives a clear error, not an exception")
    void badExpectedStatus() {
        for (String bad : new String[]{"99999999999", "abc", "99", "600", "99999999999999999999999"}) {
            List<ValidationError> errors = errorsFor(request("Req", "http://x"), assertStatus("Check", bad));
            assertTrue(errors.stream().anyMatch(
                    e -> e.message().contains("Status should be a number between 100 and 599")),
                    "No clear error for " + bad + ": " + errors);
        }
        assertTrue(errorsFor(request("Req", "http://x"), assertStatus("Check", "200")).isEmpty());
    }

    @Test
    @DisplayName("Lone Assert or Extract block without upstream Request is rejected by name")
    void loneBlocksRejected() {
        List<ValidationError> errors = errorsFor(assertStatus("Lonely Assert", "200"));
        assertTrue(errors.stream().anyMatch(e -> e.message().contains("Lonely Assert") && e.message().contains("has no incoming wire")), "" + errors);

        WorkflowNode extract = new WorkflowNode(BlockType.EXTRACT_JSON, 0, 0);
        extract.setConfigValue("name", "Lonely Extract");
        extract.setConfigValue("jsonPath", "$.a");
        extract.setConfigValue("variableName", "a");
        errors = errorsFor(extract);
        assertTrue(errors.stream().anyMatch(e -> e.message().contains("Lonely Extract") && e.message().contains("has no incoming wire")), "" + errors);
    }

    // ------------------------------------------------------------------
    // Variables must be extracted before use
    // ------------------------------------------------------------------

    private static WorkflowNode extract(String name, String variable) {
        WorkflowNode node = new WorkflowNode(BlockType.EXTRACT_JSON, 0, 0);
        node.setConfigValue("name", name);
        node.setConfigValue("jsonPath", "$.id");
        node.setConfigValue("variableName", variable);
        return node;
    }

    @Test
    @DisplayName("Variable used before any Extract is flagged on the using Request")
    void variableUsedBeforeExtract() {
        WorkflowNode login = request("Login", "http://x/login");
        WorkflowNode orders = request("Get orders", "http://x/orders/{userId}");

        List<ValidationError> errors = errorsFor(login, orders);

        assertEquals(1, errors.size(), errors.toString());
        assertEquals("'Get orders' uses {userId} before it is extracted", errors.get(0).message());
        assertEquals(List.of(orders.getId()), errors.get(0).nodeIds());
    }

    @Test
    @DisplayName("Extract upstream of the Request satisfies {var} and {{var}} in URL, headers and body")
    void variableExtractedUpstream() {
        WorkflowNode login = request("Login", "http://x/login");
        WorkflowNode ex = extract("Grab id", "userId");
        WorkflowNode orders = request("Get orders", "http://x/orders/{userId}");
        orders.setConfigValue("headers", "X-User: {{userId}}");
        orders.setConfigValue("body", "{\"id\": \"{userId}\"}");

        assertTrue(errorsFor(login, ex, orders).isEmpty(), errorsFor(login, ex, orders).toString());
    }

    @Test
    @DisplayName("Extract only downstream of the Request does not count")
    void variableExtractedOnlyDownstream() {
        WorkflowNode first = request("Get orders", "http://x/orders/{userId}");
        WorkflowNode ex = extract("Grab id", "userId");

        List<ValidationError> errors = errorsFor(first, ex);

        assertEquals(1, errors.size(), errors.toString());
        assertEquals("'Get orders' uses {userId} before it is extracted", errors.get(0).message());
        assertEquals(List.of(first.getId()), errors.get(0).nodeIds());
    }

    @Test
    @DisplayName("Assert wired only to other non-Request blocks is 'not connected to any Request'")
    void structuredErrorNamesBlock() {
        WorkflowNode head = extract("Head", "a");
        WorkflowNode tail = assertStatus("Check login", "200");
        List<ValidationError> errors = errorsFor(head, tail);

        assertTrue(errors.stream().anyMatch(e -> e.message().startsWith(
                "Check Response 'Check login' is not connected to any Request")), errors.toString());
        assertTrue(errors.stream().anyMatch(e -> e.nodeIds().contains(tail.getId())));
    }

    @Test
    @DisplayName("Sample with the wire Assert -> Extract deleted flags only Extract, not the valid start")
    void deletedWireFlagsOnlyExtract() {
        Workflow wf = WorkflowFactory.createSampleWorkflow();
        WorkflowNode assertLogin = wf.getNodes().get(1);
        WorkflowNode extract = wf.getNodes().get(2);
        wf.getConnections().removeIf(c -> c.getSourceId().equals(assertLogin.getId())
                && c.getTargetId().equals(extract.getId()));

        List<ValidationError> errors = WorkflowValidator.validate(wf);

        assertEquals(1, errors.size(), errors.toString());
        assertEquals("Grab Value '3. Grab User ID' has no incoming wire. Connect it after a previous step.",
                errors.get(0).message());
        assertEquals(List.of(extract.getId()), errors.get(0).nodeIds());
    }
}
