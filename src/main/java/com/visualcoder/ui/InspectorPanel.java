package com.visualcoder.ui;

import com.visualcoder.model.BlockType;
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
    private final Label lblPanelTitle;
    private final Label lblPanelSubtitle;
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

        // Header
        VBox headerBox = new VBox(2);
        headerBox.getStyleClass().add("panel-header");

        lblPanelTitle = new Label("Block details");
        lblPanelTitle.getStyleClass().add("panel-header-title");

        lblPanelSubtitle = new Label("Click a block on the canvas to change its settings");
        lblPanelSubtitle.getStyleClass().add("panel-header-subtitle");

        headerBox.getChildren().addAll(lblPanelTitle, lblPanelSubtitle);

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

        getChildren().addAll(headerBox, scroll);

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

        lblPanelTitle.setText(node.getType().getDisplayName());
        lblPanelSubtitle.setText("Change the settings for this block");

        formContainer.getChildren().clear();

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
        lblPanelTitle.setText("Block details");
        lblPanelSubtitle.setText("No block selected");

        formContainer.getChildren().clear();

        VBox emptyBox = new VBox(10);
        emptyBox.setAlignment(Pos.CENTER);
        emptyBox.setPadding(new Insets(40, 20, 20, 20));

        org.kordamp.ikonli.javafx.FontIcon emptyIcon = new org.kordamp.ikonli.javafx.FontIcon(org.kordamp.ikonli.feather.Feather.MOUSE_POINTER);
        emptyIcon.setIconSize(28);

        Label emptyTitle = new Label("No Block Selected");
        emptyTitle.setStyle("-fx-font-size: 13px; -fx-font-weight: bold;");
        emptyTitle.getStyleClass().add("field-label");

        Label emptyDesc = new Label("Click any block on the canvas to change its settings.");
        emptyDesc.getStyleClass().add("field-label");
        emptyDesc.setStyle("-fx-text-alignment: center;");
        emptyDesc.setWrapText(true);

        emptyBox.getChildren().addAll(emptyIcon, emptyTitle, emptyDesc);
        formContainer.getChildren().add(emptyBox);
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
