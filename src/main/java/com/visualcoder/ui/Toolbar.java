package com.visualcoder.ui;

import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.Separator;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;

/**
 * Top application toolbar containing branding, file operations, zoom, execution triggers,
 * and live execution status indicators.
 */
public class Toolbar extends HBox {

    private final Button btnNew;
    private final Button btnSample;
    private final Button btnSave;
    private final Button btnLoad;
    private final Button btnClear;
    private final Button btnZoomIn;
    private final Button btnZoomOut;
    private final Button btnZoomReset;
    private final Button btnRun;
    private final Button btnStop;
    private final Label lblStatus;
    private final Label lblEngineMode;
    private final ComboBox<String> cmbEngineMode;
    private final Button btnLocalApi;
    private final Label lblApiStatus;
    private final TextField txtBaseUrl;

    public static final String DEFAULT_BASE_URL = com.visualcoder.engine.UrlResolver.DEFAULT_BASE_URL;

    /** Engine mode labels shown in the toolbar selector. */
    public static final String ENGINE_REAL = "Real Engine (HTTP)";
    public static final String ENGINE_MOCK = "Mock Engine (demo)";

    public Toolbar() {
        getStyleClass().add("app-toolbar");
        setAlignment(Pos.CENTER_LEFT);
        setSpacing(10);

        // Branding
        HBox brandBox = new HBox(6);
        brandBox.getStyleClass().add("app-title-box");
        brandBox.setAlignment(Pos.CENTER_LEFT);

        Label logo = new Label("⚡");
        logo.getStyleClass().add("app-logo");

        Label title = new Label("VISUAL CODE RUNNER");
        title.getStyleClass().add("app-title");

        Label badge = new Label("TIME-TRAVEL DEBUGGER");
        badge.getStyleClass().add("app-badge");

        brandBox.getChildren().addAll(logo, title, badge);

        // File / Workflow Controls
        btnNew = new Button("New");
        btnNew.getStyleClass().add("tool-btn");
        btnNew.setTooltip(new Tooltip("Create a new blank workflow"));

        btnSample = new Button("Load Sample");
        btnSample.getStyleClass().add("tool-btn");
        btnSample.setTooltip(new Tooltip("Load the 5-step demo workflow"));

        btnSave = new Button("Save");
        btnSave.getStyleClass().add("tool-btn");
        btnSave.setTooltip(new Tooltip("Save workflow as JSON"));

        btnLoad = new Button("Open");
        btnLoad.getStyleClass().add("tool-btn");
        btnLoad.setTooltip(new Tooltip("Open workflow from JSON"));

        btnClear = new Button("Clear");
        btnClear.getStyleClass().add("tool-btn");
        btnClear.setTooltip(new Tooltip("Clear all canvas nodes and wires"));

        // Zoom Controls
        btnZoomOut = new Button("－");
        btnZoomOut.getStyleClass().add("tool-btn");
        btnZoomOut.setTooltip(new Tooltip("Zoom Out"));

        btnZoomReset = new Button("100%");
        btnZoomReset.getStyleClass().add("tool-btn");
        btnZoomReset.setTooltip(new Tooltip("Reset Zoom to 100%"));

        btnZoomIn = new Button("＋");
        btnZoomIn.getStyleClass().add("tool-btn");
        btnZoomIn.setTooltip(new Tooltip("Zoom In"));

        HBox zoomGroup = new HBox(2, btnZoomOut, btnZoomReset, btnZoomIn);
        zoomGroup.setAlignment(Pos.CENTER);

        // Run / Stop Controls
        btnRun = new Button("▶  Run Workflow");
        btnRun.getStyleClass().add("tool-btn-primary");
        btnRun.setTooltip(new Tooltip("Execute the workflow with the engine selected on the left"));

        btnStop = new Button("■  Stop");
        btnStop.getStyleClass().add("tool-btn-stop");
        btnStop.setDisable(true);
        btnStop.setTooltip(new Tooltip("Cancel running execution"));

        // Execution engine selector: real HTTP backend (default) or the frontend mock engine
        cmbEngineMode = new ComboBox<>();
        cmbEngineMode.getItems().addAll(ENGINE_REAL, ENGINE_MOCK);
        cmbEngineMode.setValue(ENGINE_REAL);
        cmbEngineMode.getStyleClass().add("inspector-combo");
        cmbEngineMode.setPrefWidth(170);
        cmbEngineMode.setTooltip(new Tooltip(
                "Real Engine sends actual HTTP requests. Mock Engine replays simulated data for UI demos."));

        // Local Test API lifecycle
        btnLocalApi = new Button("Start Local API");
        btnLocalApi.getStyleClass().add("tool-btn");
        btnLocalApi.setTooltip(new Tooltip("Start/stop the bundled local test API on http://localhost:8080"));

        txtBaseUrl = new TextField(DEFAULT_BASE_URL);
        txtBaseUrl.setPrefWidth(230);
        txtBaseUrl.setPromptText(DEFAULT_BASE_URL);
        txtBaseUrl.setTooltip(new Tooltip(
                "Web addresses that start with / (like /login) are added to the end of this Base URL."));
        Label lblBaseUrl = new Label("Base URL");
        lblBaseUrl.getStyleClass().add("field-label");

        lblApiStatus = new Label("API: stopped");
        lblApiStatus.getStyleClass().add("app-badge");

        // Engine label & status pill
        lblEngineMode = new Label("[REAL ENGINE]");
        lblEngineMode.getStyleClass().add("app-badge");
        lblEngineMode.setStyle("-fx-border-color: #35C98A66; -fx-text-fill: #35C98A;");

        lblStatus = new Label("Ready");
        lblStatus.getStyleClass().addAll("status-pill");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        HBox statusBox = new HBox(8, lblEngineMode, lblApiStatus, lblStatus);
        statusBox.getStyleClass().add("status-indicator-box");
        statusBox.setAlignment(Pos.CENTER_RIGHT);

        getChildren().addAll(
                brandBox,
                createSeparator(),
                btnNew,
                btnSample,
                btnSave,
                btnLoad,
                btnClear,
                createSeparator(),
                zoomGroup,
                createSeparator(),
                lblBaseUrl,
                txtBaseUrl,
                createSeparator(),
                cmbEngineMode,
                btnRun,
                btnStop,
                createSeparator(),
                btnLocalApi,
                spacer,
                statusBox
        );

        // Keep the engine badge in sync with the selector.
        cmbEngineMode.valueProperty().addListener((obs, oldVal, newVal) -> updateEngineBadge(newVal));
    }

    private void updateEngineBadge(String mode) {
        if (ENGINE_MOCK.equals(mode)) {
            lblEngineMode.setText("[MOCK ENGINE]");
            lblEngineMode.setStyle("-fx-border-color: #FFB45466; -fx-text-fill: #FFB454;");
        } else {
            lblEngineMode.setText("[REAL ENGINE]");
            lblEngineMode.setStyle("-fx-border-color: #35C98A66; -fx-text-fill: #35C98A;");
        }
    }

    /** True when the user selected the frontend mock engine instead of real HTTP execution. */
    public boolean isMockEngineSelected() {
        return ENGINE_MOCK.equals(cmbEngineMode.getValue());
    }

    /** Reflects the Local Test API state in the toolbar. */
    public void setLocalApiRunning(boolean running, int port) {
        if (running) {
            btnLocalApi.setText("Stop Local API");
            lblApiStatus.setText("API: running :" + port);
            lblApiStatus.setStyle("-fx-border-color: #35C98A66; -fx-text-fill: #35C98A;");
        } else {
            btnLocalApi.setText("Start Local API");
            lblApiStatus.setText("API: stopped");
            lblApiStatus.setStyle("");
        }
    }

    private Separator createSeparator() {
        Separator s = new Separator();
        s.setOrientation(javafx.geometry.Orientation.VERTICAL);
        s.getStyleClass().add("toolbar-separator");
        return s;
    }

    public void setStatus(String text, String stateClass) {
        lblStatus.setText(text);
        lblStatus.getStyleClass().removeAll("running", "success", "failed");
        if (stateClass != null && !stateClass.isEmpty()) {
            lblStatus.getStyleClass().add(stateClass);
        }
    }

    public void setRunning(boolean running) {
        btnRun.setDisable(running);
        btnStop.setDisable(!running);
        btnNew.setDisable(running);
        btnSample.setDisable(running);
        btnLoad.setDisable(running);
        btnClear.setDisable(running);
        cmbEngineMode.setDisable(running);
        txtBaseUrl.setDisable(running);
        if (running) {
            setStatus("Running Workflow...", "running");
        }
    }

    public void updateZoomLabel(double zoomFactor) {
        btnZoomReset.setText(String.format("%d%%", Math.round(zoomFactor * 100)));
    }

    public Button getBtnNew() { return btnNew; }
    public Button getBtnSample() { return btnSample; }
    public Button getBtnSave() { return btnSave; }
    public Button getBtnLoad() { return btnLoad; }
    public Button getBtnClear() { return btnClear; }
    public Button getBtnZoomIn() { return btnZoomIn; }
    public Button getBtnZoomOut() { return btnZoomOut; }
    public Button getBtnZoomReset() { return btnZoomReset; }
    public Button getBtnRun() { return btnRun; }
    public Button getBtnStop() { return btnStop; }
    public Button getBtnLocalApi() { return btnLocalApi; }
    public String getBaseUrl() { return txtBaseUrl.getText() == null ? "" : txtBaseUrl.getText().trim(); }
    public ComboBox<String> getCmbEngineMode() { return cmbEngineMode; }
}
