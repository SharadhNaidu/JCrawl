package com.jcrawl.engine;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

public class FileManager {

    private static final Map<String, String> MIME_TO_EXT = Map.ofEntries(
            Map.entry("text/html", ".html"),
            Map.entry("text/css", ".css"),
            Map.entry("text/javascript", ".js"),
            Map.entry("application/javascript", ".js"),
            Map.entry("application/x-javascript", ".js"),
            Map.entry("text/plain", ".txt"),
            Map.entry("text/xml", ".xml"),
            Map.entry("application/xml", ".xml"),
            Map.entry("application/json", ".json"),
            Map.entry("application/ld+json", ".json"),
            Map.entry("application/pdf", ".pdf"),
            Map.entry("application/zip", ".zip"),
            Map.entry("application/gzip", ".gz"),
            Map.entry("application/x-tar", ".tar"),
            Map.entry("application/octet-stream", ".bin"),
            Map.entry("image/png", ".png"),
            Map.entry("image/jpeg", ".jpg"),
            Map.entry("image/gif", ".gif"),
            Map.entry("image/svg+xml", ".svg"),
            Map.entry("image/webp", ".webp"),
            Map.entry("image/x-icon", ".ico"),
            Map.entry("image/vnd.microsoft.icon", ".ico"),
            Map.entry("image/bmp", ".bmp"),
            Map.entry("image/tiff", ".tiff"),
            Map.entry("image/avif", ".avif"),
            Map.entry("font/woff", ".woff"),
            Map.entry("font/woff2", ".woff2"),
            Map.entry("font/ttf", ".ttf"),
            Map.entry("font/otf", ".otf"),
            Map.entry("application/font-woff", ".woff"),
            Map.entry("application/font-woff2", ".woff2"),
            Map.entry("application/x-font-ttf", ".ttf"),
            Map.entry("application/x-font-opentype", ".otf"),
            Map.entry("application/vnd.ms-fontobject", ".eot"),
            Map.entry("audio/mpeg", ".mp3"),
            Map.entry("audio/ogg", ".ogg"),
            Map.entry("audio/wav", ".wav"),
            Map.entry("audio/webm", ".weba"),
            Map.entry("video/mp4", ".mp4"),
            Map.entry("video/webm", ".webm"),
            Map.entry("video/ogg", ".ogv"),
            Map.entry("application/xhtml+xml", ".xhtml"),
            Map.entry("application/rss+xml", ".rss"),
            Map.entry("application/atom+xml", ".atom"),
            Map.entry("text/csv", ".csv"),
            Map.entry("application/wasm", ".wasm"),
            Map.entry("application/manifest+json", ".webmanifest"),
            Map.entry("text/cache-manifest", ".appcache"),
            Map.entry("application/x-shockwave-flash", ".swf")
    );

    private final File baseDir;
    private final Set<String> savedHashes = ConcurrentHashMap.newKeySet();
    private final AtomicLong totalBytesWritten = new AtomicLong(0);
    private final long maxTotalBytes;

    public FileManager(String outputDir, long maxTotalBytes) {
        this.baseDir = new File(outputDir);
        this.maxTotalBytes = maxTotalBytes;
        baseDir.mkdirs();
    }

    public File save(String url, byte[] data, String contentType) throws IOException {
        if (data == null || data.length == 0) return null;

        // Dedup check
        String hash = sha256(data);
        if (!savedHashes.add(hash)) return null;

        // Total size limit check (0 = unlimited)
        if (maxTotalBytes > 0 && totalBytesWritten.get() + data.length > maxTotalBytes) {
            return null;
        }

        // Build file path from URL
        File file = buildFilePath(url, contentType);
        file.getParentFile().mkdirs();

        try (FileOutputStream fos = new FileOutputStream(file)) {
            fos.write(data);
        }

        totalBytesWritten.addAndGet(data.length);
        return file;
    }

    public long getTotalBytesWritten() {
        return totalBytesWritten.get();
    }

    private File buildFilePath(String url, String contentType) {
        try {
            URI uri = new URI(url);
            String host = uri.getHost() != null ? sanitize(uri.getHost()) : "unknown";
            String path = uri.getPath();

            if (path == null || path.isEmpty() || path.equals("/")) {
                path = "/index.html";
            }

            // If path has no extension, add one based on content type
            if (!hasExtension(path)) {
                String ext = extensionForMime(contentType);
                path = path + ext;
            }

            // Sanitize each segment
            String[] segments = path.split("/");
            StringBuilder safePath = new StringBuilder();
            for (String seg : segments) {
                if (seg.isEmpty()) continue;
                safePath.append(File.separator).append(sanitize(seg));
            }

            return new File(baseDir, host + safePath);
        } catch (Exception e) {
            String safeName = sanitize(url.replaceAll("[^a-zA-Z0-9._-]", "_"));
            if (safeName.length() > 100) safeName = safeName.substring(0, 100);
            return new File(baseDir, safeName);
        }
    }

    private boolean hasExtension(String path) {
        int lastSlash = path.lastIndexOf('/');
        int lastDot = path.lastIndexOf('.');
        return lastDot > lastSlash && lastDot < path.length() - 1;
    }

    private String extensionForMime(String contentType) {
        if (contentType == null) return ".html";
        String mime = contentType.split(";")[0].trim().toLowerCase();
        return MIME_TO_EXT.getOrDefault(mime, ".html");
    }

    static String sanitize(String name) {
        String safe = name.replaceAll("[<>:\"|?*\\\\]", "_");
        if (safe.length() > 200) safe = safe.substring(0, 200);
        if (safe.isEmpty()) safe = "_";
        return safe;
    }

    private static String sha256(byte[] data) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(data);
            StringBuilder sb = new StringBuilder(64);
            for (byte b : hash) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return String.valueOf(data.length);
        }
    }
}
