package jcrawl;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

class RobotsParser {

    private final List<Rule> disallowRules = new ArrayList<>();
    private final List<Rule> allowRules = new ArrayList<>();
    private final List<String> sitemapUrls = new ArrayList<>();
    private int crawlDelay = -1;

    static RobotsParser fetch(HttpEngine http, String baseUrl) {
        String robotsUrl = buildRobotsUrl(baseUrl);
        HttpResponse resp = http.fetch(robotsUrl);
        RobotsParser parser = new RobotsParser();

        if (resp.errorMessage != null || resp.statusCode >= 400 || resp.body == null) {
            return parser;
        }

        String content = new String(resp.body, StandardCharsets.UTF_8);
        parser.parse(content);
        return parser;
    }

    boolean isAllowed(String url, String userAgent) {
        String path = extractPath(url);
        if (path == null) {
            return true;
        }

        Rule bestAllow = null;
        Rule bestDisallow = null;

        for (Rule r : allowRules) {
            if (r.matches(path) && (bestAllow == null || r.pattern.length() > bestAllow.pattern.length())) {
                bestAllow = r;
            }
        }
        for (Rule r : disallowRules) {
            if (r.matches(path) && (bestDisallow == null || r.pattern.length() > bestDisallow.pattern.length())) {
                bestDisallow = r;
            }
        }

        if (bestAllow == null && bestDisallow == null) {
            return true;
        }
        if (bestAllow != null && bestDisallow == null) {
            return true;
        }
        if (bestAllow == null) {
            return false;
        }
        return bestAllow.pattern.length() >= bestDisallow.pattern.length();
    }

    List<String> getSitemapUrls() {
        return sitemapUrls;
    }

    int getCrawlDelay() {
        return crawlDelay;
    }

    private void parse(String content) {
        String[] lines = content.split("\\r?\\n");
        boolean inRelevantBlock = false;
        boolean seenAgent = false;

        for (String rawLine : lines) {
            String line = rawLine.trim();
            int commentIdx = line.indexOf('#');
            if (commentIdx >= 0) {
                line = line.substring(0, commentIdx).trim();
            }
            if (line.isEmpty()) {
                if (seenAgent) {
                    inRelevantBlock = false;
                }
                continue;
            }

            int colonIdx = line.indexOf(':');
            if (colonIdx < 0) {
                continue;
            }
            String directive = line.substring(0, colonIdx).trim().toLowerCase();
            String value = line.substring(colonIdx + 1).trim();

            if ("user-agent".equals(directive)) {
                seenAgent = true;
                if ("*".equals(value) || value.toLowerCase().contains("jcrawl")) {
                    inRelevantBlock = true;
                }
                continue;
            }

            if ("sitemap".equals(directive) && !value.isEmpty()) {
                sitemapUrls.add(value);
                continue;
            }

            if (!inRelevantBlock) {
                continue;
            }

            switch (directive) {
                case "disallow":
                    if (!value.isEmpty()) {
                        disallowRules.add(new Rule(value));
                    }
                    break;
                case "allow":
                    if (!value.isEmpty()) {
                        allowRules.add(new Rule(value));
                    }
                    break;
                case "crawl-delay":
                    try {
                        crawlDelay = Integer.parseInt(value);
                    } catch (NumberFormatException ignored) {
                    }
                    break;
            }
        }
    }

    private static String buildRobotsUrl(String baseUrl) {
        try {
            java.net.URL url = new java.net.URL(baseUrl);
            StringBuilder sb = new StringBuilder();
            sb.append(url.getProtocol()).append("://").append(url.getHost());
            if (url.getPort() != -1) {
                sb.append(':').append(url.getPort());
            }
            sb.append("/robots.txt");
            return sb.toString();
        } catch (java.net.MalformedURLException e) {
            return baseUrl + "/robots.txt";
        }
    }

    private static String extractPath(String url) {
        try {
            java.net.URL parsed = new java.net.URL(url);
            String path = parsed.getPath();
            if (path == null || path.isEmpty()) {
                path = "/";
            }
            String query = parsed.getQuery();
            if (query != null) {
                path = path + "?" + query;
            }
            return path;
        } catch (java.net.MalformedURLException e) {
            return null;
        }
    }

    private static class Rule {
        final String pattern;

        Rule(String pattern) {
            this.pattern = pattern;
        }

        boolean matches(String path) {
            if (pattern.endsWith("$")) {
                String exact = pattern.substring(0, pattern.length() - 1);
                return matchWild(exact, path) && path.length() == matchedLength(exact, path);
            }
            return matchWild(pattern, path);
        }

        private boolean matchWild(String pattern, String path) {
            if (!pattern.contains("*")) {
                return path.startsWith(pattern);
            }
            String[] parts = pattern.split("\\*", -1);
            int pos = 0;
            for (int i = 0; i < parts.length; i++) {
                String part = parts[i];
                if (part.isEmpty()) {
                    continue;
                }
                int idx = (i == 0) ? (path.startsWith(part) ? 0 : -1) : path.indexOf(part, pos);
                if (idx < 0) {
                    return false;
                }
                pos = idx + part.length();
            }
            return true;
        }

        private int matchedLength(String pattern, String path) {
            return path.length();
        }
    }
}
