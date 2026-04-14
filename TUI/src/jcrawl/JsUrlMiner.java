package jcrawl;

import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

class JsUrlMiner {

    private final UrlNormalizer normalizer = new UrlNormalizer();

    // Match double-quoted and single-quoted string literals
    private static final Pattern P_DOUBLE_QUOTED = Pattern.compile(
            "\"((?:[^\"\\\\]|\\\\.)*)\"");
    private static final Pattern P_SINGLE_QUOTED = Pattern.compile(
            "'((?:[^'\\\\]|\\\\.)*)'");
    // Match template literal segments (between ${} expressions)
    private static final Pattern P_TEMPLATE_LITERAL = Pattern.compile(
            "`((?:[^`\\\\$]|\\\\.|\\$(?!\\{))*)`");

    private static final Set<String> ASSET_EXTENSIONS = new HashSet<>(Arrays.asList(
            ".html", ".htm", ".css", ".js", ".json", ".xml",
            ".png", ".jpg", ".jpeg", ".gif", ".svg", ".webp", ".ico", ".avif", ".bmp",
            ".woff", ".woff2", ".ttf", ".eot", ".otf",
            ".mp4", ".webm", ".mp3", ".ogg", ".wav",
            ".pdf", ".zip", ".gz", ".wasm"
    ));

    Set<String> extractFromJs(String jsContent, String jsUrl) {
        Set<String> results = new LinkedHashSet<>();
        if (jsContent == null || jsContent.isEmpty()) {
            return results;
        }

        extractFromPattern(P_DOUBLE_QUOTED, jsContent, jsUrl, results);
        extractFromPattern(P_SINGLE_QUOTED, jsContent, jsUrl, results);
        extractFromPattern(P_TEMPLATE_LITERAL, jsContent, jsUrl, results);

        return results;
    }

    private void extractFromPattern(Pattern pattern, String content, String baseUrl, Set<String> out) {
        Matcher m = pattern.matcher(content);
        while (m.find()) {
            String value = m.group(1);
            if (value == null) {
                continue;
            }
            // Unescape common JS escapes
            value = value.replace("\\/", "/");
            value = value.replace("\\\"", "\"");
            value = value.replace("\\'", "'");

            if (isUrlCandidate(value)) {
                String normalized = normalizer.normalize(value, baseUrl);
                if (normalized != null) {
                    out.add(normalized);
                }
            }
        }
    }

    private boolean isUrlCandidate(String s) {
        if (s.length() < 4 || s.length() > 2000) {
            return false;
        }

        // Skip data URIs, javascript:, mailto:, etc
        String lower = s.toLowerCase();
        if (lower.startsWith("data:") || lower.startsWith("javascript:")
                || lower.startsWith("mailto:") || lower.startsWith("tel:")
                || lower.startsWith("blob:")) {
            return false;
        }

        // Skip strings with control characters (newlines, tabs)
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < 0x20 && c != 0x09) {
                return false;
            }
        }

        // Skip strings that look like code fragments
        if (containsAny(s, '{', '}', ';', '(', ')') && !s.contains("?") && !s.contains("&")) {
            return false;
        }

        // Skip strings with spaces (except URL-encoded spaces)
        if (s.contains(" ") && !s.contains("%20")) {
            return false;
        }

        // Absolute URLs — always candidates
        if (lower.startsWith("http://") || lower.startsWith("https://") || lower.startsWith("//")) {
            return true;
        }

        // Paths starting with /
        if (s.startsWith("/")) {
            // Skip regex-like patterns: /^..., /\d, /[abc]/
            if (s.length() > 1) {
                char second = s.charAt(1);
                if (second == '^' || second == '$' || second == '\\' || second == '[' || second == '(') {
                    return false;
                }
            }
            // Must look like a path (contain a dot for extension, or a second slash)
            return s.contains(".") || s.indexOf('/', 1) > 0;
        }

        // Relative paths
        if (s.startsWith("./") || s.startsWith("../")) {
            return true;
        }

        // Strings ending in known asset extensions
        int queryIdx = s.indexOf('?');
        String pathPart = queryIdx >= 0 ? s.substring(0, queryIdx) : s;
        int dotIdx = pathPart.lastIndexOf('.');
        if (dotIdx > 0) {
            String ext = pathPart.substring(dotIdx).toLowerCase();
            if (ASSET_EXTENSIONS.contains(ext)) {
                return true;
            }
        }

        return false;
    }

    private static boolean containsAny(String s, char... chars) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            for (char test : chars) {
                if (c == test) {
                    return true;
                }
            }
        }
        return false;
    }
}
