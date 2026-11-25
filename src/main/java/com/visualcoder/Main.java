package com.visualcoder;

import com.visualcoder.ui.MainWindow;
import atlantafx.base.theme.PrimerDark;
import javafx.application.Application;
import javafx.scene.Scene;
import javafx.stage.Stage;

import java.net.URL;

/**
 * Main application entrypoint for Visual Code Runner.
 */
public class Main extends Application {

    private static final String APP_TITLE = "Visual Code Runner";
    private static final double DEFAULT_WIDTH = 1360;
    private static final double DEFAULT_HEIGHT = 880;

    private MainWindow mainWindow;

    @Override
    public void start(Stage primaryStage) {
        // Dark base theme; application.css only layers the app palette on top of it.
        Application.setUserAgentStylesheet(new PrimerDark().getUserAgentStylesheet());

        mainWindow = new MainWindow(primaryStage);
        Scene scene = new Scene(mainWindow, DEFAULT_WIDTH, DEFAULT_HEIGHT);

        // Load CSS styling
        URL cssResource = getClass().getResource("/styles/application.css");
        if (cssResource != null) {
            scene.getStylesheets().add(cssResource.toExternalForm());
        } else {
            System.err.println("Warning: application.css not found in classpath!");
        }

        primaryStage.setTitle(APP_TITLE);
        primaryStage.setMinWidth(1100);
        primaryStage.setMinHeight(700);
        primaryStage.setScene(scene);
        primaryStage.show();
    }

    /** Ensures the bundled Local Test API and any running execution are shut down cleanly. */
    @Override
    public void stop() {
        if (mainWindow != null) {
            mainWindow.shutdown();
        }
    }

    public static void main(String[] args) {
        launch(args);
    }
}
