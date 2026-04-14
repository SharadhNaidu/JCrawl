package com.jcrawl.ui;

import com.jcrawl.model.CrawlConfig;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Separator;
import javafx.scene.control.Slider;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.DirectoryChooser;
import java.awt.Desktop;
import java.io.File;
import java.nio.file.Path;

public class SettingsView extends ScrollPane {

    private final CrawlConfig config;

    public SettingsView(CrawlConfig config) {
        this.config = config;

        setFitToWidth(true);
        setHbarPolicy(ScrollBarPolicy.NEVER);
        setVbarPolicy(ScrollBarPolicy.AS_NEEDED);
        getStyleClass().add("settings-scroll");
        setStyle("-fx-background-color: #ffffff;");

        VBox root = new VBox(20);
        root.setPadding(new Insets(24));
        root.getStyleClass().add("content-area");

        // Title
        Label title = new Label("Settings");
        title.getStyleClass().add("section-header");
        title.setStyle("-fx-font-size: 20px; -fx-font-weight: bold;");

        root.getChildren().add(title);

        // Sections
        root.getChildren().add(buildPerformanceSection());
        root.getChildren().add(buildLimitsSection());
        root.getChildren().add(buildBehaviorSection());
        root.getChildren().add(buildFiltersSection());
        root.getChildren().add(buildIdentitySection());
        root.getChildren().add(buildOutputSection());
        root.getChildren().add(buildActionButtons());

        setContent(root);
    }

    // --- Performance ---

    private VBox buildPerformanceSection() {
        VBox section = createSection("Performance");

        // Thread count
        Slider threadSlider = new Slider(1, 50, config.getThreadCount());
        threadSlider.setBlockIncrement(1);
        threadSlider.setMajorTickUnit(10);
        threadSlider.setSnapToTicks(false);
        Label threadVal = new Label(String.valueOf(config.getThreadCount()));
        threadVal.getStyleClass().add("slider-value");
        threadSlider.valueProperty().addListener((obs, o, n) -> {
            int v = n.intValue();
            config.setThreadCount(v);
            threadVal.setText(String.valueOf(v));
        });
        config.threadCountProperty().addListener((obs, o, n) -> {
            threadSlider.setValue(n.intValue());
            threadVal.setText(String.valueOf(n.intValue()));
        });
        section.getChildren().add(settingRow("Thread count", threadSlider, threadVal));

        // Request delay
        Slider delaySlider = new Slider(0, 5000, config.getDelayMs());
        delaySlider.setBlockIncrement(50);
        delaySlider.setMajorTickUnit(500);
        Label delayVal = new Label(config.getDelayMs() + " ms");
        delayVal.getStyleClass().add("slider-value");
        delaySlider.valueProperty().addListener((obs, o, n) -> {
            int v = ((int) (n.doubleValue() / 50)) * 50;
            config.setDelayMs(v);
            delayVal.setText(v + " ms");
        });
        config.delayMsProperty().addListener((obs, o, n) -> {
            delaySlider.setValue(n.intValue());
            delayVal.setText(n.intValue() + " ms");
        });
        section.getChildren().add(settingRow("Request delay", delaySlider, delayVal));

        // Max depth
        TextField depthField = new TextField(String.valueOf(config.getMaxDepth()));
        depthField.setPrefWidth(80);
        depthField.setPromptText("-1");
        depthField.getStyleClass().add("mono");
        Label depthHint = new Label("-1 = unlimited");
        depthHint.getStyleClass().add("text-muted");
        depthHint.setStyle("-fx-font-size: 11px;");
        depthField.textProperty().addListener((obs, o, n) -> {
            try {
                int v = Integer.parseInt(n.trim());
                if (v >= -1) config.setMaxDepth(v);
            } catch (NumberFormatException ignored) {}
        });
        config.maxDepthProperty().addListener((obs, o, n) -> {
            depthField.setText(String.valueOf(n.intValue()));
        });
        HBox depthRow = new HBox(8, depthField, depthHint);
        depthRow.setAlignment(Pos.CENTER_LEFT);
        section.getChildren().add(settingRow("Max crawl depth", depthRow));

        return section;
    }

    // --- Limits ---

    private VBox buildLimitsSection() {
        VBox section = createSection("Limits");

        // Max file size
        Slider fileSizeSlider = new Slider(1, 500, config.getMaxFileSizeMb());
        fileSizeSlider.setBlockIncrement(10);
        Label fileSizeVal = new Label(config.getMaxFileSizeMb() + " MB");
        fileSizeVal.getStyleClass().add("slider-value");
        fileSizeSlider.valueProperty().addListener((obs, o, n) -> {
            int v = n.intValue();
            config.setMaxFileSizeMb(v);
            fileSizeVal.setText(v + " MB");
        });
        config.maxFileSizeMbProperty().addListener((obs, o, n) -> {
            fileSizeSlider.setValue(n.intValue());
            fileSizeVal.setText(n.intValue() + " MB");
        });
        section.getChildren().add(settingRow("Max file size", fileSizeSlider, fileSizeVal));

        // Max total size
        TextField totalSizeField = new TextField(String.valueOf(config.getMaxTotalSizeMb()));
        totalSizeField.setPrefWidth(80);
        totalSizeField.setPromptText("0");
        totalSizeField.getStyleClass().add("mono");
        Label totalHint = new Label("MB (0 = unlimited)");
        totalHint.getStyleClass().add("text-muted");
        totalHint.setStyle("-fx-font-size: 11px;");
        totalSizeField.textProperty().addListener((obs, o, n) -> {
            try {
                int v = Integer.parseInt(n.trim());
                if (v >= 0) config.setMaxTotalSizeMb(v);
            } catch (NumberFormatException ignored) {}
        });
        HBox totalRow = new HBox(8, totalSizeField, totalHint);
        totalRow.setAlignment(Pos.CENTER_LEFT);
        section.getChildren().add(settingRow("Max total size", totalRow));

        // Timeout connect
        Slider connectSlider = new Slider(5, 60, config.getTimeoutConnect());
        connectSlider.setBlockIncrement(5);
        Label connectVal = new Label(config.getTimeoutConnect() + " s");
        connectVal.getStyleClass().add("slider-value");
        connectSlider.valueProperty().addListener((obs, o, n) -> {
            int v = n.intValue();
            config.setTimeoutConnect(v);
            connectVal.setText(v + " s");
        });
        config.timeoutConnectProperty().addListener((obs, o, n) -> {
            connectSlider.setValue(n.intValue());
            connectVal.setText(n.intValue() + " s");
        });
        section.getChildren().add(settingRow("Connect timeout", connectSlider, connectVal));

        // Timeout read
        Slider readSlider = new Slider(5, 120, config.getTimeoutRead());
        readSlider.setBlockIncrement(5);
        Label readVal = new Label(config.getTimeoutRead() + " s");
        readVal.getStyleClass().add("slider-value");
        readSlider.valueProperty().addListener((obs, o, n) -> {
            int v = n.intValue();
            config.setTimeoutRead(v);
            readVal.setText(v + " s");
        });
        config.timeoutReadProperty().addListener((obs, o, n) -> {
            readSlider.setValue(n.intValue());
            readVal.setText(n.intValue() + " s");
        });
        section.getChildren().add(settingRow("Read timeout", readSlider, readVal));

        return section;
    }

    // --- Behavior ---

    private VBox buildBehaviorSection() {
        VBox section = createSection("Behavior");

        section.getChildren().add(toggleRow("Respect robots.txt", config.respectRobotsProperty()));
        section.getChildren().add(toggleRow("Use sitemap discovery", config.useSitemapProperty()));
        section.getChildren().add(toggleRow("Follow redirects", config.followRedirectsProperty()));
        section.getChildren().add(toggleRow("Download external assets", config.downloadExternalProperty()));

        return section;
    }

    // --- Filters ---

    private VBox buildFiltersSection() {
        VBox section = createSection("Filters");

        // Exclude patterns
        Label excludeLabel = new Label("Exclude URL patterns");
        excludeLabel.getStyleClass().add("setting-label");
        excludeLabel.setStyle("-fx-font-size: 13px; -fx-text-fill: #000000;");

        Label excludeHint = new Label("One regex per line");
        excludeHint.getStyleClass().add("text-muted");
        excludeHint.setStyle("-fx-font-size: 11px;");

        TextArea excludeArea = new TextArea();
        excludeArea.setPromptText("e.g.\n\\.pdf$\n/admin/.*");
        excludeArea.setPrefRowCount(4);
        excludeArea.setPrefHeight(100);
        excludeArea.getStyleClass().add("mono");
        excludeArea.textProperty().bindBidirectional(config.excludePatternsTextProperty());

        section.getChildren().addAll(excludeLabel, excludeHint, excludeArea);

        // Include extensions
        Label includeLabel = new Label("Include only extensions");
        includeLabel.getStyleClass().add("setting-label");
        includeLabel.setStyle("-fx-font-size: 13px; -fx-text-fill: #000000; -fx-padding: 12 0 0 0;");

        TextField includeField = new TextField();
        includeField.setPromptText("e.g. html,css,js,png,jpg");
        includeField.textProperty().bindBidirectional(config.includeExtensionsTextProperty());

        Label includeHint = new Label("Comma-separated, empty = all");
        includeHint.getStyleClass().add("text-muted");
        includeHint.setStyle("-fx-font-size: 11px;");

        section.getChildren().addAll(includeLabel, includeField, includeHint);

        return section;
    }

    // --- Identity ---

    private VBox buildIdentitySection() {
        VBox section = createSection("Identity");

        // User-Agent
        TextField uaField = new TextField();
        uaField.setPromptText("Leave empty to rotate agents");
        uaField.textProperty().bindBidirectional(config.userAgentProperty());
        section.getChildren().add(settingRow("Custom User-Agent", uaField));

        // Accept-Language
        TextField langField = new TextField();
        langField.setPromptText("en-US,en;q=0.9");
        langField.textProperty().bindBidirectional(config.acceptLanguageProperty());
        section.getChildren().add(settingRow("Accept-Language", langField));

        return section;
    }

    // --- Output ---

    private VBox buildOutputSection() {
        VBox section = createSection("Output");

        TextField dirField = new TextField();
        dirField.textProperty().bindBidirectional(config.outputDirProperty());
        HBox.setHgrow(dirField, Priority.ALWAYS);

        Button browseBtn = new Button("Browse...");
        browseBtn.setOnAction(e -> {
            DirectoryChooser chooser = new DirectoryChooser();
            chooser.setTitle("Select Output Directory");
            String current = config.getOutputDir();
            if (current != null && !current.isBlank()) {
                File dir = new File(current);
                if (dir.isDirectory()) chooser.setInitialDirectory(dir);
            }
            File selected = chooser.showDialog(getScene().getWindow());
            if (selected != null) config.setOutputDir(selected.getAbsolutePath());
        });

        Button openBtn = new Button("Open folder");
        openBtn.setOnAction(e -> {
            try {
                File dir = new File(config.getOutputDir());
                if (dir.isDirectory() && Desktop.isDesktopSupported()) {
                    Desktop.getDesktop().open(dir);
                }
            } catch (Exception ignored) {}
        });

        HBox dirRow = new HBox(8, dirField, browseBtn, openBtn);
        dirRow.setAlignment(Pos.CENTER_LEFT);
        section.getChildren().add(settingRow("Output directory", dirRow));

        return section;
    }

    // --- Action buttons ---

    private HBox buildActionButtons() {
        Button resetBtn = new Button("Reset to defaults");
        resetBtn.setOnAction(e -> config.loadDefaults());

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        HBox row = new HBox(12, resetBtn, spacer);
        row.setAlignment(Pos.CENTER_LEFT);
        row.setPadding(new Insets(12, 0, 0, 0));
        return row;
    }

    // --- Helpers ---

    private VBox createSection(String title) {
        VBox section = new VBox(12);
        section.getStyleClass().add("settings-section");

        Label header = new Label(title);
        header.getStyleClass().add("settings-section-header");

        Separator sep = new Separator();

        section.getChildren().addAll(header, sep);
        return section;
    }

    private HBox settingRow(String label, javafx.scene.Node control) {
        Label lbl = new Label(label);
        lbl.getStyleClass().add("setting-label");
        lbl.setMinWidth(200);
        lbl.setMaxWidth(200);

        HBox row = new HBox(16, lbl, control);
        row.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(control, Priority.ALWAYS);
        return row;
    }

    private HBox settingRow(String label, Slider slider, Label valueLabel) {
        Label lbl = new Label(label);
        lbl.getStyleClass().add("setting-label");
        lbl.setMinWidth(200);
        lbl.setMaxWidth(200);

        valueLabel.setMinWidth(70);
        valueLabel.setAlignment(Pos.CENTER_RIGHT);

        HBox row = new HBox(16, lbl, slider, valueLabel);
        row.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(slider, Priority.ALWAYS);
        return row;
    }

    private HBox toggleRow(String label, javafx.beans.property.SimpleBooleanProperty property) {
        Label lbl = new Label(label);
        lbl.getStyleClass().add("setting-label");
        lbl.setMinWidth(200);
        lbl.setMaxWidth(200);

        CheckBox toggle = new CheckBox();
        toggle.getStyleClass().add("toggle-switch");
        toggle.selectedProperty().bindBidirectional(property);

        Label stateLabel = new Label(property.get() ? "ON" : "OFF");
        stateLabel.getStyleClass().add("text-muted");
        stateLabel.setStyle("-fx-font-size: 11px;");
        toggle.selectedProperty().addListener((obs, o, n) -> {
            stateLabel.setText(n ? "ON" : "OFF");
        });

        HBox row = new HBox(16, lbl, toggle, stateLabel);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }
}
