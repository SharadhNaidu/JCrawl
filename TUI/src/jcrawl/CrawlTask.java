package jcrawl;

class CrawlTask {
    enum Kind { PAGE, ASSET }

    final String url;
    final int depth;
    final String referrer;
    final Kind kind;

    CrawlTask(String url, int depth, String referrer, Kind kind) {
        this.url = url;
        this.depth = depth;
        this.referrer = referrer;
        this.kind = kind;
    }
}
