package com.jcrawl.engine;

import com.jcrawl.model.HttpResponse;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.CookieHandler;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.HttpURLConnection;
import java.net.URI;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.GZIPInputStream;
import java.util.zip.InflaterInputStream;

public class HttpEngine {

    public interface HttpEventListener {
        void onRedirect(String fromUrl, String toUrl, int statusCode);
        void onRetry(String url, int attempt);
    }

    private static final String[] USER_AGENTS = {
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36",
        "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36",
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36",
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:121.0) Gecko/20100101 Firefox/121.0",
        "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.2 Safari/605.1.15"
    };

    private static final int MAX_REDIRECTS = 10;
    private static final int MAX_RETRIES = 3;
    private static final int[] RETRY_CODES = {429, 500, 502, 503, 504};

    private final AtomicInteger uaIndex = new AtomicInteger(0);
    private int connectTimeoutMs = 15000;
    private int readTimeoutMs = 30000;
    private long maxFileSize = 100L * 1024 * 1024;
    private String customUserAgent;
    private String acceptLanguage = "en-US,en;q=0.9";
    private boolean followRedirects = true;
    private HttpEventListener eventListener;

    public HttpEngine() {
        CookieManager cm = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        CookieHandler.setDefault(cm);
    }

    public void setConnectTimeoutMs(int ms) { this.connectTimeoutMs = ms; }
    public void setReadTimeoutMs(int ms) { this.readTimeoutMs = ms; }
    public void setMaxFileSize(long bytes) { this.maxFileSize = bytes; }
    public void setCustomUserAgent(String ua) { this.customUserAgent = ua; }
    public void setAcceptLanguage(String lang) { this.acceptLanguage = lang; }
    public void setFollowRedirects(boolean follow) { this.followRedirects = follow; }
    public void setEventListener(HttpEventListener listener) { this.eventListener = listener; }

    public HttpResponse fetch(String url) {
        long startTime = System.currentTimeMillis();
        String currentUrl = url;

        for (int retry = 0; retry <= MAX_RETRIES; retry++) {
            if (retry > 0) {
                long backoff = (1L << (retry - 1)) * 1000;
                try { Thread.sleep(backoff); } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return HttpResponse.error(url, "Interrupted", elapsed(startTime));
                }
            }

            currentUrl = url;
            int redirectCount = 0;

            while (redirectCount < MAX_REDIRECTS) {
                HttpURLConnection conn = null;
                try {
                    conn = (HttpURLConnection) new URI(currentUrl).toURL().openConnection();
                    conn.setInstanceFollowRedirects(false);
                    conn.setConnectTimeout(connectTimeoutMs);
                    conn.setReadTimeout(readTimeoutMs);
                    conn.setRequestProperty("User-Agent", getNextUserAgent());
                    conn.setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8");
                    conn.setRequestProperty("Accept-Language", acceptLanguage);
                    conn.setRequestProperty("Accept-Encoding", "gzip, deflate");
                    conn.setRequestProperty("Connection", "keep-alive");
                    conn.connect();

                    int code = conn.getResponseCode();

                    // Redirect
                    if (followRedirects && code >= 300 && code < 400) {
                        String location = conn.getHeaderField("Location");
                        if (location != null) {
                            String redirectFrom = currentUrl;
                            currentUrl = resolveRedirect(currentUrl, location);
                            if (eventListener != null) {
                                eventListener.onRedirect(redirectFrom, currentUrl, code);
                            }
                            redirectCount++;
                            conn.disconnect();
                            continue;
                        }
                    }

                    // Retryable error
                    if (isRetryable(code) && retry < MAX_RETRIES) {
                        if (eventListener != null) {
                            eventListener.onRetry(currentUrl, retry + 1);
                        }
                        String retryAfter = conn.getHeaderField("Retry-After");
                        if (retryAfter != null) {
                            try {
                                long wait = Long.parseLong(retryAfter) * 1000;
                                Thread.sleep(Math.min(wait, 30000));
                            } catch (Exception ignored) {}
                        }
                        conn.disconnect();
                        break; // Go to retry loop
                    }

                    // Check size before downloading
                    long contentLength = conn.getContentLengthLong();
                    if (contentLength > maxFileSize) {
                        conn.disconnect();
                        return HttpResponse.builder()
                                .statusCode(code)
                                .finalUrl(currentUrl)
                                .skipped(true)
                                .errorMessage("File too large: " + contentLength + " bytes")
                                .durationMs(elapsed(startTime))
                                .build();
                    }

                    // Read body
                    String contentType = conn.getContentType();
                    byte[] body = readBody(conn);

                    return HttpResponse.builder()
                            .statusCode(code)
                            .headers(conn.getHeaderFields())
                            .body(body)
                            .contentType(contentType)
                            .finalUrl(currentUrl)
                            .durationMs(elapsed(startTime))
                            .build();

                } catch (Exception e) {
                    if (conn != null) conn.disconnect();
                    if (retry >= MAX_RETRIES) {
                        return HttpResponse.error(currentUrl, e.getClass().getSimpleName() + ": " + e.getMessage(), elapsed(startTime));
                    }
                    if (eventListener != null) {
                        eventListener.onRetry(currentUrl, retry + 1);
                    }
                    break; // Go to retry loop
                }
            }

            if (redirectCount >= MAX_REDIRECTS) {
                return HttpResponse.error(currentUrl, "Too many redirects", elapsed(startTime));
            }
        }

        return HttpResponse.error(currentUrl, "Max retries exceeded", elapsed(startTime));
    }

    private byte[] readBody(HttpURLConnection conn) throws Exception {
        String encoding = conn.getContentEncoding();
        InputStream raw;
        try {
            raw = conn.getInputStream();
        } catch (Exception e) {
            raw = conn.getErrorStream();
            if (raw == null) return new byte[0];
        }

        InputStream in = raw;
        if ("gzip".equalsIgnoreCase(encoding)) {
            in = new GZIPInputStream(raw);
        } else if ("deflate".equalsIgnoreCase(encoding)) {
            in = new InflaterInputStream(raw);
        }

        ByteArrayOutputStream bos = new ByteArrayOutputStream(8192);
        byte[] buf = new byte[8192];
        long total = 0;
        int n;
        while ((n = in.read(buf)) != -1) {
            total += n;
            if (total > maxFileSize) {
                in.close();
                return bos.toByteArray();
            }
            bos.write(buf, 0, n);
        }
        in.close();
        return bos.toByteArray();
    }

    private String getNextUserAgent() {
        if (customUserAgent != null && !customUserAgent.isEmpty()) {
            return customUserAgent;
        }
        int idx = uaIndex.getAndIncrement() % USER_AGENTS.length;
        return USER_AGENTS[idx];
    }

    private String resolveRedirect(String base, String location) {
        try {
            if (location.startsWith("http://") || location.startsWith("https://")) {
                return location;
            }
            return new URI(base).resolve(location).toString();
        } catch (Exception e) {
            return location;
        }
    }

    private boolean isRetryable(int code) {
        for (int rc : RETRY_CODES) {
            if (rc == code) return true;
        }
        return false;
    }

    private long elapsed(long startMs) {
        return System.currentTimeMillis() - startMs;
    }
}
