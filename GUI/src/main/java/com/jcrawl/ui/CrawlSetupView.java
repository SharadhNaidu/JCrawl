package com.jcrawl.ui;

import com.jcrawl.model.CrawlConfig;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Slider;
import javafx.scene.control.TextField;
import javafx.scene.input.Clipboard;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Circle;
import javafx.stage.DirectoryChooser;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.prefs.Preferences;

public class CrawlSetupView extends StackPane {

    private static final int MAX_RECENT = 5;
    private static final String PREFS_KEY = "jcrawl.recent.urls";

    private final CrawlConfig config;
    private final TextField urlField;
    private final Label validationIcon;
    private final Label validationMsg;
    private final VBox recentList;
    private Consumer<String> onStartCrawl;

    public CrawlSetupView(CrawlConfig config) {
        this.config = config;
        getStyleClass().add("content-area");
        setAlignment(Pos.CENTER);

        // Center card
        VBox card = new VBox(20);
        card.getStyleClass().add("setup-card");
        card.setMaxWidth(600);
        card.setPadding(new Insets(40, 36, 36, 36));
        card.setAlignment(Pos.CENTER);

        // Logo / title
        Label logo = new Label("JCrawl");
        logo.setStyle("-fx-font-size: 36px; -fx-font-weight: bold; -fx-text-fill: #000000;");

        Label subtitle = new Label("Powerful web scraper");
        subtitle.getStyleClass().add("text-secondary");
        subtitle.setStyle("-fx-font-size: 14px;");

        // URL input with validation
        Label urlLabel = new Label("Target URL");
        urlLabel.getStyleClass().add("section-header");
        urlLabel.setStyle("-fx-font-size: 13px; -fx-padding: 8 0 0 0;");

        urlField = new TextField();
        urlField.setPromptText("https://example.com");
        urlField.getStyleClass().addAll("mono", "setup-url-input");
        urlField.textProperty().bindBidirectional(config.targetUrlProperty());
        HBox.setHgrow(urlField, Priority.ALWAYS);

        Button pasteBtn = new Button("\u2398");
        pasteBtn.getStyleClass().add("icon-btn");
        pasteBtn.setOnAction(e -> {
            Clipboard clip = Clipboard.getSystemClipboard();
            if (clip.hasString()) {
                urlField.setText(clip.getString());
                urlField.positionCaret(urlField.getText().length());
            }
        });

        validationIcon = new Label();
        validationIcon.setMinWidth(18);
        validationMsg = new Label();
        validationMsg.getStyleClass().add("validation-msg");
        validationMsg.setStyle("-fx-font-size: 11px;");

        urlField.textProperty().addListener((obs, o, n) -> validateUrl(n));
        validateUrl(urlField.getText());

        HBox urlRow = new HBox(8, urlField, pasteBtn);
        urlRow.setAlignment(Pos.CENTER_LEFT);

        HBox validRow = new HBox(6, validationIcon, validationMsg);
        validRow.setAlignment(Pos.CENTER_LEFT);
        validRow.setPadding(new Insets(2, 0, 0, 0));

        // Quick settings
        Label quickLabel = new Label("Quick Settings");
        quickLabel.getStyleClass().add("section-header");
        quickLabel.setStyle("-fx-font-size: 13px; -fx-padding: 4 0 0 0;");

        // Thread count
        Label threadLabel = new Label("Threads");
        threadLabel.getStyleClass().add("text-secondary");
        threadLabel.setMinWidth(80);

        Slider threadSlider = new Slider(1, 50, config.getThreadCount());
        threadSlider.setBlockIncrement(1);
        HBox.setHgrow(threadSlider, Priority.ALWAYS);

        Label threadVal = new Label(String.valueOf(config.getThreadCount()));
        threadVal.getStyleClass().add("slider-value");
        threadVal.setMinWidth(30);
        threadSlider.valueProperty().addListener((obs, o, n) -> {
            int v = n.intValue();
            config.setThreadCount(v);
            threadVal.setText(String.valueOf(v));
        });

        HBox threadRow = new HBox(12, threadLabel, threadSlider, threadVal);
        threadRow.setAlignment(Pos.CENTER_LEFT);

        // Output dir
        Label dirLabel = new Label("Output");
        dirLabel.getStyleClass().add("text-secondary");
        dirLabel.setMinWidth(80);

        TextField dirField = new TextField();
        dirField.textProperty().bindBidirectional(config.outputDirProperty());
        HBox.setHgrow(dirField, Priority.ALWAYS);

        Button browseBtn = new Button("...");
        browseBtn.setOnAction(e -> {
            DirectoryChooser chooser = new DirectoryChooser();
            chooser.setTitle("Select Output Directory");
            File selected = chooser.showDialog(getScene().getWindow());
            if (selected != null) config.setOutputDir(selected.getAbsolutePath());
        });

        HBox dirRow = new HBox(12, dirLabel, dirField, browseBtn);
        dirRow.setAlignment(Pos.CENTER_LEFT);

        // Start button
        Button startBtn = new Button("\u25B6  Start Crawl");
        startBtn.getStyleClass().addAll("primary", "setup-start-btn");
        startBtn.setMaxWidth(Double.MAX_VALUE);
        startBtn.setOnAction(e -> {
            String url = urlField.getText().trim();
            if (isValidUrl(url)) {
                saveRecentUrl(url);
                if (onStartCrawl != null) onStartCrawl.accept(url);
            }
        });

        // Recent URLs
        Label recentLabel = new Label("Recent");
        recentLabel.getStyleClass().add("text-muted");
        recentLabel.setStyle("-fx-font-size: 12px; -fx-padding: 8 0 0 0;");

        recentList = new VBox(4);
        loadRecentUrls();

        card.getChildren().addAll(
                logo, subtitle,
                urlLabel, urlRow, validRow,
                quickLabel, threadRow, dirRow,
                startBtn,
                recentLabel, recentList
        );

        getChildren().add(card);
    }

    public void setOnStartCrawl(Consumer<String> handler) {
        this.onStartCrawl = handler;
    }

    // --- URL validation ---

    private void validateUrl(String url) {
        if (url == null || url.isBlank()) {
            validationIcon.setText("");
            validationMsg.setText("");
            return;
        }
        if (isValidUrl(url)) {
            validationIcon.setText("\u2713");
            validationIcon.setStyle("-fx-text-fill: #000000; -fx-font-size: 14px;");
            validationMsg.setText("Valid URL");
            validationMsg.setStyle("-fx-font-size: 11px; -fx-text-fill: #000000;");
        } else {
            validationIcon.setText("\u2717");
            validationIcon.setStyle("-fx-text-fill: #000000; -fx-font-size: 14px;");
            validationMsg.setText("Must start with http:// or https://");
            validationMsg.setStyle("-fx-font-size: 11px; -fx-text-fill: #000000;");
        }
    }

    private boolean isValidUrl(String url) {
        if (url == null || url.isBlank()) return false;
        return (url.startsWith("http://") || url.startsWith("https://")) && url.length() > 10;
    }

    // --- Recent URLs ---

    private void loadRecentUrls() {
        recentList.getChildren().clear();
        List<String> urls = getRecentUrls();
        if (urls.isEmpty()) {
            Label empty = new Label("No recent URLs");
            empty.getStyleClass().add("text-muted");
            empty.setStyle("-fx-font-size: 11px;");
            recentList.getChildren().add(empty);
            return;
        }
        for (String url : urls) {
            Label item = new Label(url);
            item.getStyleClass().addAll("mono", "recent-url-item");
            item.setOnMouseClicked(e -> {
                urlField.setText(url);
                config.setTargetUrl(url);
            });
            recentList.getChildren().add(item);
        }
    }

    private List<String> getRecentUrls() {
        try {
            Preferences prefs = Preferences.userNodeForPackage(CrawlSetupView.class);
            String raw = prefs.get(PREFS_KEY, "");
            if (raw.isBlank()) return List.of();
            List<String> list = new ArrayList<>();
            for (String s : raw.split("\n")) {
                if (!s.isBlank()) list.add(s.trim());
            }
            return list;
        } catch (Exception e) {
            return List.of();
        }
    }

    private void saveRecentUrl(String url) {
        try {
            List<String> urls = new ArrayList<>(getRecentUrls());
            urls.remove(url);
            urls.add(0, url);
            while (urls.size() > MAX_RECENT) urls.remove(urls.size() - 1);
            Preferences prefs = Preferences.userNodeForPackage(CrawlSetupView.class);
            prefs.put(PREFS_KEY, String.join("\n", urls));
            prefs.flush();
            loadRecentUrls();
        } catch (Exception ignored) {}
    }
}
