package com.everythingmoe.app;

import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

import javax.crypto.AEADBadTagException;

/**
 * One encrypted backup file, on this phone or in Google Drive through the system file
 * picker. Once a file is linked the app rewrites it whenever it goes to the
 * background, so the copy keeps up without a Google sign-in of its own.
 */
final class Sync {

    static final String PREFS = "sync";
    private static final int MAX = 8 * 1024 * 1024;
    static final int JOB = 4107;

    interface Done {
        void done(boolean ok, String message);
    }

    private static boolean busy;
    private static long askedAt;

    private Sync() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static boolean linked(Context context) {
        return prefs(context).getBoolean("driveLinked", false)
                && prefs(context).getString("driveUri", "").length() > 0;
    }

    static Uri uri(Context context) {
        String value = prefs(context).getString("driveUri", "");
        return value.length() == 0 ? null : Uri.parse(value);
    }

    static String name(Context context) {
        return prefs(context).getString("driveName", "");
    }

    /** Where the linked file actually lives, so the screen never has to guess. */
    static String where(Context context) {
        Uri file = uri(context);
        if (file == null) {
            return "";
        }
        String host = file.getAuthority() == null ? "" : file.getAuthority();
        if (host.startsWith("com.google.android.apps.docs")) {
            return "Google Drive";
        }
        if (host.startsWith("com.android.providers.downloads")) {
            return "Downloads";
        }
        if (host.startsWith("com.android.externalstorage")) {
            return "This phone";
        }
        return "A file provider";
    }

    static String savedWhen(Context context) {
        long when = prefs(context).getLong("lastSaved", 0L);
        if (when == 0L) {
            return "Not backed up yet";
        }
        long minutes = Math.max(0L, (System.currentTimeMillis() - when) / 60000L);
        if (minutes < 1L) {
            return "Backed up just now";
        }
        if (minutes < 60L) {
            return "Backed up " + minutes + " min ago";
        }
        long hours = minutes / 60L;
        if (hours < 24L) {
            return "Backed up " + hours + " h ago";
        }
        return "Backed up " + (hours / 24L) + " d ago";
    }

    /** A file the user picked becomes the copy written from now on. */
    static void link(Context context, Uri file, String displayName, String passphrase,
            Done done) {
        try {
            context.getContentResolver().takePersistableUriPermission(file,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                            | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        } catch (Exception ignored) {
        }
        try {
            PassphraseVault.store(context, passphrase);
        } catch (Exception e) {
            report(done, false, "This phone would not keep the passphrase");
            return;
        }
        prefs(context).edit()
                .putBoolean("driveLinked", true)
                .putString("driveUri", file.toString())
                .putString("driveName", displayName == null ? "" : displayName)
                .putLong("lastSaved", 0L)
                .apply();
        schedule(context);
        saveTo(context, file, passphrase, done);
    }

    static void unlink(Context context) {
        prefs(context).edit()
                .remove("driveLinked")
                .remove("driveUri")
                .remove("driveName")
                .remove("lastSaved")
                .apply();
        PassphraseVault.clear(context);
        cancel(context);
    }

    /** Minutes between automatic copies; 0 when the user turned them off. */
    static int interval(Context context) {
        return prefs(context).getInt("interval", 60);
    }

    static String intervalLabel(Context context) {
        int minutes = interval(context);
        if (minutes <= 0) {
            return "Off";
        }
        if (minutes < 60) {
            return "Every " + minutes + " min";
        }
        return "Every " + (minutes / 60) + " h";
    }

    static void setInterval(Context context, int minutes) {
        prefs(context).edit().putInt("interval", Math.max(0, minutes)).apply();
        schedule(context);
    }

    /** The periodic job that keeps the linked file fresh while the app is away. */
    static void schedule(Context context) {
        JobScheduler jobs = (JobScheduler) context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (jobs == null) {
            return;
        }
        jobs.cancel(JOB);
        int minutes = interval(context);
        if (!linked(context) || minutes <= 0) {
            return;
        }
        JobInfo job = new JobInfo.Builder(JOB, new ComponentName(context, CloudJob.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(minutes * 60000L)
                .setPersisted(true)
                .build();
        try {
            jobs.schedule(job);
        } catch (Exception ignored) {
        }
    }

    private static void cancel(Context context) {
        JobScheduler jobs = (JobScheduler) context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (jobs != null) {
            jobs.cancel(JOB);
        }
    }

    /** One synchronous copy, used by the periodic job. */
    static boolean saveNow(Context context) {
        if (!linked(context)) {
            return false;
        }
        Uri file = uri(context);
        String passphrase = PassphraseVault.load(context);
        if (file == null || passphrase == null) {
            return false;
        }
        try {
            write(context, file, Backup.seal(context, passphrase));
            prefs(context).edit().putLong("lastSaved", System.currentTimeMillis()).apply();
            return true;
        } catch (SecurityException e) {
            unlink(context);
            return false;
        } catch (Exception e) {
            return false;
        }
    }

    /** Writes one file wherever it is, without linking it. */
    static void saveTo(final Context context, final Uri file, final String passphrase,
            final Done done) {
        final Handler handler = new Handler(Looper.getMainLooper());
        busy = true;
        new Thread(new Runnable() {
            @Override
            public void run() {
                String problem = null;
                try {
                    byte[] sealed = Backup.seal(context, passphrase);
                    write(context, file, sealed);
                    prefs(context).edit()
                            .putLong("lastSaved", System.currentTimeMillis())
                            .apply();
                } catch (Exception e) {
                    problem = e.getMessage() == null ? "The file could not be written" : e.getMessage();
                } finally {
                    busy = false;
                }
                final String message = problem;
                handler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (done != null) {
                            done.done(message == null, message == null ? "Backup saved" : message);
                        }
                    }
                });
            }
        }).start();
    }

    /** Opens a file, checks its passphrase, and puts everything back. */
    static void restore(final Context context, final Uri file, final String passphrase,
            final Done done) {
        final Handler handler = new Handler(Looper.getMainLooper());
        new Thread(new Runnable() {
            @Override
            public void run() {
                String problem = null;
                try {
                    byte[] bytes = read(context, file);
                    Backup.apply(context, Backup.open(bytes, passphrase));
                } catch (AEADBadTagException e) {
                    problem = "That passphrase does not open this backup";
                } catch (javax.crypto.BadPaddingException e) {
                    problem = "That passphrase does not open this backup";
                } catch (Exception e) {
                    problem = e.getMessage() == null ? "The backup could not be read" : e.getMessage();
                }
                final String message = problem;
                handler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (done != null) {
                            done.done(message == null, message == null ? "Restored" : message);
                        }
                    }
                });
            }
        }).start();
    }

    /**
     * The quiet copy after a change: linked file, a passphrase still held by this
     * phone, and no more than one write every fifteen seconds.
     */
    static void autosave(final Context context) {
        if (!linked(context)) {
            return;
        }
        long now = System.currentTimeMillis();
        if (busy || now - askedAt < 15000L) {
            return;
        }
        askedAt = now;
        final Context app = context.getApplicationContext();
        final Uri file = uri(app);
        if (file == null) {
            return;
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                saveNow(app);
            }
        }).start();
    }

    private static void write(Context context, Uri file, byte[] bytes) throws Exception {
        ContentResolver resolver = context.getContentResolver();
        OutputStream out = null;
        try {
            out = resolver.openOutputStream(file, "wt");
        } catch (Exception ignored) {
        }
        if (out == null) {
            try {
                out = resolver.openOutputStream(file, "rwt");
            } catch (Exception ignored) {
            }
        }
        if (out == null) {
            out = resolver.openOutputStream(file, "w");
        }
        if (out == null) {
            throw new java.io.IOException("The file could not be opened");
        }
        out.write(bytes);
        out.flush();
        out.close();
    }

    private static byte[] read(Context context, Uri file) throws Exception {
        InputStream in = context.getContentResolver().openInputStream(file);
        if (in == null) {
            throw new java.io.IOException("The file could not be opened");
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int count;
        while ((count = in.read(buffer)) > 0) {
            if (out.size() + count > MAX) {
                in.close();
                throw new java.io.IOException("That file is too large to be a backup");
            }
            out.write(buffer, 0, count);
        }
        in.close();
        return out.toByteArray();
    }

    /** The name the picker knows the picked file by. */
    static String displayName(Context context, Uri file) {
        Cursor cursor = null;
        try {
            cursor = context.getContentResolver().query(file,
                    new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null);
            if (cursor != null && cursor.moveToFirst()) {
                String name = cursor.getString(0);
                if (name != null && name.length() > 0) {
                    return name;
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        String last = file.getLastPathSegment();
        return last == null ? "EverythingMoe-backup.emb" : last;
    }

    private static void report(Done done, boolean ok, String message) {
        if (done != null) {
            done.done(ok, message);
        }
    }
}