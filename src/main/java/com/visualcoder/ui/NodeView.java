package com.visualcoder.ui;

import com.visualcoder.model.BlockType;
import com.visualcoder.model.WorkflowNode;
import javafx.beans.InvalidationListener;
import javafx.geometry.Point2D;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseDragEvent;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Circle;

import java.util.function.Consumer;
import java.util.function.Predicate;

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
    private final Label lblWarning;
    private final Tooltip warningTooltip = new Tooltip();
    private final VBox bodyContent;

    private Consumer<NodeView> onSelected;
    private Consumer<NodeView> onDeleted;
    private Runnable onPositionChanged;
    private Consumer<NodeView> onConnectionDragStarted;
    private Consumer<MouseEvent> onConnectionDragged;
    private Runnable onConnectionDragFinished;
    private Consumer<NodeView> onOutputPortClicked;
    private Consumer<NodeView> onConnectionDropped;
    private Predicate<NodeView> connectionAcceptor;

    /** True from DRAG_DETECTED on the output port until the next press. */
    private boolean portDragStarted;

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

        lblWarning = new Label("\u26A0");
        lblWarning.getStyleClass().add("node-warning-icon");
        lblWarning.setTooltip(warningTooltip);
        warningTooltip.setWrapText(true);
        warningTooltip.setMaxWidth(320);
        lblWarning.setVisible(false);
        lblWarning.setManaged(false);

        Region headerSpacer = new Region();
        HBox.setHgrow(headerSpacer, Priority.ALWAYS);

        header.getChildren().addAll(lblStatusIcon, lblTitle, headerSpacer, lblWarning, lblType, btnDelete);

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

        setupGeometryListeners();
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
            event.consume();
        });
    }

    /**
     * Ports consume their own mouse events, otherwise they would bubble to this node's
     * move handler. Connecting works by dragging output to input, or by clicking each in turn.
     */
    private void setupPortInteractions() {
        for (Circle port : new Circle[]{inputPort, outputPort}) {
            port.setOnMousePressed(MouseEvent::consume);
            port.setOnMouseDragged(MouseEvent::consume);
            port.setOnMouseReleased(MouseEvent::consume);
            port.setOnDragDetected(MouseEvent::consume);
        }

        // Output port (source)
        outputPort.setOnMousePressed(event -> {
            portDragStarted = false;
            event.consume();
        });
        outputPort.setOnDragDetected(event -> {
            if (event.getButton() == MouseButton.PRIMARY) {
                portDragStarted = true;
                // JavaFX only permits startFullDrag() from a DRAG_DETECTED handler.
                outputPort.startFullDrag();
                if (onConnectionDragStarted != null) {
                    onConnectionDragStarted.accept(this);
                }
            }
            event.consume();
        });
        outputPort.setOnMouseDragged(event -> {
            if (portDragStarted && onConnectionDragged != null) {
                onConnectionDragged.accept(event);
            }
            event.consume();
        });
        outputPort.setOnMouseReleased(event -> {
            if (portDragStarted && onConnectionDragFinished != null) {
                onConnectionDragFinished.run();
            }
            event.consume();
        });
        outputPort.setOnMouseClicked(event -> {
            if (event.getButton() == MouseButton.PRIMARY && !portDragStarted && onOutputPortClicked != null) {
                onOutputPortClicked.accept(this);
            }
            event.consume();
        });

        // Input port (target)
        inputPort.setOnMouseDragReleased(event -> {
            if (onConnectionDropped != null) {
                onConnectionDropped.accept(this);
            }
            event.consume();
        });
        inputPort.setOnMouseClicked(event -> {
            if (event.getButton() == MouseButton.PRIMARY && onConnectionDropped != null) {
                onConnectionDropped.accept(this);
            }
            event.consume();
        });
        inputPort.addEventHandler(MouseDragEvent.MOUSE_DRAG_ENTERED, event -> highlightIfAcceptable());
        inputPort.addEventHandler(MouseDragEvent.MOUSE_DRAG_EXITED, event -> setInputHighlighted(false));
        inputPort.addEventHandler(MouseEvent.MOUSE_ENTERED, event -> highlightIfAcceptable());
        inputPort.addEventHandler(MouseEvent.MOUSE_EXITED, event -> setInputHighlighted(false));
    }

    private void highlightIfAcceptable() {
        setInputHighlighted(connectionAcceptor != null && connectionAcceptor.test(this));
    }

    /** Reports every change that moves a port, including the first layout pass. */
    private void setupGeometryListeners() {
        InvalidationListener listener = obs -> {
            if (onPositionChanged != null) {
                onPositionChanged.run();
            }
        };
        layoutXProperty().addListener(listener);
        layoutYProperty().addListener(listener);
        widthProperty().addListener(listener);
        heightProperty().addListener(listener);
        // Ports are positioned after the node is resized, so they need listeners of their own.
        for (Circle port : new Circle[]{inputPort, outputPort}) {
            port.layoutXProperty().addListener(listener);
            port.layoutYProperty().addListener(listener);
        }
    }

    public Point2D getInputPortCenterInParent() {
        return portCenterInParent(inputPort);
    }

    public Point2D getOutputPortCenterInParent() {
        return portCenterInParent(outputPort);
    }

    private Point2D portCenterInParent(Circle port) {
        return localToParent(port.localToParent(port.getCenterX(), port.getCenterY()));
    }

    public void setInputHighlighted(boolean highlighted) {
        setPortStyle(inputPort, "drop-target", highlighted);
    }

    public void setOutputArmed(boolean armed) {
        setPortStyle(outputPort, "armed", armed);
    }

    private static void setPortStyle(Circle port, String styleClass, boolean enabled) {
        port.getStyleClass().remove(styleClass);
        if (enabled) {
            port.getStyleClass().add(styleClass);
        }
    }

    /** Convenience for {@link #setInvalid(boolean, String, boolean)} without details. */
    public void setInvalid(boolean invalid) {
        setInvalid(invalid, null, false);
    }

    /**
     * Shows or clears the validation problem state: red dashed border and a warning icon whose
     * tooltip carries the error text. {@code flagInputPort} also turns the input port red (used
     * when the block needs an incoming wire and has none).
     */
    public void setInvalid(boolean invalid, String message, boolean flagInputPort) {
        getStyleClass().remove("invalid");
        if (invalid) {
            getStyleClass().add("invalid");
        }
        lblWarning.setVisible(invalid);
        lblWarning.setManaged(invalid);
        warningTooltip.setText(invalid && message != null ? message : "");
        setPortStyle(inputPort, "invalid", invalid && flagInputPort);
    }

    public boolean isInvalid() {
        return getStyleClass().contains("invalid");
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
        setCurrentStep(false);
    }

    /** Marks this node as the step currently shown by the time-travel debugger (thicker outline). */
    public void setCurrentStep(boolean current) {
        if (current) {
            if (!getStyleClass().contains("current-step")) {
                getStyleClass().add("current-step");
            }
        } else {
            getStyleClass().remove("current-step");
        }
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

    public void setOnConnectionDragStarted(Consumer<NodeView> handler) {
        this.onConnectionDragStarted = handler;
    }

    public void setOnConnectionDragged(Consumer<MouseEvent> handler) {
        this.onConnectionDragged = handler;
    }

    public void setOnConnectionDragFinished(Runnable handler) {
        this.onConnectionDragFinished = handler;
    }

    public void setOnOutputPortClicked(Consumer<NodeView> handler) {
        this.onOutputPortClicked = handler;
    }

    public void setOnConnectionDropped(Consumer<NodeView> handler) {
        this.onConnectionDropped = handler;
    }

    /** Decides whether the pending connection may end at this node's input port. */
    public void setConnectionAcceptor(Predicate<NodeView> acceptor) {
        this.connectionAcceptor = acceptor;
    }
}
