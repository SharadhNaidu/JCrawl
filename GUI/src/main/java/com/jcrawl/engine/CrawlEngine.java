package com.jcrawl.engine;

import com.jcrawl.model.CrawlConfig;
import com.jcrawl.model.CrawlStats;
import com.jcrawl.model.CrawlStatus;
import com.jcrawl.model.CrawlTask;
import com.jcrawl.model.HttpResponse;
import com.jcrawl.model.LogEntry;
import com.jcrawl.model.LogEntry.LogLevel;
import com.jcrawl.util.RateLimiter;
import com.jcrawl.util.RobotsParser;
import com.jcrawl.util.SitemapParser;
import com.jcrawl.util.UrlNormalizer;

import java.io.File;
import java.net.URI;
import java.time.LocalDateTime;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;

public class CrawlEngine {

    public interface CrawlListener {
        void onPageDownloaded(String url, int statusCode, long bytes, String contentType, long durationMs);
        void onAssetDownloaded(String url, int statusCode, long bytes, String contentType, long durationMs);
        void onError(String url, String message, int statusCode);
        void onRedirect(String fromUrl, String toUrl, int statusCode);
        void onRetry(String url, int attempt);
        void onStatsUpdated(CrawlStats stats);
        void onStatusChanged(CrawlStatus status);
        void onComplete(CrawlStats stats);
    }

    private final CrawlConfig config;
    private final CrawlStats stats;
    private final HttpEngine httpEngine;
    private final FileManager fileManager;
    private final RateLimiter rateLimiter;
    private final RobotsParser robotsParser;
    private final SitemapParser sitemapParser;

    private final BlockingQueue<CrawlTask> frontier = new LinkedBlockingQueue<>();
    private final Set<String> visited = ConcurrentHashMap.newKeySet();
    private final Set<String> queued = ConcurrentHashMap.newKeySet();

    private ExecutorService executor;
    private CrawlListener listener;
    private volatile CrawlStatus status = CrawlStatus.IDLE;
    private final AtomicBoolean paused = new AtomicBoolean(false);
    private final AtomicBoolean stopped = new AtomicBoolean(false);

    private String domain;
    private Set<Pattern> excludePatterns = ConcurrentHashMap.newKeySet();
    private final Set<String> includeExtensions = ConcurrentHashMap.newKeySet();

    private static final Set<String> PAGE_TYPES = Set.of(
            "text/html", "application/xhtml+xml"
    );

    public CrawlEngine(CrawlConfig config) {
        this.config = config;
        this.stats = new CrawlStats();

        this.httpEngine = new HttpEngine();
        httpEngine.setConnectTimeoutMs(config.getTimeoutConnect() * 1000);
        httpEngine.setReadTimeoutMs(config.getTimeoutRead() * 1000);
        httpEngine.setMaxFileSize(config.getMaxFileSizeMb() * 1024L * 1024L);
        httpEngine.setFollowRedirects(config.isFollowRedirects());
        if (!config.getUserAgent().isBlank()) {
            httpEngine.setCustomUserAgent(config.getUserAgent());
        }
        if (!config.getAcceptLanguage().isBlank()) {
            httpEngine.setAcceptLanguage(config.getAcceptLanguage());
        }
        httpEngine.setEventListener(new HttpEngine.HttpEventListener() {
            @Override
            public void onRedirect(String fromUrl, String toUrl, int statusCode) {
                fireRedirect(fromUrl, toUrl, statusCode);
            }

            @Override
            public void onRetry(String url, int attempt) {
                fireRetry(url, attempt);
            }
        });

        long maxTotal = config.getMaxTotalSizeMb() * 1024L * 1024L;
        this.fileManager = new FileManager(config.getOutputDir(), maxTotal);

        double rps = config.getDelayMs() > 0 ? 1000.0 / config.getDelayMs() : 100.0;
        this.rateLimiter = new RateLimiter(rps, Math.max(1, config.getThreadCount()));

        this.robotsParser = new RobotsParser();
    this.sitemapParser = new SitemapParser();

        // Parse exclude patterns
        String excText = config.getExcludePatternsText();
        if (excText != null && !excText.isBlank()) {
            for (String line : excText.split("\n")) {
                line = line.trim();
                if (!line.isEmpty()) {
                    try {
                        excludePatterns.add(Pattern.compile(line));
                    } catch (Exception ignored) {}
                }
            }
        }

        String incText = config.getIncludeExtensionsText();
        if (incText != null && !incText.isBlank()) {
            for (String token : incText.split("[,\\n\\r\\t ]+")) {
                String ext = token.trim().toLowerCase();
                if (ext.isEmpty()) {
                    continue;
                }
                if (ext.startsWith(".")) {
                    ext = ext.substring(1);
                }
                if (!ext.isEmpty()) {
                    includeExtensions.add(ext);
                }
            }
        }
    }

    public void setListener(CrawlListener listener) {
        this.listener = listener;
    }

    public CrawlStats getStats() {
        return stats;
    }

    public void start() {
        if (status == CrawlStatus.CRAWLING) return;

        String url = config.getTargetUrl().trim();
        this.domain = UrlNormalizer.extractDomain(url);
        if (domain == null) {
            fireStatusChanged(CrawlStatus.ERROR);
            return;
        }

        stats.reset();
        stats.markStart();
        visited.clear();
        queued.clear();
        frontier.clear();
        paused.set(false);
        stopped.set(false);

        fireStatusChanged(CrawlStatus.CRAWLING);

        // Fetch robots.txt in background, then seed the frontier
        executor = Executors.newFixedThreadPool(config.getThreadCount() + 1);
        executor.submit(() -> {
            if (config.isRespectRobots()) {
                robotsParser.fetch(domain, httpEngine);
                int delay = robotsParser.getCrawlDelay();
                if (delay > 0) {
                    double newRate = 1.0 / delay;
                    rateLimiter.setRate(newRate);
                }
            }

            if (config.isUseSitemap()) {
                Set<String> sitemapUrls = sitemapParser.discover(
                        url,
                        robotsParser.getSitemaps(),
                        httpEngine,
                        domain
                );
                for (String discovered : sitemapUrls) {
                    if (!matchesIncludeExtensions(discovered)) {
                        continue;
                    }
                    if (addToFrontier(new CrawlTask(discovered, 0, null))) {
                        stats.pagesFound.incrementAndGet();
                    }
                }
            }

            // Seed with start URL
            String normalized = UrlNormalizer.normalize(url, null);
            if (normalized != null) {
                addToFrontier(new CrawlTask(normalized, 0, null));
            }

            // Start workers
            for (int i = 0; i < config.getThreadCount(); i++) {
                executor.submit(this::workerLoop);
            }
        });
    }

    public void pause() {
        if (status != CrawlStatus.CRAWLING) return;
        paused.set(true);
        fireStatusChanged(CrawlStatus.PAUSED);
    }

    public void resume() {
        if (status != CrawlStatus.PAUSED) return;
        paused.set(false);
        fireStatusChanged(CrawlStatus.CRAWLING);
        synchronized (paused) {
            paused.notifyAll();
        }
    }

    public void stop() {
        stopped.set(true);
        paused.set(false);
        synchronized (paused) {
            paused.notifyAll();
        }
        if (executor != null) {
            executor.shutdownNow();
            try {
                executor.awaitTermination(5, TimeUnit.SECONDS);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        }
        fireStatusChanged(CrawlStatus.COMPLETED);
        fireComplete();
    }

    private void workerLoop() {
        while (!stopped.get()) {
            // Pause check
            while (paused.get() && !stopped.get()) {
                synchronized (paused) {
                    try {
                        paused.wait(500);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return;
                    }
                }
            }

            if (stopped.get()) return;

            CrawlTask task;
            try {
                task = frontier.poll(2, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }

            if (task == null) {
                // Check if all work is done
                if (frontier.isEmpty() && stats.activeThreads.get() <= 1) {
                    // Give a moment for any in-flight tasks to add more work
                    try { Thread.sleep(500); } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return;
                    }
                    if (frontier.isEmpty() && stats.activeThreads.get() <= 1 && !stopped.get()) {
                        stopped.set(true);
                        fireStatusChanged(CrawlStatus.COMPLETED);
                        fireComplete();
                    }
                    return;
                }
                continue;
            }

            stats.activeThreads.incrementAndGet();
            stats.queueSize.set(frontier.size());

            try {
                processTask(task);
            } catch (Exception e) {
                fireError(task.getUrl(), e.getMessage(), 0);
            } finally {
                stats.activeThreads.decrementAndGet();
                stats.queueSize.set(frontier.size());
                fireStatsUpdated();
            }
        }
    }

    private void processTask(CrawlTask task) {
        String url = task.getUrl();

        // Robots check
        if (config.isRespectRobots() && !robotsParser.isAllowed(url)) {
            stats.skippedCount.incrementAndGet();
            return;
        }

        // Exclude patterns check
        for (Pattern p : excludePatterns) {
            if (p.matcher(url).find()) {
                stats.skippedCount.incrementAndGet();
                return;
            }
        }

        // Rate limit
        rateLimiter.acquire();

        // Fetch
        HttpResponse response = httpEngine.fetch(url);

        if (response.isSkipped()) {
            stats.skippedCount.incrementAndGet();
            return;
        }

        if (response.getErrorMessage() != null && response.getStatusCode() == 0) {
            stats.errorCount.incrementAndGet();
            fireError(url, response.getErrorMessage(), 0);
            return;
        }

        String contentType = response.getContentType();
        String mimeBase = contentType != null ? contentType.split(";")[0].trim().toLowerCase() : "";
        boolean isPage = PAGE_TYPES.stream().anyMatch(mimeBase::startsWith);
        int code = response.getStatusCode();
        long bodyLen = response.getBody() != null ? response.getBody().length : 0;

        if (response.isError()) {
            stats.errorCount.incrementAndGet();
            fireError(url, code + " " + response.getErrorMessage(), code);
            return;
        }

        // Save file
        if (response.getBody() != null && response.getBody().length > 0) {
            try {
                fileManager.save(response.getFinalUrl() != null ? response.getFinalUrl() : url,
                        response.getBody(), contentType);
            } catch (Exception e) {
                // Non-fatal — log and continue
            }
        }

        stats.totalBytes.addAndGet(bodyLen);

        if (isPage) {
            stats.pagesDownloaded.incrementAndGet();
            firePageDownloaded(url, code, bodyLen, contentType, response.getDurationMs());

            // Extract links and enqueue
            if (response.getBody() != null) {
                String html = response.getBodyAsString();
                String base = response.getFinalUrl() != null ? response.getFinalUrl() : url;
                Set<String> links = LinkExtractor.extractFromHtml(html, base);
                int nextDepth = task.getDepth() + 1;

                for (String link : links) {
                    if (config.getMaxDepth() >= 0 && nextDepth > config.getMaxDepth()) break;

                    boolean sameDomain = UrlNormalizer.isSameDomain(link, domain);
                    if (!sameDomain && !config.isDownloadExternal()) continue;
                    if (!matchesIncludeExtensions(link)) continue;

                    // Classify discovered link
                    if (looksLikePage(link)) {
                        stats.pagesFound.incrementAndGet();
                    } else {
                        stats.assetsFound.incrementAndGet();
                    }

                    addToFrontier(new CrawlTask(link, nextDepth, url));
                }
            }
        } else {
            stats.assetsDownloaded.incrementAndGet();
            fireAssetDownloaded(url, code, bodyLen, contentType, response.getDurationMs());

            // Extract URLs from CSS
            if (mimeBase.contains("css") && response.getBody() != null) {
                String css = response.getBodyAsString();
                String base = response.getFinalUrl() != null ? response.getFinalUrl() : url;
                Set<String> links = LinkExtractor.extractFromCss(css, base);
                for (String link : links) {
                    boolean sameDomain = UrlNormalizer.isSameDomain(link, domain);
                    if (!sameDomain && !config.isDownloadExternal()) continue;
                    if (!matchesIncludeExtensions(link)) continue;
                    stats.assetsFound.incrementAndGet();
                    addToFrontier(new CrawlTask(link, task.getDepth() + 1, url));
                }
            }
        }
    }

    private boolean addToFrontier(CrawlTask task) {
        String url = task.getUrl();
        if (url == null) return false;
        if (visited.contains(url) || !queued.add(url)) return false;
        visited.add(url);
        frontier.offer(task);
        stats.queueSize.set(frontier.size());
        return true;
    }

    private boolean looksLikePage(String url) {
        String lower = url.toLowerCase();
        if (lower.matches(".*\\.(css|js|png|jpg|jpeg|gif|svg|webp|ico|woff2?|ttf|otf|eot|mp4|mp3|pdf|zip)$")) {
            return false;
        }
        return true;
    }

    private boolean matchesIncludeExtensions(String url) {
        if (includeExtensions.isEmpty()) {
            return true;
        }
        String ext = extractExtension(url);
        if (ext.isEmpty()) {
            ext = "html";
        }
        return includeExtensions.contains(ext);
    }

    private static String extractExtension(String url) {
        try {
            URI uri = new URI(url);
            String path = uri.getPath();
            if (path == null || path.isEmpty() || path.endsWith("/")) {
                return "";
            }
            int slash = path.lastIndexOf('/');
            String file = slash >= 0 ? path.substring(slash + 1) : path;
            int dot = file.lastIndexOf('.');
            if (dot <= 0 || dot == file.length() - 1) {
                return "";
            }
            return file.substring(dot + 1).toLowerCase();
        } catch (Exception e) {
            return "";
        }
    }

    // --- Listener dispatch ---

    private void firePageDownloaded(String url, int code, long bytes, String ct, long dur) {
        if (listener != null) listener.onPageDownloaded(url, code, bytes, ct, dur);
    }

    private void fireAssetDownloaded(String url, int code, long bytes, String ct, long dur) {
        if (listener != null) listener.onAssetDownloaded(url, code, bytes, ct, dur);
    }

    private void fireError(String url, String msg, int code) {
        if (listener != null) listener.onError(url, msg, code);
    }

    private void fireRedirect(String fromUrl, String toUrl, int code) {
        if (listener != null) listener.onRedirect(fromUrl, toUrl, code);
    }

    private void fireRetry(String url, int attempt) {
        if (listener != null) listener.onRetry(url, attempt);
    }

    private void fireStatsUpdated() {
        if (listener != null) listener.onStatsUpdated(stats);
    }

    private void fireStatusChanged(CrawlStatus s) {
        this.status = s;
        if (listener != null) listener.onStatusChanged(s);
    }

    private void fireComplete() {
        if (listener != null) listener.onComplete(stats);
    }
}
