package com.visualcoder.ui;

import com.visualcoder.model.BlockType;
import com.visualcoder.model.Connection;
import com.visualcoder.model.Workflow;
import com.visualcoder.model.WorkflowNode;
import com.visualcoder.util.WorkflowFactory;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.SimpleDoubleProperty;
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
import javafx.scene.input.MouseButton;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.CubicCurve;
import javafx.scene.transform.Scale;

import java.util.ArrayList;
import java.util.HashMap;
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

    // Zoom and pan
    private final DoubleProperty zoomLevel = new SimpleDoubleProperty(1.0);
    private final Scale scaleTransform = new Scale(1.0, 1.0, 0, 0);
    private double panStartX;
    private double panStartY;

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
        canvasPane.setStyle("-fx-background-color: #111318;");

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

        gc.setFill(Color.web("#1E2430"));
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

        // Click canvas to deselect
        canvasPane.setOnMouseClicked(event -> {
            if (event.getButton() == MouseButton.PRIMARY && event.getTarget() == canvasPane) {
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
            } else if (activeDrawingCurve != null) {
                // Update live wire following mouse
                updateActiveDrawingCurve(event.getX(), event.getY());
                event.consume();
            }
        });

        canvasPane.setOnMouseReleased(event -> {
            if (activeDrawingCurve != null) {
                cancelActiveConnection();
                event.consume();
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

        if (workflow == null) return;

        // Render nodes
        for (WorkflowNode node : workflow.getNodes()) {
            renderNodeView(node);
        }

        // Render connections
        for (Connection conn : workflow.getConnections()) {
            renderConnectionWire(conn);
        }
    }

    public WorkflowNode addNode(BlockType type, double x, double y) {
        WorkflowNode node = WorkflowFactory.createNode(type, x, y);
        if (workflow == null) {
            workflow = new Workflow();
        }
        workflow.addNode(node);
        NodeView view = renderNodeView(node);
        selectNode(view);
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
        view.setOnStartConnection(port -> startConnectionFrom(view));
        view.setOnCompleteConnection(port -> completeConnectionTo(view));

        return view;
    }

    public void deleteNode(NodeView view) {
        if (view == null) return;
        WorkflowNode node = view.getNode();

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
        connectionSourceNode = sourceNode;
        Point2D start = sourceNode.getOutputPortCenterInParent();

        activeDrawingCurve = new CubicCurve();
        activeDrawingCurve.getStyleClass().add("connection-wire-drawing");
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
        if (connectionSourceNode != null && targetNode != null) {
            if (!connectionSourceNode.getNode().getId().equals(targetNode.getNode().getId())) {
                addConnection(connectionSourceNode.getNode().getId(), targetNode.getNode().getId());
            }
        }
        cancelActiveConnection();
    }

    private void cancelActiveConnection() {
        if (activeDrawingCurve != null) {
            wireLayer.getChildren().remove(activeDrawingCurve);
            activeDrawingCurve = null;
        }
        connectionSourceNode = null;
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
    }

    public void highlightExecutingNode(String nodeId, String status) {
        for (NodeView view : nodeViews.values()) {
            if (view.getNode().getId().equals(nodeId)) {
                view.setExecutionStatus(status);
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

    private void notifyWorkflowModified() {
        if (onWorkflowModified != null) {
            onWorkflowModified.run();
        }
    }
}
