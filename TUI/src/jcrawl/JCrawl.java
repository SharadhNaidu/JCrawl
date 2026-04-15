package jcrawl;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.Charset;

public class JCrawl {

    static final String VERSION = "2.0";

    static final String RESET = "\033[0m";
    static final String BOLD = "\033[1m";
    static final String DIM = "\033[2m";
    static final String RED = "\033[31m";
    static final String GREEN = "\033[32m";
    static final String YELLOW = "\033[33m";
    static final String BLUE = "\033[34m";
    static final String MAGENTA = "\033[35m";
    static final String CYAN = "\033[36m";
    static final String WHITE = "\033[37m";

    static final boolean ASCII_UI = detectAsciiUi();
    static final String BOX_H  = ASCII_UI ? "-" : "\u2550";
    static final String BOX_V  = ASCII_UI ? "|" : "\u2551";
    static final String BOX_TL = ASCII_UI ? "+" : "\u2554";
    static final String BOX_TR = ASCII_UI ? "+" : "\u2557";
    static final String BOX_BL = ASCII_UI ? "+" : "\u255A";
    static final String BOX_BR = ASCII_UI ? "+" : "\u255D";
    static final String BOX_SL = ASCII_UI ? "+" : "\u2560";
    static final String BOX_SR = ASCII_UI ? "+" : "\u2563";

    static final String ICON_SUCCESS = ASCII_UI ? "OK" : "\u2713";
    static final String ICON_ERROR = ASCII_UI ? "X" : "\u2717";
    static final String ICON_WARN = ASCII_UI ? "~>" : "\u21BB";
    static final String ICON_INFO = ASCII_UI ? "-" : "\u2022";
    static final String ICON_REDIRECT = ASCII_UI ? "->" : "\u2192";

    public static void main(String[] args) {
        Config config = Config.parse(args);

        if (config.showHelp) {
            printHelp();
            return;
        }
        if (config.showVersion) {
            System.out.println("JCrawl v" + VERSION);
            return;
        }

        printBanner();

        String seedUrl = config.seedUrl;
        if (seedUrl == null) {
            System.out.print(CYAN + BOLD + "  Enter URL to crawl: " + RESET);
            try {
                BufferedReader reader = new BufferedReader(new InputStreamReader(System.in));
                seedUrl = reader.readLine();
            } catch (IOException e) {
                System.out.println(RED + "  Failed to read input." + RESET);
                return;
            }
            if (seedUrl == null || seedUrl.trim().isEmpty()) {
                System.out.println(RED + "  No URL provided. Exiting." + RESET);
                return;
            }
            seedUrl = seedUrl.trim();
        }

        if (!seedUrl.startsWith("http://") && !seedUrl.startsWith("https://")) {
            seedUrl = "https://" + seedUrl;
        }

        System.out.println(CYAN + "  Target: " + BOLD + seedUrl + RESET);
        System.out.println();

        CrawlEngine crawler = new CrawlEngine(config);
        crawler.start(seedUrl);
    }

    static void printBanner() {
        String C = CYAN + BOLD;
        System.out.println();
        System.out.println(C + "      \u2588\u2588\u2557 \u2588\u2588\u2588\u2588\u2588\u2588\u2557\u2588\u2588\u2588\u2588\u2588\u2588\u2557  \u2588\u2588\u2588\u2588\u2588\u2557 \u2588\u2588\u2557    \u2588\u2588\u2557\u2588\u2588\u2557     " + RESET);
        System.out.println(C + "      \u2588\u2588\u2551\u2588\u2588\u2554\u2550\u2550\u2550\u2550\u255D\u2588\u2588\u2554\u2550\u2550\u2588\u2588\u2557\u2588\u2588\u2554\u2550\u2550\u2588\u2588\u2557\u2588\u2588\u2551    \u2588\u2588\u2551\u2588\u2588\u2551     " + RESET);
        System.out.println(C + "      \u2588\u2588\u2551\u2588\u2588\u2551     \u2588\u2588\u2588\u2588\u2588\u2588\u2554\u255D\u2588\u2588\u2588\u2588\u2588\u2588\u2588\u2551\u2588\u2588\u2551 \u2588\u2557 \u2588\u2588\u2551\u2588\u2588\u2551     " + RESET);
        System.out.println(C + " \u2588\u2588   \u2588\u2588\u2551\u2588\u2588\u2551     \u2588\u2588\u2554\u2550\u2550\u2588\u2588\u2557\u2588\u2588\u2554\u2550\u2550\u2588\u2588\u2551\u2588\u2588\u2551\u2588\u2588\u2588\u2557\u2588\u2588\u2551\u2588\u2588\u2551     " + RESET);
        System.out.println(C + " \u255A\u2588\u2588\u2588\u2588\u2588\u2554\u255D\u255A\u2588\u2588\u2588\u2588\u2588\u2588\u2557\u2588\u2588\u2551  \u2588\u2588\u2551\u2588\u2588\u2551  \u2588\u2588\u2551\u255A\u2588\u2588\u2588\u2554\u2588\u2588\u2588\u2554\u255D\u2588\u2588\u2588\u2588\u2588\u2588\u2588\u2557" + RESET);
        System.out.println(C + "  \u255A\u2550\u2550\u2550\u2550\u255D  \u255A\u2550\u2550\u2550\u2550\u2550\u255D\u255A\u2550\u255D  \u255A\u2550\u255D\u255A\u2550\u255D  \u255A\u2550\u255D \u255A\u2550\u2550\u255D\u255A\u2550\u2550\u255D \u255A\u2550\u2550\u2550\u2550\u2550\u2550\u255D" + RESET);
        System.out.println(DIM + "                                          v" + VERSION
            + " \u2014 Web Scraper" + RESET);
        System.out.println();
    }

    static void printHelp() {
        printBanner();
        System.out.println("  Usage: java jcrawl.JCrawl [URL] [OPTIONS]");
        System.out.println();
        System.out.println("  Options:");
        System.out.println("    --threads N        Number of concurrent threads (default: 10)");
        System.out.println("    --delay MS         Delay between requests in ms (default: 100)");
        System.out.println("    --max-depth N      Maximum crawl depth (-1 for unlimited)");
        System.out.println("    --output DIR       Output directory (default: OUTPUT/TUI/jcrawl-output)");
        System.out.println("    --max-file-size MB Max file size in MB (0 for unlimited, default: 0)");
        System.out.println("    --user-agent STR   Custom User-Agent string");
        System.out.println("    --ignore-robots    Ignore robots.txt rules");
        System.out.println("    --same-domain-assets  Keep assets on seed domain only");
        System.out.println("    --no-sitemap       Skip sitemap discovery");
        System.out.println("    --no-tui           Disable TUI, use simple console output");
        System.out.println("    --version          Print version");
        System.out.println("    --help             Show this help");
        System.out.println();
    }

    static String formatBytes(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        if (bytes < 1024 * 1024) {
            return String.format("%.1f KB", bytes / 1024.0);
        }
        if (bytes < 1024L * 1024 * 1024) {
            return String.format("%.1f MB", bytes / (1024.0 * 1024));
        }
        return String.format("%.2f GB", bytes / (1024.0 * 1024 * 1024));
    }

    private static boolean detectAsciiUi() {
        String forceAscii = System.getProperty("jcrawl.ascii");
        if (forceAscii != null) {
            return Boolean.parseBoolean(forceAscii);
        }

        String forceUnicode = System.getProperty("jcrawl.unicode");
        if (forceUnicode != null && Boolean.parseBoolean(forceUnicode)) {
            return false;
        }

        String os = System.getProperty("os.name", "").toLowerCase();
        if (os.contains("win")) {
            return true;
        }

        String charset = Charset.defaultCharset().name().toLowerCase();
        return !charset.contains("utf");
    }
}
