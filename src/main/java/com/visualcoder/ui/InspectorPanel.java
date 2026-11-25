package com.visualcoder.ui;

import com.visualcoder.model.BlockType;
import com.visualcoder.model.ExecutionSnapshot;
import com.visualcoder.model.WorkflowNode;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.util.function.Consumer;

/**
 * Right sidebar inspector panel allowing live configuration of selected workflow nodes.
 * Automatically synchronizes changes back to WorkflowNode models and canvas views.
 */
public class InspectorPanel extends VBox {

    private final VBox formContainer;
    /** Supplies the current workflow for the "Workflow" summary. */
    private java.util.function.Supplier<com.visualcoder.model.Workflow> workflowSupplier = () -> null;
    private java.util.List<ExecutionSnapshot> runSnapshots = java.util.List.of();
    private int runIndex = -1;
    private Boolean runSuccess;
    private Long runDurationMs;
    private WorkflowNode currentNode;
    private Consumer<WorkflowNode> onNodeModified;

    // Common fields
    private final TextField txtName = new TextField();

    // REQUEST fields
    private final ComboBox<String> cmbMethod = new ComboBox<>(FXCollections.observableArrayList(
            "GET", "POST", "PUT", "DELETE", "PATCH", "HEAD", "OPTIONS"
    ));
    private final TextField txtUrl = new TextField();
    private final TextArea txtHeaders = new TextArea();
    private final TextArea txtBody = new TextArea();

    // ASSERT_STATUS fields
    private final TextField txtExpectedStatus = new TextField();
    private final TextField txtAssertDescription = new TextField();

    // EXTRACT_JSON fields
    private final TextField txtJsonPath = new TextField();
    private final TextField txtVariableName = new TextField();
    private final TextField txtExtractDescription = new TextField();

    private boolean updatingFields = false;

    public InspectorPanel() {
        getStyleClass().addAll("sidebar-panel", "sidebar-right");
        setPrefWidth(340);
        setMinWidth(280);

        // Form Container
        formContainer = new VBox(12);
        formContainer.setPadding(new Insets(14, 16, 20, 16));

        for (javafx.scene.control.TextInputControl field : new javafx.scene.control.TextInputControl[]{
                txtUrl, txtHeaders, txtBody, txtJsonPath}) {
            field.getStyleClass().add("mono"); // URLs, JSON and field names read better monospaced
        }

        setupFieldListeners();

        ScrollPane scroll = new ScrollPane(formContainer);
        scroll.setFitToWidth(true);
        scroll.setStyle("-fx-background-color: transparent; -fx-background: transparent;");
        VBox.setVgrow(scroll, Priority.ALWAYS);

        getChildren().add(scroll);

        showEmptyState();
    }

    private void setupFieldListeners() {
        // Name
        txtName.textProperty().addListener((obs, oldVal, newVal) -> {
            if (!updatingFields && currentNode != null) {
                currentNode.setConfigValue("name", newVal);
                notifyModified();
            }
        });

        // Request Fields
        cmbMethod.valueProperty().addListener((obs, oldVal, newVal) -> {
            if (!updatingFields && currentNode != null && newVal != null) {
                currentNode.setConfigValue("method", newVal);
                notifyModified();
            }
        });

        txtUrl.textProperty().addListener((obs, oldVal, newVal) -> {
            if (!updatingFields && currentNode != null) {
                currentNode.setConfigValue("url", newVal);
                notifyModified();
            }
        });

        txtHeaders.textProperty().addListener((obs, oldVal, newVal) -> {
            if (!updatingFields && currentNode != null) {
                currentNode.setConfigValue("headers", newVal);
                notifyModified();
            }
        });

        txtBody.textProperty().addListener((obs, oldVal, newVal) -> {
            if (!updatingFields && currentNode != null) {
                currentNode.setConfigValue("body", newVal);
                notifyModified();
            }
        });

        // Assert Fields
        txtExpectedStatus.textProperty().addListener((obs, oldVal, newVal) -> {
            if (!updatingFields && currentNode != null) {
                currentNode.setConfigValue("expectedStatus", newVal);
                notifyModified();
            }
        });

        txtAssertDescription.textProperty().addListener((obs, oldVal, newVal) -> {
            if (!updatingFields && currentNode != null) {
                currentNode.setConfigValue("description", newVal);
                notifyModified();
            }
        });

        // Extract Fields
        txtJsonPath.textProperty().addListener((obs, oldVal, newVal) -> {
            if (!updatingFields && currentNode != null) {
                currentNode.setConfigValue("jsonPath", newVal);
                notifyModified();
            }
        });

        txtVariableName.textProperty().addListener((obs, oldVal, newVal) -> {
            if (!updatingFields && currentNode != null) {
                currentNode.setConfigValue("variableName", newVal);
                notifyModified();
            }
        });

        txtExtractDescription.textProperty().addListener((obs, oldVal, newVal) -> {
            if (!updatingFields && currentNode != null) {
                currentNode.setConfigValue("description", newVal);
                notifyModified();
            }
        });
    }

    public void inspectNode(WorkflowNode node) {
        this.currentNode = node;
        if (node == null) {
            showEmptyState();
            return;
        }

        updatingFields = true;

        formContainer.getChildren().clear();
        formContainer.getChildren().add(sectionHeader("Block details"));

        // Common Name field
        txtName.setText(node.getName());
        formContainer.getChildren().addAll(
                createLabel("Block name"),
                txtName
        );

        switch (node.getType()) {
            case REQUEST -> buildRequestForm(node);
            case ASSERT_STATUS -> buildAssertForm(node);
            case EXTRACT_JSON -> buildExtractForm(node);
        }

        if (!runSnapshots.isEmpty()) {
            formContainer.getChildren().addAll(sectionDivider(), sectionHeader("This step"));
            buildStepRows(node);
        }

        updatingFields = false;
    }

    private void buildRequestForm(WorkflowNode node) {
        cmbMethod.setValue(node.getConfigValue("method", "GET").toUpperCase());
        cmbMethod.setMaxWidth(Double.MAX_VALUE);

        txtUrl.setText(node.getConfigValue("url", "/users/101"));

        txtHeaders.setText(node.getConfigValue("headers", ""));
        txtHeaders.setPrefRowCount(3);
        txtHeaders.setPromptText("Name: Value (one per line)");

        txtBody.setText(node.getConfigValue("body", ""));
        txtBody.setPrefRowCount(5);
        txtBody.setPromptText("{\n  \"key\": \"value\"\n}");

        Label urlHint = new Label("Start with / to use the Base URL (e.g. /login). Use {name} to insert a grabbed value.");
        urlHint.getStyleClass().add("field-label");
        urlHint.setWrapText(true);

        formContainer.getChildren().addAll(
                createLabel("Action"),
                cmbMethod,
                createLabel("Web address"),
                txtUrl,
                urlHint,
                createLabel("Extra info sent (headers)"),
                txtHeaders,
                createLabel("Data to send (optional)"),
                txtBody
        );
    }

    private void buildAssertForm(WorkflowNode node) {
        txtExpectedStatus.setText(node.getConfigValue("expectedStatus", "200"));
        txtExpectedStatus.setPromptText("e.g. 200");

        txtAssertDescription.setText(node.getConfigValue("description", "Check the status"));

        Label assertHint = new Label("Checks the response from the previous Send Request. 200 means everything worked.");
        assertHint.getStyleClass().add("field-label");
        assertHint.setWrapText(true);

        formContainer.getChildren().addAll(
                createLabel("Status should be"),
                txtExpectedStatus,
                createLabel("Note (optional)"),
                txtAssertDescription,
                assertHint
        );
    }

    private void buildExtractForm(WorkflowNode node) {
        txtJsonPath.setText(node.getConfigValue("jsonPath", "userId"));
        txtJsonPath.setPromptText("e.g. userId");

        txtVariableName.setText(node.getConfigValue("variableName", "userId"));
        txtVariableName.setPromptText("e.g. userId");

        txtExtractDescription.setText(node.getConfigValue("description", "Grab a field from the response"));

        Label extractHint = new Label("Field to grab, e.g. userId (or user.id for a field inside another). Later blocks can use it by writing {name} in a web address.");
        extractHint.getStyleClass().add("field-label");
        extractHint.setWrapText(true);

        formContainer.getChildren().addAll(
                createLabel("Field to grab"),
                txtJsonPath,
                createLabel("Remember it as"),
                txtVariableName,
                createLabel("Note (optional)"),
                txtExtractDescription,
                extractHint
        );
    }

    private void showEmptyState() {
        this.currentNode = null;
        formContainer.getChildren().clear();
        formContainer.getChildren().add(sectionHeader("Workflow"));

        com.visualcoder.model.Workflow wf = workflowSupplier.get();
        int blocks = wf != null ? wf.getNodes().size() : 0;
        formContainer.getChildren().add(keyValueRow("Blocks", String.valueOf(blocks), null));

        String lastRun;
        String lastRunState = null;
        if (runSuccess != null) {
            lastRun = runSuccess ? "Passed" : "Failed";
            lastRunState = runSuccess ? "pass" : "fail";
        } else if (!runSnapshots.isEmpty()) {
            lastRun = "Running";
        } else {
            lastRun = "Not run yet";
        }
        formContainer.getChildren().add(keyValueRow("Last run", lastRun, lastRunState));
        formContainer.getChildren().add(keyValueRow("Total time",
                runDurationMs != null ? runDurationMs + " ms" : "—", null));

        Label hint = new Label("Click a block on the canvas to change its settings.");
        hint.getStyleClass().add("field-label");
        hint.setWrapText(true);
        formContainer.getChildren().add(hint);
    }

    // ------------------------------------------------------------------
    // Sections and key-value rows
    // ------------------------------------------------------------------

    private Label sectionHeader(String text) {
        Label lbl = new Label(text);
        lbl.getStyleClass().add("section-title");
        return lbl;
    }

    private javafx.scene.control.Separator sectionDivider() {
        javafx.scene.control.Separator sep = new javafx.scene.control.Separator();
        sep.getStyleClass().add("section-divider");
        return sep;
    }

    /** A muted label on the left and the value on the right; state is "pass", "fail" or null. */
    private HBox keyValueRow(String key, String value, String state) {
        Label k = new Label(key);
        k.getStyleClass().add("field-label");
        Label v = new Label(value);
        v.getStyleClass().add("kv-value");
        if (state != null) {
            v.getStyleClass().add(state);
        }
        v.setWrapText(true);
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox row = new HBox(8, k, spacer, v);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    /** "This step" rows for the selected block, as of the step the time-travel player shows. */
    private void buildStepRows(WorkflowNode node) {
        int last = Math.min(runIndex, runSnapshots.size() - 1);
        ExecutionSnapshot found = null;
        java.util.Map<String, Object> before = java.util.Map.of();
        for (int i = 0; i <= last; i++) {
            ExecutionSnapshot snap = runSnapshots.get(i);
            if (node.getId().equals(snap.getNodeId())) {
                found = snap;
                before = i > 0 ? runSnapshots.get(i - 1).getVariables() : java.util.Map.of();
            }
        }
        if (found == null) {
            formContainer.getChildren().add(keyValueRow("Status", "Not run yet", null));
            return;
        }
        boolean ok = found.isSuccess();
        formContainer.getChildren().add(keyValueRow("Status", ok ? "Passed" : "Failed", ok ? "pass" : "fail"));
        formContainer.getChildren().add(keyValueRow("Duration",
                found.getDurationMs() != null ? found.getDurationMs() + " ms" : "—", null));

        java.util.List<String> set = new java.util.ArrayList<>();
        for (java.util.Map.Entry<String, Object> e : found.getVariables().entrySet()) {
            if (!before.containsKey(e.getKey()) || !java.util.Objects.equals(before.get(e.getKey()), e.getValue())) {
                set.add(e.getKey() + " = " + e.getValue());
            }
        }
        formContainer.getChildren().add(keyValueRow("Variables set",
                set.isEmpty() ? "None" : String.join("\n", set), null));
    }

    // ------------------------------------------------------------------
    // Run state pushed in by the window (display only)
    // ------------------------------------------------------------------

    public void setWorkflowSupplier(java.util.function.Supplier<com.visualcoder.model.Workflow> supplier) {
        this.workflowSupplier = supplier != null ? supplier : () -> null;
    }

    /** Snapshots recorded so far and the index the time-travel player is on (-1 for none). */
    public void setRun(java.util.List<ExecutionSnapshot> snapshots, int selectedIndex) {
        this.runSnapshots = snapshots != null ? new java.util.ArrayList<>(snapshots) : java.util.List.of();
        this.runIndex = selectedIndex;
        if (this.runSnapshots.isEmpty()) {
            runSuccess = null;
            runDurationMs = null;
        }
        refresh();
    }

    public void setRunSummary(boolean success, long durationMs) {
        this.runSuccess = success;
        this.runDurationMs = durationMs;
        refresh();
    }

    /** Rebuilds whichever view is showing (block details or workflow summary). */
    public void refresh() {
        WorkflowNode node = currentNode;
        if (node == null) {
            showEmptyState();
        } else if (!isEditingText()) {
            inspectNode(node);
        }
    }

    /** Avoid rebuilding the form under the user's cursor while they type. */
    private boolean isEditingText() {
        return getScene() != null
                && getScene().getFocusOwner() instanceof javafx.scene.control.TextInputControl
                && getScene().getFocusOwner().isFocused()
                && formContainer.getChildren().contains(getScene().getFocusOwner());
    }

    private Label createLabel(String text) {
        Label lbl = new Label(text);
        lbl.getStyleClass().add("field-label");
        return lbl;
    }

    private void notifyModified() {
        if (onNodeModified != null && currentNode != null) {
            onNodeModified.accept(currentNode);
        }
    }

    public void setOnNodeModified(Consumer<WorkflowNode> onNodeModified) {
        this.onNodeModified = onNodeModified;
    }
}
