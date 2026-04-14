package jcrawl;

import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

class LinkExtractor {

    private final UrlNormalizer normalizer = new UrlNormalizer();

    private static final Pattern P_HREF = Pattern.compile(
            "<(?:a|link|area)\\b[^>]*?\\bhref\\s*=\\s*([\"'])([^\"']*?)\\1",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern P_SRC = Pattern.compile(
            "<(?:script|img|video|audio|source|iframe|embed|input)\\b[^>]*?\\bsrc\\s*=\\s*([\"'])([^\"']*?)\\1",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern P_SRCSET = Pattern.compile(
            "\\bsrcset\\s*=\\s*([\"'])([^\"']*?)\\1",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern P_POSTER = Pattern.compile(
            "<video\\b[^>]*?\\bposter\\s*=\\s*([\"'])([^\"']*?)\\1",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern P_OBJECT_DATA = Pattern.compile(
            "<object\\b[^>]*?\\bdata\\s*=\\s*([\"'])([^\"']*?)\\1",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern P_FORM_ACTION = Pattern.compile(
            "<form\\b[^>]*?\\baction\\s*=\\s*([\"'])([^\"']*?)\\1",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern P_META_REFRESH = Pattern.compile(
            "<meta\\b[^>]*?http-equiv\\s*=\\s*[\"']refresh[\"'][^>]*?content\\s*=\\s*[\"'][^\"']*?;\\s*url\\s*=\\s*([^\"'\\s>]+)",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern P_BASE_HREF = Pattern.compile(
            "<base\\b[^>]*?\\bhref\\s*=\\s*([\"'])([^\"']*?)\\1",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern P_STYLE_ATTR = Pattern.compile(
            "\\bstyle\\s*=\\s*([\"'])([^\"']*?)\\1",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern P_STYLE_BLOCK = Pattern.compile(
            "<style\\b[^>]*?>(.*?)</style>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    // Handles url(path), url('path'), url("path"), and escaped quotes inside
    private static final Pattern P_CSS_URL = Pattern.compile(
            "url\\s*\\(\\s*(?:" +
            "\"((?:[^\"\\\\]|\\\\.)*)\"" +       // double-quoted with escapes
            "|'((?:[^'\\\\]|\\\\.)*)'"+           // single-quoted with escapes
            "|([^\"')\\s]+?)" +                   // unquoted
            ")\\s*\\)",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern P_CSS_IMPORT = Pattern.compile(
            "@import\\s+(?:[\"']([^\"']+)[\"']|url\\s*\\(\\s*[\"']?([^\"')\\s]+)[\"']?\\s*\\))",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern P_LINK_STYLESHEET = Pattern.compile(
            "<link\\b[^>]*?\\brel\\s*=\\s*[\"']stylesheet[\"'][^>]*?\\bhref\\s*=\\s*([\"'])([^\"']*?)\\1",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern P_LINK_STYLESHEET_REV = Pattern.compile(
            "<link\\b[^>]*?\\bhref\\s*=\\s*([\"'])([^\"']*?)\\1[^>]*?\\brel\\s*=\\s*[\"']stylesheet[\"']",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern P_GENERIC_ATTR = Pattern.compile(
            "\\b([a-zA-Z_:][-a-zA-Z0-9_:.]*)\\s*=\\s*(?:\"([^\"]*?)\"|'([^']*?)'|([^\\s>]+))",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern P_SCRIPT_BLOCK = Pattern.compile(
            "<script\\b[^>]*?>(.*?)</script>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final Pattern P_JS_QUOTED_URL = Pattern.compile(
            "[\"']((?:https?:)?//[^\"'\\s]+|/[^\"'\\s]+|\\./[^\"'\\s]+|\\.\\./[^\"'\\s]+)[\"']",
            Pattern.CASE_INSENSITIVE);

    private static final Set<String> URL_ATTRS = new HashSet<>(Arrays.asList(
            "href", "src", "srcset", "poster", "data", "data-src", "data-srcset",
            "data-href", "data-url", "data-original", "data-lazy-src", "data-bg",
            "data-background", "action", "formaction", "content"
    ));

    ExtractionResult extractFromHtml(String html, String pageUrl) {
        ExtractionResult result = new ExtractionResult();

        String baseUrl = pageUrl;
        Matcher baseMatcher = P_BASE_HREF.matcher(html);
        if (baseMatcher.find()) {
            String baseHref = baseMatcher.group(2).trim();
            if (!baseHref.isEmpty()) {
                String resolved = normalizer.normalize(baseHref, pageUrl);
                if (resolved != null) {
                    baseUrl = resolved;
                }
            }
        }

        collectStylesheetLinks(html, baseUrl, result.stylesheets);
        classifyScripts(html, baseUrl, result.scripts);
        classifyImages(html, baseUrl, result.images);
        collectGroup2(P_POSTER, html, baseUrl, result.images);
        collectGroup2(P_OBJECT_DATA, html, baseUrl, result.other);
        collectGroup2(P_FORM_ACTION, html, baseUrl, result.pages);

        Matcher metaMatcher = P_META_REFRESH.matcher(html);
        while (metaMatcher.find()) {
            addNormalized(metaMatcher.group(1), baseUrl, result.pages);
        }

        Matcher hrefMatcher = P_HREF.matcher(html);
        while (hrefMatcher.find()) {
            String url = hrefMatcher.group(2).trim();
            String normalized = normalizer.normalize(url, baseUrl);
            if (normalized == null) {
                continue;
            }
            if (result.stylesheets.contains(normalized)
                    || result.scripts.contains(normalized)
                    || result.images.contains(normalized)) {
                continue;
            }
            if (looksLikePage(normalized)) {
                result.pages.add(normalized);
            } else {
                result.other.add(normalized);
            }
        }

        Matcher srcMatcher = P_SRC.matcher(html);
        while (srcMatcher.find()) {
            String url = srcMatcher.group(2).trim();
            String normalized = normalizer.normalize(url, baseUrl);
            if (normalized == null) {
                continue;
            }
            if (!result.stylesheets.contains(normalized)
                    && !result.scripts.contains(normalized)
                    && !result.images.contains(normalized)
                    && !result.pages.contains(normalized)) {
                result.other.add(normalized);
            }
        }

        Matcher styleAttr = P_STYLE_ATTR.matcher(html);
        while (styleAttr.find()) {
            extractCssUrlsInto(styleAttr.group(2), baseUrl, result.other);
        }

        Matcher styleBlock = P_STYLE_BLOCK.matcher(html);
        while (styleBlock.find()) {
            extractCssUrlsInto(styleBlock.group(1), baseUrl, result.other);
        }

        Matcher srcsetMatcher = P_SRCSET.matcher(html);
        while (srcsetMatcher.find()) {
            parseSrcset(srcsetMatcher.group(2), baseUrl, result.images);
        }

        extractGenericAttributeUrls(html, baseUrl, result);
        extractScriptLiteralUrls(html, baseUrl, result.other);

        return result;
    }

    Set<String> extractFromCss(String css, String cssUrl) {
        Set<String> urls = new LinkedHashSet<>();
        extractCssUrlsInto(css, cssUrl, urls);
        return urls;
    }

    /**
     * Deep CSS extraction: returns asset URLs and @import URLs separately.
     * The caller is responsible for fetching imported CSS and calling this again (cycle tracking).
     */
    CssExtractionResult extractFromCssDeep(String css, String cssUrl) {
        CssExtractionResult result = new CssExtractionResult();
        if (css == null || css.isEmpty()) {
            return result;
        }

        Matcher urlMatcher = P_CSS_URL.matcher(css);
        while (urlMatcher.find()) {
            String url = firstNonEmpty(urlMatcher.group(1), urlMatcher.group(2), urlMatcher.group(3));
            if (url != null) {
                url = url.replace("\\\"", "\"").replace("\\'", "'").trim();
                addNormalized(url, cssUrl, result.assets);
            }
        }

        Matcher importMatcher = P_CSS_IMPORT.matcher(css);
        while (importMatcher.find()) {
            String url = firstNonEmpty(importMatcher.group(1), importMatcher.group(2), null);
            if (url != null) {
                addNormalized(url.trim(), cssUrl, result.imports);
            }
        }

        return result;
    }

    private void collectStylesheetLinks(String html, String base, Set<String> out) {
        Matcher m1 = P_LINK_STYLESHEET.matcher(html);
        while (m1.find()) {
            addNormalized(m1.group(2), base, out);
        }
        Matcher m2 = P_LINK_STYLESHEET_REV.matcher(html);
        while (m2.find()) {
            addNormalized(m2.group(2), base, out);
        }
    }

    private void classifyScripts(String html, String base, Set<String> out) {
        Pattern pScriptSrc = Pattern.compile(
                "<script\\b[^>]*?\\bsrc\\s*=\\s*([\"'])([^\"']*?)\\1",
                Pattern.CASE_INSENSITIVE);
        Matcher m = pScriptSrc.matcher(html);
        while (m.find()) {
            addNormalized(m.group(2), base, out);
        }
    }

    private void classifyImages(String html, String base, Set<String> out) {
        Pattern pImgSrc = Pattern.compile(
                "<img\\b[^>]*?\\bsrc\\s*=\\s*([\"'])([^\"']*?)\\1",
                Pattern.CASE_INSENSITIVE);
        Matcher m = pImgSrc.matcher(html);
        while (m.find()) {
            addNormalized(m.group(2), base, out);
        }
    }

    private void parseSrcset(String srcset, String base, Set<String> out) {
        for (String entry : srcset.split(",")) {
            String trimmed = entry.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            String[] parts = trimmed.split("\\s+");
            if (parts.length > 0 && !parts[0].isEmpty()) {
                addNormalized(parts[0], base, out);
            }
        }
    }

    private void extractCssUrlsInto(String css, String baseUrl, Set<String> out) {
        if (css == null || css.isEmpty()) {
            return;
        }

        Matcher urlMatcher = P_CSS_URL.matcher(css);
        while (urlMatcher.find()) {
            String url = firstNonEmpty(urlMatcher.group(1), urlMatcher.group(2), urlMatcher.group(3));
            if (url != null) {
                url = url.replace("\\\"", "\"").replace("\\'", "'").trim();
                addNormalized(url, baseUrl, out);
            }
        }

        Matcher importMatcher = P_CSS_IMPORT.matcher(css);
        while (importMatcher.find()) {
            String url = firstNonEmpty(importMatcher.group(1), importMatcher.group(2), null);
            if (url != null) {
                addNormalized(url.trim(), baseUrl, out);
            }
        }
    }

    private void addNormalized(String rawUrl, String baseUrl, Set<String> out) {
        if (rawUrl == null || rawUrl.isEmpty()) {
            return;
        }
        String normalized = normalizer.normalize(rawUrl, baseUrl);
        if (normalized != null) {
            out.add(normalized);
        }
    }

    private void collectGroup2(Pattern p, String text, String base, Set<String> out) {
        Matcher m = p.matcher(text);
        while (m.find()) {
            addNormalized(m.group(2), base, out);
        }
    }

    private void extractGenericAttributeUrls(String html, String baseUrl, ExtractionResult result) {
        Matcher m = P_GENERIC_ATTR.matcher(html);
        while (m.find()) {
            String attr = m.group(1);
            if (attr == null) {
                continue;
            }
            attr = attr.toLowerCase();
            if (!URL_ATTRS.contains(attr)) {
                continue;
            }

            String value = firstNonEmpty(m.group(2), m.group(3), m.group(4));
            if (value == null) {
                continue;
            }
            value = value.trim();
            if (value.isEmpty()) {
                continue;
            }

            if ("srcset".equals(attr) || "data-srcset".equals(attr)) {
                parseSrcset(value, baseUrl, result.images);
                continue;
            }

            if ("content".equals(attr) && !looksLikeUrlLiteral(value)) {
                continue;
            }

            String normalized = normalizer.normalize(value, baseUrl);
            if (normalized == null) {
                continue;
            }

            if ("href".equals(attr) && looksLikePage(normalized)) {
                result.pages.add(normalized);
            } else {
                result.other.add(normalized);
            }
        }
    }

    private void extractScriptLiteralUrls(String html, String baseUrl, Set<String> out) {
        Matcher scriptMatcher = P_SCRIPT_BLOCK.matcher(html);
        while (scriptMatcher.find()) {
            String script = scriptMatcher.group(1);
            Matcher urlMatcher = P_JS_QUOTED_URL.matcher(script);
            while (urlMatcher.find()) {
                addNormalized(urlMatcher.group(1), baseUrl, out);
            }
        }
    }

    private String firstNonEmpty(String a, String b, String c) {
        if (a != null && !a.isEmpty()) {
            return a;
        }
        if (b != null && !b.isEmpty()) {
            return b;
        }
        if (c != null && !c.isEmpty()) {
            return c;
        }
        return null;
    }

    private boolean looksLikeUrlLiteral(String value) {
        String lower = value.toLowerCase();
        if (lower.startsWith("http://") || lower.startsWith("https://") || lower.startsWith("//")) {
            return true;
        }
        if (lower.startsWith("/") || lower.startsWith("./") || lower.startsWith("../")) {
            return true;
        }
        int slash = lower.indexOf('/');
        int dot = lower.lastIndexOf('.');
        return slash >= 0 && dot > slash;
    }

    private boolean looksLikePage(String url) {
        String path = url;
        int q = path.indexOf('?');
        if (q >= 0) {
            path = path.substring(0, q);
        }

        if (path.endsWith("/")) {
            return true;
        }

        int lastDot = path.lastIndexOf('.');
        int lastSlash = path.lastIndexOf('/');
        if (lastDot > lastSlash && lastDot >= 0) {
            String ext = path.substring(lastDot + 1).toLowerCase();
            switch (ext) {
                case "html":
                case "htm":
                case "php":
                case "asp":
                case "aspx":
                case "jsp":
                case "shtml":
                case "xhtml":
                case "cgi":
                case "py":
                case "rb":
                case "pl":
                    return true;
                case "css":
                case "js":
                case "mjs":
                case "png":
                case "jpg":
                case "jpeg":
                case "gif":
                case "svg":
                case "webp":
                case "ico":
                case "bmp":
                case "tiff":
                case "avif":
                case "woff":
                case "woff2":
                case "ttf":
                case "eot":
                case "otf":
                case "mp4":
                case "webm":
                case "ogg":
                case "mp3":
                case "wav":
                case "pdf":
                case "zip":
                case "gz":
                case "tar":
                case "rar":
                case "json":
                case "xml":
                case "csv":
                case "txt":
                case "map":
                case "wasm":
                    return false;
                default:
                    return true;
            }
        }
        return true;
    }
}
