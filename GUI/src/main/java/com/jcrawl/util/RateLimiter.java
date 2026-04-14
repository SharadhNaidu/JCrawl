package com.jcrawl.util;

public class RateLimiter {

    private final double maxTokens;
    private double tokens;
    private long lastRefill;
    private double refillRate;

    public RateLimiter(double requestsPerSecond, int burst) {
        this.refillRate = requestsPerSecond;
        this.maxTokens = burst;
        this.tokens = burst;
        this.lastRefill = System.nanoTime();
    }

    public synchronized void acquire() {
        refill();
        while (tokens < 1.0) {
            long waitMs = (long) ((1.0 - tokens) / refillRate * 1000) + 1;
            try {
                wait(waitMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            refill();
        }
        tokens -= 1.0;
    }

    public synchronized void setRate(double requestsPerSecond) {
        refill();
        this.refillRate = requestsPerSecond;
    }

    private void refill() {
        long now = System.nanoTime();
        double elapsed = (now - lastRefill) / 1_000_000_000.0;
        tokens = Math.min(maxTokens, tokens + elapsed * refillRate);
        lastRefill = now;
    }
}
