package jcrawl;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

class CrawlState {

    private static final String STATE_FILE = ".jcrawl-state.json";
    private static final String STATE_TMP  = ".jcrawl-state.json.tmp";

    String seedUrl;
    String domain;
    List<TaskEntry> frontier = new ArrayList<>();
    Set<String> visited = new LinkedHashSet<>();
    long pagesFound;
    long pagesDownloaded;
    long assetsFound;
    long assetsDownloaded;
    long totalBytes;
    long errorCount;
    long timestamp;
    // Config snapshot
    int threads;
    int delay;
    int maxDepth;
    String outputDir;

    static class TaskEntry {
        String url;
        int depth;
        String referrer;
        String kind;

        TaskEntry(String url, int depth, String referrer, String kind) {
            this.url = url;
            this.depth = depth;
            this.referrer = referrer;
            this.kind = kind;
        }
    }

    // --- Save ---

    static void save(CrawlEngine engine) {
        if (engine.fileManager == null) return;

        CrawlState state = new CrawlState();
        state.seedUrl = engine.getSeedUrl();
        state.domain = engine.getDomain();
        state.timestamp = System.currentTimeMillis();

        // Snapshot frontier
        for (CrawlTask t : engine.frontier) {
            state.frontier.add(new TaskEntry(t.url, t.depth, t.referrer, t.kind.name()));
        }

        // Snapshot visited
        state.visited.addAll(engine.visited);

        // Counters
        CrawlStats s = engine.stats;
        state.pagesFound = s.pagesFound.get();
        state.pagesDownloaded = s.pagesDownloaded.get();
        state.assetsFound = s.assetsFound.get();
        state.assetsDownloaded = s.assetsDownloaded.get();
        state.totalBytes = s.totalBytes.get();
        state.errorCount = s.errorCount.get();

        // Config
        Config cfg = engine.getConfig();
        state.threads = cfg.threads;
        state.delay = cfg.delay;
        state.maxDepth = cfg.maxDepth;
        state.outputDir = cfg.outputDir;

        // Serialize and write atomically
        String json = state.toJson();
        Path dir = Paths.get(cfg.outputDir);
        Path tmp = dir.resolve(STATE_TMP);
        Path target = dir.resolve(STATE_FILE);

        try {
            Files.createDirectories(dir);
            Files.write(tmp, json.getBytes(StandardCharsets.UTF_8));
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            // Fallback: non-atomic write
            try {
                Files.write(target, json.getBytes(StandardCharsets.UTF_8));
            } catch (IOException ignored) {
            }
        }
    }

    // --- Load ---

    static CrawlState load(String outputDir) {
        Path path = Paths.get(outputDir, STATE_FILE);
        if (!Files.exists(path)) {
            return null;
        }
        try {
            String json = new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
            return fromJson(json);
        } catch (Exception e) {
            return null;
        }
    }

    // --- Delete ---

    static void delete(String outputDir) {
        try {
            Files.deleteIfExists(Paths.get(outputDir, STATE_FILE));
            Files.deleteIfExists(Paths.get(outputDir, STATE_TMP));
        } catch (IOException ignored) {
        }
    }

    // --- Simple JSON serializer (no library) ---

    private String toJson() {
        StringBuilder sb = new StringBuilder(65536);
        sb.append("{\n");
        jsonStr(sb, "seedUrl", seedUrl); sb.append(",\n");
        jsonStr(sb, "domain", domain); sb.append(",\n");
        jsonNum(sb, "timestamp", timestamp); sb.append(",\n");
        jsonNum(sb, "pagesFound", pagesFound); sb.append(",\n");
        jsonNum(sb, "pagesDownloaded", pagesDownloaded); sb.append(",\n");
        jsonNum(sb, "assetsFound", assetsFound); sb.append(",\n");
        jsonNum(sb, "assetsDownloaded", assetsDownloaded); sb.append(",\n");
        jsonNum(sb, "totalBytes", totalBytes); sb.append(",\n");
        jsonNum(sb, "errorCount", errorCount); sb.append(",\n");
        jsonNum(sb, "threads", threads); sb.append(",\n");
        jsonNum(sb, "delay", delay); sb.append(",\n");
        jsonNum(sb, "maxDepth", maxDepth); sb.append(",\n");
        jsonStr(sb, "outputDir", outputDir); sb.append(",\n");

        // Visited array
        sb.append("  \"visited\": [\n");
        int vi = 0;
        for (String v : visited) {
            sb.append("    ").append(escapeJson(v));
            if (++vi < visited.size()) sb.append(',');
            sb.append('\n');
        }
        sb.append("  ],\n");

        // Frontier array
        sb.append("  \"frontier\": [\n");
        for (int i = 0; i < frontier.size(); i++) {
            TaskEntry te = frontier.get(i);
            sb.append("    {");
            sb.append("\"url\":").append(escapeJson(te.url)).append(',');
            sb.append("\"depth\":").append(te.depth).append(',');
            sb.append("\"referrer\":").append(escapeJson(te.referrer)).append(',');
            sb.append("\"kind\":").append(escapeJson(te.kind));
            sb.append('}');
            if (i < frontier.size() - 1) sb.append(',');
            sb.append('\n');
        }
        sb.append("  ]\n");

        sb.append("}\n");
        return sb.toString();
    }

    private static void jsonStr(StringBuilder sb, String key, String value) {
        sb.append("  ").append(escapeJson(key)).append(": ").append(escapeJson(value));
    }

    private static void jsonNum(StringBuilder sb, String key, long value) {
        sb.append("  ").append(escapeJson(key)).append(": ").append(value);
    }

    private static String escapeJson(String s) {
        if (s == null) return "null";
        StringBuilder sb = new StringBuilder(s.length() + 8);
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"':  sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default:
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
            }
        }
        sb.append('"');
        return sb.toString();
    }

    // --- Simple JSON parser (minimal, handles our format) ---

    private static CrawlState fromJson(String json) {
        CrawlState state = new CrawlState();
        state.seedUrl = extractString(json, "seedUrl");
        state.domain = extractString(json, "domain");
        state.timestamp = extractLong(json, "timestamp");
        state.pagesFound = extractLong(json, "pagesFound");
        state.pagesDownloaded = extractLong(json, "pagesDownloaded");
        state.assetsFound = extractLong(json, "assetsFound");
        state.assetsDownloaded = extractLong(json, "assetsDownloaded");
        state.totalBytes = extractLong(json, "totalBytes");
        state.errorCount = extractLong(json, "errorCount");
        state.threads = (int) extractLong(json, "threads");
        state.delay = (int) extractLong(json, "delay");
        state.maxDepth = (int) extractLong(json, "maxDepth");
        state.outputDir = extractString(json, "outputDir");

        // Parse visited array
        String visitedBlock = extractArray(json, "visited");
        if (visitedBlock != null) {
            int pos = 0;
            while (pos < visitedBlock.length()) {
                int qStart = visitedBlock.indexOf('"', pos);
                if (qStart < 0) break;
                int qEnd = findClosingQuote(visitedBlock, qStart + 1);
                if (qEnd < 0) break;
                state.visited.add(unescapeJson(visitedBlock.substring(qStart + 1, qEnd)));
                pos = qEnd + 1;
            }
        }

        // Parse frontier array
        String frontierBlock = extractArray(json, "frontier");
        if (frontierBlock != null) {
            int pos = 0;
            while (pos < frontierBlock.length()) {
                int objStart = frontierBlock.indexOf('{', pos);
                if (objStart < 0) break;
                int objEnd = frontierBlock.indexOf('}', objStart);
                if (objEnd < 0) break;
                String obj = frontierBlock.substring(objStart, objEnd + 1);
                String url = extractString(obj, "url");
                int depth = (int) extractLong(obj, "depth");
                String referrer = extractString(obj, "referrer");
                String kind = extractString(obj, "kind");
                if (url != null) {
                    state.frontier.add(new TaskEntry(url, depth, referrer, kind != null ? kind : "PAGE"));
                }
                pos = objEnd + 1;
            }
        }

        return state;
    }

    private static String extractString(String json, String key) {
        String search = "\"" + key + "\":";
        int idx = json.indexOf(search);
        if (idx < 0) {
            search = "\"" + key + "\": ";
            idx = json.indexOf(search);
        }
        if (idx < 0) return null;
        int valStart = idx + search.length();
        // Skip whitespace
        while (valStart < json.length() && json.charAt(valStart) == ' ') valStart++;
        if (valStart >= json.length()) return null;
        if (json.charAt(valStart) == 'n') return null; // null
        if (json.charAt(valStart) != '"') return null;
        int qEnd = findClosingQuote(json, valStart + 1);
        if (qEnd < 0) return null;
        return unescapeJson(json.substring(valStart + 1, qEnd));
    }

    private static long extractLong(String json, String key) {
        String search = "\"" + key + "\":";
        int idx = json.indexOf(search);
        if (idx < 0) {
            search = "\"" + key + "\": ";
            idx = json.indexOf(search);
        }
        if (idx < 0) return 0;
        int valStart = idx + search.length();
        while (valStart < json.length() && json.charAt(valStart) == ' ') valStart++;
        int valEnd = valStart;
        while (valEnd < json.length() && (Character.isDigit(json.charAt(valEnd)) || json.charAt(valEnd) == '-')) valEnd++;
        if (valEnd == valStart) return 0;
        try {
            return Long.parseLong(json.substring(valStart, valEnd));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static String extractArray(String json, String key) {
        String search = "\"" + key + "\":";
        int idx = json.indexOf(search);
        if (idx < 0) {
            search = "\"" + key + "\": ";
            idx = json.indexOf(search);
        }
        if (idx < 0) return null;
        int bracket = json.indexOf('[', idx + search.length());
        if (bracket < 0) return null;
        int depth = 1;
        int pos = bracket + 1;
        while (pos < json.length() && depth > 0) {
            char c = json.charAt(pos);
            if (c == '[') depth++;
            else if (c == ']') depth--;
            else if (c == '"') {
                int end = findClosingQuote(json, pos + 1);
                if (end > 0) pos = end;
            }
            pos++;
        }
        return json.substring(bracket + 1, pos - 1);
    }

    private static int findClosingQuote(String s, int from) {
        for (int i = from; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\') { i++; continue; }
            if (c == '"') return i;
        }
        return -1;
    }

    private static String unescapeJson(String s) {
        if (s == null || !s.contains("\\")) return s;
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char next = s.charAt(++i);
                switch (next) {
                    case '"': sb.append('"'); break;
                    case '\\': sb.append('\\'); break;
                    case 'n': sb.append('\n'); break;
                    case 'r': sb.append('\r'); break;
                    case 't': sb.append('\t'); break;
                    case 'u':
                        if (i + 4 < s.length()) {
                            try {
                                int code = Integer.parseInt(s.substring(i + 1, i + 5), 16);
                                sb.append((char) code);
                                i += 4;
                            } catch (NumberFormatException e) {
                                sb.append('u');
                            }
                        }
                        break;
                    default: sb.append(next);
                }
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }
}
