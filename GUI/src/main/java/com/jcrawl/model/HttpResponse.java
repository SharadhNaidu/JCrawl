package com.jcrawl.model;

import java.util.Collections;
import java.util.List;
import java.util.Map;

public class HttpResponse {

    private final int statusCode;
    private final Map<String, List<String>> headers;
    private final byte[] body;
    private final String contentType;
    private final String finalUrl;
    private final String errorMessage;
    private final boolean skipped;
    private final long durationMs;

    private HttpResponse(Builder b) {
        this.statusCode = b.statusCode;
        this.headers = b.headers != null ? b.headers : Collections.emptyMap();
        this.body = b.body;
        this.contentType = b.contentType;
        this.finalUrl = b.finalUrl;
        this.errorMessage = b.errorMessage;
        this.skipped = b.skipped;
        this.durationMs = b.durationMs;
    }

    public int getStatusCode() { return statusCode; }
    public Map<String, List<String>> getHeaders() { return headers; }
    public byte[] getBody() { return body; }
    public String getContentType() { return contentType; }
    public String getFinalUrl() { return finalUrl; }
    public String getErrorMessage() { return errorMessage; }
    public boolean isSkipped() { return skipped; }
    public long getDurationMs() { return durationMs; }

    public boolean isSuccess() { return statusCode >= 200 && statusCode < 300; }
    public boolean isRedirect() { return statusCode >= 300 && statusCode < 400; }
    public boolean isError() { return errorMessage != null || statusCode >= 400; }

    public String getBodyAsString() {
        if (body == null) return "";
        return new String(body, java.nio.charset.StandardCharsets.UTF_8);
    }

    public String getHeader(String name) {
        for (Map.Entry<String, List<String>> e : headers.entrySet()) {
            if (e.getKey() != null && e.getKey().equalsIgnoreCase(name)) {
                List<String> vals = e.getValue();
                return vals != null && !vals.isEmpty() ? vals.get(0) : null;
            }
        }
        return null;
    }

    public static Builder builder() { return new Builder(); }

    public static HttpResponse error(String url, String errorMsg, long durationMs) {
        return builder().finalUrl(url).errorMessage(errorMsg).durationMs(durationMs).build();
    }

    public static class Builder {
        int statusCode;
        Map<String, List<String>> headers;
        byte[] body;
        String contentType;
        String finalUrl;
        String errorMessage;
        boolean skipped;
        long durationMs;

        public Builder statusCode(int v) { statusCode = v; return this; }
        public Builder headers(Map<String, List<String>> v) { headers = v; return this; }
        public Builder body(byte[] v) { body = v; return this; }
        public Builder contentType(String v) { contentType = v; return this; }
        public Builder finalUrl(String v) { finalUrl = v; return this; }
        public Builder errorMessage(String v) { errorMessage = v; return this; }
        public Builder skipped(boolean v) { skipped = v; return this; }
        public Builder durationMs(long v) { durationMs = v; return this; }
        public HttpResponse build() { return new HttpResponse(this); }
    }
}
