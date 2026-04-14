package jcrawl;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

class CrawlStats {
    final AtomicLong pagesFound = new AtomicLong();
    final AtomicLong pagesDownloaded = new AtomicLong();
    final AtomicLong assetsFound = new AtomicLong();
    final AtomicLong assetsDownloaded = new AtomicLong();
    final AtomicLong totalBytes = new AtomicLong();
    final AtomicLong errorCount = new AtomicLong();
    final AtomicLong redirectCount = new AtomicLong();
    final AtomicLong retryCount = new AtomicLong();
    final AtomicLong skippedCount = new AtomicLong();
    final AtomicInteger activeThreads = new AtomicInteger();

    volatile long startTime;

    private final long[] speedSamples = new long[10];
    private final long[] speedTimestamps = new long[10];
    private int speedIdx = 0;

    CrawlStats() {
        startTime = System.currentTimeMillis();
    }

    String getElapsedTime() {
        long ms = System.currentTimeMillis() - startTime;
        long secs = ms / 1000;
        return String.format("%02d:%02d:%02d", secs / 3600, (secs % 3600) / 60, secs % 60);
    }

    void recordSpeedSample() {
        long now = System.currentTimeMillis();
        speedSamples[speedIdx % speedSamples.length] = totalBytes.get();
        speedTimestamps[speedIdx % speedSamples.length] = now;
        speedIdx++;
    }

    double getSpeed() {
        if (speedIdx < 2) {
            return 0;
        }
        int len = speedSamples.length;
        int newest = (speedIdx - 1) % len;
        int oldest = (speedIdx >= len) ? (speedIdx % len) : 0;
        long dt = speedTimestamps[newest] - speedTimestamps[oldest];
        if (dt <= 0) {
            return 0;
        }
        long db = speedSamples[newest] - speedSamples[oldest];
        return (db * 1000.0) / dt;
    }
}
