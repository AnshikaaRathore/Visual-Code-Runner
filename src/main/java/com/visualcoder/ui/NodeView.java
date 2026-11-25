package com.visualcoder.ui;

import com.visualcoder.model.BlockType;
import com.visualcoder.model.WorkflowNode;
import javafx.beans.InvalidationListener;
import javafx.geometry.Insets;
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

import org.kordamp.ikonli.Ikon;
import org.kordamp.ikonli.feather.Feather;
import org.kordamp.ikonli.javafx.FontIcon;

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
    private final Label lblSubtitle;
    private final Label lblStatusChip;
    private final Label lblDuration;
    private final Label lblWarning;
    private final Tooltip warningTooltip = new Tooltip();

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
        VBox cardContainer = new VBox(8);
        cardContainer.setAlignment(Pos.TOP_LEFT);
        cardContainer.setPadding(new Insets(10, 10, 10, 10));

        // Header: icon tile, title + subtitle, warning and delete
        HBox header = new HBox(10);
        header.setAlignment(Pos.CENTER_LEFT);
        header.getStyleClass().add("node-header");

        FontIcon tileIcon = new FontIcon(iconFor(node.getType()));
        StackPane iconTile = new StackPane(tileIcon);
        iconTile.getStyleClass().addAll("node-icon-tile", tileClassFor(node.getType()));
        iconTile.setMinSize(28, 28);
        iconTile.setPrefSize(28, 28);
        iconTile.setMaxSize(28, 28);

        lblTitle = new Label(node.getName());
        lblTitle.getStyleClass().add("node-title");

        lblSubtitle = new Label();
        lblSubtitle.getStyleClass().add("node-subtitle");
        lblSubtitle.setWrapText(true);
        lblSubtitle.setMaxWidth(150);

        VBox titles = new VBox(1, lblTitle, lblSubtitle);
        HBox.setHgrow(titles, Priority.ALWAYS);

        Button btnDelete = new Button("✕");
        btnDelete.getStyleClass().add("node-delete-btn");
        btnDelete.setTooltip(new Tooltip("Delete this block"));
        btnDelete.setOnAction(e -> {
            e.consume();
            if (onDeleted != null) {
                onDeleted.accept(this);
            }
        });

        lblWarning = new Label("⚠");
        lblWarning.getStyleClass().add("node-warning-icon");
        lblWarning.setTooltip(warningTooltip);
        warningTooltip.setWrapText(true);
        warningTooltip.setMaxWidth(320);
        lblWarning.setVisible(false);
        lblWarning.setManaged(false);

        header.getChildren().addAll(iconTile, titles, lblWarning, btnDelete);
        header.setAlignment(Pos.TOP_LEFT);

        // Inner darker box with the status and duration chips
        lblStatusChip = new Label("IDLE");
        lblStatusChip.getStyleClass().addAll("chip", "chip-idle");

        lblDuration = new Label();
        lblDuration.getStyleClass().addAll("chip", "chip-duration");
        lblDuration.setVisible(false);
        lblDuration.setManaged(false);

        HBox statsBox = new HBox(6, lblStatusChip, lblDuration);
        statsBox.getStyleClass().add("node-stats");
        statsBox.setAlignment(Pos.CENTER_LEFT);

        refreshBodyContent();

        cardContainer.getChildren().addAll(header, statsBox);

        // Input & Output Ports (10px circles)
        inputPort = new Circle(5);
        inputPort.getStyleClass().add("port-circle");
        StackPane.setAlignment(inputPort, Pos.CENTER_LEFT);
        inputPort.setTranslateX(-5);

        outputPort = new Circle(5);
        outputPort.getStyleClass().add("port-circle");
        StackPane.setAlignment(outputPort, Pos.CENTER_RIGHT);
        outputPort.setTranslateX(5);

        setupPortInteractions();
        setupNodeDragging();

        getChildren().addAll(cardContainer, inputPort, outputPort);

        setupGeometryListeners();
    }

    private static Ikon iconFor(BlockType type) {
        if (type == null) return Feather.BOX;
        return switch (type) {
            case REQUEST -> Feather.SEND;
            case ASSERT_STATUS -> Feather.CHECK_CIRCLE;
            case EXTRACT_JSON -> Feather.DOWNLOAD;
        };
    }

    private static String tileClassFor(BlockType type) {
        if (type == null) return "tile-request";
        return switch (type) {
            case REQUEST -> "tile-request";
            case ASSERT_STATUS -> "tile-assert";
            case EXTRACT_JSON -> "tile-extract";
        };
    }

    /** Re-reads the block's configuration into the title and the muted subtitle. */
    public void refreshBodyContent() {
        lblTitle.setText(node.getName());
        if (node.getType() == null) {
            lblSubtitle.setText("");
            return;
        }
        switch (node.getType()) {
            case REQUEST -> lblSubtitle.setText(
                    node.getConfigValue("method", "GET").toUpperCase() + " "
                            + node.getConfigValue("url", "/"));
            case ASSERT_STATUS -> lblSubtitle.setText(
                    "Status should be " + node.getConfigValue("expectedStatus", "200"));
            case EXTRACT_JSON -> lblSubtitle.setText(
                    node.getConfigValue("jsonPath", "id") + " → {"
                            + node.getConfigValue("variableName", "id") + "}");
        }
    }

    /** Shows the step duration chip, or hides it when unknown. */
    public void setDuration(Long durationMs) {
        boolean known = durationMs != null;
        lblDuration.setVisible(known);
        lblDuration.setManaged(known);
        lblDuration.setText(known ? durationMs + " ms" : "");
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
        lblStatusChip.getStyleClass().removeAll("chip-idle", "chip-running", "chip-passed", "chip-failed");
        if ("RUNNING".equalsIgnoreCase(status)) {
            getStyleClass().add("running");
            lblStatusChip.setText("RUNNING");
            lblStatusChip.getStyleClass().add("chip-running");
        } else if ("SUCCESS".equalsIgnoreCase(status)) {
            getStyleClass().add("success");
            lblStatusChip.setText("PASSED");
            lblStatusChip.getStyleClass().add("chip-passed");
        } else if ("FAILED".equalsIgnoreCase(status)) {
            getStyleClass().add("failed");
            lblStatusChip.setText("FAILED");
            lblStatusChip.getStyleClass().add("chip-failed");
        } else {
            lblStatusChip.setText("IDLE");
            lblStatusChip.getStyleClass().add("chip-idle");
        }
    }

    public void resetExecutionStatus() {
        setExecutionStatus(null);
        setDuration(null);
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
