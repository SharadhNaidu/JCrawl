package jcrawl;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;

class SitemapParser {

    private static final Pattern P_LOC = Pattern.compile(
            "<loc>\\s*(.*?)\\s*</loc>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final Pattern P_SITEMAP_INDEX = Pattern.compile(
            "<sitemapindex", Pattern.CASE_INSENSITIVE);

    private static final int MAX_SITEMAPS = 50;
    private static final int MAX_URLS = 50_000;

    private final HttpEngine http;
    private final UrlNormalizer normalizer;
    private final String domain;
    private int sitemapsFetched = 0;

    SitemapParser(HttpEngine http, UrlNormalizer normalizer, String domain) {
        this.http = http;
        this.normalizer = normalizer;
        this.domain = domain;
    }

    Set<String> discover(String seedUrl, List<String> robotsSitemapUrls) {
        Set<String> allUrls = new LinkedHashSet<>();
        Set<String> processedSitemaps = new LinkedHashSet<>();

        if (robotsSitemapUrls != null) {
            for (String sitemapUrl : robotsSitemapUrls) {
                if (sitemapsFetched >= MAX_SITEMAPS || allUrls.size() >= MAX_URLS) {
                    break;
                }
                fetchSitemap(sitemapUrl, allUrls, processedSitemaps);
            }
        }

        if (processedSitemaps.isEmpty()) {
            String defaultSitemap = buildSitemapUrl(seedUrl, "/sitemap.xml");
            fetchSitemap(defaultSitemap, allUrls, processedSitemaps);

            if (allUrls.isEmpty()) {
                String gzSitemap = buildSitemapUrl(seedUrl, "/sitemap.xml.gz");
                fetchSitemap(gzSitemap, allUrls, processedSitemaps);
            }
        }

        return allUrls;
    }

    private void fetchSitemap(String sitemapUrl, Set<String> allUrls, Set<String> processed) {
        if (processed.contains(sitemapUrl) || sitemapsFetched >= MAX_SITEMAPS) {
            return;
        }
        processed.add(sitemapUrl);
        sitemapsFetched++;

        HttpResponse resp = http.fetch(sitemapUrl);
        if (resp.errorMessage != null || resp.statusCode >= 400 || resp.body == null) {
            return;
        }

        byte[] body = resp.body;
        if (isGzipped(sitemapUrl, resp.contentType, body)) {
            body = decompress(body);
            if (body == null) {
                return;
            }
        }

        String content = new String(body, StandardCharsets.UTF_8);
        boolean isSitemapIndex = P_SITEMAP_INDEX.matcher(content).find();

        Matcher locMatcher = P_LOC.matcher(content);
        while (locMatcher.find() && allUrls.size() < MAX_URLS) {
            String loc = locMatcher.group(1).trim();
            loc = unescapeXml(loc);

            if (isSitemapIndex) {
                fetchSitemap(loc, allUrls, processed);
            } else {
                String normalized = normalizer.normalize(loc, sitemapUrl);
                if (normalized != null && normalizer.isSameDomain(normalized, domain)) {
                    allUrls.add(normalized);
                }
            }
        }
    }

    private static String buildSitemapUrl(String seedUrl, String path) {
        try {
            java.net.URL url = new java.net.URL(seedUrl);
            StringBuilder sb = new StringBuilder();
            sb.append(url.getProtocol()).append("://").append(url.getHost());
            if (url.getPort() != -1) {
                sb.append(':').append(url.getPort());
            }
            sb.append(path);
            return sb.toString();
        } catch (java.net.MalformedURLException e) {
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
        // Check gzip magic bytes: 0x1f 0x8b
        if (body != null && body.length >= 2) {
            return (body[0] & 0xFF) == 0x1F && (body[1] & 0xFF) == 0x8B;
        }
        return false;
    }

    private static byte[] decompress(byte[] compressed) {
        try (GZIPInputStream gis = new GZIPInputStream(new ByteArrayInputStream(compressed));
             ByteArrayOutputStream out = new ByteArrayOutputStream(compressed.length * 4)) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = gis.read(buf)) != -1) {
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        } catch (IOException e) {
            return null;
        }
    }

    private static String unescapeXml(String s) {
        return s.replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&apos;", "'");
    }
}
