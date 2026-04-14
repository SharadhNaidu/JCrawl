package jcrawl;

class RateLimiter {
    private final double tokensPerNano;
    private final int burstSize;
    private double tokens;
    private long lastRefillNano;

    RateLimiter(double requestsPerSecond, int burstSize) {
        this.tokensPerNano = requestsPerSecond / 1_000_000_000.0;
        this.burstSize = burstSize;
        this.tokens = burstSize;
        this.lastRefillNano = System.nanoTime();
    }

    synchronized void acquire() {
        refill();
        while (tokens < 1.0) {
            long waitNanos = (long) ((1.0 - tokens) / tokensPerNano);
            long waitMs = Math.max(1, waitNanos / 1_000_000);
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

    private void refill() {
        long now = System.nanoTime();
        double elapsed = now - lastRefillNano;
        tokens = Math.min(burstSize, tokens + elapsed * tokensPerNano);
        lastRefillNano = now;
    }
}
