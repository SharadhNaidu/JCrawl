import java.net.MalformedURLException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;

class CrawlEngine {
    private final Config config;
    private final HttpEngine http;
    private final LinkExtractor extractor;
    private final UrlNormalizer normalizer;
    FileManager fileManager;

    final ConcurrentLinkedQueue<CrawlTask> frontier = new ConcurrentLinkedQueue<>();
    final Set<String> visited = ConcurrentHashMap.newKeySet();

    final CrawlStats stats = new CrawlStats();
    final BlockingQueue<LogEntry> logQueue = new LinkedBlockingQueue<>(10_000);

    private volatile ExecutorService executor;
    private volatile int threadCount;

    volatile boolean running = true;
    private final AtomicInteger activeWorkers = new AtomicInteger();

    private final ReentrantLock pauseLock = new ReentrantLock();
    private final Condition unpaused = pauseLock.newCondition();
    volatile boolean paused = false;

    private RateLimiter rateLimiter;

    private volatile String domain;

    CrawlEngine(Config config) {
        this.config = config;
        this.http = new HttpEngine(config);
        this.extractor = new LinkExtractor();
        this.normalizer = new UrlNormalizer();
        this.threadCount = config.threads;
    }

    void pause() {
        paused = true;
        log(LogEntry.Level.INFO, null, "Paused", 0);
    }

    void resume() {
        paused = false;
        pauseLock.lock();
        try {
            unpaused.signalAll();
        } finally {
            pauseLock.unlock();
        }
        log(LogEntry.Level.INFO, null, "Resumed", 0);
    }

    void shutdown() {
        running = false;
        if (paused) {
            resume();
        }
    }

    void adjustThreads(int delta) {
        int newCount = Math.max(1, Math.min(50, threadCount + delta));
        if (newCount == threadCount) {
            return;
        }

        ExecutorService oldExec = executor;
        threadCount = newCount;
        executor = Executors.newFixedThreadPool(newCount);

        for (int i = 0; i < newCount; i++) {
            executor.submit(this::workerLoop);
        }

        if (oldExec != null) {
            oldExec.shutdown();
        }

        log(LogEntry.Level.INFO, null, "Threads adjusted to " + newCount, 0);
    }

    void start(String seedUrl) {
        String normalizedSeed = normalizer.normalize(seedUrl, seedUrl);
        if (normalizedSeed == null) {
            System.out.println(JCrawl.RED + "  Invalid seed URL." + JCrawl.RESET);
            return;
        }
        domain = normalizer.extractDomain(normalizedSeed);
        if (domain == null) {
            System.out.println(JCrawl.RED + "  Cannot extract domain from URL." + JCrawl.RESET);
            return;
        }
        if (domain.startsWith("www.")) {
            domain = domain.substring(4);
        }

        fileManager = new FileManager(config.outputDir, domain);

        double rps = config.delay > 0 ? (1000.0 / config.delay) * threadCount : 100;
        rps = Math.max(0.1, Math.min(rps, 200));
        rateLimiter = new RateLimiter(rps, Math.max(2, threadCount));

        System.out.println(JCrawl.CYAN + "  Domain:  " + JCrawl.BOLD + domain + JCrawl.RESET);
        System.out.println(JCrawl.CYAN + "  Output:  " + JCrawl.BOLD + config.outputDir + "/" + domain + "/" + JCrawl.RESET);
        System.out.println(JCrawl.CYAN + "  Depth:   " + JCrawl.BOLD
                + (config.maxDepth < 0 ? "unlimited" : config.maxDepth) + JCrawl.RESET);
        System.out.println(JCrawl.CYAN + "  Threads: " + JCrawl.BOLD + threadCount + JCrawl.RESET);
        System.out.println(JCrawl.CYAN + "  Rate:    " + JCrawl.BOLD + String.format("%.1f req/s", rps) + JCrawl.RESET);
        System.out.println();

        frontier.add(new CrawlTask(normalizedSeed, 0, null, CrawlTask.Kind.PAGE));
        stats.startTime = System.currentTimeMillis();
        stats.pagesFound.incrementAndGet();

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            running = false;
            if (executor != null) {
                executor.shutdownNow();
            }
        }));

        executor = Executors.newFixedThreadPool(threadCount);
        for (int i = 0; i < threadCount; i++) {
            executor.submit(this::workerLoop);
        }

        Thread logger = new Thread(this::logDrainLoop, "jcrawl-logger");
        logger.setDaemon(true);
        logger.start();

        Thread speedSampler = new Thread(() -> {
            while (running) {
                stats.recordSpeedSample();
                sleep(500);
            }
        }, "jcrawl-speed");
        speedSampler.setDaemon(true);
        speedSampler.start();

        int idleStreak = 0;
        while (running) {
            sleep(500);
            if (frontier.isEmpty() && activeWorkers.get() == 0) {
                idleStreak++;
                if (idleStreak >= 3) {
                    break;
                }
            } else {
                idleStreak = 0;
            }
        }

        running = false;
        if (paused) {
            resume();
        }
        executor.shutdown();
        try {
            executor.awaitTermination(30, TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
        }
        executor.shutdownNow();

        sleep(200);

        long elapsed = System.currentTimeMillis() - stats.startTime;
        printSummary(domain, elapsed);
    }

    private void workerLoop() {
        while (running) {
            if (paused) {
                pauseLock.lock();
                try {
                    while (paused && running) {
                        unpaused.await(1, TimeUnit.SECONDS);
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                } finally {
                    pauseLock.unlock();
                }
            }

            CrawlTask task = frontier.poll();
            if (task == null) {
                sleep(100);
                continue;
            }

            if (!visited.add(task.url)) {
                continue;
            }

            boolean sameDomain = normalizer.isSameDomain(task.url, domain);
            if (task.kind == CrawlTask.Kind.PAGE) {
                if (config.maxDepth >= 0 && task.depth > config.maxDepth) {
                    continue;
                }
                if (!sameDomain) {
                    continue;
                }
            } else if (!config.includeExternalAssets && !sameDomain) {
                continue;
            }

            activeWorkers.incrementAndGet();
            stats.activeThreads.incrementAndGet();
            try {
                processTask(task);
            } catch (Exception e) {
                stats.errorCount.incrementAndGet();
                log(LogEntry.Level.ERROR, task.url, e.getMessage(), 0);
            } finally {
                activeWorkers.decrementAndGet();
                stats.activeThreads.decrementAndGet();
            }
        }
    }

    private void processTask(CrawlTask task) {
        rateLimiter.acquire();

        HttpResponse resp = http.fetch(task.url);
        String displayPath = shortPath(task.url);

        if (resp.errorMessage != null) {
            stats.errorCount.incrementAndGet();
            log(LogEntry.Level.ERROR, displayPath, resp.errorMessage, 0);
            return;
        }
        if (resp.skipped) {
            stats.skippedCount.incrementAndGet();
            log(LogEntry.Level.WARN, displayPath, "skipped: too large", 0);
            return;
        }
        if (resp.statusCode >= 400) {
            stats.errorCount.incrementAndGet();
            log(LogEntry.Level.ERROR, displayPath, String.valueOf(resp.statusCode), 0);
            return;
        }

        long bodyLen = resp.body != null ? resp.body.length : 0;
        stats.totalBytes.addAndGet(bodyLen);
        String resolvedUrl = resp.finalUrl != null ? resp.finalUrl : task.url;
        fileManager.saveToDisk(resolvedUrl, resp.body, resp.contentType);

        boolean isHtml = resp.contentType != null
                && resp.contentType.toLowerCase().contains("text/html");
        boolean isCss = resp.contentType != null
                && resp.contentType.toLowerCase().contains("text/css");

        if (task.kind == CrawlTask.Kind.PAGE) {
            stats.pagesDownloaded.incrementAndGet();
        } else {
            stats.assetsDownloaded.incrementAndGet();
        }

        int newLinks = 0;
        if (resp.body != null && running) {
            String content = new String(resp.body, StandardCharsets.UTF_8);

            if (isHtml && task.kind == CrawlTask.Kind.PAGE) {
                ExtractionResult result = extractor.extractFromHtml(content, resolvedUrl);
                newLinks += enqueuePageLinks(result.pages, task);
                newLinks += enqueueAssetLinks(result.stylesheets, task);
                newLinks += enqueueAssetLinks(result.scripts, task);
                newLinks += enqueueAssetLinks(result.images, task);
                newLinks += enqueueAssetLinks(result.other, task);
            } else if (isCss) {
                Set<String> discovered = extractor.extractFromCss(content, resolvedUrl);
                newLinks += enqueueAssetLinks(discovered, task);
            }
        }

        String extra = newLinks > 0 ? ", +" + newLinks + " links" : "";
        log(LogEntry.Level.SUCCESS, displayPath,
                JCrawl.formatBytes(bodyLen) + extra, bodyLen);
    }

    private int enqueuePageLinks(Set<String> links, CrawlTask parentTask) {
        int added = 0;
        int nextDepth = parentTask.depth + 1;
        for (String link : links) {
            if (!running || visited.contains(link)) {
                continue;
            }
            if (!normalizer.isSameDomain(link, domain)) {
                continue;
            }
            if (config.maxDepth >= 0 && nextDepth > config.maxDepth) {
                continue;
            }
            frontier.add(new CrawlTask(link, nextDepth, parentTask.url, CrawlTask.Kind.PAGE));
            stats.pagesFound.incrementAndGet();
            added++;
        }
        return added;
    }

    private int enqueueAssetLinks(Set<String> links, CrawlTask parentTask) {
        int added = 0;
        for (String link : links) {
            if (!running || visited.contains(link)) {
                continue;
            }
            if (!config.includeExternalAssets && !normalizer.isSameDomain(link, domain)) {
                continue;
            }
            frontier.add(new CrawlTask(link, parentTask.depth, parentTask.url, CrawlTask.Kind.ASSET));
            stats.assetsFound.incrementAndGet();
            added++;
        }
        return added;
    }

    private boolean looksLikeAsset(String url) {
        String lower = url.toLowerCase();
        int q = lower.indexOf('?');
        if (q > 0) {
            lower = lower.substring(0, q);
        }
        for (String ext : new String[]{".css", ".js", ".png", ".jpg", ".jpeg", ".gif",
                ".svg", ".webp", ".ico", ".woff", ".woff2", ".ttf", ".eot", ".otf",
                ".mp4", ".webm", ".mp3", ".pdf", ".zip"}) {
            if (lower.endsWith(ext)) {
                return true;
            }
        }
        return false;
    }

    void log(LogEntry.Level level, String url, String message, long bytes) {
        logQueue.offer(new LogEntry(level, url, message, bytes));
    }

    private void logDrainLoop() {
        while (running || !logQueue.isEmpty()) {
            try {
                LogEntry entry = logQueue.poll(500, TimeUnit.MILLISECONDS);
                if (entry == null) {
                    continue;
                }
                printLogEntry(entry);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
        LogEntry e;
        while ((e = logQueue.poll()) != null) {
            printLogEntry(e);
        }
    }

    private void printLogEntry(LogEntry entry) {
        String path = entry.url != null ? entry.url : "";
        switch (entry.level) {
            case SUCCESS:
                System.out.println("  " + JCrawl.GREEN + "\u2713 " + path + JCrawl.RESET
                        + JCrawl.DIM + "  (" + entry.message + ")" + JCrawl.RESET);
                break;
            case ERROR:
                System.out.println("  " + JCrawl.RED + "\u2717 " + path
                        + "  (" + entry.message + ")" + JCrawl.RESET);
                break;
            case WARN:
                System.out.println("  " + JCrawl.YELLOW + "\u21BB " + path
                        + "  (" + entry.message + ")" + JCrawl.RESET);
                break;
            case INFO:
                System.out.println("  " + JCrawl.CYAN + "\u2022 " + entry.message + JCrawl.RESET);
                break;
            case REDIRECT:
                System.out.println("  " + JCrawl.CYAN + "\u2192 " + path
                        + "  (" + entry.message + ")" + JCrawl.RESET);
                break;
            case RETRY:
                System.out.println("  " + JCrawl.YELLOW + "\u21BB " + path
                        + "  (" + entry.message + ")" + JCrawl.RESET);
                break;
        }
    }

    void printSummary(String domain, long elapsedMs) {
        long pages = stats.pagesDownloaded.get();
        long assets = stats.assetsDownloaded.get();
        long bytes = stats.totalBytes.get();
        long errors = stats.errorCount.get();
        long files = fileManager.totalFilesSaved.get();
        long dupes = fileManager.dupesSkipped.get();
        String time = formatElapsed(elapsedMs);
        String out = config.outputDir + "/" + domain + "/";
        System.out.println();
        String bar = "\u2550".repeat(46);
        System.out.println(JCrawl.CYAN + "  \u2554" + bar + "\u2557" + JCrawl.RESET);
        System.out.println(JCrawl.CYAN + "  \u2551" + JCrawl.BOLD + "  CRAWL COMPLETE"
                + JCrawl.RESET + pad("", 30) + JCrawl.CYAN + "\u2551" + JCrawl.RESET);
        System.out.println(JCrawl.CYAN + "  \u2560" + bar + "\u2563" + JCrawl.RESET);
        summaryRow("Pages downloaded:", String.valueOf(pages));
        summaryRow("Assets downloaded:", String.valueOf(assets));
        summaryRow("Files written:", String.valueOf(files));
        if (dupes > 0) {
            summaryRow("Dupes skipped:", String.valueOf(dupes));
        }
        summaryRow("Total data:", JCrawl.formatBytes(bytes));
        summaryRow("Errors:", String.valueOf(errors));
        summaryRow("Threads used:", String.valueOf(threadCount));
        summaryRow("Time elapsed:", time);
        summaryRow("Output:", out);
        System.out.println(JCrawl.CYAN + "  \u255A" + bar + "\u255D" + JCrawl.RESET);
    }

    private void summaryRow(String label, String value) {
        String inner = String.format("  %-22s%-24s", label, value);
        System.out.println(JCrawl.CYAN + "  \u2551" + JCrawl.RESET + inner + JCrawl.CYAN + "\u2551" + JCrawl.RESET);
    }

    private static String pad(String s, int len) {
        if (s.length() >= len) {
            return s;
        }
        return s + " ".repeat(len - s.length());
    }

    static String formatElapsed(long ms) {
        long secs = ms / 1000;
        return String.format("%02d:%02d:%02d", secs / 3600, (secs % 3600) / 60, secs % 60);
    }

    private String shortPath(String url) {
        try {
            URL parsed = new URL(url);
            String path = parsed.getPath();
            String query = parsed.getQuery();
            if (path == null || path.isEmpty()) {
                path = "/";
            }
            if (query != null) {
                path += "?" + query;
            }
            return path;
        } catch (MalformedURLException e) {
            return url;
        }
    }

    private static void sleep(long ms) {
        if (ms <= 0) {
            return;
        }
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }
}
