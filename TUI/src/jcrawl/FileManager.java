package jcrawl;

import java.io.IOException;
import java.net.MalformedURLException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

class FileManager {
    private final String outputDir;
    private final String domain;

    final AtomicLong totalBytesWritten = new AtomicLong();
    final AtomicLong totalFilesSaved = new AtomicLong();
    final AtomicLong dupesSkipped = new AtomicLong();

    private final Map<String, String> hashIndex = new HashMap<>();

    private static final Map<String, String> MIME_MAP = new HashMap<>();

    static {
        MIME_MAP.put("text/html", ".html");
        MIME_MAP.put("text/css", ".css");
        MIME_MAP.put("text/plain", ".txt");
        MIME_MAP.put("text/xml", ".xml");
        MIME_MAP.put("text/csv", ".csv");
        MIME_MAP.put("text/calendar", ".ics");
        MIME_MAP.put("text/markdown", ".md");
        MIME_MAP.put("text/javascript", ".js");
        MIME_MAP.put("application/javascript", ".js");
        MIME_MAP.put("application/x-javascript", ".js");
        MIME_MAP.put("application/ecmascript", ".js");
        MIME_MAP.put("application/json", ".json");
        MIME_MAP.put("application/ld+json", ".json");
        MIME_MAP.put("application/xml", ".xml");
        MIME_MAP.put("application/xhtml+xml", ".html");
        MIME_MAP.put("application/pdf", ".pdf");
        MIME_MAP.put("application/zip", ".zip");
        MIME_MAP.put("application/gzip", ".gz");
        MIME_MAP.put("application/x-gzip", ".gz");
        MIME_MAP.put("application/x-tar", ".tar");
        MIME_MAP.put("application/x-bzip2", ".bz2");
        MIME_MAP.put("application/x-7z-compressed", ".7z");
        MIME_MAP.put("application/x-rar-compressed", ".rar");
        MIME_MAP.put("application/wasm", ".wasm");
        MIME_MAP.put("application/manifest+json", ".json");
        MIME_MAP.put("application/rss+xml", ".xml");
        MIME_MAP.put("application/atom+xml", ".xml");
        MIME_MAP.put("application/vnd.ms-fontobject", ".eot");
        MIME_MAP.put("application/x-font-ttf", ".ttf");
        MIME_MAP.put("application/x-font-opentype", ".otf");
        MIME_MAP.put("application/x-font-woff", ".woff");
        MIME_MAP.put("application/font-woff", ".woff");
        MIME_MAP.put("application/font-woff2", ".woff2");
        MIME_MAP.put("application/octet-stream", ".bin");
        MIME_MAP.put("application/x-shockwave-flash", ".swf");
        MIME_MAP.put("image/png", ".png");
        MIME_MAP.put("image/jpeg", ".jpg");
        MIME_MAP.put("image/gif", ".gif");
        MIME_MAP.put("image/svg+xml", ".svg");
        MIME_MAP.put("image/webp", ".webp");
        MIME_MAP.put("image/avif", ".avif");
        MIME_MAP.put("image/bmp", ".bmp");
        MIME_MAP.put("image/tiff", ".tiff");
        MIME_MAP.put("image/x-icon", ".ico");
        MIME_MAP.put("image/vnd.microsoft.icon", ".ico");
        MIME_MAP.put("image/apng", ".apng");
        MIME_MAP.put("font/woff", ".woff");
        MIME_MAP.put("font/woff2", ".woff2");
        MIME_MAP.put("font/ttf", ".ttf");
        MIME_MAP.put("font/otf", ".otf");
        MIME_MAP.put("font/sfnt", ".otf");
        MIME_MAP.put("font/collection", ".ttc");
        MIME_MAP.put("video/mp4", ".mp4");
        MIME_MAP.put("video/webm", ".webm");
        MIME_MAP.put("video/ogg", ".ogv");
        MIME_MAP.put("video/mpeg", ".mpeg");
        MIME_MAP.put("video/3gpp", ".3gp");
        MIME_MAP.put("video/x-flv", ".flv");
        MIME_MAP.put("video/x-msvideo", ".avi");
        MIME_MAP.put("audio/mpeg", ".mp3");
        MIME_MAP.put("audio/ogg", ".ogg");
        MIME_MAP.put("audio/wav", ".wav");
        MIME_MAP.put("audio/webm", ".weba");
        MIME_MAP.put("audio/aac", ".aac");
        MIME_MAP.put("audio/flac", ".flac");
        MIME_MAP.put("audio/midi", ".midi");
        MIME_MAP.put("audio/x-wav", ".wav");
    }

    FileManager(String outputDir, String domain) {
        this.outputDir = outputDir;
        this.domain = domain;
    }

    Path saveToDisk(String url, byte[] content, String contentType) {
        if (content == null || content.length == 0) {
            return null;
        }

        String hash = sha256Hex(content);
        synchronized (hashIndex) {
            if (hashIndex.containsKey(hash)) {
                dupesSkipped.incrementAndGet();
                return null;
            }
        }

        Path localPath = urlToLocalPath(url, contentType);
        try {
            Files.createDirectories(localPath.getParent());
            Files.write(localPath, content);

            synchronized (hashIndex) {
                hashIndex.put(hash, localPath.toString());
            }
            totalBytesWritten.addAndGet(content.length);
            totalFilesSaved.incrementAndGet();
            return localPath;
        } catch (IOException e) {
            return null;
        }
    }

    Path urlToLocalPath(String url, String contentType) {
        String path;
        String query = null;
        try {
            URL parsed = new URL(url);
            path = parsed.getPath();
            query = parsed.getQuery();
        } catch (MalformedURLException e) {
            path = "/unknown";
        }
        if (path == null || path.isEmpty() || path.equals("/")) {
            path = "/index.html";
        }

        if (query != null && !query.isEmpty()) {
            String sanitizedQuery = query.replaceAll("[=&]", "_");
            int lastDot = path.lastIndexOf('.');
            int lastSlash = path.lastIndexOf('/');
            if (lastDot > lastSlash && lastDot > 0) {
                String base = path.substring(0, lastDot);
                String ext = path.substring(lastDot);
                path = base + "_" + sanitizedQuery + ext;
            } else {
                path = path + "_" + sanitizedQuery;
            }
        }

        String lastSegment = path.substring(path.lastIndexOf('/') + 1);
        if (!lastSegment.contains(".")) {
            String ext = mimeToExtension(contentType);
            if (path.endsWith("/")) {
                path = path + "index" + ext;
            } else {
                path = path + ext;
            }
        }

        String[] segments = path.split("/");
        StringBuilder clean = new StringBuilder();
        for (String seg : segments) {
            if (seg.isEmpty()) {
                continue;
            }
            clean.append('/').append(sanitizeFilename(seg));
        }
        if (clean.length() == 0) {
            clean.append("/index.html");
        }

        return Paths.get(outputDir, domain, clean.toString());
    }

    private String mimeToExtension(String contentType) {
        if (contentType == null) {
            return ".bin";
        }
        String mime = contentType.toLowerCase().trim();
        int semi = mime.indexOf(';');
        if (semi > 0) {
            mime = mime.substring(0, semi).trim();
        }
        String ext = MIME_MAP.get(mime);
        return ext != null ? ext : ".bin";
    }

    private String sanitizeFilename(String name) {
        String sanitized = name.replaceAll("[<>:\"|?*\\\\]", "_");
        if (sanitized.length() > 200) {
            int dot = sanitized.lastIndexOf('.');
            if (dot > 0 && sanitized.length() - dot <= 10) {
                String ext = sanitized.substring(dot);
                sanitized = sanitized.substring(0, 200 - ext.length()) + ext;
            } else {
                sanitized = sanitized.substring(0, 200);
            }
        }
        return sanitized;
    }

    private String sha256Hex(byte[] data) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(data);
            StringBuilder hex = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                hex.append(String.format("%02x", b & 0xff));
            }
            return hex.toString();
        } catch (Exception e) {
            return Integer.toHexString(Arrays.hashCode(data));
        }
    }

    String formatSize(long bytes) {
        return JCrawl.formatBytes(bytes);
    }
}
