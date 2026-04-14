package com.jcrawl.util;

import com.jcrawl.model.HttpResponse;
import com.jcrawl.engine.HttpEngine;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;

public class RobotsParser {

    private final List<Rule> disallowRules = new ArrayList<>();
    private final List<Rule> allowRules = new ArrayList<>();
    private final List<String> sitemaps = new ArrayList<>();
    private int crawlDelay = -1;
    private boolean loaded = false;

    public void fetch(String domain, HttpEngine httpEngine) {
        String url = "https://" + domain + "/robots.txt";
        try {
            HttpResponse resp = httpEngine.fetch(url);
            if (resp.isSuccess() && resp.getBody() != null) {
                parse(resp.getBodyAsString());
                loaded = true;
            } else {
                // Try http
                url = "http://" + domain + "/robots.txt";
                resp = httpEngine.fetch(url);
                if (resp.isSuccess() && resp.getBody() != null) {
                    parse(resp.getBodyAsString());
                    loaded = true;
                }
            }
        } catch (Exception ignored) {}
    }

    private void parse(String content) {
        boolean inRelevantSection = false;
        boolean foundSpecific = false;

        for (String rawLine : content.split("\n")) {
            String line = rawLine.trim();
            if (line.isEmpty() || line.startsWith("#")) continue;

            int commentIdx = line.indexOf('#');
            if (commentIdx > 0) line = line.substring(0, commentIdx).trim();

            if (line.toLowerCase().startsWith("user-agent:")) {
                String agent = line.substring(11).trim().toLowerCase();
                if (agent.equals("*") || agent.contains("jcrawl")) {
                    inRelevantSection = true;
                    if (agent.contains("jcrawl")) foundSpecific = true;
                } else {
                    inRelevantSection = false;
                }
            } else if (inRelevantSection) {
                if (line.toLowerCase().startsWith("disallow:")) {
                    String path = line.substring(9).trim();
                    if (!path.isEmpty()) {
                        disallowRules.add(new Rule(path));
                    }
                } else if (line.toLowerCase().startsWith("allow:")) {
                    String path = line.substring(6).trim();
                    if (!path.isEmpty()) {
                        allowRules.add(new Rule(path));
                    }
                } else if (line.toLowerCase().startsWith("crawl-delay:")) {
                    try {
                        crawlDelay = (int) Double.parseDouble(line.substring(12).trim());
                    } catch (NumberFormatException ignored) {}
                }
            }

            // Sitemaps are global
            if (line.toLowerCase().startsWith("sitemap:")) {
                String sm = line.substring(8).trim();
                if (!sm.isEmpty()) sitemaps.add(sm);
            }
        }
    }

    public boolean isAllowed(String url) {
        if (!loaded) return true;
        try {
            String path = new URI(url).getPath();
            if (path == null || path.isEmpty()) path = "/";

            // Allow rules take precedence when they are more specific
            int bestAllow = -1;
            int bestDisallow = -1;

            for (Rule r : allowRules) {
                if (r.matches(path)) bestAllow = Math.max(bestAllow, r.pattern.length());
            }
            for (Rule r : disallowRules) {
                if (r.matches(path)) bestDisallow = Math.max(bestDisallow, r.pattern.length());
            }

            if (bestAllow >= bestDisallow) return true;
            return bestDisallow < 0;
        } catch (Exception e) {
            return true;
        }
    }

    public int getCrawlDelay() { return crawlDelay; }
    public List<String> getSitemaps() { return sitemaps; }
    public boolean isLoaded() { return loaded; }

    private static class Rule {
        final String pattern;

        Rule(String pattern) {
            this.pattern = pattern;
        }

        boolean matches(String path) {
            // Simple prefix matching with * wildcard and $ end anchor
            String p = pattern;
            boolean endAnchor = p.endsWith("$");
            if (endAnchor) p = p.substring(0, p.length() - 1);

            if (!p.contains("*")) {
                if (endAnchor) return path.equals(p);
                return path.startsWith(p);
            }

            // Wildcard matching
            String[] parts = p.split("\\*", -1);
            int pos = 0;
            for (int i = 0; i < parts.length; i++) {
                String part = parts[i];
                if (part.isEmpty()) continue;
                int idx = path.indexOf(part, pos);
                if (idx < 0) return false;
                if (i == 0 && idx != 0) return false;
                pos = idx + part.length();
            }
            if (endAnchor) return pos == path.length();
            return true;
        }
    }
}
