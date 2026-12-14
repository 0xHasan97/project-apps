package com.everythingmoe.app;

import android.os.Build;
import android.webkit.ConsoleMessage;
import android.webkit.WebView;

import java.util.ArrayList;
import java.util.List;

/**
 * The part of a desktop page inspector that can work here: the console messages and the
 * uncaught errors of whatever page is open. Chrome's full DevTools cannot be attached
 * from the phone itself, so the panel shows what the page reports instead of pretending.
 */
final class AndroidBridge {

    static final int LIMIT = 400;

    /** One line the page sent, with where it came from. */
    static final class Entry {
        final String level;
        final String text;
        final String source;
        final int line;

        Entry(String level, String text, String source, int line) {
            this.level = level;
            this.text = text;
            this.source = source;
            this.line = line;
        }
    }

    private static final List<Entry> LOG = new ArrayList<Entry>();
    private static String page = "";

    private AndroidBridge() {
    }

    /** A new page is loading: its log starts empty, as it does in a desktop console. */
    static void begin(String url) {
        if (url == null) {
            return;
        }
        page = url;
        synchronized (LOG) {
            LOG.clear();
        }
    }

    static void page(String url) {
        if (url != null && url.length() > 0) {
            page = url;
        }
    }

    static String page() {
        return page;
    }

    static void note(ConsoleMessage message) {
        if (message == null) {
            return;
        }
        String level = "log";
        ConsoleMessage.MessageLevel kind = message.messageLevel();
        if (kind == ConsoleMessage.MessageLevel.ERROR) {
            level = "error";
        } else if (kind == ConsoleMessage.MessageLevel.WARNING) {
            level = "warning";
        } else if (kind == ConsoleMessage.MessageLevel.DEBUG) {
            level = "debug";
        }
        add(level, message.message(), message.sourceId(), message.lineNumber());
    }

    private static void add(String level, String text, String source, int line) {
        if (text == null) {
            return;
        }
        String where = source == null ? "" : source;
        int nl = where.lastIndexOf('/');
        if (nl >= 0 && nl < where.length() - 1) {
            where = where.substring(nl + 1);
        }
        where = where.replace("file://", "");
        synchronized (LOG) {
            LOG.add(new Entry(level, text, where, line));
            while (LOG.size() > LIMIT) {
                LOG.remove(0);
            }
        }
    }

    /** Snapshot of the log, oldest first. */
    static List<Entry> entries() {
        synchronized (LOG) {
            return new ArrayList<Entry>(LOG);
        }
    }

    static int errorCount() {
        int errors = 0;
        synchronized (LOG) {
            for (Entry entry : LOG) {
                if ("error".equals(entry.level)) {
                    errors++;
                }
            }
        }
        return errors;
    }

    static void clear() {
        synchronized (LOG) {
            LOG.clear();
        }
    }

    /**
     * WebView debugging for chrome://inspect over USB. The manifest's android:debuggable
     * flag is fixed at build time and cannot be flipped here, so the panel tells the truth
     * about the build instead of offering a button that would do nothing.
     */
    static boolean inspectPossible() {
        return Build.VERSION.SDK_INT >= 19 && debuggable();
    }

    static boolean debuggable() {
        try {
            Class<?> application = Class.forName("android.app.Application");
            Object value = application.getMethod("isDebuggable").invoke(null);
            return value instanceof Boolean && (Boolean) value;
        } catch (Throwable ignored) {
            return false;
        }
    }

    static String buildKind() {
        return debuggable() ? "debug build" : "release build";
    }
}
