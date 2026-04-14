package jcrawl;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

class Config {
    String seedUrl = null;
    int threads = 10;
    int delay = 100;
    int maxDepth = -1;
    String outputDir = defaultOutputDir();
    int maxFileSizeMB = 0;
    long maxFileSizeBytes = Long.MAX_VALUE;
    String userAgent = null;
    boolean ignoreRobots = false;
    boolean noSitemap = false;
    boolean noTui = false;
    boolean includeExternalAssets = true;
    boolean showHelp = false;
    boolean showVersion = false;

    static Config parse(String[] args) {
        Config c = new Config();
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--threads":
                    c.threads = nextInt(args, ++i);
                    break;
                case "--delay":
                    c.delay = nextInt(args, ++i);
                    break;
                case "--max-depth":
                    c.maxDepth = nextInt(args, ++i);
                    break;
                case "--output":
                    c.outputDir = args[++i];
                    break;
                case "--max-file-size":
                    c.maxFileSizeMB = nextInt(args, ++i);
                    if (c.maxFileSizeMB <= 0) {
                        c.maxFileSizeMB = 0;
                        c.maxFileSizeBytes = Long.MAX_VALUE;
                    } else {
                        c.maxFileSizeBytes = (long) c.maxFileSizeMB * 1024 * 1024;
                    }
                    break;
                case "--user-agent":
                    c.userAgent = args[++i];
                    break;
                case "--ignore-robots":
                    c.ignoreRobots = true;
                    break;
                case "--same-domain-assets":
                    c.includeExternalAssets = false;
                    break;
                case "--no-sitemap":
                    c.noSitemap = true;
                    break;
                case "--no-tui":
                    c.noTui = true;
                    break;
                case "--help":
                    c.showHelp = true;
                    break;
                case "--version":
                    c.showVersion = true;
                    break;
                default:
                    if (!args[i].startsWith("--") && c.seedUrl == null) {
                        c.seedUrl = args[i];
                    }
                    break;
            }
        }
        return c;
    }

    private static int nextInt(String[] args, int idx) {
        if (idx < args.length) {
            try {
                return Integer.parseInt(args[idx]);
            } catch (NumberFormatException ignored) {
            }
        }
        return 0;
    }

    private static String defaultOutputDir() {
        Path cwd = Paths.get("").toAbsolutePath().normalize();
        Path cwdOutput = cwd.resolve("OUTPUT");
        if (Files.isDirectory(cwdOutput)) {
            return cwdOutput.resolve("TUI").resolve("jcrawl-output").toString();
        }
        Path parent = cwd.getParent();
        if (parent != null) {
            Path parentOutput = parent.resolve("OUTPUT");
            if (Files.isDirectory(parentOutput)) {
                return parentOutput.resolve("TUI").resolve("jcrawl-output").toString();
            }
        }
        return cwd.resolve("OUTPUT").resolve("TUI").resolve("jcrawl-output").toString();
    }
}
