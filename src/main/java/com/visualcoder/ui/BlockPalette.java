package com.visualcoder.ui;

import com.visualcoder.model.BlockType;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Tooltip;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.Dragboard;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.util.Duration;
import org.kordamp.ikonli.Ikon;
import org.kordamp.ikonli.feather.Feather;
import org.kordamp.ikonli.javafx.FontIcon;

import java.util.function.Consumer;

/**
 * Left icon rail: file actions (New, Open, Save, Clear, Sample), a divider, then the three
 * blocks. Click a block to add it, or drag it onto the canvas.
 */
public class BlockPalette extends VBox {

    private final Button btnNew = railButton(Feather.FILE, "New", "Start an empty workflow");
    private final Button btnLoad = railButton(Feather.FOLDER, "Open", "Open a saved workflow");
    private final Button btnSave = railButton(Feather.SAVE, "Save", "Save this workflow to a file");
    private final Button btnClear = railButton(Feather.TRASH_2, "Clear", "Remove every block from the canvas");
    private final Button btnSample = railButton(Feather.LAYERS, "Sample", "Load the 5-step demo workflow");

    private Consumer<BlockType> onBlockClicked;

    public BlockPalette() {
        getStyleClass().add("icon-rail");

        Region divider = new Region();
        divider.getStyleClass().add("rail-divider");

        getChildren().addAll(btnNew, btnLoad, btnSave, btnClear, btnSample, divider);
        setAlignment(Pos.TOP_CENTER);

        getChildren().addAll(
                blockButton(BlockType.REQUEST, Feather.SEND, "rail-block-request"),
                blockButton(BlockType.ASSERT_STATUS, Feather.CHECK_CIRCLE, "rail-block-assert"),
                blockButton(BlockType.EXTRACT_JSON, Feather.DOWNLOAD, "rail-block-extract"));
    }

    private static Button railButton(Ikon icon, String name, String description) {
        Button b = new Button();
        b.setGraphic(new FontIcon(icon));
        b.getStyleClass().add("rail-button");
        b.setFocusTraversable(false);
        Tooltip tip = new Tooltip(name + "\n" + description);
        tip.setShowDelay(Duration.millis(300));
        b.setTooltip(tip);
        return b;
    }

    private Button blockButton(BlockType type, Ikon icon, String colorClass) {
        Button b = railButton(icon, type.getDisplayName(),
                type.getDescription() + ".\nClick to add, or drag onto the canvas.");
        b.getStyleClass().add(colorClass);

        // Drag onto the canvas
        b.setOnDragDetected(event -> {
            Dragboard db = b.startDragAndDrop(TransferMode.COPY);
            ClipboardContent content = new ClipboardContent();
            content.putString(type.name());
            db.setContent(content);
            event.consume();
        });

        // Single click adds a block (a drag does not count as a click)
        b.setOnMouseClicked(event -> {
            if (event.isStillSincePress() && onBlockClicked != null) {
                onBlockClicked.accept(type);
                event.consume();
            }
        });
        return b;
    }

    /** Disables the file actions while a run is in progress. */
    public void setFileActionsDisabled(boolean disabled) {
        btnNew.setDisable(disabled);
        btnLoad.setDisable(disabled);
        btnClear.setDisable(disabled);
        btnSample.setDisable(disabled);
    }

    public void setOnBlockClicked(Consumer<BlockType> onBlockClicked) {
        this.onBlockClicked = onBlockClicked;
    }

    public Button getBtnNew() { return btnNew; }
    public Button getBtnSample() { return btnSample; }
    public Button getBtnSave() { return btnSave; }
    public Button getBtnLoad() { return btnLoad; }
    public Button getBtnClear() { return btnClear; }
}
