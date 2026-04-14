package com.jcrawl;

import com.jcrawl.ui.MainView;
import javafx.application.Application;
import javafx.scene.Scene;
import javafx.stage.Stage;

public class JCrawlApp extends Application {

    private MainView mainView;

    @Override
    public void start(Stage stage) {
        mainView = new MainView();

        Scene scene = new Scene(mainView, 1280, 800);

        String css = getClass().getResource("/com/jcrawl/styles/dark-theme.css").toExternalForm();
        scene.getStylesheets().add(css);

        stage.setTitle("JCrawl v2.0 \u2014 Web Scraper");
        stage.setMinWidth(1100);
        stage.setMinHeight(700);
        stage.setScene(scene);
        stage.show();
    }

    @Override
    public void stop() {
        // Clean shutdown of any running crawl
    }

    public static void main(String[] args) {
        launch(args);
    }
}
