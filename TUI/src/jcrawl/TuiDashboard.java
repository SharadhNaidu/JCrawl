package jcrawl;

import java.io.PrintStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;

class TuiDashboard {

    // ANSI cursor/screen control
    private static final String CSI        = "\033[";
    private static final String HOME       = CSI + "H";
    private static final String CLEAR      = CSI + "2J";
    private static final String HIDE_CUR   = CSI + "?25l";
    private static final String SHOW_CUR   = CSI + "?25h";
    private static final String SAVE_CUR   = CSI + "s";
    private static final String RESTORE_CUR= CSI + "u";
    private static final String CLEAR_LINE = CSI + "2K";

    private static final int WIDTH = 78;   // inner width between ║ chars
    private static final int LOG_LINES = 12;
    private static final int REFRESH_MS = 250;

    private final CrawlEngine engine;
    private final CrawlStats stats;
    private final BlockingQueue<LogEntry> logQueue;
    private final String targetUrl;
    private final int maxThreads;

    private final List<LogEntry> logBuffer = new ArrayList<>();
    private volatile boolean running = true;
    private Thread renderThread;
    private Thread logThread;

    private final PrintStream out = System.out;

    enum Status { CRAWLING, PAUSED, ERROR, DONE }
    private volatile Status status = Status.CRAWLING;

    TuiDashboard(CrawlEngine engine, String targetUrl) {
        this.engine = engine;
        this.stats = engine.stats;
        this.logQueue = engine.logQueue;
        this.targetUrl = targetUrl;
        this.maxThreads = 50;
    }

    void start() {
        out.print(HIDE_CUR);
        out.print(CLEAR + HOME);
        out.flush();

        logThread = new Thread(this::drainLog, "tui-log");
        logThread.setDaemon(true);
        logThread.start();

        renderThread = new Thread(this::renderLoop, "tui-render");
        renderThread.setDaemon(true);
        renderThread.start();
    }

    void stop() {
        running = false;
        status = Status.DONE;
        try {
            if (renderThread != null) renderThread.join(1000);
            if (logThread != null) logThread.join(1000);
        } catch (InterruptedException ignored) {}
        // Final render
        render();
        out.print(SHOW_CUR);
        // Move cursor below the dashboard
        out.print(CSI + "999;1H");
        out.println();
        out.flush();
    }

    void setStatus(Status s) {
        this.status = s;
    }

    // --- Log drain thread ---

    private void drainLog() {
        while (running || !logQueue.isEmpty()) {
            try {
                LogEntry entry = logQueue.poll(200, TimeUnit.MILLISECONDS);
                if (entry != null) {
                    synchronized (logBuffer) {
                        logBuffer.add(entry);
                        while (logBuffer.size() > 200) {
                            logBuffer.remove(0);
                        }
                    }
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    // --- Render loop ---

    private void renderLoop() {
        while (running) {
            render();
            try {
                Thread.sleep(REFRESH_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    private void render() {
        StringBuilder sb = new StringBuilder(4096);
        sb.append(HOME);

        // Top border
        sb.append(JCrawl.CYAN).append("  \u2554").append("\u2550".repeat(WIDTH)).append("\u2557").append(JCrawl.RESET).append('\n');

        // Banner (compact 3-line version for TUI)
        String C = JCrawl.CYAN + JCrawl.BOLD;
        row(sb, C + "   \u2588\u2588\u2557 \u2588\u2588\u2588\u2588\u2588\u2588\u2557\u2588\u2588\u2588\u2588\u2588\u2588\u2557 \u2588\u2588\u2588\u2588\u2588\u2557 \u2588\u2588\u2557    \u2588\u2588\u2557\u2588\u2588\u2557" + JCrawl.RESET);
        row(sb, C + "   \u2588\u2588\u2551\u2588\u2588\u2551     \u2588\u2588\u2588\u2588\u2588\u2588\u2554\u255D\u2588\u2588\u2588\u2588\u2588\u2588\u2588\u2551\u2588\u2588\u2551 \u2588\u2557 \u2588\u2588\u2551\u2588\u2588\u2551     " + JCrawl.DIM + "v" + JCrawl.VERSION + JCrawl.RESET);
        row(sb, C + "    \u255A\u2550\u255D \u255A\u2550\u2550\u2550\u2550\u2550\u255D\u255A\u2550\u255D  \u255A\u2550\u255D\u255A\u2550\u255D  \u255A\u2550\u255D \u255A\u2550\u2550\u255D\u255A\u2550\u2550\u255D \u255A\u2550\u2550\u2550\u2550\u2550\u2550\u255D" + JCrawl.RESET);

        // Separator
        separator(sb);

        // Target + Status
        row(sb, "  " + JCrawl.DIM + "Target: " + JCrawl.RESET + JCrawl.BOLD + truncate(targetUrl, WIDTH - 12) + JCrawl.RESET);

        String statusDot;
        String statusText;
        switch (status) {
            case CRAWLING: statusDot = JCrawl.GREEN + "\u25CF" + JCrawl.RESET; statusText = "CRAWLING"; break;
            case PAUSED:   statusDot = JCrawl.YELLOW + "\u25CF" + JCrawl.RESET; statusText = "PAUSED"; break;
            case ERROR:    statusDot = JCrawl.RED + "\u25CF" + JCrawl.RESET; statusText = "ERROR"; break;
            case DONE:     statusDot = JCrawl.BLUE + "\u25CF" + JCrawl.RESET; statusText = "DONE"; break;
            default:       statusDot = "\u25CF"; statusText = "UNKNOWN"; break;
        }
        String elapsed = stats.getElapsedTime();
        row(sb, "  " + JCrawl.DIM + "Status: " + JCrawl.RESET + statusDot + " " + JCrawl.BOLD + statusText
                + JCrawl.RESET + "              " + JCrawl.DIM + "Elapsed: " + JCrawl.RESET + elapsed);

        // Separator
        separator(sb);

        // Progress bars
        long pDown = stats.pagesDownloaded.get();
        long pFound = Math.max(stats.pagesFound.get(), 1);
        long aDown = stats.assetsDownloaded.get();
        long aFound = Math.max(stats.assetsFound.get(), 1);

        String pagesBar  = progressBar("Pages", pDown, pFound, 20);
        String assetsBar = progressBar("Assets", aDown, aFound, 20);
        row(sb, "  " + pagesBar + "    " + assetsBar);

        // Separator
        separator(sb);

        // Stats row 1
        int queueSize = engine.frontier.size();
        int activeT = stats.activeThreads.get();
        double speed = stats.getSpeed();
        long totalB = stats.totalBytes.get();

        String statsLine1 = String.format(
                "  %sQueue:%s %-9d %sThreads:%s %d/%-7d %sSpeed:%s %-12s %sData:%s %s",
                JCrawl.DIM, JCrawl.RESET, queueSize,
                JCrawl.DIM, JCrawl.RESET, activeT, engine.getThreadCount(),
                JCrawl.DIM, JCrawl.RESET, JCrawl.formatBytes((long) speed) + "/s",
                JCrawl.DIM, JCrawl.RESET, JCrawl.formatBytes(totalB));
        row(sb, statsLine1);

        // Stats row 2
        long errors = stats.errorCount.get();
        long retries = stats.retryCount.get();
        long redirects = stats.redirectCount.get();
        long skipped = stats.skippedCount.get();
        String statsLine2 = String.format(
                "  %sErrors:%s %-8d %sRetries:%s %-10d %sRedirects:%s %-8d %sSkipped:%s %d",
                JCrawl.DIM, JCrawl.RESET, errors,
                JCrawl.DIM, JCrawl.RESET, retries,
                JCrawl.DIM, JCrawl.RESET, redirects,
                JCrawl.DIM, JCrawl.RESET, skipped);
        row(sb, statsLine2);

        // Separator
        separator(sb);

        // Live log header
        row(sb, "  " + JCrawl.DIM + "Live log:" + JCrawl.RESET);

        // Log entries
        List<LogEntry> snapshot;
        synchronized (logBuffer) {
            int start = Math.max(0, logBuffer.size() - LOG_LINES);
            snapshot = new ArrayList<>(logBuffer.subList(start, logBuffer.size()));
        }

        SimpleDateFormat sdf = new SimpleDateFormat("HH:mm:ss");
        for (int i = 0; i < LOG_LINES; i++) {
            if (i < snapshot.size()) {
                LogEntry e = snapshot.get(i);
                row(sb, formatLogEntry(e, sdf));
            } else {
                row(sb, "");
            }
        }

        // Separator
        separator(sb);

        // Controls
        row(sb, "  " + JCrawl.DIM + "[P]" + JCrawl.RESET + "ause  "
                + JCrawl.DIM + "[R]" + JCrawl.RESET + "esume  "
                + JCrawl.DIM + "[Q]" + JCrawl.RESET + "uit  "
                + JCrawl.DIM + "[+/-]" + JCrawl.RESET + " Threads  "
                + JCrawl.DIM + "[S]" + JCrawl.RESET + "ave state");

        // Bottom border
        sb.append(JCrawl.CYAN).append("  \u255A").append("\u2550".repeat(WIDTH)).append("\u255D").append(JCrawl.RESET).append('\n');

        out.print(sb);
        out.flush();
    }

    // --- Helpers ---

    private String progressBar(String label, long done, long total, int barWidth) {
        double pct = total > 0 ? (double) done / total : 0;
        pct = Math.min(1.0, pct);
        int filled = (int) (pct * barWidth);
        int empty = barWidth - filled;
        String bar = JCrawl.GREEN + "\u2588".repeat(filled) + JCrawl.DIM + "\u2591".repeat(empty) + JCrawl.RESET;
        return String.format("%-7s%s %d/%d", label, bar, done, total);
    }

    private String formatLogEntry(LogEntry e, SimpleDateFormat sdf) {
        String time = sdf.format(new Date(e.timestamp));
        String path = e.url != null ? truncate(e.url, 42) : "";
        String msg = e.message != null ? e.message : "";

        switch (e.level) {
            case SUCCESS:
                return "  " + JCrawl.DIM + time + JCrawl.RESET + "  "
                        + JCrawl.GREEN + "\u2713 " + JCrawl.RESET + padRight(path, 44)
                        + JCrawl.DIM + rightAlign(msg, 18) + JCrawl.RESET;
            case ERROR:
                return "  " + JCrawl.DIM + time + JCrawl.RESET + "  "
                        + JCrawl.RED + "\u2717 " + padRight(path, 44)
                        + rightAlign(msg, 18) + JCrawl.RESET;
            case WARN:
                return "  " + JCrawl.DIM + time + JCrawl.RESET + "  "
                        + JCrawl.YELLOW + "\u21BB " + padRight(path, 44)
                        + rightAlign(msg, 18) + JCrawl.RESET;
            case INFO:
                return "  " + JCrawl.DIM + time + JCrawl.RESET + "  "
                        + JCrawl.CYAN + "\u2022 " + msg + JCrawl.RESET;
            case REDIRECT:
                return "  " + JCrawl.DIM + time + JCrawl.RESET + "  "
                        + JCrawl.CYAN + "\u2192 " + padRight(path, 44)
                        + rightAlign(msg, 18) + JCrawl.RESET;
            case RETRY:
                return "  " + JCrawl.DIM + time + JCrawl.RESET + "  "
                        + JCrawl.YELLOW + "\u21BB " + padRight(path, 44)
                        + rightAlign(msg, 18) + JCrawl.RESET;
            default:
                return "  " + time + "  " + path + "  " + msg;
        }
    }

    private void row(StringBuilder sb, String content) {
        sb.append(JCrawl.CYAN).append("  \u2551").append(JCrawl.RESET);
        sb.append(CLEAR_LINE);
        // Content is rendered with ANSI codes, so we can't accurately pad —
        // just print it and close the right border on the next-ish column
        sb.append(content);
        // Jump to column WIDTH+4 for the right border
        sb.append(CSI).append(WIDTH + 4).append('G');
        sb.append(JCrawl.CYAN).append("\u2551").append(JCrawl.RESET);
        sb.append('\n');
    }

    private void separator(StringBuilder sb) {
        sb.append(JCrawl.CYAN).append("  \u2560").append("\u2550".repeat(WIDTH)).append("\u2563").append(JCrawl.RESET).append('\n');
    }

    static String truncate(String s, int maxLen) {
        if (s == null) return "";
        if (s.length() <= maxLen) return s;
        if (maxLen <= 5) return s.substring(0, maxLen);
        int keep = maxLen - 3;
        int head = keep / 2;
        int tail = keep - head;
        return s.substring(0, head) + "..." + s.substring(s.length() - tail);
    }

    private static String padRight(String s, int len) {
        if (s.length() >= len) return s.substring(0, len);
        return s + " ".repeat(len - s.length());
    }

    private static String rightAlign(String s, int len) {
        if (s.length() >= len) return s.substring(0, len);
        return " ".repeat(len - s.length()) + s;
    }
}
