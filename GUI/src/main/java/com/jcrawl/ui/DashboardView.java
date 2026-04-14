package com.jcrawl.ui;

import com.jcrawl.engine.CrawlEngine;
import com.jcrawl.engine.CrawlEngine.CrawlListener;
import com.jcrawl.model.CrawlConfig;
import com.jcrawl.model.CrawlStats;
import com.jcrawl.model.CrawlStatus;
import com.jcrawl.model.LogEntry;
import com.jcrawl.model.LogEntry.LogLevel;
import com.jcrawl.ui.components.CrawlProgressBar;
import com.jcrawl.ui.components.StatCard;
import com.jcrawl.ui.components.StatusBadge;
import javafx.application.Platform;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Timer;
import java.util.TimerTask;

public class DashboardView extends VBox implements CrawlListener {

    private static final int MAX_LOG_ENTRIES = 15;
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");

    // URL bar
    private TextField urlField;
    private Button startBtn;
    private Button pauseBtn;
    private Button stopBtn;

    // Stat cards
    private StatCard pagesCard;
    private StatCard assetsCard;
    private StatCard dataCard;
    private StatCard speedCard;

    // Progress bars
    private CrawlProgressBar pagesProgress;
    private CrawlProgressBar assetsProgress;

    // Status bar
    private StatusBadge statusBadge;
    private Label threadsLabel;
    private Label queueLabel;
    private Label errorsLabel;
    private Label elapsedLabel;

    // Mini log
    private VBox logContainer;

    // Engine
    private CrawlEngine engine;
    private CrawlConfig config;
    private ObservableList<LogEntry> sharedLogEntries;
    private SiteMapView siteMapView;
    private Runnable onCrawlStarted;
    private Runnable onCrawlCompleted;
    private Timer statsTimer;

    public DashboardView() {
        setSpacing(16);
        setPadding(new Insets(24));
        getStyleClass().add("content-area");

        HBox urlBar = buildUrlBar();
        HBox statsRow = buildStatsRow();
        HBox progressRow = buildProgressRow();
        HBox statusBar = buildStatusBar();
        VBox logSection = buildLogSection();
        VBox.setVgrow(logSection, Priority.ALWAYS);

        getChildren().addAll(urlBar, statsRow, progressRow, statusBar, logSection);
    }

    // --- Wiring methods ---

    public void setConfig(CrawlConfig config) {
        this.config = config;
    }

    public void setSharedLogEntries(ObservableList<LogEntry> entries) {
        this.sharedLogEntries = entries;
    }

    public void setSiteMapView(SiteMapView siteMapView) {
        this.siteMapView = siteMapView;
    }

    public void setOnCrawlStarted(Runnable handler) {
        this.onCrawlStarted = handler;
    }

    public void setOnCrawlCompleted(Runnable handler) {
        this.onCrawlCompleted = handler;
    }

    // --- Section builders ---

    private HBox buildUrlBar() {
        HBox bar = new HBox(10);
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.setPadding(new Insets(0, 0, 4, 0));

        urlField = new TextField();
        urlField.setPromptText("Enter URL to scrape...");
        urlField.getStyleClass().addAll("mono", "url-input");
        urlField.setStyle("-fx-font-size: 14px;");
        HBox.setHgrow(urlField, Priority.ALWAYS);

        startBtn = new Button("\u25B6  Start Crawl");
        startBtn.getStyleClass().addAll("primary", "btn-start");
        startBtn.setOnAction(e -> onStart());

        pauseBtn = new Button("\u23F8  Pause");
        pauseBtn.getStyleClass().add("btn-pause");
        pauseBtn.setDisable(true);
        pauseBtn.setOnAction(e -> onPause());

        stopBtn = new Button("\u23F9  Stop");
        stopBtn.getStyleClass().addAll("danger", "btn-stop");
        stopBtn.setDisable(true);
        stopBtn.setOnAction(e -> onStop());

        bar.getChildren().addAll(urlField, startBtn, pauseBtn, stopBtn);
        return bar;
    }

    private HBox buildStatsRow() {
        pagesCard = new StatCard("Pages Downloaded", "0", "#000000");
        assetsCard = new StatCard("Assets Downloaded", "0", "#000000");
        dataCard = new StatCard("Total Data", "0 B", "#000000");
        speedCard = new StatCard("Speed", "0 B/s", "#000000");

        pagesCard.updateValue("0", " / 0");
        assetsCard.updateValue("0", " / 0");

        HBox row = new HBox(12, pagesCard, assetsCard, dataCard, speedCard);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    private HBox buildProgressRow() {
        pagesProgress = new CrawlProgressBar("Pages", "#000000");
        assetsProgress = new CrawlProgressBar("Assets", "#000000");

        HBox row = new HBox(16, pagesProgress, assetsProgress);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    private HBox buildStatusBar() {
        statusBadge = new StatusBadge();

        threadsLabel = makeStatusLabel("Threads: 0");
        queueLabel = makeStatusLabel("Queue: 0");
        errorsLabel = makeStatusLabel("Errors: 0");
        elapsedLabel = makeStatusLabel("Elapsed: 00:00:00");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        HBox bar = new HBox(20, statusBadge, threadsLabel, queueLabel, errorsLabel, spacer, elapsedLabel);
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.setPadding(new Insets(4, 0, 4, 0));
        return bar;
    }

    private VBox buildLogSection() {
        VBox section = new VBox(8);
        section.getStyleClass().add("card");
        section.setPadding(new Insets(12, 16, 12, 16));

        HBox header = new HBox();
        header.setAlignment(Pos.CENTER_LEFT);

        Label title = new Label("Live Activity");
        title.setStyle("-fx-font-size: 13px; -fx-font-weight: bold; -fx-text-fill: #000000;");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Label subtitle = new Label("Showing latest");
        subtitle.getStyleClass().add("text-muted");
        subtitle.setStyle("-fx-font-size: 11px;");

        header.getChildren().addAll(title, spacer, subtitle);

        logContainer = new VBox(2);
        logContainer.setPadding(new Insets(4, 0, 0, 0));

        ScrollPane scroll = new ScrollPane(logContainer);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        scroll.setStyle("-fx-background-color: transparent;");
        VBox.setVgrow(scroll, Priority.ALWAYS);

        section.getChildren().addAll(header, scroll);
        VBox.setVgrow(section, Priority.ALWAYS);
        return section;
    }

    // --- Public API ---

    public void updateStats(CrawlStats stats) {
        long pd = stats.pagesDownloaded.get();
        long pf = stats.pagesFound.get();
        long ad = stats.assetsDownloaded.get();
        long af = stats.assetsFound.get();

        pagesCard.updateValue(String.valueOf(pd), " / " + pf);
        assetsCard.updateValue(String.valueOf(ad), " / " + af);
        dataCard.updateValue(stats.formatTotalSize());
        speedCard.updateValue(stats.formatSpeed());

        double pagePct = pf > 0 ? (double) pd / pf : 0;
        double assetPct = af > 0 ? (double) ad / af : 0;
        pagesProgress.setProgress(pagePct);
        assetsProgress.setProgress(assetPct);

        threadsLabel.setText("Threads: " + stats.activeThreads.get());
        queueLabel.setText("Queue: " + stats.queueSize.get());
        errorsLabel.setText("Errors: " + stats.errorCount.get());
        elapsedLabel.setText("Elapsed: " + stats.getElapsedTime());
    }

    public void addLogEntry(LogEntry entry) {
        HBox row = buildLogRow(entry);
        logContainer.getChildren().add(0, row);
        while (logContainer.getChildren().size() > MAX_LOG_ENTRIES) {
            logContainer.getChildren().remove(logContainer.getChildren().size() - 1);
        }
    }

    public void setStatus(CrawlStatus status) {
        statusBadge.setStatus(status);
    }

    public TextField getUrlField() { return urlField; }
    public Button getStartBtn() { return startBtn; }
    public Button getPauseBtn() { return pauseBtn; }
    public Button getStopBtn() { return stopBtn; }

    // --- Button handlers ---

    private void onStart() {
        String url = urlField.getText().trim();
        if (url.isEmpty() || config == null) return;

        config.setTargetUrl(url);
        try {
            config.validate();
        } catch (IllegalArgumentException ex) {
            addLogEntry(new LogEntry(LogLevel.ERROR, ex.getMessage(), null, 0));
            return;
        }

        // Clear previous state
        logContainer.getChildren().clear();
        if (siteMapView != null) {
            Platform.runLater(() -> siteMapView.clear());
        }

        // Create and wire engine
        engine = new CrawlEngine(config);
        engine.setListener(this);

        startBtn.setDisable(true);
        pauseBtn.setDisable(false);
        stopBtn.setDisable(false);
        urlField.setDisable(true);

        if (onCrawlStarted != null) onCrawlStarted.run();

        // Start periodic stats update timer
        statsTimer = new Timer("stats-updater", true);
        statsTimer.scheduleAtFixedRate(new TimerTask() {
            @Override
            public void run() {
                CrawlStats s = engine.getStats();
                Platform.runLater(() -> updateStats(s));
            }
        }, 500, 500);

        engine.start();
    }

    private void onPause() {
        if (engine == null) return;
        if (pauseBtn.getText().contains("Pause")) {
            engine.pause();
            pauseBtn.setText("\u25B6  Resume");
        } else {
            engine.resume();
            pauseBtn.setText("\u23F8  Pause");
        }
    }

    private void onStop() {
        if (engine == null) return;
        stopStatsTimer();
        engine.stop();
    }

    private void resetButtons() {
        startBtn.setDisable(false);
        pauseBtn.setDisable(true);
        stopBtn.setDisable(true);
        urlField.setDisable(false);
        pauseBtn.setText("\u23F8  Pause");
    }

    private void stopStatsTimer() {
        if (statsTimer != null) {
            statsTimer.cancel();
            statsTimer = null;
        }
    }

    // --- CrawlListener implementation ---

    @Override
    public void onPageDownloaded(String url, int statusCode, long bytes, String contentType, long durationMs) {
        LogEntry entry = new LogEntry(LocalDateTime.now(), LogLevel.SUCCESS,
                statusCode + " OK", url, bytes, statusCode, durationMs, contentType);
        Platform.runLater(() -> {
            addLogEntry(entry);
            if (sharedLogEntries != null) sharedLogEntries.add(entry);
            if (siteMapView != null) siteMapView.addUrl(url, contentType, bytes);
        });
    }

    @Override
    public void onAssetDownloaded(String url, int statusCode, long bytes, String contentType, long durationMs) {
        LogEntry entry = new LogEntry(LocalDateTime.now(), LogLevel.SUCCESS,
                statusCode + " OK", url, bytes, statusCode, durationMs, contentType);
        Platform.runLater(() -> {
            addLogEntry(entry);
            if (sharedLogEntries != null) sharedLogEntries.add(entry);
            if (siteMapView != null) siteMapView.addUrl(url, contentType, bytes);
        });
    }

    @Override
    public void onError(String url, String message, int statusCode) {
        LogEntry entry = new LogEntry(LocalDateTime.now(), LogLevel.ERROR,
                message, url, 0, statusCode, 0, null);
        Platform.runLater(() -> {
            addLogEntry(entry);
            if (sharedLogEntries != null) sharedLogEntries.add(entry);
        });
    }

    @Override
    public void onRedirect(String fromUrl, String toUrl, int statusCode) {
        LogEntry entry = new LogEntry(LocalDateTime.now(), LogLevel.REDIRECT,
                statusCode + " -> " + toUrl, fromUrl, 0, statusCode, 0, null);
        Platform.runLater(() -> {
            addLogEntry(entry);
            if (sharedLogEntries != null) sharedLogEntries.add(entry);
        });
    }

    @Override
    public void onRetry(String url, int attempt) {
        LogEntry entry = new LogEntry(LocalDateTime.now(), LogLevel.RETRY,
                "Retry #" + attempt, url, 0, 0, 0, null);
        Platform.runLater(() -> {
            addLogEntry(entry);
            if (sharedLogEntries != null) sharedLogEntries.add(entry);
        });
    }

    @Override
    public void onStatsUpdated(CrawlStats stats) {
        // Handled by the timer for smoother updates
    }

    @Override
    public void onStatusChanged(CrawlStatus status) {
        Platform.runLater(() -> setStatus(status));
    }

    @Override
    public void onComplete(CrawlStats stats) {
        Platform.runLater(() -> {
            stopStatsTimer();
            updateStats(stats);
            setStatus(CrawlStatus.COMPLETED);
            resetButtons();
            if (onCrawlCompleted != null) onCrawlCompleted.run();
        });
    }

    // --- Log row builder ---

    private HBox buildLogRow(LogEntry entry) {
        HBox row = new HBox(10);
        row.setAlignment(Pos.CENTER_LEFT);
        row.setPadding(new Insets(3, 0, 3, 0));
        row.setStyle("-fx-border-color: transparent transparent #000000 transparent; -fx-border-width: 0 0 1 0;");

        String time = entry.getTimestamp().format(TIME_FMT);
        Label timeLabel = new Label(time);
        timeLabel.getStyleClass().addAll("mono", "text-muted");
        timeLabel.setStyle("-fx-font-size: 11px;");
        timeLabel.setMinWidth(60);

        Label icon = new Label(getLogIcon(entry.getLevel()));
        icon.setStyle("-fx-font-size: 12px; -fx-text-fill: " + getLogColor(entry.getLevel()) + ";");
        icon.setMinWidth(18);

        String url = entry.getUrl() != null ? truncate(entry.getUrl(), 55) : "";
        Label urlLabel = new Label(url);
        urlLabel.getStyleClass().add("mono");
        urlLabel.setStyle("-fx-font-size: 11px; -fx-text-fill: #000000;");
        HBox.setHgrow(urlLabel, Priority.ALWAYS);
        urlLabel.setMaxWidth(Double.MAX_VALUE);

        String info = entry.getBytes() > 0 ? formatBytes(entry.getBytes()) : entry.getMessage();
        Label infoLabel = new Label(info != null ? info : "");
        infoLabel.getStyleClass().add("text-muted");
        infoLabel.setStyle("-fx-font-size: 11px;");
        infoLabel.setMinWidth(70);
        infoLabel.setAlignment(Pos.CENTER_RIGHT);

        row.getChildren().addAll(timeLabel, icon, urlLabel, infoLabel);
        return row;
    }

    // --- Helpers ---

    private Label makeStatusLabel(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("text-secondary");
        label.setStyle("-fx-font-size: 12px;");
        return label;
    }

    private static String getLogIcon(LogLevel level) {
        switch (level) {
            case SUCCESS:  return "\u2713";
            case ERROR:    return "\u2717";
            case REDIRECT: return "\u2192";
            case RETRY:    return "\u21BB";
            case WARNING:  return "\u26A0";
            case INFO:     return "\u2022";
            default:       return "\u2022";
        }
    }

    private static String getLogColor(LogLevel level) {
        switch (level) {
            case SUCCESS:  return "#000000";
            case ERROR:    return "#000000";
            case REDIRECT: return "#000000";
            case RETRY:    return "#000000";
            case WARNING:  return "#000000";
            case INFO:     return "#000000";
            default:       return "#000000";
        }
    }

    private static String truncate(String s, int max) {
        if (s == null || s.length() <= max) return s;
        int keep = max - 3;
        int head = keep / 2;
        int tail = keep - head;
        return s.substring(0, head) + "..." + s.substring(s.length() - tail);
    }

    private static String formatBytes(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format("%.1f KB", bytes / 1024.0);
        return String.format("%.1f MB", bytes / (1024.0 * 1024));
    }
}
