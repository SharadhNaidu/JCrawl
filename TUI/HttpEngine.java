import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.CookieHandler;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.HttpURLConnection;
import java.net.MalformedURLException;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.util.Date;
import java.util.List;
import java.util.Map;
import javax.net.ssl.SSLHandshakeException;
import java.util.zip.GZIPInputStream;
import java.util.zip.InflaterInputStream;

class HttpEngine {
    private final Config config;
    private final CookieManager cookieManager;
    private int uaRotation = 0;

    private static final int CONNECT_TIMEOUT_MS = 15_000;
    private static final int READ_TIMEOUT_MS = 30_000;
    private static final int MAX_REDIRECTS = 10;
    private static final int MAX_RETRIES = 3;
    private static final long[] BACKOFF = {1_000, 2_000, 4_000};

    private static final String[] USER_AGENTS = {
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
                    + "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/125.0.0.0 Safari/537.36",
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 14_5) "
                    + "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/125.0.0.0 Safari/537.36",
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:126.0) "
                    + "Gecko/20100101 Firefox/126.0",
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 14_5) "
                    + "AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.5 Safari/605.1.15",
            "Mozilla/5.0 (X11; Linux x86_64) "
                    + "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/125.0.0.0 Safari/537.36"
    };

    HttpEngine(Config config) {
        this.config = config;
        this.cookieManager = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        CookieHandler.setDefault(this.cookieManager);
    }

    
    HttpResponse fetch(String url) {
        return doFetch(url, 0);
    }

    private HttpResponse doFetch(String url, int attempt) {
        HttpResponse resp = new HttpResponse();
        String currentUrl = url;

        for (int hop = 0; hop < MAX_REDIRECTS; hop++) {
            HttpURLConnection conn = null;
            try {
                conn = openConnection(currentUrl);

                long declaredLen = conn.getContentLengthLong();
                if (isSizeLimited() && declaredLen > config.maxFileSizeBytes) {
                    resp.statusCode = conn.getResponseCode();
                    resp.finalUrl = currentUrl;
                    resp.skipped = true;
                    disconnect(conn);
                    return resp;
                }

                int code = conn.getResponseCode();
                resp.statusCode = code;
                resp.headers = conn.getHeaderFields();
                resp.contentType = conn.getContentType();

                if (isRedirect(code)) {
                    String location = conn.getHeaderField("Location");
                    disconnect(conn);
                    if (location == null || location.isEmpty()) {
                        resp.errorMessage = "Redirect " + code + " with no Location header";
                        resp.finalUrl = currentUrl;
                        return resp;
                    }
                    currentUrl = resolveUrl(currentUrl, location);
                    if (currentUrl == null) {
                        resp.errorMessage = "Malformed redirect location: " + location;
                        return resp;
                    }
                    continue;
                }

                if (isRetryable(code) && attempt < MAX_RETRIES) {
                    long waitMs = retryDelay(conn, attempt);
                    disconnect(conn);
                    sleep(waitMs);
                    return doFetch(url, attempt + 1);
                }

                resp.body = readBody(conn);
                resp.finalUrl = currentUrl;
                disconnect(conn);
                return resp;

            } catch (FileTooLargeException e) {
                resp.statusCode = safeResponseCode(conn);
                resp.finalUrl = currentUrl;
                resp.skipped = true;
                disconnect(conn);
                return resp;

            } catch (SocketTimeoutException e) {
                disconnect(conn);
                if (attempt < MAX_RETRIES) {
                    sleep(BACKOFF[Math.min(attempt, BACKOFF.length - 1)]);
                    return doFetch(url, attempt + 1);
                }
                resp.errorMessage = "Timeout: " + e.getMessage();
                resp.finalUrl = currentUrl;
                return resp;

            } catch (SSLHandshakeException e) {
                disconnect(conn);
                String fallbackUrl = fallbackWithoutWww(currentUrl, e);
                if (fallbackUrl != null && !fallbackUrl.equals(currentUrl)) {
                    return doFetch(fallbackUrl, attempt);
                }
                resp.errorMessage = "IO error: " + e.getMessage();
                resp.finalUrl = currentUrl;
                return resp;

            } catch (IOException e) {
                disconnect(conn);
                resp.errorMessage = "IO error: " + e.getMessage();
                resp.finalUrl = currentUrl;
                return resp;

            } catch (Exception e) {
                disconnect(conn);
                resp.errorMessage = "Unexpected error: " + e.getClass().getSimpleName()
                        + ": " + e.getMessage();
                resp.finalUrl = currentUrl;
                return resp;
            }
        }

        resp.errorMessage = "Too many redirects (limit " + MAX_REDIRECTS + ")";
        resp.finalUrl = currentUrl;
        return resp;
    }

    private HttpURLConnection openConnection(String url) throws IOException {
        URL urlObj = new URL(url);
        HttpURLConnection conn = (HttpURLConnection) urlObj.openConnection();
        conn.setInstanceFollowRedirects(false);
        conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
        conn.setReadTimeout(READ_TIMEOUT_MS);

        conn.setRequestProperty("User-Agent", nextUserAgent());
        conn.setRequestProperty("Accept",
                "text/html,application/xhtml+xml,application/xml;q=0.9,"
                        + "image/avif,image/webp,*/*;q=0.8");
        conn.setRequestProperty("Accept-Language", "en-US,en;q=0.9");
        conn.setRequestProperty("Accept-Encoding", "gzip, deflate");
        conn.setRequestProperty("Connection", "keep-alive");

        conn.connect();
        return conn;
    }

    private String nextUserAgent() {
        if (config.userAgent != null) {
            return config.userAgent;
        }
        return USER_AGENTS[(uaRotation++) % USER_AGENTS.length];
    }

    private byte[] readBody(HttpURLConnection conn) throws IOException {
        InputStream raw;
        try {
            raw = conn.getInputStream();
        } catch (IOException e) {
            raw = conn.getErrorStream();
            if (raw == null) {
                return new byte[0];
            }
        }

        String encoding = conn.getContentEncoding();
        InputStream in = raw;
        if ("gzip".equalsIgnoreCase(encoding)) {
            in = new GZIPInputStream(raw);
        } else if ("deflate".equalsIgnoreCase(encoding)) {
            in = new InflaterInputStream(raw);
        }

        try (InputStream stream = in) {
            return readAllBytes(stream);
        }
    }

    private byte[] readAllBytes(InputStream in) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream(8192);
        byte[] chunk = new byte[8192];
        long total = 0;
        int n;
        while ((n = in.read(chunk)) != -1) {
            total += n;
            if (isSizeLimited() && total > config.maxFileSizeBytes) {
                throw new FileTooLargeException();
            }
            buf.write(chunk, 0, n);
        }
        return buf.toByteArray();
    }

    private boolean isSizeLimited() {
        return config.maxFileSizeBytes > 0 && config.maxFileSizeBytes != Long.MAX_VALUE;
    }

    private static int safeResponseCode(HttpURLConnection conn) {
        if (conn == null) {
            return 0;
        }
        try {
            return conn.getResponseCode();
        } catch (IOException ignored) {
            return 0;
        }
    }

    private static final class FileTooLargeException extends IOException {
        private static final long serialVersionUID = 1L;
    }

    private long retryDelay(HttpURLConnection conn, int attempt) {
        String ra = conn.getHeaderField("Retry-After");
        if (ra != null) {
            try {
                long secs = Long.parseLong(ra.trim());
                if (secs > 0 && secs < 300) {
                    return secs * 1000;
                }
            } catch (NumberFormatException ignored) {
            }
            try {
                @SuppressWarnings("deprecation")
                long dateMs = Date.parse(ra);
                long delta = dateMs - System.currentTimeMillis();
                if (delta > 0) {
                    return Math.min(delta, 30_000);
                }
            } catch (Exception ignored) {
            }
        }
        return BACKOFF[Math.min(attempt, BACKOFF.length - 1)];
    }

    private static boolean isRedirect(int code) {
        return code == 301 || code == 302 || code == 303
                || code == 307 || code == 308;
    }

    private static boolean isRetryable(int code) {
        return code == 429 || code == 500 || code == 502
                || code == 503 || code == 504;
    }

    private static String resolveUrl(String base, String location) {
        try {
            return new URL(new URL(base), location).toString();
        } catch (MalformedURLException e) {
            return null;
        }
    }

    private static String fallbackWithoutWww(String currentUrl, SSLHandshakeException error) {
        String msg = error != null && error.getMessage() != null
                ? error.getMessage().toLowerCase()
                : "";
        if (!msg.contains("subject alternative dns name matching")) {
            return null;
        }
        try {
            URL parsed = new URL(currentUrl);
            String host = parsed.getHost();
            if (host == null || !host.toLowerCase().startsWith("www.")) {
                return null;
            }
            String noWww = host.substring(4);
            if (noWww.isEmpty()) {
                return null;
            }
            StringBuilder rebuilt = new StringBuilder();
            rebuilt.append(parsed.getProtocol()).append("://").append(noWww);
            if (parsed.getPort() != -1) {
                rebuilt.append(':').append(parsed.getPort());
            }
            String file = parsed.getFile();
            rebuilt.append((file == null || file.isEmpty()) ? "/" : file);
            if (parsed.getRef() != null && !parsed.getRef().isEmpty()) {
                rebuilt.append('#').append(parsed.getRef());
            }
            return rebuilt.toString();
        } catch (MalformedURLException ignored) {
            return null;
        }
    }

    private static void disconnect(HttpURLConnection conn) {
        if (conn != null) {
            try {
                conn.disconnect();
            } catch (Exception ignored) {
            }
        }
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }
}
