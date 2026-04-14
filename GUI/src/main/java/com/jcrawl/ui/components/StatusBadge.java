package com.jcrawl.ui.components;

import com.jcrawl.model.CrawlStatus;
import javafx.animation.Animation;
import javafx.animation.FadeTransition;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.shape.Circle;
import javafx.util.Duration;

public class StatusBadge extends HBox {

    private final Circle dot;
    private final Label statusLabel;
    private FadeTransition pulseAnimation;

    public StatusBadge() {
        getStyleClass().add("status-badge");
        setAlignment(Pos.CENTER_LEFT);
        setSpacing(8);

        dot = new Circle(4);
        statusLabel = new Label();
        statusLabel.setStyle("-fx-font-size: 12px; -fx-font-weight: bold;");

        getChildren().addAll(dot, statusLabel);

        setStatus(CrawlStatus.IDLE);
    }

    public void setStatus(CrawlStatus status) {
        // Stop any existing pulse
        if (pulseAnimation != null) {
            pulseAnimation.stop();
            dot.setOpacity(1.0);
        }

        // Clear old style classes
        getStyleClass().removeAll("idle", "crawling", "paused", "done", "error");

        switch (status) {
            case IDLE:
                dot.setStyle("-fx-fill: #000000;");
                statusLabel.setText("Ready");
                statusLabel.setStyle("-fx-font-size: 12px; -fx-font-weight: bold; -fx-text-fill: #000000;");
                getStyleClass().add("idle");
                break;
            case CRAWLING:
                dot.setStyle("-fx-fill: #000000;");
                statusLabel.setText("Crawling");
                statusLabel.setStyle("-fx-font-size: 12px; -fx-font-weight: bold; -fx-text-fill: #000000;");
                getStyleClass().add("crawling");
                startPulse();
                break;
            case PAUSED:
                dot.setStyle("-fx-fill: #000000;");
                statusLabel.setText("Paused");
                statusLabel.setStyle("-fx-font-size: 12px; -fx-font-weight: bold; -fx-text-fill: #000000;");
                getStyleClass().add("paused");
                break;
            case COMPLETED:
                dot.setStyle("-fx-fill: #000000;");
                statusLabel.setText("Completed");
                statusLabel.setStyle("-fx-font-size: 12px; -fx-font-weight: bold; -fx-text-fill: #000000;");
                getStyleClass().add("done");
                break;
            case ERROR:
                dot.setStyle("-fx-fill: #000000;");
                statusLabel.setText("Error");
                statusLabel.setStyle("-fx-font-size: 12px; -fx-font-weight: bold; -fx-text-fill: #000000;");
                getStyleClass().add("error");
                break;
        }
    }

    private void startPulse() {
        pulseAnimation = new FadeTransition(Duration.millis(750), dot);
        pulseAnimation.setFromValue(1.0);
        pulseAnimation.setToValue(0.4);
        pulseAnimation.setAutoReverse(true);
        pulseAnimation.setCycleCount(Animation.INDEFINITE);
        pulseAnimation.play();
    }
}
