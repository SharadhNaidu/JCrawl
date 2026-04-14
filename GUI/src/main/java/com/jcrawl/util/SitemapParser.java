package com.jcrawl.util;

import com.jcrawl.engine.HttpEngine;
import com.jcrawl.model.HttpResponse;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;

public class SitemapParser {

    private static final Pattern P_LOC = Pattern.compile(
            "<loc>\\s*(.*?)\\s*</loc>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern P_SITEMAP_INDEX = Pattern.compile("<sitemapindex", Pattern.CASE_INSENSITIVE);

    private static final int MAX_SITEMAPS = 50;
    private static final int MAX_URLS = 50000;

    public Set<String> discover(String seedUrl, List<String> robotsSitemapUrls, HttpEngine httpEngine, String domain) {
        if (seedUrl == null || seedUrl.isBlank() || domain == null || domain.isBlank()) {
            return Collections.emptySet();
        }

        Set<String> allUrls = new LinkedHashSet<>();
        Set<String> processedSitemaps = new LinkedHashSet<>();

        if (robotsSitemapUrls != null) {
            for (String sitemapUrl : robotsSitemapUrls) {
                if (processedSitemaps.size() >= MAX_SITEMAPS || allUrls.size() >= MAX_URLS) {
                    break;
                }
                fetchSitemap(sitemapUrl, httpEngine, domain, allUrls, processedSitemaps);
            }
        }

        if (processedSitemaps.isEmpty()) {
            fetchSitemap(buildSitemapUrl(seedUrl, "/sitemap.xml"), httpEngine, domain, allUrls, processedSitemaps);
            if (allUrls.isEmpty()) {
                fetchSitemap(buildSitemapUrl(seedUrl, "/sitemap.xml.gz"), httpEngine, domain, allUrls, processedSitemaps);
            }
        }

        return allUrls;
    }

    private void fetchSitemap(
            String sitemapUrl,
            HttpEngine httpEngine,
            String domain,
            Set<String> allUrls,
            Set<String> processedSitemaps
    ) {
        if (sitemapUrl == null || sitemapUrl.isBlank()) {
            return;
        }
        if (processedSitemaps.contains(sitemapUrl) || processedSitemaps.size() >= MAX_SITEMAPS) {
            return;
        }

        processedSitemaps.add(sitemapUrl);

        HttpResponse resp = httpEngine.fetch(sitemapUrl);
        if (resp.getStatusCode() >= 400 || resp.getBody() == null || resp.getBody().length == 0) {
            return;
        }

        byte[] body = resp.getBody();
        if (isGzipped(sitemapUrl, resp.getContentType(), body)) {
            body = decompress(body);
            if (body == null) {
                return;
            }
        }

        String content = new String(body, StandardCharsets.UTF_8);
        boolean isSitemapIndex = P_SITEMAP_INDEX.matcher(content).find();

        Matcher locMatcher = P_LOC.matcher(content);
        while (locMatcher.find() && allUrls.size() < MAX_URLS) {
            String loc = unescapeXml(locMatcher.group(1).trim());
            if (isSitemapIndex) {
                fetchSitemap(loc, httpEngine, domain, allUrls, processedSitemaps);
            } else {
                String normalized = UrlNormalizer.normalize(loc, sitemapUrl);
                if (normalized != null && UrlNormalizer.isSameDomain(normalized, domain)) {
                    allUrls.add(normalized);
                }
            }
        }
    }

    private static String buildSitemapUrl(String seedUrl, String path) {
        try {
            URI uri = new URI(seedUrl);
            String scheme = uri.getScheme() != null ? uri.getScheme() : "https";
            String host = uri.getHost();
            if (host == null || host.isBlank()) {
                return seedUrl + path;
            }
            int port = uri.getPort();
            StringBuilder sb = new StringBuilder();
            sb.append(scheme).append("://").append(host);
            if (port != -1) {
                sb.append(':').append(port);
            }
            sb.append(path);
            return sb.toString();
        } catch (Exception e) {
            return seedUrl + path;
        }
    }

    private static boolean isGzipped(String url, String contentType, byte[] body) {
        if (url.toLowerCase().endsWith(".gz")) {
            return true;
        }
        if (contentType != null) {
            String ct = contentType.toLowerCase();
            if (ct.contains("gzip") || ct.contains("x-gzip")) {
                return true;
            }
        }
        return body != null
                && body.length >= 2
                && (body[0] & 0xFF) == 0x1F
                && (body[1] & 0xFF) == 0x8B;
    }

    private static byte[] decompress(byte[] compressed) {
        try (
                GZIPInputStream gis = new GZIPInputStream(new ByteArrayInputStream(compressed));
                ByteArrayOutputStream out = new ByteArrayOutputStream(compressed.length * 2)
        ) {
            byte[] buffer = new byte[8192];
            int n;
            while ((n = gis.read(buffer)) != -1) {
                out.write(buffer, 0, n);
            }
            return out.toByteArray();
        } catch (IOException e) {
            return null;
        }
    }

    private static String unescapeXml(String value) {
        return value
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&apos;", "'");
    }
}
