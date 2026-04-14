package jcrawl;

import java.io.IOException;
import java.io.InputStream;

class KeyboardInput {

    private final CrawlEngine engine;
    private final TuiDashboard dashboard;
    private volatile boolean running = true;
    private Thread thread;
    private Process sttyProcess;
    private boolean isWindows;
    private boolean rawMode = false;

    KeyboardInput(CrawlEngine engine, TuiDashboard dashboard) {
        this.engine = engine;
        this.dashboard = dashboard;
        this.isWindows = System.getProperty("os.name", "").toLowerCase().contains("win");
    }

    void start() {
        enableRawMode();
        thread = new Thread(this::readLoop, "jcrawl-keyboard");
        thread.setDaemon(true);
        thread.start();
    }

    void stop() {
        running = false;
        restoreTerminal();
        if (thread != null) {
            thread.interrupt();
        }
    }

    private void readLoop() {
        InputStream in = System.in;
        while (running) {
            try {
                if (isWindows) {
                    // On Windows, System.in.available() works for polling
                    if (in.available() > 0) {
                        int ch = in.read();
                        handleKey(ch);
                    } else {
                        Thread.sleep(100);
                    }
                } else {
                    // Unix raw mode: read() blocks for single char
                    int ch = in.read();
                    if (ch == -1) {
                        break;
                    }
                    handleKey(ch);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (IOException e) {
                // Stream closed or error — exit gracefully
                return;
            }
        }
    }

    private void handleKey(int ch) {
        switch (ch) {
            case 'p': case 'P':
                engine.pause();
                dashboard.setStatus(TuiDashboard.Status.PAUSED);
                break;
            case 'r': case 'R':
                engine.resume();
                dashboard.setStatus(TuiDashboard.Status.CRAWLING);
                break;
            case 'q': case 'Q':
                engine.log(LogEntry.Level.INFO, null, "Quit requested — saving state...", 0);
                // Save state before quitting
                CrawlState.save(engine);
                engine.shutdown();
                dashboard.setStatus(TuiDashboard.Status.DONE);
                break;
            case '+': case '=':
                engine.adjustThreads(1);
                break;
            case '-': case '_':
                engine.adjustThreads(-1);
                break;
            case 's': case 'S':
                CrawlState.save(engine);
                engine.log(LogEntry.Level.INFO, null, "State saved", 0);
                break;
            case 3: // Ctrl+C
                engine.shutdown();
                break;
        }
    }

    private void enableRawMode() {
        if (isWindows) {
            // Windows: no stty, rely on available() polling
            return;
        }
        try {
            Runtime rt = Runtime.getRuntime();
            rt.exec(new String[]{"/bin/sh", "-c", "stty -echo raw < /dev/tty"}).waitFor();
            rawMode = true;
        } catch (Exception ignored) {
            // If stty fails, keyboard input will require Enter key
        }
    }

    private void restoreTerminal() {
        if (!rawMode) {
            return;
        }
        try {
            Runtime rt = Runtime.getRuntime();
            rt.exec(new String[]{"/bin/sh", "-c", "stty echo cooked < /dev/tty"}).waitFor();
        } catch (Exception ignored) {
        }
        rawMode = false;
    }
}
