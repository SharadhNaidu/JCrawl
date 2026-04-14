package com.jcrawl.model;

public class CrawlTask {

    private final String url;
    private final int depth;
    private final String referrer;
    private final long discoveredAt;

    public CrawlTask(String url, int depth, String referrer) {
        this.url = url;
        this.depth = depth;
        this.referrer = referrer;
        this.discoveredAt = System.currentTimeMillis();
    }

    public String getUrl() { return url; }
    public int getDepth() { return depth; }
    public String getReferrer() { return referrer; }
    public long getDiscoveredAt() { return discoveredAt; }
}
