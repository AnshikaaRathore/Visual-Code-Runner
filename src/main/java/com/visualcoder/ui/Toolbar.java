package com.visualcoder.ui;

import atlantafx.base.theme.Styles;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.shape.Circle;
import org.kordamp.ikonli.feather.Feather;
import org.kordamp.ikonli.javafx.FontIcon;

/**
 * Top bar: breadcrumb, one status chip, Base URL, Real/Mock toggle, Run, Stop and the
 * local API button. Everything else lives in the icon rail.
 */
public class Toolbar extends HBox {

    /** Engine mode values exposed through {@link #engineModeProperty()}. */
    public static final String ENGINE_REAL = "Real Engine (HTTP)";
    public static final String ENGINE_MOCK = "Mock Engine (demo)";

    public static final String DEFAULT_BASE_URL = com.visualcoder.engine.UrlResolver.DEFAULT_BASE_URL;

    private final Button btnRun;
    private final Button btnStop;
    private final Button btnLocalApi;
    private final Circle apiDot;
    private final Tooltip apiTooltip;
    private final Label lblStatus;
    private final Label lblWorkflowName;
    private final TextField txtBaseUrl;
    private final ToggleButton tglReal;
    private final ToggleButton tglMock;
    private final ObjectProperty<String> engineMode = new SimpleObjectProperty<>(ENGINE_REAL);

    public Toolbar() {
        getStyleClass().add("app-toolbar");
        setAlignment(Pos.CENTER_LEFT);

        // Breadcrumb: icon + "Visual Code Runner / <workflow name>"
        StackPane appIcon = new StackPane(new FontIcon(Feather.ACTIVITY));
        appIcon.getStyleClass().add("app-icon-box");

        Label lblApp = new Label("Visual Code Runner");
        lblApp.getStyleClass().add("breadcrumb-app");
        Label sep = new Label("/");
        sep.getStyleClass().add("breadcrumb-sep");
        lblWorkflowName = new Label("Untitled workflow");
        lblWorkflowName.getStyleClass().add("breadcrumb-name");
        HBox breadcrumb = new HBox(8, appIcon, lblApp, sep, lblWorkflowName);
        breadcrumb.setAlignment(Pos.CENTER_LEFT);

        // Status chip
        lblStatus = new Label("Idle");
        lblStatus.getStyleClass().add("status-chip");

        // Base URL
        Label lblBaseUrl = new Label("Base URL");
        lblBaseUrl.getStyleClass().add("field-label");
        txtBaseUrl = new TextField(DEFAULT_BASE_URL);
        txtBaseUrl.getStyleClass().add("base-url-field");
        txtBaseUrl.setPrefWidth(250);
        txtBaseUrl.setMinWidth(200);
        txtBaseUrl.setPromptText(DEFAULT_BASE_URL);
        txtBaseUrl.setTooltip(new Tooltip(
                "Web addresses that start with / (like /login) are added to the end of this Base URL."));
        HBox baseUrlBox = new HBox(6, lblBaseUrl, txtBaseUrl);
        baseUrlBox.setAlignment(Pos.CENTER_LEFT);

        // Real | Mock segmented toggle
        ToggleGroup group = new ToggleGroup();
        tglReal = new ToggleButton("Real");
        tglMock = new ToggleButton("Mock");
        tglReal.setToggleGroup(group);
        tglMock.setToggleGroup(group);
        tglReal.getStyleClass().add(Styles.LEFT_PILL);
        tglMock.getStyleClass().add(Styles.RIGHT_PILL);
        tglReal.setSelected(true);
        tglReal.setTooltip(new Tooltip("Real: sends actual web requests"));
        tglMock.setTooltip(new Tooltip("Mock: replays simulated data for demos"));
        // A segmented control always has one side selected.
        group.selectedToggleProperty().addListener((obs, old, now) -> {
            if (now == null && old != null) {
                old.setSelected(true);
            } else if (now != null) {
                engineMode.set(now == tglMock ? ENGINE_MOCK : ENGINE_REAL);
            }
        });
        HBox segmented = new HBox(tglReal, tglMock);
        segmented.setAlignment(Pos.CENTER);

        // Run / Stop
        btnRun = new Button("Run", new FontIcon(Feather.PLAY));
        btnRun.getStyleClass().add("run-button");
        btnRun.setTooltip(new Tooltip("Run the workflow"));

        btnStop = new Button();
        btnStop.setGraphic(new FontIcon(Feather.SQUARE));
        btnStop.getStyleClass().addAll(Styles.BUTTON_ICON, Styles.FLAT, "stop-button");
        btnStop.setTooltip(new Tooltip("Stop the running workflow"));
        btnStop.setVisible(false);
        btnStop.setManaged(false);

        // Local API icon button with a status dot
        apiDot = new Circle(4);
        apiDot.getStyleClass().add("api-dot");
        StackPane apiGraphic = new StackPane(new FontIcon(Feather.SERVER), apiDot);
        StackPane.setAlignment(apiDot, Pos.TOP_RIGHT);
        btnLocalApi = new Button();
        btnLocalApi.setGraphic(apiGraphic);
        btnLocalApi.getStyleClass().addAll(Styles.BUTTON_ICON, Styles.FLAT);
        apiTooltip = new Tooltip("Local API: stopped. Click to start it on http://localhost:8080");
        btnLocalApi.setTooltip(apiTooltip);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        getChildren().addAll(breadcrumb, spacer, lblStatus, baseUrlBox, segmented, btnLocalApi, btnStop, btnRun);
    }

    /** True when the user selected the frontend mock engine instead of real HTTP execution. */
    public boolean isMockEngineSelected() {
        return ENGINE_MOCK.equals(engineMode.get());
    }

    public ObjectProperty<String> engineModeProperty() {
        return engineMode;
    }

    public String getBaseUrl() {
        return txtBaseUrl.getText() == null ? "" : txtBaseUrl.getText().trim();
    }

    public void setWorkflowName(String name) {
        lblWorkflowName.setText(name == null || name.isBlank() ? "Untitled workflow" : name);
    }

    /** Reflects the Local Test API state in the toolbar. */
    public void setLocalApiRunning(boolean running, int port) {
        apiDot.getStyleClass().remove("running");
        if (running) {
            apiDot.getStyleClass().add("running");
            apiTooltip.setText("Local API: running on port " + port + ". Click to stop it.");
        } else {
            apiTooltip.setText("Local API: stopped. Click to start it on http://localhost:" + port);
        }
    }

    /**
     * Updates the single status chip. The chip shows Idle, Running, Passed or Failed, derived
     * from the state class; the detailed text is already in the output panel.
     */
    public void setStatus(String text, String stateClass) {
        lblStatus.getStyleClass().removeAll("running", "success", "failed");
        String chip = "Idle";
        if ("running".equals(stateClass)) {
            chip = "Running";
        } else if ("success".equals(stateClass)) {
            chip = "Passed";
        } else if ("failed".equals(stateClass)) {
            chip = "Failed";
        }
        lblStatus.setText(chip);
        if (stateClass != null && !stateClass.isEmpty()) {
            lblStatus.getStyleClass().add(stateClass);
        }
    }

    public void setRunning(boolean running) {
        btnRun.setDisable(running);
        btnStop.setDisable(!running);
        btnStop.setVisible(running);
        btnStop.setManaged(running);
        tglReal.setDisable(running);
        tglMock.setDisable(running);
        txtBaseUrl.setDisable(running);
        if (running) {
            setStatus("Running", "running");
        }
    }

    public Button getBtnRun() { return btnRun; }
    public Button getBtnStop() { return btnStop; }
    public Button getBtnLocalApi() { return btnLocalApi; }
}
