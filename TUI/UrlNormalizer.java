import java.net.MalformedURLException;
import java.net.URI;
import java.net.URL;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

class UrlNormalizer {

    private static final Set<String> TRACKING_PARAMS = new HashSet<>(Arrays.asList(
            "utm_source", "utm_medium", "utm_campaign", "utm_term", "utm_content",
            "fbclid", "gclid"
    ));

    
    private static final String UNRESERVED = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~";

    



    String normalize(String rawUrl, String baseUrl) {
        if (rawUrl == null) {
            return null;
        }
        rawUrl = rawUrl.trim();
        if (rawUrl.isEmpty() || rawUrl.equals("#")) {
            return null;
        }

        
        String lower = rawUrl.toLowerCase();
        if (lower.startsWith("data:") || lower.startsWith("javascript:")
                || lower.startsWith("mailto:") || lower.startsWith("tel:")) {
            return null;
        }

        
        String absolute;
        try {
            if (rawUrl.startsWith("http://") || rawUrl.startsWith("https://")
                    || rawUrl.startsWith("HTTP://") || rawUrl.startsWith("HTTPS://")) {
                absolute = rawUrl;
            } else {
                URI base = new URI(baseUrl);
                URI resolved = base.resolve(rawUrl);
                absolute = resolved.toString();
            }
        } catch (Exception e) {
            
            try {
                absolute = new URL(new URL(baseUrl), rawUrl).toString();
            } catch (MalformedURLException ex) {
                return null;
            }
        }

        
        int fragIdx = absolute.indexOf('#');
        if (fragIdx != -1) {
            absolute = absolute.substring(0, fragIdx);
        }
        if (absolute.isEmpty()) {
            return null;
        }

        URL parsed;
        try {
            parsed = new URL(absolute);
        } catch (MalformedURLException e) {
            return null;
        }

        String protocol = parsed.getProtocol().toLowerCase();
        if (!protocol.equals("http") && !protocol.equals("https")) {
            return null;
        }

        
        String host = parsed.getHost();
        if (host == null || host.isEmpty()) {
            return null;
        }
        host = host.toLowerCase();
        if (host.endsWith(".")) {
            host = host.substring(0, host.length() - 1);
        }

        
        int port = parsed.getPort();
        if ((protocol.equals("http") && port == 80)
                || (protocol.equals("https") && port == 443)) {
            port = -1;
        }

        
        String path = parsed.getPath();
        if (path == null || path.isEmpty()) {
            path = "/";
        }
        path = decodeUnneededPercent(path);
        if (!path.equals("/") && !hasExtension(path) && !path.endsWith("/")) {
            path = path + "/";
        }

        
        String query = parsed.getQuery();
        query = normalizeQuery(query);

        StringBuilder sb = new StringBuilder();
        sb.append(protocol).append("://").append(host);
        if (port != -1) {
            sb.append(':').append(port);
        }
        sb.append(path);
        if (query != null) {
            sb.append('?').append(query);
        }
        return sb.toString();
    }

    
    boolean isSameDomain(String url, String seedDomain) {
        String domain = extractDomain(url);
        if (domain == null || seedDomain == null) {
            return false;
        }
        seedDomain = seedDomain.toLowerCase();
        return domain.equals(seedDomain) || domain.endsWith("." + seedDomain);
    }

    
    String extractDomain(String url) {
        try {
            return new URL(url).getHost().toLowerCase();
        } catch (MalformedURLException e) {
            return null;
        }
    }

    
    private String normalizeQuery(String query) {
        if (query == null || query.isEmpty()) {
            return null;
        }
        String[] pairs = query.split("&");
        List<String> kept = new ArrayList<>();
        for (String pair : pairs) {
            if (pair.isEmpty()) {
                continue;
            }
            String key = pair.contains("=") ? pair.substring(0, pair.indexOf('=')) : pair;
            if (!TRACKING_PARAMS.contains(key.toLowerCase())) {
                kept.add(pair);
            }
        }
        if (kept.isEmpty()) {
            return null;
        }
        Collections.sort(kept);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < kept.size(); i++) {
            if (i > 0) {
                sb.append('&');
            }
            sb.append(kept.get(i));
        }
        return sb.toString();
    }

    



    private String decodeUnneededPercent(String s) {
        if (s == null || !s.contains("%")) {
            return s;
        }
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '%' && i + 2 < s.length()) {
                String hex = s.substring(i + 1, i + 3);
                try {
                    int val = Integer.parseInt(hex, 16);
                    char decoded = (char) val;
                    if (UNRESERVED.indexOf(decoded) >= 0) {
                        sb.append(decoded);
                        i += 2;
                        continue;
                    }
                } catch (NumberFormatException ignored) {
                }
            }
            sb.append(c);
        }
        return sb.toString();
    }

    
    private boolean hasExtension(String path) {
        int lastSlash = path.lastIndexOf('/');
        String segment = (lastSlash >= 0) ? path.substring(lastSlash + 1) : path;
        return segment.contains(".");
    }
}
//java -cp . JCrawl https://rvu.edu.in/ --max-depth 1 --threads 4 --delay 150 --output ./jcrawl-rvu-test