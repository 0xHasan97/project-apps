package com.everythingmoe.app;

import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;

import org.json.JSONObject;

import java.security.SecureRandom;

/**
 * One backup file in the private appDataFolder of the connected Google account. The
 * account consent is OAuth; no passphrase is involved. The file is sealed with a random
 * key that also lives in that private folder, so a reinstall can read it again.
 */
final class DriveSync {

    static final String PREFS = "driveSync";
    static final int JOB = 4108;
    private static final String FILE = "everythingmoe-backup.emb";
    private static final String KEY_FILE = "everythingmoe-key.dat";

    interface Done {
        void done(boolean ok, String message);
    }

    private static boolean busy;
    private static long askedAt;
    private static final Handler HANDLER = new Handler(Looper.getMainLooper());

    private DriveSync() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static boolean connected(Context context) {
        return DriveAuth.connected(context);
    }

    static boolean conflict(Context context) {
        return prefs(context).getBoolean("conflict", false);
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

    static String lastError(Context context) {
        return prefs(context).getString("lastError", "");
    }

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

    static void schedule(Context context) {
        JobScheduler jobs = (JobScheduler) context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (jobs == null) {
            return;
        }
        jobs.cancel(JOB);
        int minutes = interval(context);
        if (!connected(context) || minutes <= 0) {
            return;
        }
        JobInfo job = new JobInfo.Builder(JOB, new ComponentName(context, DriveJob.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(minutes * 60000L)
                .setPersisted(true)
                .build();
        try {
            jobs.schedule(job);
        } catch (Exception ignored) {
        }
    }

    static void disconnect(Context context) {
        JobScheduler jobs = (JobScheduler) context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (jobs != null) {
            jobs.cancel(JOB);
        }
        prefs(context).edit().clear().apply();
        DriveAuth.disconnect(context);
    }

    /** First run after consent: create the key, then restore or upload. */
    static void setup(Context context, Done done) {
        synchronized (DriveSync.class) {
            try {
                String key = ensureKey(context);
                JSONObject remote = DriveApi.find(context, FILE);
                boolean restored = false;
                boolean clash = false;
                if (remote != null) {
                    byte[] data = DriveApi.download(context, remote.optString("id"));
                    String json = Backup.open(data, key);
                    if (blank(context)) {
                        Backup.apply(context, json);
                        restored = true;
                        upload(context, key);
                    } else {
                        clash = true;
                        prefs(context).edit().putBoolean("conflict", true).apply();
                    }
                } else {
                    upload(context, key);
                }
                schedule(context);
                String message;
                if (restored) {
                    message = "Restored from Google Drive";
                } else if (clash) {
                    message = "Drive connected. A backup already exists.";
                } else {
                    message = "Google Drive connected";
                }
                report(done, true, message);
            } catch (Exception e) {
                prefs(context).edit().putString("lastError", text(e)).apply();
                report(done, false, "Drive: " + text(e));
            }
        }
    }

    static void backupNow(final Context context, final Done done) {
        Bg.thread(new Runnable() {
            @Override
            public void run() {
                synchronized (DriveSync.class) {
                    try {
                        String key = ensureKey(context);
                        upload(context, key);
                        report(done, true, "Backed up to Google Drive");
                    } catch (Exception e) {
                        prefs(context).edit().putString("lastError", text(e)).apply();
                        report(done, false, "Drive: " + text(e));
                    }
                }
            }
        }).start();
    }

    static void restoreNow(final Context context, final Done done) {
        Bg.thread(new Runnable() {
            @Override
            public void run() {
                synchronized (DriveSync.class) {
                    try {
                        String key = ensureKey(context);
                        JSONObject remote = DriveApi.find(context, FILE);
                        if (remote == null) {
                            report(done, false, "No backup is in this Drive yet");
                            return;
                        }
                        byte[] data = DriveApi.download(context, remote.optString("id"));
                        String json = Backup.open(data, key);
                        Backup.apply(context, json);
                        upload(context, key);
                        prefs(context).edit().putBoolean("conflict", false).apply();
                        report(done, true, "Restored from Google Drive");
                    } catch (Exception e) {
                        prefs(context).edit().putString("lastError", text(e)).apply();
                        report(done, false, "Drive: " + text(e));
                    }
                }
            }
        }).start();
    }

    /** Called when the app goes away; debounced so a burst of screens is one upload. */
    static void autosave(final Context context) {
        if (!connected(context) || conflict(context)) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - askedAt < 15000L) {
            return;
        }
        askedAt = now;
        Bg.thread(new Runnable() {
            @Override
            public void run() {
                if (!connected(context) || conflict(context)) {
                    return;
                }
                synchronized (DriveSync.class) {
                    try {
                        upload(context, ensureKey(context));
                    } catch (Exception e) {
                        prefs(context).edit().putString("lastError", text(e)).apply();
                    }
                }
            }
        }).start();
    }

    /** The periodic job path: no debounce, no UI. */
    static boolean saveNow(Context context) {
        if (!connected(context) || conflict(context)) {
            return false;
        }
        synchronized (DriveSync.class) {
            try {
                upload(context, ensureKey(context));
                return true;
            } catch (Exception e) {
                prefs(context).edit().putString("lastError", text(e)).apply();
                return false;
            }
        }
    }

    private static String ensureKey(Context context) throws Exception {
        String stored = prefs(context).getString("key", "");
        if (stored.length() > 0) {
            String key = SecretBox.open(stored);
            if (key.length() >= 16) {
                return key;
            }
        }
        JSONObject remote = DriveApi.find(context, KEY_FILE);
        String key;
        if (remote != null) {
            byte[] bytes = DriveApi.download(context, remote.optString("id"));
            key = new String(bytes, "UTF-8").trim();
            if (key.length() < 16) {
                throw new Exception("The Drive key is damaged");
            }
        } else {
            byte[] random = new byte[32];
            new SecureRandom().nextBytes(random);
            key = Base64.encodeToString(random, Base64.NO_WRAP);
            DriveApi.create(context, KEY_FILE, key.getBytes("UTF-8"));
        }
        prefs(context).edit().putString("key", SecretBox.seal(key)).apply();
        return key;
    }

    private static void upload(Context context, String key) throws Exception {
        byte[] sealed = Backup.seal(context, key);
        JSONObject remote = DriveApi.find(context, FILE);
        if (remote == null) {
            DriveApi.create(context, FILE, sealed);
        } else {
            DriveApi.update(context, remote.optString("id"), sealed);
        }
        prefs(context).edit()
                .putLong("lastSaved", System.currentTimeMillis())
                .putBoolean("conflict", false)
                .remove("lastError")
                .apply();
    }

    private static boolean blank(Context context) {
        return Collections.favourites(context).isEmpty()
                && Collections.history(context).isEmpty()
                && MediaItem.playlists(context).isEmpty()
                && MediaItem.favourites(context).isEmpty()
                && Profiles.DEFAULT_NAME.equals(Profiles.name(context))
                && !Profiles.hasPhoto(context);
    }

    private static String text(Exception e) {
        String message = e.getMessage();
        return message == null || message.length() == 0 ? "something went wrong" : message;
    }

    private static void report(Done done, boolean ok, String message) {
        if (done != null) {
            done.done(ok, message);
        }
    }
}
