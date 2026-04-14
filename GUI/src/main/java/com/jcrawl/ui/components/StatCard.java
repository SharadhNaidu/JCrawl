package com.jcrawl.ui.components;

import javafx.animation.ScaleTransition;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

public class StatCard extends VBox {

    private final Label valueLabel;
    private final Label suffixLabel;
    private final ScaleTransition pulse;

    public StatCard(String label, String initialValue, String color) {
        getStyleClass().add("stat-card");
        setSpacing(6);
        setPadding(new Insets(12, 16, 12, 16));
        setAlignment(Pos.CENTER_LEFT);

        Label titleLabel = new Label(label.toUpperCase());
        titleLabel.getStyleClass().addAll("stat-label");

        HBox valueRow = new HBox(2);
        valueRow.setAlignment(Pos.BASELINE_LEFT);

        valueLabel = new Label(initialValue);
        valueLabel.getStyleClass().add("stat-value");
        valueLabel.setStyle("-fx-text-fill: " + color + ";");

        suffixLabel = new Label();
        suffixLabel.getStyleClass().add("text-muted");
        suffixLabel.setStyle("-fx-font-size: 13px;");

        valueRow.getChildren().addAll(valueLabel, suffixLabel);

        getChildren().addAll(titleLabel, valueRow);

        HBox.setHgrow(this, Priority.ALWAYS);
        setMaxWidth(Double.MAX_VALUE);

        // Pulse animation
        pulse = new ScaleTransition(Duration.millis(150), this);
        pulse.setFromX(1.0);
        pulse.setFromY(1.0);
        pulse.setToX(1.05);
        pulse.setToY(1.05);
        pulse.setAutoReverse(true);
        pulse.setCycleCount(2);
    }

    public void updateValue(String value) {
        String old = valueLabel.getText();
        valueLabel.setText(value);
        if (!old.equals(value)) {
            pulseAnimation();
        }
    }

    public void updateValue(String value, String suffix) {
        String old = valueLabel.getText();
        valueLabel.setText(value);
        suffixLabel.setText(suffix);
        if (!old.equals(value)) {
            pulseAnimation();
        }
    }

    public void pulseAnimation() {
        pulse.stop();
        pulse.playFromStart();
    }
}
