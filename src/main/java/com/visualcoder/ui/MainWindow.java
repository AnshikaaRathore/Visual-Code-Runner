package com.visualcoder.ui;

import com.visualcoder.engine.MockWorkflowEngine;
import com.visualcoder.engine.RealWorkflowEngine;
import com.visualcoder.engine.ValidationError;
import com.visualcoder.engine.WorkflowValidator;
import com.visualcoder.engine.WorkflowEngine;
import com.visualcoder.model.BlockType;
import com.visualcoder.server.LocalApiServer;
import com.visualcoder.model.ExecutionResult;
import com.visualcoder.model.ExecutionSnapshot;
import com.visualcoder.model.Workflow;
import com.visualcoder.model.WorkflowNode;
import com.visualcoder.util.WorkflowFactory;
import javafx.application.Platform;
import javafx.concurrent.Task;
import atlantafx.base.theme.Styles;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import org.kordamp.ikonli.feather.Feather;
import org.kordamp.ikonli.javafx.FontIcon;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.SplitPane;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Stage;

import java.io.File;
import java.io.IOException;

/**
 * Main application window and layout orchestrator.
 * Connects canvas, palette, inspector, timeline, and output panels with workflow execution.
 */
public class MainWindow extends BorderPane {

    private final Stage primaryStage;
    private final Toolbar toolbar;
    private final BlockPalette blockPalette;
    private final NodeCanvas nodeCanvas;
    private final InspectorPanel inspectorPanel;
    private final TimelinePanel timelinePanel;
    private final OutputPanel outputPanel;

    /** Real backend engine: performs actual HTTP requests. Default for Run Workflow. */
    private final WorkflowEngine realEngine;
    /** Frontend mock engine, kept available as an optional demo mode. */
    private final WorkflowEngine mockEngine;
    /** Bundled local test API used by the demo workflow. */
    private final LocalApiServer localApiServer;

    private Task<ExecutionResult> runningExecutionTask;

    public MainWindow(Stage primaryStage) {
        this.primaryStage = primaryStage;
        this.realEngine = new RealWorkflowEngine();
        this.mockEngine = new MockWorkflowEngine(300); // 300ms step delay for smooth visual feedback
        this.localApiServer = new LocalApiServer();

        getStyleClass().add("main-window");

        // 1. Top Toolbar
        toolbar = new Toolbar();
        setTop(toolbar);

        // 2. Central Workflow Canvas
        nodeCanvas = new NodeCanvas();

        // 3. Left Palette
        blockPalette = new BlockPalette();

        // 4. Right Inspector
        inspectorPanel = new InspectorPanel();

        // Horizontal Split: Palette | Canvas | Inspector
        SplitPane centerSplit = new SplitPane();
        centerSplit.setOrientation(Orientation.HORIZONTAL);
        centerSplit.getItems().addAll(createCanvasWithZoomOverlay(), inspectorPanel);
        centerSplit.setDividerPositions(0.76);
        SplitPane.setResizableWithParent(inspectorPanel, false);

        // 5. Bottom Panels: Timeline & Output
        timelinePanel = new TimelinePanel();
        outputPanel = new OutputPanel();

        VBox bottomContainer = new VBox(0, timelinePanel, outputPanel);
        VBox.setVgrow(outputPanel, Priority.ALWAYS);

        // Vertical Split: Center Editor | Bottom Panels
        SplitPane verticalSplit = new SplitPane();
        verticalSplit.setOrientation(Orientation.VERTICAL);
        verticalSplit.getItems().addAll(centerSplit, bottomContainer);
        verticalSplit.setDividerPositions(0.68);

        setLeft(blockPalette);
        setCenter(verticalSplit);

        setupEventBindings();

        // Load standard 5-step sample workflow by default
        loadSampleWorkflow();

        // Stop the local test API cleanly when the window closes.
        primaryStage.setOnCloseRequest(e -> shutdown());
    }

    /** Releases background resources: cancels a running execution and stops the local API. */
    public void shutdown() {
        if (runningExecutionTask != null && runningExecutionTask.isRunning()) {
            runningExecutionTask.cancel(true);
        }
        localApiServer.stop();
    }

    private void setupEventBindings() {
        // Toolbar actions
        blockPalette.getBtnNew().setOnAction(e -> newWorkflow());
        blockPalette.getBtnSample().setOnAction(e -> loadSampleWorkflow());
        blockPalette.getBtnSave().setOnAction(e -> saveWorkflowToFile());
        blockPalette.getBtnLoad().setOnAction(e -> loadWorkflowFromFile());
        blockPalette.getBtnClear().setOnAction(e -> clearWorkflow());

        // Run / Stop Execution
        toolbar.getBtnRun().setOnAction(e -> runWorkflow());
        toolbar.getBtnStop().setOnAction(e -> stopWorkflow());

        // Local Test API lifecycle
        toolbar.getBtnLocalApi().setOnAction(e -> toggleLocalApi());

        // Engine mode changes
        toolbar.engineModeProperty().addListener((obs, oldMode, newMode) -> {
            if (Toolbar.ENGINE_MOCK.equals(newMode)) {
                outputPanel.log("Engine switched to MOCK ENGINE. Results are simulated, not real HTTP calls.");
            } else {
                outputPanel.log("Engine switched to REAL ENGINE. Run Workflow will send actual HTTP requests.");
            }
        });

        // Palette click spawn
        blockPalette.setOnBlockClicked(type -> {
            double spawnX = 200 + Math.random() * 200;
            double spawnY = 150 + Math.random() * 150;
            nodeCanvas.addNode(type, spawnX, spawnY);
        });

        // Canvas selection -> Inspector
        nodeCanvas.setOnNodeSelected(node -> inspectorPanel.inspectNode(node));

        // Inspector updates -> Canvas
        inspectorPanel.setOnNodeModified(node -> {
            if (node != null) {
                nodeCanvas.refreshNodeView(node.getId());
                // Live check: a config edit can fix or break a block (URL, variable name, ...).
                nodeCanvas.revalidate();
                // Editing a node makes the previous run's colors stale.
                nodeCanvas.resetAllNodeStatuses();
            }
        });

        // Timeline selection -> Time-Travel Debugger
        timelinePanel.setOnSnapshotSelected((snapshot, byUser) -> {
            if (snapshot != null) {
                outputPanel.displaySnapshot(snapshot);
                // Rewind: neutral everywhere, then statuses of steps 1..N only.
                nodeCanvas.showStep(timelinePanel.getSnapshots(), timelinePanel.getSelectedIndex());
                nodeCanvas.selectNodeById(snapshot.getNodeId());
                if (byUser) {
                    outputPanel.log(String.format("Time-Travel to Step %d: %s (%s)",
                            snapshot.getStepNumber(), snapshot.getBlockType(), snapshot.getStatus()));
                }
            }
        });
    }

    /** Run-state change for the whole window: top bar plus the rail's file actions. */
    private void setRunningState(boolean running) {
        toolbar.setRunning(running);
        blockPalette.setFileActionsDisabled(running);
    }

    /** Canvas with a small zoom control floating in its bottom-right corner. */
    private StackPane createCanvasWithZoomOverlay() {
        Button zoomOut = new Button();
        zoomOut.setGraphic(new FontIcon(Feather.ZOOM_OUT));
        zoomOut.setTooltip(new Tooltip("Zoom out"));
        zoomOut.setOnAction(e -> nodeCanvas.zoomOut());

        Button zoomReset = new Button("100%");
        zoomReset.setTooltip(new Tooltip("Reset zoom to 100%"));
        zoomReset.setOnAction(e -> nodeCanvas.resetZoom());
        nodeCanvas.zoomLevelProperty().addListener((obs, oldVal, newVal) ->
                zoomReset.setText(Math.round(newVal.doubleValue() * 100) + "%"));

        Button zoomIn = new Button();
        zoomIn.setGraphic(new FontIcon(Feather.ZOOM_IN));
        zoomIn.setTooltip(new Tooltip("Zoom in"));
        zoomIn.setOnAction(e -> nodeCanvas.zoomIn());

        for (Button b : new Button[]{zoomOut, zoomReset, zoomIn}) {
            b.getStyleClass().add(Styles.FLAT);
        }
        HBox zoomBox = new HBox(2, zoomOut, zoomReset, zoomIn);
        zoomBox.getStyleClass().add("zoom-overlay");
        zoomBox.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);

        StackPane stack = new StackPane(nodeCanvas, zoomBox);
        StackPane.setAlignment(zoomBox, Pos.BOTTOM_RIGHT);
        StackPane.setMargin(zoomBox, new Insets(0, 24, 16, 0));
        return stack;
    }

    private void newWorkflow() {
        Workflow empty = new Workflow();
        nodeCanvas.loadWorkflow(empty);
        timelinePanel.clearTimeline();
        outputPanel.clearConsole();
        outputPanel.log("Created new empty workflow.");
        toolbar.setStatus("New Workflow Ready", null);
        toolbar.setWorkflowName("Untitled workflow");
    }

    private void loadSampleWorkflow() {
        Workflow sample = WorkflowFactory.createSampleWorkflow();
        nodeCanvas.loadWorkflow(sample);
        timelinePanel.clearTimeline();
        outputPanel.clearConsole();
        outputPanel.log("Loaded Demo Workflow: 5 steps (Login -> Assert -> Extract -> Orders -> Assert).");
        outputPanel.log("Click the Run Workflow button to execute it with the real engine against the bundled Local Test API.");
        toolbar.setStatus("Sample Workflow Loaded", null);
        toolbar.setWorkflowName("Sample workflow");
    }

    private void clearWorkflow() {
        nodeCanvas.clearCanvas();
        if (nodeCanvas.getWorkflow() != null) {
            nodeCanvas.getWorkflow().clear();
        }
        timelinePanel.clearTimeline();
        outputPanel.clearConsole();
        outputPanel.log("Workflow cleared.");
        toolbar.setStatus("Cleared", null);
    }

    private void saveWorkflowToFile() {
        Workflow wf = nodeCanvas.getWorkflow();
        if (wf == null || wf.getNodes().isEmpty()) {
            showAlert("Warning", "Workflow is empty. Nothing to save.");
            return;
        }

        FileChooser fileChooser = new FileChooser();
        fileChooser.setTitle("Save Workflow JSON");
        fileChooser.setInitialFileName("workflow.json");
        fileChooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("JSON Files (*.json)", "*.json"));
        File file = fileChooser.showSaveDialog(primaryStage);

        if (file != null) {
            try {
                WorkflowFactory.saveToFile(wf, file);
                outputPanel.log("Saved workflow successfully to " + file.getAbsolutePath());
                toolbar.setStatus("Saved: " + file.getName(), "success");
            } catch (Exception ex) {
                showAlert("Save Error", "Could not save workflow: " + ex.getMessage());
                outputPanel.log("Error saving workflow: " + ex.getMessage());
            }
        }
    }

    private void loadWorkflowFromFile() {
        FileChooser fileChooser = new FileChooser();
        fileChooser.setTitle("Open Workflow JSON");
        fileChooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("JSON Files (*.json)", "*.json"));
        File file = fileChooser.showOpenDialog(primaryStage);

        if (file != null) {
            try {
                Workflow loaded = WorkflowFactory.loadFromFile(file);
                nodeCanvas.loadWorkflow(loaded);
                timelinePanel.clearTimeline();
                outputPanel.clearConsole();
                outputPanel.log("Successfully opened workflow from " + file.getAbsolutePath());
                toolbar.setStatus("Loaded: " + file.getName(), "success");
                toolbar.setWorkflowName(file.getName().replaceFirst("[.]json$", ""));
            } catch (Exception ex) {
                showAlert("Load Error", "Could not open workflow: " + ex.getMessage());
                outputPanel.log("Error loading workflow: " + ex.getMessage());
            }
        }
    }

    private void runWorkflow() {
        Workflow wf = nodeCanvas.getWorkflow();
        if (wf == null || wf.getNodes().isEmpty()) {
            showAlert("Cannot Run", "The workflow canvas is empty. Add blocks from the palette or load the sample demo.");
            return;
        }

        // Reset before validation so a blocked run never leaves the previous run's colors behind.
        nodeCanvas.resetAllNodeStatuses();
        timelinePanel.clearTimeline();

        boolean useMock = toolbar.isMockEngineSelected();
        final WorkflowEngine engine = useMock ? mockEngine : realEngine;
        engine.setBaseUrl(toolbar.getBaseUrl());

        // Pre-flight validation on the FX thread so the user gets an immediate, readable
        // message instead of a failed execution. Applies to both engines: nothing invalid ever runs.
        {
            java.util.List<ValidationError> errors = WorkflowValidator.validate(wf);
            if (!errors.isEmpty()) {
                // Offending blocks go red on the canvas; the lists below name them too.
                nodeCanvas.applyValidation(errors);
                java.util.List<String> problems = errors.stream().map(err -> describeError(wf, err)).toList();
                StringBuilder sb = new StringBuilder("The workflow cannot be executed:\n");
                for (String problem : problems) {
                    sb.append("\n  • ").append(problem);
                }
                showAlert("Validation Failed", sb.toString());
                outputPanel.log("Validation failed. Execution was not started.");
                for (String problem : problems) {
                    outputPanel.log("  - " + problem);
                }
                outputPanel.showValidationErrors(problems);
                toolbar.setStatus("Validation Failed", "failed");
                return;
            }

            // Convenience: the demo workflow targets the bundled local API, so start it on demand.
            if (!useMock && workflowTargetsLocalApi(wf, toolbar.getBaseUrl()) && !localApiServer.isRunning()) {
                startLocalApi();
            }
        }

        setRunningState(true);
        outputPanel.clearConsole();

        outputPanel.log("=================================================");
        if (useMock) {
            outputPanel.log("STARTING WORKFLOW EXECUTION [MOCK ENGINE ACTIVE]");
            outputPanel.log("Simulating step-by-step requests and assertions...");
        } else {
            outputPanel.log("STARTING WORKFLOW EXECUTION [REAL ENGINE ACTIVE]");
            outputPanel.log("Sending real HTTP requests with java.net.http.HttpClient...");
            outputPanel.log("Local Test API: " + (localApiServer.isRunning()
                    ? "running on " + localApiServer.getBaseUrl()
                    : "stopped (only needed for localhost targets)"));
        }
        outputPanel.log("=================================================");

        runningExecutionTask = new Task<>() {
            @Override
            protected ExecutionResult call() throws Exception {
                return engine.execute(wf, snapshot -> {
                    // Update UI progressively on FX Application Thread
                    Platform.runLater(() -> {
                        // The timeline selection callback updates the output panel and canvas.
                        timelinePanel.addSnapshot(snapshot);
                        outputPanel.log(String.format("Step %d [%s]: %s",
                                snapshot.getStepNumber(), snapshot.getStatus(), snapshot.getMessage()));
                    });
                });
            }
        };

        runningExecutionTask.setOnSucceeded(event -> {
            ExecutionResult result = runningExecutionTask.getValue();
            setRunningState(false);

            String tag = useMock ? "MOCK EXECUTION" : "EXECUTION";
            long passed = result.getSnapshots().stream().filter(ExecutionSnapshot::isSuccess).count();
            long failed = result.getStepCount() - passed;

            if (result.isSuccess()) {
                toolbar.setStatus(String.format("Completed (%d steps in %dms)", result.getStepCount(), result.getDuration()), "success");
                outputPanel.log(String.format("\n[%s FINISHED] All %d steps passed successfully in %d ms.",
                        tag, result.getStepCount(), result.getDuration()));
            } else {
                toolbar.setStatus(String.format("Failed at step %d", result.getStepCount()), "failed");
                outputPanel.log(String.format("\n[%s HALTED] Workflow encountered a failure after %d steps.",
                        tag, result.getStepCount()));
            }

            outputPanel.log(String.format("Summary -> total steps: %d | successful: %d | failed: %d | overall status: %s",
                    result.getStepCount(), passed, failed, result.isSuccess() ? "SUCCESS" : "FAILED"));
            outputPanel.log("Time-travel snapshots ready. Select any step on the timeline below to inspect state.");

            // Make the full immutable history available and land on the last step.
            timelinePanel.setSnapshots(result.getSnapshots());
        });

        runningExecutionTask.setOnFailed(event -> {
            setRunningState(false);
            Throwable err = runningExecutionTask.getException();
            String message = err != null && err.getMessage() != null
                    ? err.getMessage()
                    : (err != null ? err.getClass().getSimpleName() : "Unknown error");
            toolbar.setStatus("Execution Error", "failed");
            outputPanel.log("Execution failed before any step could run: " + message);
            outputPanel.showValidationErrors(java.util.List.of(message));
            showAlert("Execution Error", message);
        });

        runningExecutionTask.setOnCancelled(event -> {
            setRunningState(false);
            toolbar.setStatus("Execution Cancelled", null);
            outputPanel.log("Execution was cancelled by user.");
        });

        // Run asynchronously to keep JavaFX UI smooth and responsive
        Thread execThread = new Thread(runningExecutionTask, "Workflow-Execution-Thread");
        execThread.setDaemon(true);
        execThread.start();
    }

    /** The error message, plus the names of the blocks it concerns when the message omits them. */
    private static String describeError(Workflow wf, ValidationError error) {
        java.util.List<String> missing = new java.util.ArrayList<>();
        for (String id : error.nodeIds()) {
            for (WorkflowNode node : wf.getNodes()) {
                if (id.equals(node.getId()) && !error.message().contains(node.getName())) {
                    missing.add("'" + node.getName() + "'");
                }
            }
        }
        return missing.isEmpty() ? error.message()
                : error.message() + " [blocks: " + String.join(", ", missing) + "]";
    }

    private void stopWorkflow() {
        if (runningExecutionTask != null && runningExecutionTask.isRunning()) {
            // Interrupt so an in-flight HttpClient call and the engine loop both unwind.
            runningExecutionTask.cancel(true);
        }
    }

    // ------------------------------------------------------------------
    // Local Test API
    // ------------------------------------------------------------------

    private void toggleLocalApi() {
        if (localApiServer.isRunning()) {
            localApiServer.stop();
            toolbar.setLocalApiRunning(false, localApiServer.getPort());
            outputPanel.log("Local Test API stopped. Port " + localApiServer.getPort() + " released.");
        } else {
            startLocalApi();
        }
    }

    private void startLocalApi() {
        try {
            localApiServer.start();
            toolbar.setLocalApiRunning(true, localApiServer.getPort());
            outputPanel.log("Local Test API started on " + localApiServer.getBaseUrl());
            outputPanel.log("  POST " + localApiServer.getBaseUrl() + "/api/login");
            outputPanel.log("  GET  " + localApiServer.getBaseUrl() + "/api/users/{id}");
            outputPanel.log("  GET  " + localApiServer.getBaseUrl() + "/api/orders/{userId}");
        } catch (IOException ex) {
            toolbar.setLocalApiRunning(false, localApiServer.getPort());
            outputPanel.log("Could not start Local Test API: " + ex.getMessage());
            showAlert("Local API Error", ex.getMessage());
        }
    }

    /** True when any REQUEST block in the workflow points at the local test API port. */
    static boolean workflowTargetsLocalApi(Workflow workflow, String baseUrl, int port) {
        String hostPort = "localhost:" + port;
        String loopbackPort = "127.0.0.1:" + port;
        return workflow.getNodes().stream()
                .filter(n -> n.getType() == BlockType.REQUEST)
                .map(n -> n.getConfigValue("url", "").trim())
                .map(url -> url.startsWith("/") ? (baseUrl == null ? "" : baseUrl.trim()) + url : url)
                .anyMatch(url -> url.contains(hostPort) || url.contains(loopbackPort));
    }

    private boolean workflowTargetsLocalApi(Workflow workflow, String baseUrl) {
        return workflowTargetsLocalApi(workflow, baseUrl, localApiServer.getPort());
    }

    private void showAlert(String title, String message) {
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
    }
}
