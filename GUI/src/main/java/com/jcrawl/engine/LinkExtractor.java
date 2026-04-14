package com.jcrawl.engine;

import com.jcrawl.util.UrlNormalizer;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class LinkExtractor {

    // HTML attribute patterns
    private static final Pattern P_HREF        = Pattern.compile("<a\\s[^>]*href\\s*=\\s*[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE);
    private static final Pattern P_LINK_HREF   = Pattern.compile("<link\\s[^>]*href\\s*=\\s*[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE);
    private static final Pattern P_SCRIPT_SRC  = Pattern.compile("<script\\s[^>]*src\\s*=\\s*[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE);
    private static final Pattern P_IMG_SRC     = Pattern.compile("<img\\s[^>]*src\\s*=\\s*[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE);
    private static final Pattern P_IMG_SRCSET  = Pattern.compile("<img\\s[^>]*srcset\\s*=\\s*[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE);
    private static final Pattern P_VIDEO_SRC   = Pattern.compile("<video\\s[^>]*src\\s*=\\s*[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE);
    private static final Pattern P_VIDEO_POSTER= Pattern.compile("<video\\s[^>]*poster\\s*=\\s*[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE);
    private static final Pattern P_AUDIO_SRC   = Pattern.compile("<audio\\s[^>]*src\\s*=\\s*[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE);
    private static final Pattern P_SOURCE_SRC  = Pattern.compile("<source\\s[^>]*src\\s*=\\s*[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE);
    private static final Pattern P_SOURCE_SRCSET = Pattern.compile("<source\\s[^>]*srcset\\s*=\\s*[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE);
    private static final Pattern P_IFRAME_SRC  = Pattern.compile("<iframe\\s[^>]*src\\s*=\\s*[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE);
    private static final Pattern P_EMBED_SRC   = Pattern.compile("<embed\\s[^>]*src\\s*=\\s*[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE);
    private static final Pattern P_OBJECT_DATA = Pattern.compile("<object\\s[^>]*data\\s*=\\s*[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE);
    private static final Pattern P_FORM_ACTION = Pattern.compile("<form\\s[^>]*action\\s*=\\s*[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE);
    private static final Pattern P_META_REFRESH= Pattern.compile("<meta\\s[^>]*content\\s*=\\s*[\"'][^\"']*url=([^\"';\\s]+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern P_BASE_HREF   = Pattern.compile("<base\\s[^>]*href\\s*=\\s*[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE);
    private static final Pattern P_INLINE_STYLE= Pattern.compile("style\\s*=\\s*[\"'][^\"']*url\\(\\s*[\"']?([^\"')\\s]+)[\"']?\\s*\\)", Pattern.CASE_INSENSITIVE);
    private static final Pattern P_STYLE_BLOCK = Pattern.compile("<style[^>]*>(.*?)</style>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    // CSS patterns
    private static final Pattern P_CSS_URL     = Pattern.compile("url\\(\\s*[\"']?([^\"')\\s]+)[\"']?\\s*\\)", Pattern.CASE_INSENSITIVE);
    private static final Pattern P_CSS_IMPORT  = Pattern.compile("@import\\s+(?:url\\()?\\s*[\"']([^\"']+)[\"']\\s*\\)?", Pattern.CASE_INSENSITIVE);

    private static final Set<String> SKIP_SCHEMES = Set.of("data:", "javascript:", "mailto:", "tel:", "blob:");

    private LinkExtractor() {}

    public static Set<String> extractFromHtml(String html, String baseUrl) {
        Set<String> urls = new LinkedHashSet<>();

        // Check for <base> tag
        Matcher baseMatcher = P_BASE_HREF.matcher(html);
        String effectiveBase = baseMatcher.find() ? resolve(baseMatcher.group(1), baseUrl) : baseUrl;
        if (effectiveBase == null) effectiveBase = baseUrl;

        // All HTML attribute patterns
        Pattern[] patterns = {
            P_HREF, P_LINK_HREF, P_SCRIPT_SRC, P_IMG_SRC, P_VIDEO_SRC,
            P_VIDEO_POSTER, P_AUDIO_SRC, P_SOURCE_SRC, P_IFRAME_SRC,
            P_EMBED_SRC, P_OBJECT_DATA, P_FORM_ACTION, P_META_REFRESH,
            P_INLINE_STYLE
        };

        for (Pattern p : patterns) {
            extractAll(p, html, effectiveBase, urls);
        }

        // Srcset (comma-separated list of "url descriptor")
        extractSrcset(P_IMG_SRCSET, html, effectiveBase, urls);
        extractSrcset(P_SOURCE_SRCSET, html, effectiveBase, urls);

        // Style blocks
        Matcher styleMatcher = P_STYLE_BLOCK.matcher(html);
        while (styleMatcher.find()) {
            String cssBlock = styleMatcher.group(1);
            extractCssUrls(cssBlock, effectiveBase, urls);
        }

        return urls;
    }

    public static Set<String> extractFromCss(String css, String baseUrl) {
        Set<String> urls = new LinkedHashSet<>();
        extractCssUrls(css, baseUrl, urls);
        return urls;
    }

    private static void extractAll(Pattern p, String text, String base, Set<String> out) {
        Matcher m = p.matcher(text);
        while (m.find()) {
            add(m.group(1), base, out);
        }
    }

    private static void extractSrcset(Pattern p, String text, String base, Set<String> out) {
        Matcher m = p.matcher(text);
        while (m.find()) {
            String srcset = m.group(1);
            for (String entry : srcset.split(",")) {
                String[] parts = entry.trim().split("\\s+");
                if (parts.length > 0) {
                    add(parts[0], base, out);
                }
            }
        }
    }

    private static void extractCssUrls(String css, String base, Set<String> out) {
        Matcher m = P_CSS_URL.matcher(css);
        while (m.find()) {
            add(m.group(1), base, out);
        }
        m = P_CSS_IMPORT.matcher(css);
        while (m.find()) {
            add(m.group(1), base, out);
        }
    }

    private static void add(String raw, String base, Set<String> out) {
        if (raw == null || raw.isBlank()) return;
        raw = raw.trim();
        for (String skip : SKIP_SCHEMES) {
            if (raw.toLowerCase().startsWith(skip)) return;
        }
        String normalized = UrlNormalizer.normalize(raw, base);
        if (normalized != null) out.add(normalized);
    }

    private static String resolve(String url, String base) {
        return UrlNormalizer.normalize(url, base);
    }
}
