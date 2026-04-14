package com.jcrawl.model;

import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableSet;
import java.util.LinkedHashSet;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

public class CrawlConfig {

    private final SimpleStringProperty targetUrl = new SimpleStringProperty("");
    private final SimpleIntegerProperty threadCount = new SimpleIntegerProperty(10);
    private final SimpleIntegerProperty delayMs = new SimpleIntegerProperty(100);
    private final SimpleIntegerProperty maxDepth = new SimpleIntegerProperty(-1);
    private final SimpleStringProperty outputDir = new SimpleStringProperty(defaultOutputDir());
    private final SimpleIntegerProperty maxFileSizeMb = new SimpleIntegerProperty(100);
    private final SimpleIntegerProperty maxTotalSizeMb = new SimpleIntegerProperty(0);
    private final SimpleIntegerProperty timeoutConnect = new SimpleIntegerProperty(15);
    private final SimpleIntegerProperty timeoutRead = new SimpleIntegerProperty(30);
    private final SimpleBooleanProperty respectRobots = new SimpleBooleanProperty(true);
    private final SimpleBooleanProperty useSitemap = new SimpleBooleanProperty(true);
    private final SimpleBooleanProperty followRedirects = new SimpleBooleanProperty(true);
    private final SimpleBooleanProperty downloadExternal = new SimpleBooleanProperty(false);
    private final SimpleStringProperty userAgent = new SimpleStringProperty("");
    private final SimpleStringProperty acceptLanguage = new SimpleStringProperty("en-US,en;q=0.9");
    private final SimpleStringProperty excludePatternsText = new SimpleStringProperty("");
    private final SimpleStringProperty includeExtensionsText = new SimpleStringProperty("");
    private final ObservableSet<String> excludePatterns = FXCollections.observableSet(new LinkedHashSet<>());
    private final ObservableSet<String> includeExtensions = FXCollections.observableSet(new LinkedHashSet<>());

    public CrawlConfig() {
        loadDefaults();
    }

    public void loadDefaults() {
        targetUrl.set("");
        threadCount.set(10);
        delayMs.set(100);
        maxDepth.set(-1);
        outputDir.set(defaultOutputDir());
        maxFileSizeMb.set(100);
        maxTotalSizeMb.set(0);
        timeoutConnect.set(15);
        timeoutRead.set(30);
        respectRobots.set(true);
        useSitemap.set(true);
        followRedirects.set(true);
        downloadExternal.set(false);
        userAgent.set("");
        acceptLanguage.set("en-US,en;q=0.9");
        excludePatternsText.set("");
        includeExtensionsText.set("");
        excludePatterns.clear();
        includeExtensions.clear();
    }

    public void validate() {
        String url = targetUrl.get();
        if (url == null || url.isBlank()) {
            throw new IllegalArgumentException("Target URL is required");
        }
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            throw new IllegalArgumentException("Target URL must start with http:// or https://");
        }
        if (threadCount.get() < 1 || threadCount.get() > 100) {
            throw new IllegalArgumentException("Thread count must be between 1 and 100");
        }
        if (delayMs.get() < 0) {
            throw new IllegalArgumentException("Delay must be non-negative");
        }
        if (maxDepth.get() < -1) {
            throw new IllegalArgumentException("Max depth must be -1 (unlimited) or a positive number");
        }
        String dir = outputDir.get();
        if (dir == null || dir.isBlank()) {
            throw new IllegalArgumentException("Output directory is required");
        }
        if (maxFileSizeMb.get() < 1) {
            throw new IllegalArgumentException("Max file size must be at least 1 MB");
        }
    }

    // --- Property accessors ---

    public SimpleStringProperty targetUrlProperty() { return targetUrl; }
    public String getTargetUrl() { return targetUrl.get(); }
    public void setTargetUrl(String value) { targetUrl.set(value); }

    public SimpleIntegerProperty threadCountProperty() { return threadCount; }
    public int getThreadCount() { return threadCount.get(); }
    public void setThreadCount(int value) { threadCount.set(value); }

    public SimpleIntegerProperty delayMsProperty() { return delayMs; }
    public int getDelayMs() { return delayMs.get(); }
    public void setDelayMs(int value) { delayMs.set(value); }

    public SimpleIntegerProperty maxDepthProperty() { return maxDepth; }
    public int getMaxDepth() { return maxDepth.get(); }
    public void setMaxDepth(int value) { maxDepth.set(value); }

    public SimpleStringProperty outputDirProperty() { return outputDir; }
    public String getOutputDir() { return outputDir.get(); }
    public void setOutputDir(String value) { outputDir.set(value); }

    public SimpleIntegerProperty maxFileSizeMbProperty() { return maxFileSizeMb; }
    public int getMaxFileSizeMb() { return maxFileSizeMb.get(); }
    public void setMaxFileSizeMb(int value) { maxFileSizeMb.set(value); }

    public SimpleBooleanProperty respectRobotsProperty() { return respectRobots; }
    public boolean isRespectRobots() { return respectRobots.get(); }
    public void setRespectRobots(boolean value) { respectRobots.set(value); }

    public SimpleBooleanProperty useSitemapProperty() { return useSitemap; }
    public boolean isUseSitemap() { return useSitemap.get(); }
    public void setUseSitemap(boolean value) { useSitemap.set(value); }

    public SimpleStringProperty userAgentProperty() { return userAgent; }
    public String getUserAgent() { return userAgent.get(); }
    public void setUserAgent(String value) { userAgent.set(value); }

    public SimpleIntegerProperty maxTotalSizeMbProperty() { return maxTotalSizeMb; }
    public int getMaxTotalSizeMb() { return maxTotalSizeMb.get(); }
    public void setMaxTotalSizeMb(int value) { maxTotalSizeMb.set(value); }

    public SimpleIntegerProperty timeoutConnectProperty() { return timeoutConnect; }
    public int getTimeoutConnect() { return timeoutConnect.get(); }
    public void setTimeoutConnect(int value) { timeoutConnect.set(value); }

    public SimpleIntegerProperty timeoutReadProperty() { return timeoutRead; }
    public int getTimeoutRead() { return timeoutRead.get(); }
    public void setTimeoutRead(int value) { timeoutRead.set(value); }

    public SimpleBooleanProperty followRedirectsProperty() { return followRedirects; }
    public boolean isFollowRedirects() { return followRedirects.get(); }
    public void setFollowRedirects(boolean value) { followRedirects.set(value); }

    public SimpleBooleanProperty downloadExternalProperty() { return downloadExternal; }
    public boolean isDownloadExternal() { return downloadExternal.get(); }
    public void setDownloadExternal(boolean value) { downloadExternal.set(value); }

    public SimpleStringProperty acceptLanguageProperty() { return acceptLanguage; }
    public String getAcceptLanguage() { return acceptLanguage.get(); }
    public void setAcceptLanguage(String value) { acceptLanguage.set(value); }

    public SimpleStringProperty excludePatternsTextProperty() { return excludePatternsText; }
    public String getExcludePatternsText() { return excludePatternsText.get(); }
    public void setExcludePatternsText(String value) { excludePatternsText.set(value); }

    public SimpleStringProperty includeExtensionsTextProperty() { return includeExtensionsText; }
    public String getIncludeExtensionsText() { return includeExtensionsText.get(); }
    public void setIncludeExtensionsText(String value) { includeExtensionsText.set(value); }

    public ObservableSet<String> getExcludePatterns() { return excludePatterns; }
    public ObservableSet<String> getIncludeExtensions() { return includeExtensions; }

    private static String defaultOutputDir() {
        Path cwd = Paths.get("").toAbsolutePath().normalize();
        Path cwdOutput = cwd.resolve("OUTPUT");
        if (Files.isDirectory(cwdOutput)) {
            return cwdOutput.resolve("GUI").resolve("jcrawl-output").toString();
        }
        Path parent = cwd.getParent();
        if (parent != null) {
            Path parentOutput = parent.resolve("OUTPUT");
            if (Files.isDirectory(parentOutput)) {
                return parentOutput.resolve("GUI").resolve("jcrawl-output").toString();
            }
        }
        return cwd.resolve("OUTPUT").resolve("GUI").resolve("jcrawl-output").toString();
    }
}
