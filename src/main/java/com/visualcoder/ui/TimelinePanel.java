package com.visualcoder.ui;

import com.visualcoder.model.ExecutionSnapshot;
import atlantafx.base.theme.Styles;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Slider;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.Ikon;
import org.kordamp.ikonli.feather.Feather;
import org.kordamp.ikonli.javafx.FontIcon;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Collections;
import java.util.function.BiConsumer;

/**
 * Horizontal Time-Travel Debugging Timeline.
 * Enables non-destructive inspection of historical execution snapshots.
 */
public class TimelinePanel extends VBox {

    private final HBox stepsBox;
    private final ScrollPane scrollPane;
    private final HBox playerBar;
    private final Button btnFirst;
    private final Button btnPrev;
    private final Button btnNext;
    private final Button btnLast;
    private final Slider slider;
    private final Label lblStepCounter;
    /** True while the panel itself moves the slider, so the slider listener does not re-enter. */
    private boolean syncing;

    private final List<ExecutionSnapshot> snapshots = new ArrayList<>();
    private final List<HBox> stepCardNodes = new ArrayList<>();
    private int selectedIndex = -1;

    /** Receives (snapshot, selectedByUser); false for live-run and programmatic selection. */
    private BiConsumer<ExecutionSnapshot, Boolean> onSnapshotSelected;
    private static final SimpleDateFormat TIME_FMT = new SimpleDateFormat("HH:mm:ss.SSS");

    public TimelinePanel() {
        getStyleClass().add("timeline-container");

        // Player controls. They live in a floating bar on the canvas (see getPlayerBar()), but
        // are owned here so they stay bound to the same selectStep logic.
        btnFirst = playerButton(Feather.SKIP_BACK, "Jump to first step");
        btnPrev = playerButton(Feather.CHEVRON_LEFT, "Step backward in time");
        btnNext = playerButton(Feather.CHEVRON_RIGHT, "Step forward in time");
        btnLast = playerButton(Feather.SKIP_FORWARD, "Jump to latest step");

        btnFirst.setOnAction(e -> selectStep(0, true));
        btnPrev.setOnAction(e -> selectStep(selectedIndex - 1, true));
        btnNext.setOnAction(e -> selectStep(selectedIndex + 1, true));
        btnLast.setOnAction(e -> selectStep(snapshots.size() - 1, true));

        // Time-travel slider
        slider = new Slider(0, 0, 0);
        slider.getStyleClass().add("timeline-slider");
        slider.setBlockIncrement(1);
        slider.setMajorTickUnit(1);
        slider.setMinorTickCount(0);
        slider.setSnapToTicks(true);
        slider.setPrefWidth(220);
        slider.valueProperty().addListener((obs, oldVal, newVal) -> {
            if (syncing) return;
            int idx = (int) Math.round(newVal.doubleValue());
            if (idx != selectedIndex) {
                selectStep(idx, true);
            }
        });

        lblStepCounter = new Label("Step 0 of 0");
        lblStepCounter.getStyleClass().add("player-label");
        lblStepCounter.setMinWidth(78);

        playerBar = new HBox(4, btnFirst, btnPrev, slider, btnNext, btnLast, lblStepCounter);
        playerBar.getStyleClass().add("player-bar");
        playerBar.setAlignment(Pos.CENTER);
        playerBar.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);

        updateNavigationButtons();
        syncSlider();

        // Step cards
        stepsBox = new HBox(10);
        stepsBox.setAlignment(Pos.CENTER_LEFT);
        stepsBox.setPadding(new Insets(10, 12, 10, 12));

        scrollPane = new ScrollPane(stepsBox);
        scrollPane.setFitToHeight(true);
        scrollPane.setVbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scrollPane.setHbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        scrollPane.setStyle("-fx-background-color: transparent; -fx-background: transparent;");
        VBox.setVgrow(scrollPane, Priority.ALWAYS);

        getChildren().add(scrollPane);

        showEmptyPlaceholder();
    }

    private static Button playerButton(Ikon icon, String tip) {
        Button b = new Button();
        b.setGraphic(new FontIcon(icon));
        b.getStyleClass().addAll(Styles.BUTTON_ICON, Styles.FLAT);
        b.setTooltip(new Tooltip(tip));
        return b;
    }

    /** The floating time-travel bar, to be placed over the canvas by the window. */
    public HBox getPlayerBar() {
        return playerBar;
    }

    public void setSnapshots(List<ExecutionSnapshot> newSnapshots) {
        snapshots.clear();
        stepCardNodes.clear();
        stepsBox.getChildren().clear();

        if (newSnapshots == null || newSnapshots.isEmpty()) {
            selectedIndex = -1;
            showEmptyPlaceholder();
            updateNavigationButtons();
            syncSlider();
            return;
        }

        snapshots.addAll(newSnapshots);

        for (int i = 0; i < snapshots.size(); i++) {
            ExecutionSnapshot snap = snapshots.get(i);
            int idx = i;

            HBox card = createStepCard(snap, idx);
            stepCardNodes.add(card);
            stepsBox.getChildren().add(card);
        }

        // Select the last (most recent) step by default
        selectStep(snapshots.size() - 1, false);
    }

    public void addSnapshot(ExecutionSnapshot snapshot) {
        if (snapshots.isEmpty()) {
            stepsBox.getChildren().clear();
        }

        int idx = snapshots.size();
        snapshots.add(snapshot);

        HBox card = createStepCard(snapshot, idx);
        stepCardNodes.add(card);
        stepsBox.getChildren().add(card);

        selectStep(idx, false);
    }

    private HBox createStepCard(ExecutionSnapshot snap, int index) {
        HBox card = new HBox(8);
        card.getStyleClass().add("timeline-step-card");
        card.setAlignment(Pos.CENTER_LEFT);

        VBox content = new VBox(2);
        HBox topRow = new HBox(6);
        topRow.setAlignment(Pos.CENTER_LEFT);

        Label lblStep = new Label("Step " + snap.getStepNumber());
        lblStep.getStyleClass().add("timeline-step-num");

        Label badgeStatus = new Label(snap.isSuccess() ? "Passed" : "Failed");
        badgeStatus.getStyleClass().addAll("timeline-step-badge",
                snap.isSuccess() ? "badge-assert" : "badge-fail");

        topRow.getChildren().addAll(lblStep, badgeStatus);

        Label lblMsg = new Label(snap.getMessage());
        lblMsg.getStyleClass().add("timeline-step-name");
        lblMsg.setMaxWidth(240);
        lblMsg.setWrapText(true);

        Label lblTime = new Label(TIME_FMT.format(new Date(snap.getTimestamp())));
        lblTime.getStyleClass().add("field-label");

        content.getChildren().addAll(topRow, lblMsg, lblTime);
        card.getChildren().add(content);

        card.setOnMouseClicked(e -> selectStep(index, true));

        return card;
    }

    /** Programmatic selection (not treated as a user action). */
    public void selectStep(int index) {
        selectStep(index, false);
    }

    private void selectStep(int index, boolean byUser) {
        if (index < 0 || index >= snapshots.size()) return;

        selectedIndex = index;

        for (int i = 0; i < stepCardNodes.size(); i++) {
            HBox card = stepCardNodes.get(i);
            card.getStyleClass().removeAll("selected", "active-success", "active-failed");
            if (i == selectedIndex) {
                card.getStyleClass().add("selected");
                card.getStyleClass().add(snapshots.get(i).isSuccess() ? "active-success" : "active-failed");
            }
        }

        ExecutionSnapshot selectedSnapshot = snapshots.get(selectedIndex);

        updateNavigationButtons();
        syncSlider();

        if (onSnapshotSelected != null) {
            onSnapshotSelected.accept(selectedSnapshot, byUser);
        }
    }

    /** Pushes snapshot count and selection into the slider and its label without re-entering. */
    private void syncSlider() {
        syncing = true;
        try {
            int count = snapshots.size();
            playerBar.setDisable(count == 0); // dimmed until a run exists
            slider.setDisable(count == 0);
            slider.setMax(Math.max(0, count - 1));
            slider.setValue(Math.max(0, selectedIndex));
            lblStepCounter.setText(count == 0 ? "Step 0 of 0"
                    : String.format("Step %d of %d", selectedIndex + 1, count));
        } finally {
            syncing = false;
        }
    }

    private void updateNavigationButtons() {
        boolean hasSnapshots = !snapshots.isEmpty();
        btnFirst.setDisable(!hasSnapshots || selectedIndex <= 0);
        btnPrev.setDisable(!hasSnapshots || selectedIndex <= 0);
        btnNext.setDisable(!hasSnapshots || selectedIndex >= snapshots.size() - 1);
        btnLast.setDisable(!hasSnapshots || selectedIndex >= snapshots.size() - 1);
    }

    private void showEmptyPlaceholder() {
        Label empty = new Label("Run the workflow to record steps here.");
        empty.getStyleClass().add("field-label");
        empty.setStyle("-fx-padding: 10px;");
        stepsBox.getChildren().setAll(empty);
    }

    public void clearTimeline() {
        snapshots.clear();
        stepCardNodes.clear();
        selectedIndex = -1;
        showEmptyPlaceholder();
        updateNavigationButtons();
        syncSlider();
    }

    public List<ExecutionSnapshot> getSnapshots() {
        return Collections.unmodifiableList(snapshots);
    }

    public int getSelectedIndex() {
        return selectedIndex;
    }

    public ExecutionSnapshot getSelectedSnapshot() {
        if (selectedIndex >= 0 && selectedIndex < snapshots.size()) {
            return snapshots.get(selectedIndex);
        }
        return null;
    }

    public void setOnSnapshotSelected(BiConsumer<ExecutionSnapshot, Boolean> onSnapshotSelected) {
        this.onSnapshotSelected = onSnapshotSelected;
    }
}
