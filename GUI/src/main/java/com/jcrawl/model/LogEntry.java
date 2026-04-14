package com.jcrawl.model;

import java.time.LocalDateTime;

public class LogEntry {

    public enum LogLevel {
        SUCCESS, ERROR, WARNING, INFO, REDIRECT, RETRY
    }

    private final LocalDateTime timestamp;
    private final LogLevel level;
    private final String message;
    private final String url;
    private final long bytes;
    private final int statusCode;
    private final long durationMs;
    private final String contentType;

    public LogEntry(LocalDateTime timestamp, LogLevel level, String message, String url,
                    long bytes, int statusCode, long durationMs, String contentType) {
        this.timestamp = timestamp;
        this.level = level;
        this.message = message;
        this.url = url;
        this.bytes = bytes;
        this.statusCode = statusCode;
        this.durationMs = durationMs;
        this.contentType = contentType;
    }

    public LogEntry(LogLevel level, String message, String url, long bytes) {
        this(LocalDateTime.now(), level, message, url, bytes, 0, 0, null);
    }

    public LogEntry(LocalDateTime timestamp, LogLevel level, String message, String url, long bytes) {
        this(timestamp, level, message, url, bytes, 0, 0, null);
    }

    public LocalDateTime getTimestamp() { return timestamp; }
    public LogLevel getLevel() { return level; }
    public String getMessage() { return message; }
    public String getUrl() { return url; }
    public long getBytes() { return bytes; }
    public int getStatusCode() { return statusCode; }
    public long getDurationMs() { return durationMs; }
    public String getContentType() { return contentType; }
}
