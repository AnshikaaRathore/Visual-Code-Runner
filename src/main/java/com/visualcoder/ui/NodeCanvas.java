package com.visualcoder.ui;

import com.visualcoder.engine.ValidationError;
import com.visualcoder.engine.WorkflowValidator;
import com.visualcoder.model.BlockType;
import com.visualcoder.model.Connection;
import com.visualcoder.model.ExecutionSnapshot;
import com.visualcoder.model.Workflow;
import com.visualcoder.model.WorkflowNode;
import com.visualcoder.util.WorkflowFactory;
import javafx.application.Platform;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.event.EventHandler;
import javafx.geometry.Point2D;
import javafx.scene.Group;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ScrollPane;
import javafx.scene.input.DragEvent;
import javafx.scene.input.Dragboard;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseDragEvent;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.CubicCurve;
import javafx.scene.transform.Scale;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Set;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Main visual canvas for rendering nodes, interactive connections,
 * grid dots, pan/zoom, and drag-and-drop operations.
 */
public class NodeCanvas extends ScrollPane {

    private static final double CANVAS_WIDTH = 3200;
    private static final double CANVAS_HEIGHT = 2400;
    private static final double GRID_SPACING = 24.0;

    private final Pane canvasPane;
    private final Canvas gridCanvas;
    private final Pane wireLayer;
    private final Pane nodeLayer;
    private final Group zoomGroup;

    private Workflow workflow;
    private final Map<String, NodeView> nodeViews = new HashMap<>();
    private final Map<Connection, CubicCurve> connectionCurves = new HashMap<>();

    private NodeView selectedNodeView;
    private Connection selectedConnection;
    private CubicCurve selectedCurve;

    // Interactive connection creation state
    private NodeView connectionSourceNode;
    private CubicCurve activeDrawingCurve;
    private final EventHandler<KeyEvent> escapeFilter = event -> {
        if (event.getCode() == KeyCode.ESCAPE && connectionSourceNode != null) {
            cancelActiveConnection();
            event.consume();
        }
    };

    // Zoom and pan
    private final DoubleProperty zoomLevel = new SimpleDoubleProperty(1.0);
    private final Scale scaleTransform = new Scale(1.0, 1.0, 0, 0);
    private double panStartX;
    private double panStartY;

    /** Number of blocks currently on the canvas (drives the empty-state hint and the inspector). */
    private final javafx.beans.property.IntegerProperty nodeCount = new javafx.beans.property.SimpleIntegerProperty(0);

    private Consumer<WorkflowNode> onNodeSelected;
    private Runnable onWorkflowModified;

    public NodeCanvas() {
        getStyleClass().add("workflow-canvas-container");
        setPannable(false);
        setFitToWidth(false);
        setFitToHeight(false);

        canvasPane = new Pane();
        canvasPane.setPrefSize(CANVAS_WIDTH, CANVAS_HEIGHT);
        canvasPane.setMinSize(CANVAS_WIDTH, CANVAS_HEIGHT);
        canvasPane.setStyle("-fx-background-color: #0D1117;");

        // Background Dot Grid
        gridCanvas = new Canvas(CANVAS_WIDTH, CANVAS_HEIGHT);
        drawGrid();

        // Layering
        wireLayer = new Pane();
        wireLayer.setPickOnBounds(false);

        nodeLayer = new Pane();
        nodeLayer.setPickOnBounds(false);

        canvasPane.getChildren().addAll(gridCanvas, wireLayer, nodeLayer);

        zoomGroup = new Group(canvasPane);
        zoomGroup.getTransforms().add(scaleTransform);
        scaleTransform.xProperty().bind(zoomLevel);
        scaleTransform.yProperty().bind(zoomLevel);

        setContent(zoomGroup);

        setupEventHandlers();
    }

    private void drawGrid() {
        GraphicsContext gc = gridCanvas.getGraphicsContext2D();
        gc.clearRect(0, 0, CANVAS_WIDTH, CANVAS_HEIGHT);

        gc.setFill(Color.web("#21262D"));
        for (double x = GRID_SPACING; x < CANVAS_WIDTH; x += GRID_SPACING) {
            for (double y = GRID_SPACING; y < CANVAS_HEIGHT; y += GRID_SPACING) {
                gc.fillOval(x - 1, y - 1, 2, 2);
            }
        }
    }

    private void setupEventHandlers() {
        // Drag and drop from palette onto canvas
        canvasPane.setOnDragOver(this::handleDragOver);
        canvasPane.setOnDragDropped(this::handleDragDropped);

        // Click empty canvas to deselect and cancel a pending connection. The grid covers the
        // whole pane, so it is the usual target. Clicks that end a drag are ignored.
        canvasPane.setOnMouseClicked(event -> {
            boolean onEmptyCanvas = event.getTarget() == gridCanvas || event.getTarget() == canvasPane;
            if (event.getButton() == MouseButton.PRIMARY && onEmptyCanvas && event.isStillSincePress()) {
                cancelActiveConnection();
                clearSelection();
            }
        });

        // Middle mouse or Right click panning
        canvasPane.setOnMousePressed(event -> {
            if (event.getButton() == MouseButton.SECONDARY || event.getButton() == MouseButton.MIDDLE) {
                panStartX = event.getSceneX();
                panStartY = event.getSceneY();
                event.consume();
            }
        });

        canvasPane.setOnMouseDragged(event -> {
            if (event.getButton() == MouseButton.SECONDARY || event.getButton() == MouseButton.MIDDLE) {
                double deltaX = (event.getSceneX() - panStartX);
                double deltaY = (event.getSceneY() - panStartY);
                setHvalue(getHvalue() - deltaX / CANVAS_WIDTH);
                setVvalue(getVvalue() - deltaY / CANVAS_HEIGHT);
                panStartX = event.getSceneX();
                panStartY = event.getSceneY();
                event.consume();
            }
        });

        // Live wire of a click-to-connect gesture (a dragged wire is fed by its source port)
        canvasPane.addEventFilter(MouseEvent.MOUSE_MOVED, this::followMouse);

        // A wire dropped anywhere but an input port is cancelled
        canvasPane.addEventHandler(MouseDragEvent.MOUSE_DRAG_RELEASED, event -> cancelActiveConnection());

        // Esc cancels wherever the keyboard focus is
        sceneProperty().addListener((obs, oldScene, newScene) -> {
            if (oldScene != null) {
                oldScene.removeEventFilter(KeyEvent.KEY_PRESSED, escapeFilter);
            }
            if (newScene != null) {
                newScene.addEventFilter(KeyEvent.KEY_PRESSED, escapeFilter);
            }
        });

        // Mouse wheel zooming with CTRL or scroll
        setOnScroll(event -> {
            if (event.isControlDown() || event.isMetaDown()) {
                double delta = event.getDeltaY();
                if (delta > 0) {
                    zoomIn();
                } else if (delta < 0) {
                    zoomOut();
                }
                event.consume();
            }
        });

        // Keyboard shortcuts (Delete node or connection)
        setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.DELETE || event.getCode() == KeyCode.BACK_SPACE) {
                if (selectedNodeView != null) {
                    deleteNode(selectedNodeView);
                    event.consume();
                } else if (selectedConnection != null) {
                    deleteConnection(selectedConnection);
                    event.consume();
                }
            }
        });
        setFocusTraversable(true);
    }

    private void handleDragOver(DragEvent event) {
        if (event.getGestureSource() != this && event.getDragboard().hasString()) {
            try {
                BlockType.valueOf(event.getDragboard().getString());
                event.acceptTransferModes(TransferMode.COPY);
            } catch (Exception ignored) {
            }
        }
        event.consume();
    }

    private void handleDragDropped(DragEvent event) {
        Dragboard db = event.getDragboard();
        boolean success = false;
        if (db.hasString()) {
            try {
                BlockType type = BlockType.valueOf(db.getString());
                double dropX = event.getX();
                double dropY = event.getY();
                addNode(type, dropX, dropY);
                success = true;
            } catch (Exception ignored) {
            }
        }
        event.setDropCompleted(success);
        event.consume();
    }

    public void loadWorkflow(Workflow workflow) {
        this.workflow = workflow;
        clearCanvas();

        if (workflow == null) {
            updateNodeCount();
            return;
        }

        // Render nodes
        for (WorkflowNode node : workflow.getNodes()) {
            renderNodeView(node);
        }

        // Render connections
        for (Connection conn : workflow.getConnections()) {
            renderConnectionWire(conn);
        }
        revalidate();
        updateNodeCount();
    }

    public javafx.beans.property.ReadOnlyIntegerProperty nodeCountProperty() {
        return nodeCount;
    }

    private void updateNodeCount() {
        nodeCount.set(nodeViews.size());
    }

    public WorkflowNode addNode(BlockType type, double x, double y) {
        WorkflowNode node = WorkflowFactory.createNode(type, x, y);
        if (workflow == null) {
            workflow = new Workflow();
        }
        workflow.addNode(node);
        NodeView view = renderNodeView(node);
        selectNode(view);
        updateNodeCount();
        notifyWorkflowModified();
        return node;
    }

    private NodeView renderNodeView(WorkflowNode node) {
        NodeView view = new NodeView(node);
        nodeViews.put(node.getId(), view);
        nodeLayer.getChildren().add(view);

        view.setOnSelected(nv -> selectNode(nv));
        view.setOnDeleted(this::deleteNode);
        view.setOnPositionChanged(this::updateAllConnections);

        // Connection handle interactions
        view.setOnConnectionDragStarted(this::startConnectionFrom);
        view.setOnConnectionDragged(this::followMouse);
        view.setOnConnectionDragFinished(this::cancelDraggedConnectionLater);
        view.setOnOutputPortClicked(this::toggleArmedConnection);
        view.setOnConnectionDropped(this::completeConnectionTo);
        view.setConnectionAcceptor(this::canConnectTo);

        return view;
    }

    public void deleteNode(NodeView view) {
        if (view == null) return;
        WorkflowNode node = view.getNode();

        if (connectionSourceNode == view) {
            cancelActiveConnection();
        }

        // Remove connected wires from UI
        List<Connection> toRemove = new ArrayList<>();
        for (Connection conn : connectionCurves.keySet()) {
            if (node.getId().equals(conn.getSourceId()) || node.getId().equals(conn.getTargetId())) {
                toRemove.add(conn);
            }
        }
        for (Connection conn : toRemove) {
            removeConnectionWire(conn);
        }

        // Remove node from workflow and UI
        nodeLayer.getChildren().remove(view);
        nodeViews.remove(node.getId());
        if (workflow != null) {
            workflow.removeNodeById(node.getId());
        }

        if (selectedNodeView == view) {
            clearSelection();
        }

        updateNodeCount();
        notifyWorkflowModified();
    }

    public void addConnection(String sourceId, String targetId) {
        if (sourceId == null || targetId == null || sourceId.equals(targetId)) return;
        if (workflow == null) return;

        // Avoid duplicates
        for (Connection c : workflow.getConnections()) {
            if (sourceId.equals(c.getSourceId()) && targetId.equals(c.getTargetId())) {
                return;
            }
        }

        Connection conn = new Connection(sourceId, targetId);
        workflow.addConnection(conn);
        renderConnectionWire(conn);
        notifyWorkflowModified();
    }

    public void deleteConnection(Connection conn) {
        if (conn == null) return;
        if (workflow != null) {
            workflow.removeConnection(conn);
        }
        removeConnectionWire(conn);
        clearSelection();
        notifyWorkflowModified();
    }

    private void renderConnectionWire(Connection conn) {
        NodeView sourceView = nodeViews.get(conn.getSourceId());
        NodeView targetView = nodeViews.get(conn.getTargetId());
        if (sourceView == null || targetView == null) return;

        CubicCurve curve = new CubicCurve();
        curve.getStyleClass().add("connection-wire");

        updateCurveCoordinates(curve, sourceView, targetView);

        // Click to select or delete connection
        curve.setOnMouseClicked(event -> {
            if (event.getButton() == MouseButton.PRIMARY) {
                selectConnection(conn, curve);
                event.consume();
            } else if (event.getButton() == MouseButton.SECONDARY) {
                ContextMenu contextMenu = new ContextMenu();
                MenuItem deleteItem = new MenuItem("Delete Connection");
                deleteItem.setOnAction(e -> deleteConnection(conn));
                contextMenu.getItems().add(deleteItem);
                contextMenu.show(curve, event.getScreenX(), event.getScreenY());
                event.consume();
            }
        });

        connectionCurves.put(conn, curve);
        wireLayer.getChildren().add(curve);
    }

    private void removeConnectionWire(Connection conn) {
        CubicCurve curve = connectionCurves.remove(conn);
        if (curve != null) {
            wireLayer.getChildren().remove(curve);
        }
    }

    private void updateCurveCoordinates(CubicCurve curve, NodeView source, NodeView target) {
        Point2D start = source.getOutputPortCenterInParent();
        Point2D end = target.getInputPortCenterInParent();

        curve.setStartX(start.getX());
        curve.setStartY(start.getY());
        curve.setEndX(end.getX());
        curve.setEndY(end.getY());

        double dx = Math.abs(end.getX() - start.getX());
        double offset = Math.max(60, dx * 0.5);

        curve.setControlX1(start.getX() + offset);
        curve.setControlY1(start.getY());
        curve.setControlX2(end.getX() - offset);
        curve.setControlY2(end.getY());
    }

    public void updateAllConnections() {
        if (workflow == null) return;
        for (Map.Entry<Connection, CubicCurve> entry : connectionCurves.entrySet()) {
            Connection conn = entry.getKey();
            CubicCurve curve = entry.getValue();
            NodeView source = nodeViews.get(conn.getSourceId());
            NodeView target = nodeViews.get(conn.getTargetId());
            if (source != null && target != null) {
                updateCurveCoordinates(curve, source, target);
            }
        }
    }

    // --- Interactive Wire Creation ---

    private void startConnectionFrom(NodeView sourceNode) {
        cancelActiveConnection();
        connectionSourceNode = sourceNode;
        sourceNode.setOutputArmed(true);
        Point2D start = sourceNode.getOutputPortCenterInParent();

        activeDrawingCurve = new CubicCurve();
        activeDrawingCurve.getStyleClass().add("connection-wire-drawing");
        // The wire ends under the cursor and must not hide the port it is dropped on.
        activeDrawingCurve.setMouseTransparent(true);
        activeDrawingCurve.setStartX(start.getX());
        activeDrawingCurve.setStartY(start.getY());
        activeDrawingCurve.setControlX1(start.getX() + 60);
        activeDrawingCurve.setControlY1(start.getY());
        activeDrawingCurve.setControlX2(start.getX() + 60);
        activeDrawingCurve.setControlY2(start.getY());
        activeDrawingCurve.setEndX(start.getX());
        activeDrawingCurve.setEndY(start.getY());

        wireLayer.getChildren().add(activeDrawingCurve);
    }

    /** Click-to-connect: the first click arms the output port, a second click disarms it. */
    private void toggleArmedConnection(NodeView sourceNode) {
        if (connectionSourceNode == sourceNode) {
            cancelActiveConnection();
        } else {
            startConnectionFrom(sourceNode);
        }
    }

    private void followMouse(MouseEvent event) {
        if (activeDrawingCurve != null) {
            Point2D p = canvasPane.sceneToLocal(event.getSceneX(), event.getSceneY());
            updateActiveDrawingCurve(p.getX(), p.getY());
        }
    }

    /**
     * Cleans up a wire released outside the canvas, where no drop event reaches us. Deferred
     * so that a drop on an input port, part of the same mouse release, is handled first.
     */
    private void cancelDraggedConnectionLater() {
        CubicCurve draggedCurve = activeDrawingCurve;
        Platform.runLater(() -> {
            if (draggedCurve != null && activeDrawingCurve == draggedCurve) {
                cancelActiveConnection();
            }
        });
    }

    private boolean canConnectTo(NodeView target) {
        if (connectionSourceNode == null || workflow == null || target == connectionSourceNode) {
            return false;
        }
        String sourceId = connectionSourceNode.getNode().getId();
        String targetId = target.getNode().getId();
        return workflow.getConnections().stream().noneMatch(c ->
                sourceId.equals(c.getSourceId()) && targetId.equals(c.getTargetId()));
    }

    private void updateActiveDrawingCurve(double currentX, double currentY) {
        if (activeDrawingCurve == null || connectionSourceNode == null) return;
        Point2D start = connectionSourceNode.getOutputPortCenterInParent();

        activeDrawingCurve.setStartX(start.getX());
        activeDrawingCurve.setStartY(start.getY());
        activeDrawingCurve.setEndX(currentX);
        activeDrawingCurve.setEndY(currentY);

        double dx = Math.abs(currentX - start.getX());
        double offset = Math.max(50, dx * 0.5);

        activeDrawingCurve.setControlX1(start.getX() + offset);
        activeDrawingCurve.setControlY1(start.getY());
        activeDrawingCurve.setControlX2(currentX - offset);
        activeDrawingCurve.setControlY2(currentY);
    }

    private void completeConnectionTo(NodeView targetNode) {
        if (canConnectTo(targetNode)) {
            addConnection(connectionSourceNode.getNode().getId(), targetNode.getNode().getId());
        }
        cancelActiveConnection();
    }

    private void cancelActiveConnection() {
        if (activeDrawingCurve != null) {
            wireLayer.getChildren().remove(activeDrawingCurve);
            activeDrawingCurve = null;
        }
        if (connectionSourceNode != null) {
            connectionSourceNode.setOutputArmed(false);
            connectionSourceNode = null;
        }
        nodeViews.values().forEach(view -> view.setInputHighlighted(false));
    }

    // --- Selection ---

    public void selectNode(NodeView view) {
        clearSelection();
        selectedNodeView = view;
        if (view != null) {
            view.setSelected(true);
            if (onNodeSelected != null) {
                onNodeSelected.accept(view.getNode());
            }
        }
    }

    public void selectNodeById(String nodeId) {
        NodeView view = nodeViews.get(nodeId);
        if (view != null) {
            selectNode(view);
        }
    }

    public void selectConnection(Connection conn, CubicCurve curve) {
        clearSelection();
        selectedConnection = conn;
        selectedCurve = curve;
        if (curve != null) {
            curve.getStyleClass().add("selected");
        }
        if (onNodeSelected != null) {
            onNodeSelected.accept(null);
        }
    }

    public void clearSelection() {
        if (selectedNodeView != null) {
            selectedNodeView.setSelected(false);
            selectedNodeView = null;
        }
        if (selectedCurve != null) {
            selectedCurve.getStyleClass().remove("selected");
            selectedCurve = null;
            selectedConnection = null;
        }
        if (onNodeSelected != null) {
            onNodeSelected.accept(null);
        }
    }

    public void clearCanvas() {
        clearSelection();
        cancelActiveConnection();
        nodeLayer.getChildren().clear();
        wireLayer.getChildren().clear();
        nodeViews.clear();
        connectionCurves.clear();
        updateNodeCount();
    }

    public void highlightExecutingNode(String nodeId, String status) {
        for (NodeView view : nodeViews.values()) {
            if (view.getNode().getId().equals(nodeId)) {
                view.setExecutionStatus(status);
            }
        }
    }

    /**
     * Rewinds the canvas to a point in history: every node goes neutral, then the status of
     * snapshots 0..upToIndex (inclusive) is applied in order. Later nodes stay neutral and the
     * node of the last applied snapshot gets the "current step" outline.
     */
    public void showStep(List<ExecutionSnapshot> snapshots, int upToIndex) {
        resetAllNodeStatuses();
        if (snapshots == null || upToIndex < 0) return;
        int last = Math.min(upToIndex, snapshots.size() - 1);
        for (int i = 0; i <= last; i++) {
            ExecutionSnapshot snap = snapshots.get(i);
            NodeView view = nodeViews.get(snap.getNodeId());
            if (view != null) {
                view.setExecutionStatus(snap.getStatus());
                view.setDuration(snap.getDurationMs());
            }
        }
        if (last >= 0) {
            NodeView current = nodeViews.get(snapshots.get(last).getNodeId());
            if (current != null) {
                current.setCurrentStep(true);
            }
        }
    }

    public void resetAllNodeStatuses() {
        for (NodeView view : nodeViews.values()) {
            view.resetExecutionStatus();
        }
    }

    public void refreshNodeView(String nodeId) {
        NodeView view = nodeViews.get(nodeId);
        if (view != null) {
            view.refreshBodyContent();
        }
    }

    // --- Zoom ---

    public void zoomIn() {
        zoomLevel.set(Math.min(2.0, zoomLevel.get() + 0.15));
    }

    public void zoomOut() {
        zoomLevel.set(Math.max(0.4, zoomLevel.get() - 0.15));
    }

    public void resetZoom() {
        zoomLevel.set(1.0);
    }

    public DoubleProperty zoomLevelProperty() {
        return zoomLevel;
    }

    public Workflow getWorkflow() {
        return workflow;
    }

    public NodeView getSelectedNodeView() {
        return selectedNodeView;
    }

    public void setOnNodeSelected(Consumer<WorkflowNode> onNodeSelected) {
        this.onNodeSelected = onNodeSelected;
    }

    public void setOnWorkflowModified(Runnable onWorkflowModified) {
        this.onWorkflowModified = onWorkflowModified;
    }

    /**
     * Re-runs the (execution-free) validation and updates the invalid styling of every block:
     * blocks named by an error turn red, blocks that are fixed are cleared again.
     *
     * @return the current validation errors
     */
    public List<ValidationError> revalidate() {
        List<ValidationError> errors = workflow == null ? List.of() : WorkflowValidator.validate(workflow);
        applyValidation(errors);
        return errors;
    }

    /** Marks the blocks named by {@code errors} invalid and clears every other block. */
    public void applyValidation(List<ValidationError> errors) {
        Map<String, List<String>> messagesByNode = new LinkedHashMap<>();
        for (ValidationError error : errors) {
            for (String id : error.nodeIds()) {
                messagesByNode.computeIfAbsent(id, k -> new ArrayList<>()).add(error.message());
            }
        }
        Set<String> hasIncoming = new HashSet<>();
        if (workflow != null) {
            for (Connection c : workflow.getConnections()) {
                hasIncoming.add(c.getTargetId());
            }
        }
        for (NodeView view : nodeViews.values()) {
            String id = view.getNode().getId();
            List<String> messages = messagesByNode.get(id);
            if (messages == null) {
                view.setInvalid(false);
            } else {
                // A first Request legitimately has no input wire; Assert/Extract blocks need one.
                boolean needsInput = view.getNode().getType() != BlockType.REQUEST;
                view.setInvalid(true, String.join(System.lineSeparator(), messages), needsInput && !hasIncoming.contains(id));
            }
        }
    }

    private void notifyWorkflowModified() {
        // Any structural edit invalidates the colors of the previous run.
        resetAllNodeStatuses();
        revalidate();
        if (onWorkflowModified != null) {
            onWorkflowModified.run();
        }
    }
}
