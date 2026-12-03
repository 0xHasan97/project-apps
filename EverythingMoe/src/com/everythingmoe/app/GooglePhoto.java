package com.everythingmoe.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.regex.Pattern;

/**
 * The account picture at a size worth showing. Google hands the profile bar a
 * 32 px thumbnail, which a 117 px circle can only stretch; the same address asked for
 * at 512 px is the picture, and that is what is fetched and kept.
 */
final class GooglePhoto {

    private static final String UA = "Mozilla/5.0 (Linux; Android 13; K) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36";

    private static final Pattern SIZE = Pattern.compile("=[sw]\\d+[^/]*$");

    private static boolean fetching;

    private GooglePhoto() {
    }

    /** The same picture, asked for at 512 px instead of the bar thumbnail. */
    static String large(String address) {
        if (address == null || address.length() == 0) {
            return "";
        }
        if (!address.contains("googleusercontent.com")) {
            return address;
        }
        return SIZE.matcher(address).replaceFirst("") + "=s512-c";
    }

    /**
     * Replaces a thumbnail saved by an older build with the larger original, once.
     * Only an account picture is touched; a picture the user picked is never replaced.
     */
    static void refresh(final Context context, final Runnable done) {
        if (!Profiles.googleConnected(context) || Profiles.customPhoto(context)) {
            return;
        }
        final String address = large(Profiles.googlePicture(context));
        if (address.length() == 0) {
            return;
        }
        File file = new File(new File(context.getFilesDir(), "profile"), "avatar.jpg");
        if (file.isFile()) {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getAbsolutePath(), bounds);
            if (bounds.outWidth >= 256) {
                return;
            }
        }
        if (fetching) {
            return;
        }
        fetching = true;
        final Handler handler = new Handler(Looper.getMainLooper());
        new Thread(new Runnable() {
            @Override
            public void run() {
                HttpURLConnection connection = null;
                boolean saved = false;
                try {
                    connection = (HttpURLConnection) new URL(address).openConnection();
                    connection.setConnectTimeout(12000);
                    connection.setReadTimeout(12000);
                    connection.setRequestProperty("User-Agent", UA);
                    connection.connect();
                    if (connection.getResponseCode() / 100 == 2) {
                        InputStream in = connection.getInputStream();
                        Bitmap bitmap = BitmapFactory.decodeStream(in);
                        in.close();
                        if (bitmap != null && bitmap.getWidth() >= 256) {
                            Profiles.saveAccountPhoto(context, bitmap);
                            saved = true;
                        }
                    }
                } catch (Exception ignored) {
                    // Offline or blocked: the old picture stays until the next try.
                } finally {
                    if (connection != null) {
                        connection.disconnect();
                    }
                    fetching = false;
                    if (saved && done != null) {
                        handler.post(done);
                    }
                }
            }
        }).start();
    }
}