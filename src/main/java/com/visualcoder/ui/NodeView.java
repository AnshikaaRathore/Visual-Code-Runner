package com.visualcoder.ui;

import com.visualcoder.model.BlockType;
import com.visualcoder.model.WorkflowNode;
import javafx.geometry.Point2D;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Circle;

import java.util.function.Consumer;

/**
 * Visual JavaFX representation of a single WorkflowNode on the visual editor canvas.
 * Handles dragging, selection, visual ports, and real-time state styling.
 */
public class NodeView extends StackPane {

    private final WorkflowNode node;
    private final Circle inputPort;
    private final Circle outputPort;
    private final Label lblTitle;
    private final Label lblType;
    private final Label lblStatusIcon;
    private final VBox bodyContent;

    private Consumer<NodeView> onSelected;
    private Consumer<NodeView> onDeleted;
    private Runnable onPositionChanged;
    private Consumer<Circle> onStartConnection;
    private Consumer<Circle> onCompleteConnection;

    private double dragStartX;
    private double dragStartY;

    public NodeView(WorkflowNode node) {
        this.node = node;
        getStyleClass().add("node-card");
        setMinWidth(220);
        setMaxWidth(260);

        setLayoutX(node.getX());
        setLayoutY(node.getY());

        // Card Container
        VBox cardContainer = new VBox();
        cardContainer.setAlignment(Pos.TOP_LEFT);

        // Header
        HBox header = new HBox(8);
        header.setAlignment(Pos.CENTER_LEFT);
        header.getStyleClass().add("node-header");

        lblStatusIcon = new Label("●");
        lblStatusIcon.setStyle("-fx-text-fill: #929BAA; -fx-font-size: 10px;");

        lblTitle = new Label(node.getName());
        lblTitle.getStyleClass().add("node-title");

        lblType = new Label(node.getType() != null ? node.getType().name() : "");
        lblType.getStyleClass().add("node-type-badge");

        Button btnDelete = new Button("✕");
        btnDelete.getStyleClass().add("node-delete-btn");
        btnDelete.setOnAction(e -> {
            e.consume();
            if (onDeleted != null) {
                onDeleted.accept(this);
            }
        });

        Region headerSpacer = new Region();
        HBox.setHgrow(headerSpacer, Priority.ALWAYS);

        header.getChildren().addAll(lblStatusIcon, lblTitle, headerSpacer, lblType, btnDelete);

        // Header type styling
        applyTypeStyling(header, lblType);

        // Body
        bodyContent = new VBox(6);
        bodyContent.getStyleClass().add("node-body");
        refreshBodyContent();

        cardContainer.getChildren().addAll(header, bodyContent);

        // Input & Output Ports
        inputPort = new Circle(6);
        inputPort.getStyleClass().add("port-circle");
        StackPane.setAlignment(inputPort, Pos.CENTER_LEFT);
        inputPort.setTranslateX(-6);

        outputPort = new Circle(6);
        outputPort.getStyleClass().add("port-circle");
        StackPane.setAlignment(outputPort, Pos.CENTER_RIGHT);
        outputPort.setTranslateX(6);

        setupPortInteractions();
        setupNodeDragging();

        getChildren().addAll(cardContainer, inputPort, outputPort);
    }

    private void applyTypeStyling(HBox header, Label typeLabel) {
        if (node.getType() == null) return;
        switch (node.getType()) {
            case REQUEST -> {
                header.getStyleClass().add("node-header-request");
                typeLabel.getStyleClass().add("badge-request");
                typeLabel.setText("REQUEST");
            }
            case ASSERT_STATUS -> {
                header.getStyleClass().add("node-header-assert");
                typeLabel.getStyleClass().add("badge-assert");
                typeLabel.setText("ASSERT");
            }
            case EXTRACT_JSON -> {
                header.getStyleClass().add("node-header-extract");
                typeLabel.getStyleClass().add("badge-extract");
                typeLabel.setText("EXTRACT");
            }
        }
    }

    public void refreshBodyContent() {
        bodyContent.getChildren().clear();
        lblTitle.setText(node.getName());

        if (node.getType() == null) return;

        switch (node.getType()) {
            case REQUEST -> {
                HBox methodRow = new HBox(6);
                methodRow.setAlignment(Pos.CENTER_LEFT);

                String method = node.getConfigValue("method", "GET").toUpperCase();
                Label pill = new Label(method);
                pill.getStyleClass().addAll("node-method-pill", "method-" + method.toLowerCase());

                String url = node.getConfigValue("url", "https://api.example.com");
                Label lblUrl = new Label(url);
                lblUrl.getStyleClass().add("node-content-text");
                lblUrl.setMaxWidth(160);
                lblUrl.setTextOverrun(javafx.scene.control.OverrunStyle.ELLIPSIS);

                methodRow.getChildren().addAll(pill, lblUrl);
                bodyContent.getChildren().add(methodRow);
            }
            case ASSERT_STATUS -> {
                String expected = node.getConfigValue("expectedStatus", "200");
                Label lblAssert = new Label("Expected HTTP Status: " + expected);
                lblAssert.getStyleClass().add("node-content-text");

                String desc = node.getConfigValue("description", "Validate HTTP response");
                Label lblDesc = new Label(desc);
                lblDesc.getStyleClass().add("node-content-subtext");

                bodyContent.getChildren().addAll(lblAssert, lblDesc);
            }
            case EXTRACT_JSON -> {
                String path = node.getConfigValue("jsonPath", "id");
                String var = node.getConfigValue("variableName", "id");

                Label lblExtract = new Label("Path: " + path + " ➔ $" + var);
                lblExtract.getStyleClass().add("node-content-text");

                Label lblDesc = new Label("Saves into runtime context");
                lblDesc.getStyleClass().add("node-content-subtext");

                bodyContent.getChildren().addAll(lblExtract, lblDesc);
            }
        }
    }

    private void setupNodeDragging() {
        setOnMousePressed(event -> {
            dragStartX = event.getSceneX() - getLayoutX();
            dragStartY = event.getSceneY() - getLayoutY();
            if (onSelected != null) {
                onSelected.accept(this);
            }
            toFront();
            event.consume();
        });

        setOnMouseDragged(event -> {
            double newX = event.getSceneX() - dragStartX;
            double newY = event.getSceneY() - dragStartY;

            // Keep within non-negative canvas boundaries
            newX = Math.max(10, newX);
            newY = Math.max(10, newY);

            setLayoutX(newX);
            setLayoutY(newY);

            node.setX(newX);
            node.setY(newY);

            if (onPositionChanged != null) {
                onPositionChanged.run();
            }
            event.consume();
        });
    }

    private void setupPortInteractions() {
        // Output Port (Source)
        outputPort.setOnMousePressed(event -> {
            if (onStartConnection != null) {
                onStartConnection.accept(outputPort);
            }
            event.consume();
        });

        // Input Port (Target)
        inputPort.setOnMouseReleased(event -> {
            if (onCompleteConnection != null) {
                onCompleteConnection.accept(inputPort);
            }
            event.consume();
        });
    }

    public Point2D getInputPortCenterInParent() {
        double x = getLayoutX() + inputPort.getTranslateX() + inputPort.getRadius();
        double y = getLayoutY() + (getHeight() > 0 ? getHeight() / 2.0 : 45);
        return new Point2D(x, y);
    }

    public Point2D getOutputPortCenterInParent() {
        double x = getLayoutX() + (getWidth() > 0 ? getWidth() : 220) + outputPort.getTranslateX() - outputPort.getRadius();
        double y = getLayoutY() + (getHeight() > 0 ? getHeight() / 2.0 : 45);
        return new Point2D(x, y);
    }

    public void setSelected(boolean selected) {
        if (selected) {
            if (!getStyleClass().contains("selected")) {
                getStyleClass().add("selected");
            }
        } else {
            getStyleClass().remove("selected");
        }
    }

    public void setExecutionStatus(String status) {
        getStyleClass().removeAll("running", "success", "failed");
        if ("RUNNING".equalsIgnoreCase(status)) {
            getStyleClass().add("running");
            lblStatusIcon.setText("●");
            lblStatusIcon.setStyle("-fx-text-fill: #8B7CFF; -fx-font-size: 10px;");
        } else if ("SUCCESS".equalsIgnoreCase(status)) {
            getStyleClass().add("success");
            lblStatusIcon.setText("✓");
            lblStatusIcon.setStyle("-fx-text-fill: #35C98A; -fx-font-size: 11px; -fx-font-weight: bold;");
        } else if ("FAILED".equalsIgnoreCase(status)) {
            getStyleClass().add("failed");
            lblStatusIcon.setText("✕");
            lblStatusIcon.setStyle("-fx-text-fill: #FF647C; -fx-font-size: 11px; -fx-font-weight: bold;");
        } else {
            lblStatusIcon.setText("●");
            lblStatusIcon.setStyle("-fx-text-fill: #929BAA; -fx-font-size: 10px;");
        }
    }

    public void resetExecutionStatus() {
        setExecutionStatus(null);
    }

    public WorkflowNode getNode() {
        return node;
    }

    public Circle getInputPort() {
        return inputPort;
    }

    public Circle getOutputPort() {
        return outputPort;
    }

    public void setOnSelected(Consumer<NodeView> onSelected) {
        this.onSelected = onSelected;
    }

    public void setOnDeleted(Consumer<NodeView> onDeleted) {
        this.onDeleted = onDeleted;
    }

    public void setOnPositionChanged(Runnable onPositionChanged) {
        this.onPositionChanged = onPositionChanged;
    }

    public void setOnStartConnection(Consumer<Circle> onStartConnection) {
        this.onStartConnection = onStartConnection;
    }

    public void setOnCompleteConnection(Consumer<Circle> onCompleteConnection) {
        this.onCompleteConnection = onCompleteConnection;
    }
}
