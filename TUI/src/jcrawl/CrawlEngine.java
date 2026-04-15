package jcrawl;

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
    private final JsUrlMiner jsUrlMiner;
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
    private RobotsParser robotsParser;

    private volatile String domain;
    private volatile String seedUrl;

    CrawlEngine(Config config) {
        this.config = config;
        this.http = new HttpEngine(config);
        this.extractor = new LinkExtractor();
        this.normalizer = new UrlNormalizer();
        this.jsUrlMiner = new JsUrlMiner();
        this.threadCount = config.threads;
    }

    // --- Accessors for TUI / CrawlState ---

    Config getConfig() { return config; }
    String getDomain() { return domain; }
    String getSeedUrl() { return seedUrl; }
    int getThreadCount() { return threadCount; }

    // --- Controls ---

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

    // --- Main entry ---

    void start(String rawSeedUrl) {
        String normalizedSeed = normalizer.normalize(rawSeedUrl, rawSeedUrl);
        if (normalizedSeed == null) {
            System.out.println(JCrawl.RED + "  Invalid seed URL." + JCrawl.RESET);
            return;
        }
        this.seedUrl = normalizedSeed;
        domain = normalizer.extractDomain(normalizedSeed);
        if (domain == null) {
            System.out.println(JCrawl.RED + "  Cannot extract domain from URL." + JCrawl.RESET);
            return;
        }
        if (domain.startsWith("www.")) {
            domain = domain.substring(4);
        }

        fileManager = new FileManager(config.outputDir, domain);

        // --- Check for resume state ---
        boolean resumed = false;
        CrawlState savedState = CrawlState.load(config.outputDir);
        if (savedState != null && savedState.domain != null && savedState.domain.equals(domain)) {
            long pending = savedState.frontier.size();
            long done = savedState.pagesDownloaded + savedState.assetsDownloaded;
            System.out.println(JCrawl.YELLOW + "  Previous crawl found: " + done + " items done, "
                    + pending + " pending." + JCrawl.RESET);
            System.out.print(JCrawl.CYAN + JCrawl.BOLD + "  [R]esume or [N]ew crawl? " + JCrawl.RESET);
            try {
                int ch = System.in.read();
                // Consume leftover newline
                while (System.in.available() > 0) System.in.read();
                if (ch == 'r' || ch == 'R') {
                    restoreState(savedState);
                    resumed = true;
                    System.out.println(JCrawl.GREEN + "  Resuming..." + JCrawl.RESET);
                } else {
                    CrawlState.delete(config.outputDir);
                    System.out.println(JCrawl.DIM + "  Starting fresh..." + JCrawl.RESET);
                }
            } catch (Exception e) {
                CrawlState.delete(config.outputDir);
            }
        }

        // --- Robots.txt ---
        if (!config.ignoreRobots) {
            System.out.println(JCrawl.DIM + "  Fetching robots.txt..." + JCrawl.RESET);
            robotsParser = RobotsParser.fetch(http, normalizedSeed);
            int delay = robotsParser.getCrawlDelay();
            if (delay > 0 && delay * 1000 > config.delay) {
                System.out.println(JCrawl.YELLOW + "  robots.txt crawl-delay: " + delay
                        + "s (applying)" + JCrawl.RESET);
                config.delay = delay * 1000;
            }
        } else {
            System.out.println(JCrawl.DIM + "  Ignoring robots.txt" + JCrawl.RESET);
        }

        // --- Sitemap ---
        if (!config.noSitemap && !resumed) {
            System.out.println(JCrawl.DIM + "  Discovering sitemaps..." + JCrawl.RESET);
            SitemapParser sitemap = new SitemapParser(http, normalizer, domain);
            java.util.List<String> robotsSitemaps = (robotsParser != null)
                    ? robotsParser.getSitemapUrls()
                    : null;
            Set<String> sitemapUrls = sitemap.discover(normalizedSeed, robotsSitemaps);
            if (!sitemapUrls.isEmpty()) {
                System.out.println(JCrawl.GREEN + "  Sitemap: found " + sitemapUrls.size()
                        + " URLs" + JCrawl.RESET);
                for (String url : sitemapUrls) {
                    if (!visited.contains(url)) {
                        frontier.add(new CrawlTask(url, 1, normalizedSeed, CrawlTask.Kind.PAGE));
                        stats.pagesFound.incrementAndGet();
                    }
                }
            } else {
                System.out.println(JCrawl.DIM + "  No sitemap found" + JCrawl.RESET);
            }
        }

        // --- Rate limiter ---
        double rps = config.delay > 0 ? (1000.0 / config.delay) * threadCount : 100;
        rps = Math.max(0.1, Math.min(rps, 200));
        rateLimiter = new RateLimiter(rps, Math.max(2, threadCount));

        // --- Seed the frontier (if not resumed) ---
        if (!resumed) {
            frontier.add(new CrawlTask(normalizedSeed, 0, null, CrawlTask.Kind.PAGE));
            stats.pagesFound.incrementAndGet();
        }
        stats.startTime = System.currentTimeMillis();

        // --- Shutdown hook: save state ---
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            running = false;
            CrawlState.save(CrawlEngine.this);
            if (executor != null) {
                executor.shutdownNow();
            }
        }));

        // --- Launch TUI or simple log ---
        TuiDashboard tui = null;
        KeyboardInput keyboard = null;

        if (!config.noTui) {
            tui = new TuiDashboard(this, normalizedSeed);
            tui.start();
            keyboard = new KeyboardInput(this, tui);
            keyboard.start();
        } else {
            // Print config summary for --no-tui mode
            System.out.println();
            System.out.println(JCrawl.CYAN + "  Domain:  " + JCrawl.BOLD + domain + JCrawl.RESET);
            System.out.println(JCrawl.CYAN + "  Output:  " + JCrawl.BOLD + config.outputDir + "/" + domain + "/" + JCrawl.RESET);
            System.out.println(JCrawl.CYAN + "  Depth:   " + JCrawl.BOLD
                    + (config.maxDepth < 0 ? "unlimited" : config.maxDepth) + JCrawl.RESET);
            System.out.println(JCrawl.CYAN + "  Threads: " + JCrawl.BOLD + threadCount + JCrawl.RESET);
            System.out.println(JCrawl.CYAN + "  Rate:    " + JCrawl.BOLD + String.format("%.1f req/s", rps) + JCrawl.RESET);
            System.out.println(JCrawl.CYAN + "  Robots:  " + JCrawl.BOLD
                    + (config.ignoreRobots ? "ignored" : "respected") + JCrawl.RESET);
            if (resumed) {
                System.out.println(JCrawl.CYAN + "  Mode:    " + JCrawl.BOLD + "RESUMED" + JCrawl.RESET);
            }
            System.out.println();

            // Start simple log drain thread
            Thread logger = new Thread(this::logDrainLoop, "jcrawl-logger");
            logger.setDaemon(true);
            logger.start();
        }

        // --- Speed sampler ---
        Thread speedSampler = new Thread(() -> {
            while (running) {
                stats.recordSpeedSample();
                sleep(500);
            }
        }, "jcrawl-speed");
        speedSampler.setDaemon(true);
        speedSampler.start();

        // --- Worker threads ---
        executor = Executors.newFixedThreadPool(threadCount);
        for (int i = 0; i < threadCount; i++) {
            executor.submit(this::workerLoop);
        }

        // --- Wait for completion ---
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

        // --- Shutdown ---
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

        // Stop TUI and keyboard
        if (keyboard != null) {
            keyboard.stop();
        }
        if (tui != null) {
            tui.setStatus(TuiDashboard.Status.DONE);
            tui.stop();
        }

        // Delete state file on successful completion
        if (frontier.isEmpty()) {
            CrawlState.delete(config.outputDir);
        }

        long elapsed = System.currentTimeMillis() - stats.startTime;
        printSummary(domain, elapsed);
    }

    // --- Restore from saved state ---

    private void restoreState(CrawlState state) {
        visited.addAll(state.visited);
        for (CrawlState.TaskEntry te : state.frontier) {
            CrawlTask.Kind kind;
            try {
                kind = CrawlTask.Kind.valueOf(te.kind);
            } catch (Exception e) {
                kind = CrawlTask.Kind.PAGE;
            }
            frontier.add(new CrawlTask(te.url, te.depth, te.referrer, kind));
        }
        stats.pagesFound.set(state.pagesFound);
        stats.pagesDownloaded.set(state.pagesDownloaded);
        stats.assetsFound.set(state.assetsFound);
        stats.assetsDownloaded.set(state.assetsDownloaded);
        stats.totalBytes.set(state.totalBytes);
        stats.errorCount.set(state.errorCount);
    }

    // --- Worker loop ---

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

            // Check robots.txt rules
            if (robotsParser != null && !config.ignoreRobots) {
                if (!robotsParser.isAllowed(task.url, null)) {
                    stats.skippedCount.incrementAndGet();
                    log(LogEntry.Level.WARN, shortPath(task.url), "blocked by robots.txt", 0);
                    continue;
                }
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

        String ct = resp.contentType != null ? resp.contentType.toLowerCase() : "";
        boolean isHtml = ct.contains("text/html");
        boolean isCss = ct.contains("text/css");
        boolean isJs = ct.contains("javascript") || ct.contains("ecmascript");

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
                CssExtractionResult cssResult = extractor.extractFromCssDeep(content, resolvedUrl);
                newLinks += enqueueAssetLinks(cssResult.assets, task);
                newLinks += enqueueAssetLinks(cssResult.imports, task);
            } else if (isJs) {
                Set<String> jsUrls = jsUrlMiner.extractFromJs(content, resolvedUrl);
                newLinks += enqueueAssetLinks(jsUrls, task);
            }
        }

        String label = "";
        if (isCss && newLinks > 0) {
            label = ", CSS deep: +" + newLinks;
        } else if (isJs && newLinks > 0) {
            label = ", JS mined: +" + newLinks;
        } else if (newLinks > 0) {
            label = ", +" + newLinks + " links";
        }
        log(LogEntry.Level.SUCCESS, displayPath,
                JCrawl.formatBytes(bodyLen) + label, bodyLen);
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

    // --- Logging ---

    void log(LogEntry.Level level, String url, String message, long bytes) {
        logQueue.offer(new LogEntry(level, url, message, bytes));
    }

    /** Simple line-by-line log for --no-tui mode. */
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
                System.out.println("  " + JCrawl.GREEN + JCrawl.ICON_SUCCESS + " " + path + JCrawl.RESET
                        + JCrawl.DIM + "  (" + entry.message + ")" + JCrawl.RESET);
                break;
            case ERROR:
                System.out.println("  " + JCrawl.RED + JCrawl.ICON_ERROR + " " + path
                        + "  (" + entry.message + ")" + JCrawl.RESET);
                break;
            case WARN:
                System.out.println("  " + JCrawl.YELLOW + JCrawl.ICON_WARN + " " + path
                        + "  (" + entry.message + ")" + JCrawl.RESET);
                break;
            case INFO:
                System.out.println("  " + JCrawl.CYAN + JCrawl.ICON_INFO + " " + entry.message + JCrawl.RESET);
                break;
            case REDIRECT:
                System.out.println("  " + JCrawl.CYAN + JCrawl.ICON_REDIRECT + " " + path
                        + "  (" + entry.message + ")" + JCrawl.RESET);
                break;
            case RETRY:
                System.out.println("  " + JCrawl.YELLOW + JCrawl.ICON_WARN + " " + path
                        + "  (" + entry.message + ")" + JCrawl.RESET);
                break;
        }
    }

    // --- Summary ---

    void printSummary(String domain, long elapsedMs) {
        long pages = stats.pagesDownloaded.get();
        long assets = stats.assetsDownloaded.get();
        long bytes = stats.totalBytes.get();
        long errors = stats.errorCount.get();
        long skipped = stats.skippedCount.get();
        long files = fileManager.totalFilesSaved.get();
        long dupes = fileManager.dupesSkipped.get();
        String time = formatElapsed(elapsedMs);
        String out = config.outputDir + "/" + domain + "/";
        System.out.println();
        String bar = JCrawl.BOX_H.repeat(46);
        System.out.println(JCrawl.CYAN + "  " + JCrawl.BOX_TL + bar + JCrawl.BOX_TR + JCrawl.RESET);
        System.out.println(JCrawl.CYAN + "  " + JCrawl.BOX_V + JCrawl.BOLD + "  CRAWL COMPLETE"
            + JCrawl.RESET + pad("", 30) + JCrawl.CYAN + JCrawl.BOX_V + JCrawl.RESET);
        System.out.println(JCrawl.CYAN + "  " + JCrawl.BOX_SL + bar + JCrawl.BOX_SR + JCrawl.RESET);
        summaryRow("Pages downloaded:", String.valueOf(pages));
        summaryRow("Assets downloaded:", String.valueOf(assets));
        summaryRow("Files written:", String.valueOf(files));
        if (dupes > 0) {
            summaryRow("Dupes skipped:", String.valueOf(dupes));
        }
        if (skipped > 0) {
            summaryRow("Skipped:", String.valueOf(skipped));
        }
        summaryRow("Total data:", JCrawl.formatBytes(bytes));
        summaryRow("Errors:", String.valueOf(errors));
        summaryRow("Threads used:", String.valueOf(threadCount));
        summaryRow("Time elapsed:", time);
        summaryRow("Output:", out);
        System.out.println(JCrawl.CYAN + "  " + JCrawl.BOX_BL + bar + JCrawl.BOX_BR + JCrawl.RESET);
    }

    private void summaryRow(String label, String value) {
        String compact = TuiDashboard.truncate(value == null ? "" : value, 24);
        String inner = String.format("  %-22s%-24s", label, compact);
        System.out.println(JCrawl.CYAN + "  " + JCrawl.BOX_V + JCrawl.RESET + inner + JCrawl.CYAN + JCrawl.BOX_V + JCrawl.RESET);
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
