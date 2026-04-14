package jcrawl;

class LogEntry {
    enum Level { SUCCESS, ERROR, WARN, INFO, REDIRECT, RETRY }

    final long timestamp;
    final Level level;
    final String message;
    final String url;
    final long bytes;

    LogEntry(Level level, String url, String message, long bytes) {
        this.timestamp = System.currentTimeMillis();
        this.level = level;
        this.url = url;
        this.message = message;
        this.bytes = bytes;
    }
}
