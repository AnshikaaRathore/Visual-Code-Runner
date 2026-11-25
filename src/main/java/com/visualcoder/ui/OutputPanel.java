package com.visualcoder.ui;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.visualcoder.model.ExecutionSnapshot;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.layout.StackPane;
import atlantafx.base.theme.Styles;
import javafx.scene.control.Button;
import javafx.scene.control.Tooltip;
import org.kordamp.ikonli.feather.Feather;
import org.kordamp.ikonli.javafx.FontIcon;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Map;

/**
 * Tabbed execution output panel presenting Console logs, formatted Response JSON,
 * Runtime Variables, Request Info, and Error diagnostics.
 */
public class OutputPanel extends VBox {

    private final TabPane tabPane;
    private final TextArea txtConsole;
    private final TextArea txtResponse;
    private final TextArea txtRequest;
    private final TableView<VariableRow> tableVariables;
    private final TextArea txtErrors;

    private final Button btnCollapse;
    private boolean collapsed;
    private java.util.function.Consumer<Boolean> onCollapseChanged;
    private final Label lblHttpStatus;

    private static final ObjectMapper PRETTY_MAPPER = new ObjectMapper()
            .enable(SerializationFeature.INDENT_OUTPUT);
    private static final SimpleDateFormat TIME_FMT = new SimpleDateFormat("HH:mm:ss.SSS");

    public OutputPanel() {
        getStyleClass().add("output-container");
        setPrefHeight(230);
        setMinHeight(180);

        lblHttpStatus = new Label("");
        lblHttpStatus.getStyleClass().add("output-status");

        tabPane = new TabPane();
        tabPane.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        VBox.setVgrow(tabPane, Priority.ALWAYS);

        // 1. Console Tab
        txtConsole = new TextArea();
        txtConsole.setEditable(false);
        txtConsole.getStyleClass().add("console-output");
        txtConsole.setText("System ready. Build your workflow or run the sample demo.\n");
        Tab tabConsole = new Tab("Console", txtConsole);

        // 2. Response Tab
        txtResponse = new TextArea();
        txtResponse.setEditable(false);
        txtResponse.getStyleClass().add("code-viewer");
        txtResponse.setPromptText("No response body recorded for current step.");
        Tab tabResponse = new Tab("Response", txtResponse);

        // 3. Request Tab
        txtRequest = new TextArea();
        txtRequest.setEditable(false);
        txtRequest.getStyleClass().add("code-viewer");
        txtRequest.setPromptText("No request info for current step.");
        Tab tabRequest = new Tab("Request", txtRequest);

        // 4. Variables Tab
        tableVariables = createVariablesTable();
        Tab tabVariables = new Tab("Variables", tableVariables);

        // 5. Errors Tab
        txtErrors = new TextArea();
        txtErrors.setEditable(false);
        txtErrors.getStyleClass().add("code-viewer");
        txtErrors.getStyleClass().add("error-text");
        txtErrors.setText("No errors recorded.");
        Tab tabErrors = new Tab("Errors", txtErrors);

        tabPane.getTabs().addAll(tabConsole, tabResponse, tabRequest, tabVariables, tabErrors);

        // Collapse button and step status sit at the right end of the single tab bar.
        btnCollapse = new Button();
        btnCollapse.setGraphic(new FontIcon(Feather.CHEVRON_DOWN));
        btnCollapse.getStyleClass().addAll(Styles.BUTTON_ICON, Styles.FLAT);
        btnCollapse.setTooltip(new Tooltip("Collapse the panel"));
        btnCollapse.setOnAction(e -> setCollapsed(!collapsed));

        HBox tabCorner = new HBox(8, lblHttpStatus, btnCollapse);
        tabCorner.setAlignment(Pos.CENTER_RIGHT);
        tabCorner.setPickOnBounds(false);
        tabCorner.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);

        StackPane stack = new StackPane(tabPane, tabCorner);
        StackPane.setAlignment(tabCorner, Pos.TOP_RIGHT);
        StackPane.setMargin(tabCorner, new Insets(2, 8, 0, 0));
        VBox.setVgrow(stack, Priority.ALWAYS);

        getChildren().add(stack);
    }

    private TableView<VariableRow> createVariablesTable() {
        TableView<VariableRow> table = new TableView<>();
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);

        TableColumn<VariableRow, String> colName = new TableColumn<>("Name");
        colName.setCellValueFactory(data -> new SimpleStringProperty(data.getValue().name));
        colName.setPrefWidth(180);

        TableColumn<VariableRow, String> colType = new TableColumn<>("Type");
        colType.setCellValueFactory(data -> new SimpleStringProperty(data.getValue().type));
        colType.setPrefWidth(100);

        TableColumn<VariableRow, String> colValue = new TableColumn<>("Value");
        colValue.setCellValueFactory(data -> new SimpleStringProperty(data.getValue().value));
        colValue.setPrefWidth(300);

        table.getColumns().addAll(colName, colType, colValue);
        table.setPlaceholder(new Label("No variables currently stored in execution context."));

        return table;
    }

    public void log(String message) {
        String timestamp = TIME_FMT.format(new Date());
        txtConsole.appendText(String.format("[%s] %s\n", timestamp, message));
    }

    /** Adds the step-card timeline as the first tab of the single tab bar. */
    public void addTimelineTab(javafx.scene.Node content) {
        Tab tab = new Tab("Timeline", content);
        tabPane.getTabs().add(0, tab);
        tabPane.getSelectionModel().select(tab);
    }

    public boolean isCollapsed() {
        return collapsed;
    }

    /** Hides the tab content and keeps only the tab bar visible. */
    public void setCollapsed(boolean collapse) {
        collapsed = collapse;
        tabPane.getStyleClass().remove("collapsed");
        if (collapse) {
            tabPane.getStyleClass().add("collapsed");
        }
        setMinHeight(collapse ? 40 : 180);
        btnCollapse.setGraphic(new FontIcon(collapse ? Feather.CHEVRON_UP : Feather.CHEVRON_DOWN));
        btnCollapse.getTooltip().setText(collapse ? "Expand the panel" : "Collapse the panel");
        if (onCollapseChanged != null) {
            onCollapseChanged.accept(collapse);
        }
    }

    public void setOnCollapseChanged(java.util.function.Consumer<Boolean> handler) {
        this.onCollapseChanged = handler;
    }

    private void setStatusState(boolean pass) {
        lblHttpStatus.getStyleClass().removeAll("pass", "fail");
        lblHttpStatus.getStyleClass().add(pass ? "pass" : "fail");
    }

    public void clearConsole() {
        txtConsole.clear();
    }

    public void displaySnapshot(ExecutionSnapshot snapshot) {
        if (snapshot == null) return;


        // Status
        if (snapshot.getHttpStatus() != null) {
            lblHttpStatus.setText("HTTP " + snapshot.getHttpStatus() + " (" + snapshot.getStatus() + ")");
            setStatusState(snapshot.isSuccess());
        } else {
            lblHttpStatus.setText("Step status: " + snapshot.getStatus());
            setStatusState(snapshot.isSuccess());
        }

        // Response Body
        String rawResponse = snapshot.getResponseBody();
        if (rawResponse != null && !rawResponse.trim().isEmpty()) {
            try {
                Object json = PRETTY_MAPPER.readValue(rawResponse, Object.class);
                txtResponse.setText(PRETTY_MAPPER.writeValueAsString(json));
            } catch (Exception e) {
                txtResponse.setText(rawResponse);
            }
        } else {
            txtResponse.setText("(No response body for this step)");
        }

        // Request Details
        txtRequest.setText(snapshot.getRequestInfo() != null && !snapshot.getRequestInfo().isEmpty() ?
                snapshot.getRequestInfo() : "(No request details)");

        // Variables Table
        ObservableList<VariableRow> rows = FXCollections.observableArrayList();
        Map<String, Object> vars = snapshot.getVariables();
        if (vars != null) {
            for (Map.Entry<String, Object> entry : vars.entrySet()) {
                String valStr = String.valueOf(entry.getValue());
                String typeStr = entry.getValue() != null ? entry.getValue().getClass().getSimpleName() : "null";
                rows.add(new VariableRow(entry.getKey(), typeStr, valStr));
            }
        }
        tableVariables.setItems(rows);

        // Errors Tab
        if (snapshot.getError() != null && !snapshot.getError().isEmpty()) {
            txtErrors.setText(String.format("Error at step %d (%s):\n\n%s\n\nDetails: %s",
                    snapshot.getStepNumber(), snapshot.getBlockType(), snapshot.getError(), snapshot.getMessage()));
        } else if (!snapshot.isSuccess()) {
            txtErrors.setText(String.format("Step failed: %s", snapshot.getMessage()));
        } else {
            txtErrors.setText("Step executed successfully with no errors.\nStatus: " + snapshot.getStatus());
        }
    }

    /**
     * Shows validation or pre-flight errors in the Errors tab and brings that tab forward.
     * Used when execution could not even start, so there is no snapshot to display.
     */
    public void showValidationErrors(java.util.List<String> problems) {
        if (problems == null || problems.isEmpty()) {
            txtErrors.setText("No errors recorded.");
            return;
        }
        StringBuilder sb = new StringBuilder("EXECUTION BLOCKED - the workflow was not run:\n");
        for (String problem : problems) {
            sb.append("\n  - ").append(problem);
        }
        txtErrors.setText(sb.toString());
        lblHttpStatus.setText("Status: not executed");
        setStatusState(false);
        selectTab(tabPane.getTabs().size() - 1); // Errors tab
    }

    public void selectTab(int index) {
        if (index >= 0 && index < tabPane.getTabs().size()) {
            tabPane.getSelectionModel().select(index);
        }
    }

    public static class VariableRow {
        final String name;
        final String type;
        final String value;

        public VariableRow(String name, String type, String value) {
            this.name = name;
            this.type = type;
            this.value = value;
        }
    }
}
