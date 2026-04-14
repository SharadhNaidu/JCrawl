package com.jcrawl.ui.components;

import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

public class CrawlProgressBar extends VBox {

    private final Label nameLabel;
    private final Label percentLabel;
    private final Region fillBar;
    private final Region trackBar;
    private final DoubleProperty progress = new SimpleDoubleProperty(0.0);
    private Timeline animation;

    public CrawlProgressBar(String label, String color) {
        getStyleClass().add("crawl-progress-bar");
        setSpacing(6);
        setPadding(new Insets(8, 0, 8, 0));

        // Top row: label + percentage
        HBox topRow = new HBox();
        topRow.setAlignment(Pos.CENTER_LEFT);

        nameLabel = new Label(label.toUpperCase());
        nameLabel.getStyleClass().add("text-muted");
        nameLabel.setStyle("-fx-font-size: 11px; -fx-font-weight: bold;");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        percentLabel = new Label("0%");
        percentLabel.getStyleClass().add("text-muted");
        percentLabel.setStyle("-fx-font-size: 11px;");

        topRow.getChildren().addAll(nameLabel, spacer, percentLabel);

        // Bar track + fill
        trackBar = new Region();
        trackBar.setStyle("-fx-background-color: #ffffff; -fx-border-color: #000000; -fx-border-width: 1; -fx-background-radius: 4; -fx-border-radius: 4;");
        trackBar.setPrefHeight(8);
        trackBar.setMinHeight(8);
        trackBar.setMaxHeight(8);

        fillBar = new Region();
        fillBar.setStyle("-fx-background-color: " + color + "; -fx-background-radius: 4;");
        fillBar.setPrefHeight(8);
        fillBar.setMinHeight(8);
        fillBar.setMaxHeight(8);
        fillBar.setMaxWidth(0);

        StackPane barContainer = new StackPane(trackBar, fillBar);
        barContainer.setAlignment(Pos.CENTER_LEFT);
        StackPane.setAlignment(fillBar, Pos.CENTER_LEFT);

        getChildren().addAll(topRow, barContainer);

        HBox.setHgrow(this, Priority.ALWAYS);
        setMaxWidth(Double.MAX_VALUE);

        // Bind fill width to progress
        progress.addListener((obs, oldVal, newVal) -> {
            double pct = Math.max(0, Math.min(1, newVal.doubleValue()));
            percentLabel.setText(Math.round(pct * 100) + "%");
            fillBar.maxWidthProperty().bind(trackBar.widthProperty().multiply(pct));
            fillBar.prefWidthProperty().bind(trackBar.widthProperty().multiply(pct));
        });
    }

    public void setProgress(double fraction) {
        double target = Math.max(0, Math.min(1, fraction));
        if (animation != null) {
            animation.stop();
        }
        animation = new Timeline(
                new KeyFrame(Duration.millis(500),
                        new KeyValue(progress, target))
        );
        animation.play();
    }

    public void setLabel(String label) {
        nameLabel.setText(label.toUpperCase());
    }
}
