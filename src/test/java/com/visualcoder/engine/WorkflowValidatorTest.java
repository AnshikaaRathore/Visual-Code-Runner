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
        List<String> errors = WorkflowValidator.validate(WorkflowFactory.createSampleWorkflow());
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
        List<String> errors = WorkflowValidator.validate(new Workflow());
        assertEquals(1, errors.size());
        assertTrue(errors.get(0).contains("no blocks"), errors.toString());
    }

    @Test
    @DisplayName("A connection referencing a missing node is reported")
    void invalidConnection() {
        Workflow wf = new Workflow();
        WorkflowNode a = request("A", "http://localhost:8080/api/users/101");
        wf.addNode(a);
        wf.addConnection(new Connection(a.getId(), "does-not-exist"));

        List<String> errors = WorkflowValidator.validate(wf);
        assertTrue(errors.stream().anyMatch(e -> e.contains("does-not-exist")), errors.toString());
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

        assertTrue(WorkflowValidator.validate(wf).stream().anyMatch(e -> e.contains("cycle")),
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
                        .anyMatch(e -> e.contains("outgoing connections")),
                WorkflowValidator.validate(wf).toString());
    }

    @Test
    @DisplayName("Disconnected blocks are rejected because their order would be arbitrary")
    void disconnectedBlocksRejected() {
        Workflow wf = new Workflow();
        wf.addNode(request("A", "http://localhost:8080/api/users/101"));
        wf.addNode(request("B", "http://localhost:8080/api/users/102"));

        assertTrue(WorkflowValidator.validate(wf).stream()
                        .anyMatch(e -> e.contains("disconnected starting blocks")),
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

        List<String> errors = WorkflowValidator.validate(wf);
        assertTrue(errors.stream().anyMatch(e -> e.contains("URL is empty")), errors.toString());

        Workflow wf2 = new Workflow();
        WorkflowNode badMethod = request("Bad method", "http://localhost:8080/x");
        badMethod.setConfigValue("method", "PATCH");
        wf2.addNode(badMethod);
        assertTrue(WorkflowValidator.validate(wf2).stream()
                .anyMatch(e -> e.contains("unsupported HTTP method")), WorkflowValidator.validate(wf2).toString());

        Workflow wf3 = new Workflow();
        wf3.addNode(assertStatus("Bad status", "two hundred"));
        assertTrue(WorkflowValidator.validate(wf3).stream()
                .anyMatch(e -> e.contains("must be a number")), WorkflowValidator.validate(wf3).toString());

        Workflow wf4 = new Workflow();
        WorkflowNode extract = new WorkflowNode(BlockType.EXTRACT_JSON, 0, 0);
        extract.setConfigValue("name", "No path");
        extract.setConfigValue("jsonPath", "");
        extract.setConfigValue("variableName", "");
        wf4.addNode(extract);
        List<String> errors4 = WorkflowValidator.validate(wf4);
        assertTrue(errors4.stream().anyMatch(e -> e.contains("extraction path")), errors4.toString());
        assertTrue(errors4.stream().anyMatch(e -> e.contains("variable name")), errors4.toString());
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

        assertTrue(WorkflowValidator.validate(wf).stream().anyMatch(e -> e.contains("Duplicate block id")),
                WorkflowValidator.validate(wf).toString());
    }

    private static List<String> errorsFor(WorkflowNode... nodes) {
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
            List<String> errors = errorsFor(request("Req", "http://x"), assertStatus("Check", bad));
            assertTrue(errors.stream().anyMatch(
                    e -> e.contains("Expected status must be a number between 100 and 599")),
                    "No clear error for " + bad + ": " + errors);
        }
        assertTrue(errorsFor(request("Req", "http://x"), assertStatus("Check", "200")).isEmpty());
    }

    @Test
    @DisplayName("Lone Assert or Extract block without upstream Request is rejected by name")
    void loneBlocksRejected() {
        List<String> errors = errorsFor(assertStatus("Lonely Assert", "200"));
        assertTrue(errors.stream().anyMatch(e -> e.contains("Lonely Assert") && e.contains("upstream Request")), "" + errors);

        WorkflowNode extract = new WorkflowNode(BlockType.EXTRACT_JSON, 0, 0);
        extract.setConfigValue("name", "Lonely Extract");
        extract.setConfigValue("jsonPath", "$.a");
        extract.setConfigValue("variableName", "a");
        errors = errorsFor(extract);
        assertTrue(errors.stream().anyMatch(e -> e.contains("Lonely Extract") && e.contains("upstream Request")), "" + errors);
    }
}
