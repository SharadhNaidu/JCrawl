package com.jcrawl.util;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

public class UrlNormalizer {

    private static final Set<String> TRACKING_PARAMS = Set.of(
            "utm_source", "utm_medium", "utm_campaign", "utm_term", "utm_content",
            "fbclid", "gclid", "msclkid", "mc_cid", "mc_eid", "ref", "_ga"
    );

    private UrlNormalizer() {}

    public static String normalize(String url, String baseUrl) {
        if (url == null || url.isBlank()) return null;

        url = url.trim();

        // Skip non-http
        if (url.startsWith("data:") || url.startsWith("javascript:") ||
            url.startsWith("mailto:") || url.startsWith("tel:") ||
            url.startsWith("blob:") || url.startsWith("#")) {
            return null;
        }

        try {
            URI resolved;
            if (url.startsWith("http://") || url.startsWith("https://")) {
                resolved = new URI(url);
            } else if (baseUrl != null) {
                URI base = new URI(baseUrl);
                resolved = base.resolve(url);
            } else {
                return null;
            }

            // Rebuild with normalized components
            String scheme = resolved.getScheme() != null ? resolved.getScheme().toLowerCase() : "http";
            String host = resolved.getHost() != null ? resolved.getHost().toLowerCase() : null;
            if (host == null) return null;

            int port = resolved.getPort();
            if ((scheme.equals("http") && port == 80) || (scheme.equals("https") && port == 443)) {
                port = -1;
            }

            String path = resolved.getRawPath();
            if (path == null || path.isEmpty()) path = "/";

            // Remove trailing slash for non-root paths
            if (path.length() > 1 && path.endsWith("/")) {
                path = path.substring(0, path.length() - 1);
            }

            // Normalize query: sort params, remove tracking
            String query = resolved.getRawQuery();
            if (query != null && !query.isEmpty()) {
                query = normalizeQuery(query);
                if (query.isEmpty()) query = null;
            }

            // Strip fragment
            StringBuilder sb = new StringBuilder();
            sb.append(scheme).append("://").append(host);
            if (port > 0) sb.append(':').append(port);
            sb.append(path);
            if (query != null) sb.append('?').append(query);

            return sb.toString();
        } catch (Exception e) {
            return null;
        }
    }

    public static String extractDomain(String url) {
        try {
            URI uri = new URI(url);
            String host = uri.getHost();
            return host != null ? host.toLowerCase() : null;
        } catch (Exception e) {
            return null;
        }
    }

    public static boolean isSameDomain(String url, String domain) {
        String urlDomain = extractDomain(url);
        if (urlDomain == null || domain == null) return false;
        return urlDomain.equals(domain) || urlDomain.endsWith("." + domain);
    }

    private static String normalizeQuery(String query) {
        String[] params = query.split("&");
        return Arrays.stream(params)
                .filter(p -> {
                    int eq = p.indexOf('=');
                    String key = eq > 0 ? p.substring(0, eq) : p;
                    try { key = URLDecoder.decode(key, StandardCharsets.UTF_8); } catch (Exception ignored) {}
                    return !TRACKING_PARAMS.contains(key.toLowerCase());
                })
                .sorted()
                .collect(Collectors.joining("&"));
    }
}
