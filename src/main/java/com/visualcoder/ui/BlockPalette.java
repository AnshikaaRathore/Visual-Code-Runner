package com.visualcoder.ui;

import com.visualcoder.model.BlockType;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tooltip;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.Dragboard;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.util.function.Consumer;

/**
 * Left sidebar palette containing draggable and clickable workflow block templates.
 */
public class BlockPalette extends VBox {

    private Consumer<BlockType> onBlockClicked;

    public BlockPalette() {
        getStyleClass().addAll("sidebar-panel", "sidebar-left");
        setPrefWidth(270);
        setMinWidth(240);

        // Header
        VBox headerBox = new VBox(2);
        headerBox.getStyleClass().add("panel-header");

        Label title = new Label("BLOCKS");
        title.getStyleClass().add("panel-header-title");

        Label subtitle = new Label("Click a block to add it, or drag it onto the canvas");
        subtitle.getStyleClass().add("panel-header-subtitle");

        headerBox.getChildren().addAll(title, subtitle);

        // Content
        VBox contentBox = new VBox(10);
        contentBox.setPadding(new Insets(12, 14, 16, 14));

        // Category 1: API
        Label catApi = new Label("SEND");
        catApi.getStyleClass().add("palette-category-label");

        HBox blockRequest = createPaletteItem(
                BlockType.REQUEST,
                "Send Request",
                "Send a request to a web address and get a response back",
                "HTTP",
                "palette-item-request"
        );

        // Category 2: Assertions
        Label catAssert = new Label("CHECK");
        catAssert.getStyleClass().add("palette-category-label");

        HBox blockAssert = createPaletteItem(
                BlockType.ASSERT_STATUS,
                "Check Response",
                "Check that the response status is what you expect (e.g. 200 OK)",
                "✓",
                "palette-item-assert"
        );

        // Category 3: Data
        Label catData = new Label("REMEMBER");
        catData.getStyleClass().add("palette-category-label");

        HBox blockExtract = createPaletteItem(
                BlockType.EXTRACT_JSON,
                "Grab Value",
                "Grab a value like userId from the response and remember it",
                "{ }",
                "palette-item-extract"
        );

        contentBox.getChildren().addAll(
                catApi, blockRequest,
                catAssert, blockAssert,
                catData, blockExtract
        );

        ScrollPane scroll = new ScrollPane(contentBox);
        scroll.setFitToWidth(true);
        scroll.setStyle("-fx-background-color: transparent; -fx-background: transparent;");
        VBox.setVgrow(scroll, Priority.ALWAYS);

        getChildren().addAll(headerBox, scroll);
    }

    private HBox createPaletteItem(
            BlockType type,
            String name,
            String desc,
            String iconText,
            String itemClass) {

        HBox card = new HBox(10);
        card.getStyleClass().addAll("palette-item", itemClass);
        card.setAlignment(Pos.CENTER_LEFT);

        Label icon = new Label(iconText);
        icon.getStyleClass().add("palette-item-icon");

        VBox textGroup = new VBox(2);
        Label title = new Label(name);
        title.getStyleClass().add("palette-item-title");

        Label description = new Label(desc);
        description.getStyleClass().add("palette-item-desc");
        description.setWrapText(true);

        textGroup.getChildren().addAll(title, description);
        HBox.setHgrow(textGroup, Priority.ALWAYS);

        card.getChildren().addAll(icon, textGroup);

        Tooltip.install(card, new Tooltip(desc + "\n(Click to add, or drag onto the canvas)"));

        // Setup Drag & Drop
        card.setOnDragDetected(event -> {
            Dragboard db = card.startDragAndDrop(TransferMode.COPY);
            ClipboardContent content = new ClipboardContent();
            content.putString(type.name());
            db.setContent(content);
            event.consume();
        });

        // Single click adds a block (a drag does not count as a click)
        card.setOnMouseClicked(event -> {
            if (event.isStillSincePress() && onBlockClicked != null) {
                onBlockClicked.accept(type);
                event.consume();
            }
        });

        return card;
    }

    public void setOnBlockClicked(Consumer<BlockType> onBlockClicked) {
        this.onBlockClicked = onBlockClicked;
    }
}
