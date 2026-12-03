package com.everythingmoe.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.net.Uri;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/**
 * The profile the app shows on Settings and on its own screen: an anonymous one
 * until the user renames it, gives it a picture, or connects a Google account.
 * Manual changes are remembered as manual, so a connected account never paints
 * over them on a later launch.
 */
final class Profiles {

    private static final String PREFS = "profile";
    static final String DEFAULT_NAME = "Anonymous";

    private Profiles() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static void bump(Context context, SharedPreferences.Editor editor) {
        int version = prefs(context).getInt("version", 0) + 1;
        editor.putInt("version", version).apply();
    }

    /** Changes whenever a screen should repaint the card it drew. */
    static int version(Context context) {
        return prefs(context).getInt("version", 0);
    }

    // ------------------------------------------------------------------- name

    static String name(Context context) {
        String value = prefs(context).getString("name", "");
        if (value == null || value.trim().length() == 0) {
            return DEFAULT_NAME;
        }
        return value;
    }

    static boolean customName(Context context) {
        return prefs(context).getBoolean("customName", false);
    }

    /** A name the user typed, so a connected account leaves it alone from then on. */
    static void setName(Context context, String value) {
        String clean = value == null ? "" : value.trim();
        if (clean.length() > 40) {
            clean = clean.substring(0, 40).trim();
        }
        SharedPreferences.Editor editor = prefs(context).edit();
        editor.putString("name", clean.length() == 0 ? "" : clean);
        // An empty field is not a name: the profile goes back to Anonymous, and a
        // connected account may fill it in again.
        editor.putBoolean("customName", clean.length() > 0);
        bump(context, editor);
    }

    // ------------------------------------------------------------------ photo

    static File photoFile(Context context) {
        File dir = new File(context.getFilesDir(), "profile");
        return new File(dir, "avatar.jpg");
    }

    static boolean hasPhoto(Context context) {
        File file = photoFile(context);
        return file.isFile() && file.length() > 0;
    }

    static boolean customPhoto(Context context) {
        return prefs(context).getBoolean("customPhoto", false);
    }

    /** The picture the user picked from the gallery, already squared and cropped. */
    static void copyPhoto(Context context, Uri uri) {
        try {
            InputStream in = context.getContentResolver().openInputStream(uri);
            if (in == null) {
                return;
            }
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeStream(in, null, bounds);
            in.close();
            int sample = 1;
            int longest = Math.max(bounds.outWidth, bounds.outHeight);
            while (longest / sample > 1400) {
                sample *= 2;
            }
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = sample;
            in = context.getContentResolver().openInputStream(uri);
            if (in == null) {
                return;
            }
            Bitmap bitmap = BitmapFactory.decodeStream(in, null, options);
            in.close();
            if (bitmap == null) {
                return;
            }
            writePhoto(context, bitmap);
        } catch (Exception ignored) {
            // A picker that hands back something unreadable leaves the old photo.
        }
    }

    /** The account picture has settled: screens showing the avatar may redraw it now. */
    static void photoReady(Context context) {
        bump(context, prefs(context).edit());
    }

    /** The picture a connected account brought, kept apart from a picture the user picked. */
    static void saveAccountPhoto(Context context, Bitmap bitmap) {
        writePhoto(context, bitmap, false);
    }

    /** Squares the picture the long way and writes it as the avatar. */
    static void writePhoto(Context context, Bitmap bitmap) {
        writePhoto(context, bitmap, true);
    }

    private static void writePhoto(Context context, Bitmap bitmap, boolean custom) {
        int side = Math.min(bitmap.getWidth(), bitmap.getHeight());
        if (side <= 0) {
            return;
        }
        Bitmap square = Bitmap.createBitmap(bitmap,
                (bitmap.getWidth() - side) / 2, (bitmap.getHeight() - side) / 2, side, side);
        int target = Math.min(640, side);
        Bitmap scaled = Bitmap.createScaledBitmap(square, target, target, true);
        File file = photoFile(context);
        File dir = file.getParentFile();
        if (dir != null && !dir.isDirectory()) {
            dir.mkdirs();
        }
        try {
            FileOutputStream out = new FileOutputStream(file);
            scaled.compress(Bitmap.CompressFormat.JPEG, 92, out);
            out.close();
            SharedPreferences.Editor editor = prefs(context).edit();
            if (custom) {
                editor.putBoolean("customPhoto", true);
            }
            bump(context, editor);
        } catch (Exception ignored) {
            // No room on the disk: the previous picture stays.
        }
    }

    static void removePhoto(Context context) {
        File file = photoFile(context);
        if (file.isFile()) {
            file.delete();
        }
        SharedPreferences.Editor editor = prefs(context).edit();
        editor.putBoolean("customPhoto", false);
        bump(context, editor);
    }

    /**
     * The picture as a square bitmap: the saved photo, or the anonymous avatar
     * drawn from the current theme when there is none.
     */
    static Bitmap avatar(Context context, int size) {
        Bitmap source = null;
        try {
            source = BitmapFactory.decodeFile(photoFile(context).getAbsolutePath());
        } catch (Exception ignored) {
        }
        return source != null ? round(source, size) : anonymous(context, size);
    }

    /** The picture with its corners taken off, at the size asked for. */
    static Bitmap round(Bitmap source, int size) {
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        Bitmap scaled = Bitmap.createScaledBitmap(source, size, size, true);
        paint.setShader(new BitmapShader(scaled, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
        canvas.drawCircle(size / 2f, size / 2f, size / 2f, paint);
        scaled.recycle();
        return out;
    }

    /** A head and shoulders on a quiet disc: neutral, clean and the same every launch. */
    private static Bitmap anonymous(Context context, int size) {
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        Paint disc = new Paint(Paint.ANTI_ALIAS_FLAG);
        disc.setColor(Ui.blend(Ui.SURFACE_ALT, Ui.STROKE, 0.55f));
        canvas.drawCircle(size / 2f, size / 2f, size / 2f, disc);

        Paint figure = new Paint(Paint.ANTI_ALIAS_FLAG);
        figure.setColor(Ui.withAlpha(Ui.TEXT_DIM, 0.62f));
        canvas.drawCircle(size * 0.5f, size * 0.40f, size * 0.155f, figure);
        Path shoulders = new Path();
        shoulders.addCircle(size * 0.5f, size * 0.90f, size * 0.30f, Path.Direction.CW);
        canvas.save();
        canvas.clipRect(0, size * 0.56f, size, size);
        canvas.drawPath(shoulders, figure);
        canvas.restore();
        return out;
    }

    // ----------------------------------------------------------------- google

    static boolean googleConnected(Context context) {
        String email = prefs(context).getString("googleEmail", "");
        return email != null && email.length() > 0;
    }

    static String googleEmail(Context context) {
        String value = prefs(context).getString("googleEmail", "");
        return value == null ? "" : value;
    }

    static String googleName(Context context) {
        String value = prefs(context).getString("googleName", "");
        return value == null ? "" : value;
    }

    static String googlePicture(Context context) {
        String value = prefs(context).getString("googlePicture", "");
        return value == null ? "" : value;
    }

    /**
     * Remembers the account and takes its name and picture over only where the
     * user has not written a name or picked a picture themselves.
     */
    static void connectGoogle(Context context, String displayName, String email, String picture) {
        SharedPreferences.Editor editor = prefs(context).edit();
        editor.putString("googleName", displayName == null ? "" : displayName);
        editor.putString("googleEmail", email == null ? "" : email);
        editor.putString("googlePicture", picture == null ? "" : picture);
        if (!customName(context) && displayName != null && displayName.trim().length() > 0) {
            editor.putString("name", displayName.trim());
        }
        bump(context, editor);
    }

    /**
     * Back to anonymous: the manual name and picture may stay, the account and
     * everything it brought go.
     */
    static void disconnectGoogle(Context context, boolean resetToAnonymous) {
        SharedPreferences.Editor editor = prefs(context).edit();
        editor.remove("googleName");
        editor.remove("googleEmail");
        editor.remove("googlePicture");
        if (resetToAnonymous) {
            editor.putString("name", "");
            editor.putBoolean("customName", false);
            editor.putBoolean("customPhoto", false);
        }
        bump(context, editor);
        if (resetToAnonymous) {
            File file = photoFile(context);
            if (file.isFile()) {
                file.delete();
            }
        }
    }

    // ----------------------------------------------------------------- status

    /** The line under the name: who the profile is, in the app's own words. */
    static String status(Context context) {
        if (googleConnected(context)) {
            String email = googleEmail(context);
            return email.length() > 0 ? "Google connected \u00b7 " + email : "Google connected";
        }
        return "Anonymous \u00b7 no account needed";
    }
}
