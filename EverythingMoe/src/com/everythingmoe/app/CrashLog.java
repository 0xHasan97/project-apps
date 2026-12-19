package com.everythingmoe.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;

import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Writes the last unexpected crash to a small text file the user can share. */
final class CrashLog {

    private static final String FILE_NAME = "crash-last.txt";

    private CrashLog() {
    }

    static void install(final Context context) {
        final Context app = context.getApplicationContext();
        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            @Override
            public void uncaughtException(Thread thread, Throwable error) {
                try {
                    StringWriter text = new StringWriter();
                    PrintWriter out = new PrintWriter(text);
                    out.println("EverythingMoe crash");
                    out.println("Time: " + new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
                            .format(new Date()));
                    out.println("Version: " + AppUpdater.currentVersion(app));
                    out.println("Build: " + AppUpdater.buildName(app));
                    out.println("Thread: " + thread.getName());
                    error.printStackTrace(out);
                    out.flush();
                    File file = new File(app.getFilesDir(), FILE_NAME);
                    FileOutputStream stream = new FileOutputStream(file);
                    try {
                        stream.write(text.toString().getBytes("UTF-8"));
                    } finally {
                        stream.close();
                    }
                } catch (Throwable ignored) {
                }
                if (previous != null) {
                    previous.uncaughtException(thread, error);
                } else {
                    android.os.Process.killProcess(android.os.Process.myPid());
                    System.exit(10);
                }
            }
        });
    }

    static File lastFile(Context context) {
        return new File(context.getFilesDir(), FILE_NAME);
    }

    static String read(Context context) {
        try {
            File file = lastFile(context);
            if (!file.exists()) {
                return "";
            }
            java.io.FileInputStream in = new java.io.FileInputStream(file);
            try {
                byte[] data = new byte[(int) Math.min(file.length(), 200000)];
                int n = in.read(data);
                return new String(data, 0, Math.max(0, n), "UTF-8");
            } finally {
                in.close();
            }
        } catch (Throwable ignored) {
            return "";
        }
    }

    static void clear(Context context) {
        try {
            lastFile(context).delete();
        } catch (Throwable ignored) {
        }
    }

    static void share(Activity activity) {
        String text = read(activity);
        if (text.length() == 0) {
            android.widget.Toast.makeText(activity, "No crash report is saved",
                    android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("text/plain");
            send.putExtra(Intent.EXTRA_SUBJECT, "EverythingMoe crash report");
            send.putExtra(Intent.EXTRA_TEXT, text);
            activity.startActivity(Intent.createChooser(send, "Share crash report"));
        } catch (Throwable ignored) {
        }
    }
}
