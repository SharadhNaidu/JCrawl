package com.jcrawl.model;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

public class CrawlStats {

    public final AtomicLong pagesFound = new AtomicLong(0);
    public final AtomicLong pagesDownloaded = new AtomicLong(0);
    public final AtomicLong assetsFound = new AtomicLong(0);
    public final AtomicLong assetsDownloaded = new AtomicLong(0);
    public final AtomicLong totalBytes = new AtomicLong(0);
    public final AtomicLong errorCount = new AtomicLong(0);
    public final AtomicLong retryCount = new AtomicLong(0);
    public final AtomicLong redirectCount = new AtomicLong(0);
    public final AtomicLong skippedCount = new AtomicLong(0);
    public final AtomicInteger queueSize = new AtomicInteger(0);
    public final AtomicInteger activeThreads = new AtomicInteger(0);

    private volatile long startTime = 0;

    public void markStart() {
        startTime = System.currentTimeMillis();
    }

    public long getElapsedMs() {
        if (startTime == 0) return 0;
        return System.currentTimeMillis() - startTime;
    }

    public String getElapsedTime() {
        long ms = getElapsedMs();
        long totalSec = ms / 1000;
        long h = totalSec / 3600;
        long m = (totalSec % 3600) / 60;
        long s = totalSec % 60;
        return String.format("%02d:%02d:%02d", h, m, s);
    }

    public double getSpeedBytesPerSec() {
        long ms = getElapsedMs();
        if (ms <= 0) return 0;
        return (double) totalBytes.get() / (ms / 1000.0);
    }

    public String formatSpeed() {
        double bps = getSpeedBytesPerSec();
        if (bps < 1024) return String.format("%.0f B/s", bps);
        if (bps < 1024 * 1024) return String.format("%.1f KB/s", bps / 1024);
        return String.format("%.1f MB/s", bps / (1024 * 1024));
    }

    public String formatTotalSize() {
        long bytes = totalBytes.get();
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format("%.1f KB", bytes / 1024.0);
        if (bytes < 1024L * 1024 * 1024) return String.format("%.1f MB", bytes / (1024.0 * 1024));
        return String.format("%.2f GB", bytes / (1024.0 * 1024 * 1024));
    }

    public void reset() {
        pagesFound.set(0);
        pagesDownloaded.set(0);
        assetsFound.set(0);
        assetsDownloaded.set(0);
        totalBytes.set(0);
        errorCount.set(0);
        retryCount.set(0);
        redirectCount.set(0);
        skippedCount.set(0);
        queueSize.set(0);
        activeThreads.set(0);
        startTime = 0;
    }
}
