package com.everythingmoe.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * The backup file: the settings, the favourites, the history, the profile, the media
 * library (playlists, media favourites, playback positions), the section and site order,
 * and the document reading positions and marks, all in one JSON body, sealed with
 * AES-256-GCM under a passphrase the user chose. Nothing here knows about the Google
 * session, the app lock or the PIN, and none of those are ever written.
 */
final class Backup {

    private static final String[] NAMES = {"extras", "collections", "profile",
            "mediaLibrary", "site_order", "home_order", "docState"};
    /** Files an older build always wrote; a backup without them is not a backup. */
    private static final String[] REQUIRED = {"extras", "collections", "profile"};
    private static final byte[] MAGIC = {(byte) 'E', (byte) 'M', (byte) 'B', (byte) '1'};
    private static final int SALT = 16;
    private static final int IV = 12;
    private static final int ITERATIONS = 150000;
    private static final int MAX = 8 * 1024 * 1024;

    private Backup() {
    }

    /** The current state, sealed. */
    static byte[] seal(Context context, String passphrase) throws Exception {
        byte[] salt = new byte[SALT];
        byte[] iv = new byte[IV];
        SecureRandom random = new SecureRandom();
        random.nextBytes(salt);
        random.nextBytes(iv);
        byte[] body = cipher(Cipher.ENCRYPT_MODE, passphrase, salt, iv,
                snapshot(context).getBytes(StandardCharsets.UTF_8));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(MAGIC);
        out.write(salt);
        out.write(iv);
        out.write(body);
        return out.toByteArray();
    }

    /** The JSON inside a file, or an exception when the passphrase does not open it. */
    static String open(byte[] file, String passphrase) throws Exception {
        int head = MAGIC.length + SALT + IV;
        if (file == null || file.length < head + 16) {
            throw new IOException("That is not an EverythingMoe backup");
        }
        for (int i = 0; i < MAGIC.length; i++) {
            if (file[i] != MAGIC[i]) {
                throw new IOException("That is not an EverythingMoe backup");
            }
        }
        byte[] salt = new byte[SALT];
        byte[] iv = new byte[IV];
        System.arraycopy(file, MAGIC.length, salt, 0, SALT);
        System.arraycopy(file, MAGIC.length + SALT, iv, 0, IV);
        byte[] body = new byte[file.length - head];
        System.arraycopy(file, head, body, 0, body.length);
        byte[] plain = cipher(Cipher.DECRYPT_MODE, passphrase, salt, iv, body);
        return new String(plain, StandardCharsets.UTF_8);
    }

    private static byte[] cipher(int mode, String passphrase, byte[] salt, byte[] iv,
            byte[] input) throws Exception {
        SecretKeyFactory factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1");
        PBEKeySpec spec = new PBEKeySpec(passphrase.toCharArray(), salt, ITERATIONS, 256);
        SecretKey base = factory.generateSecret(spec);
        spec.clearPassword();
        SecretKey key = new SecretKeySpec(base.getEncoded(), "AES");
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, key, new GCMParameterSpec(128, iv));
        return cipher.doFinal(input);
    }

    private static String snapshot(Context context) throws Exception {
        JSONObject root = new JSONObject();
        root.put("app", "EverythingMoe");
        root.put("version", 1);
        root.put("created", System.currentTimeMillis() / 1000L);
        JSONObject all = new JSONObject();
        for (String name : NAMES) {
            JSONObject one = new JSONObject();
            Map<String, ?> values = context.getSharedPreferences(name, Context.MODE_PRIVATE).getAll();
            for (Map.Entry<String, ?> entry : values.entrySet()) {
                if (name.equals("profile") && entry.getKey().startsWith("google")) {
                    continue;
                }
                JSONObject encoded = encode(entry.getValue());
                if (encoded != null) {
                    one.put(entry.getKey(), encoded);
                }
            }
            all.put(name, one);
        }
        root.put("prefs", all);
        File avatar = avatar(context);
        if (avatar.isFile() && avatar.length() > 0 && avatar.length() <= 4 * 1024 * 1024) {
            byte[] bytes = read(avatar);
            if (bytes != null) {
                root.put("avatar", Base64.encodeToString(bytes, Base64.NO_WRAP));
            }
        }
        return root.toString();
    }

    private static JSONObject encode(Object value) throws Exception {
        JSONObject out = new JSONObject();
        if (value instanceof String) {
            out.put("t", "s");
            out.put("v", value);
        } else if (value instanceof Boolean) {
            out.put("t", "b");
            out.put("v", value);
        } else if (value instanceof Integer) {
            out.put("t", "i");
            out.put("v", value);
        } else if (value instanceof Long) {
            out.put("t", "l");
            out.put("v", value);
        } else if (value instanceof Float) {
            out.put("t", "f");
            out.put("v", ((Float) value).doubleValue());
        } else if (value instanceof Set) {
            JSONArray list = new JSONArray();
            for (Object item : (Set<?>) value) {
                if (item instanceof String) {
                    list.put(item);
                }
            }
            out.put("t", "ss");
            out.put("v", list);
        } else {
            return null;
        }
        return out;
    }

    /** Replaces the three preference files, all of them or none. */
    static void apply(Context context, String json) throws Exception {
        JSONObject root = new JSONObject(json);
        if (!"EverythingMoe".equals(root.optString("app"))) {
            throw new IOException("That is not an EverythingMoe backup");
        }
        if (root.optInt("version", 0) != 1) {
            throw new IOException("This backup was written by another version");
        }
        JSONObject all = root.optJSONObject("prefs");
        if (all == null) {
            throw new IOException("The backup has no settings in it");
        }
        for (String name : REQUIRED) {
            if (all.optJSONObject(name) == null) {
                throw new IOException("The backup is missing " + name);
            }
        }
        for (String name : NAMES) {
            JSONObject one = all.optJSONObject(name);
            if (one == null) {
                // A backup written by an older build has no list for this part yet;
                // the phone keeps what it already has there.
                continue;
            }
            SharedPreferences.Editor editor = context.getSharedPreferences(name,
                    Context.MODE_PRIVATE).edit().clear();
            Iterator<String> keys = one.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                JSONObject encoded = one.optJSONObject(key);
                if (encoded == null) {
                    throw new IOException("A setting could not be read");
                }
                String type = encoded.optString("t");
                if ("s".equals(type)) {
                    editor.putString(key, encoded.optString("v"));
                } else if ("b".equals(type)) {
                    editor.putBoolean(key, encoded.optBoolean("v"));
                } else if ("i".equals(type)) {
                    editor.putInt(key, encoded.optInt("v"));
                } else if ("l".equals(type)) {
                    editor.putLong(key, encoded.optLong("v"));
                } else if ("f".equals(type)) {
                    editor.putFloat(key, (float) encoded.optDouble("v"));
                } else if ("ss".equals(type)) {
                    JSONArray list = encoded.optJSONArray("v");
                    Set<String> values = new LinkedHashSet<>();
                    if (list != null) {
                        for (int i = 0; i < list.length(); i++) {
                            values.add(list.optString(i));
                        }
                    }
                    editor.putStringSet(key, values);
                } else {
                    throw new IOException("A setting could not be read");
                }
            }
            if (!editor.commit()) {
                throw new IOException("The settings could not be written");
            }
        }
        String picture = root.optString("avatar", "");
        if (picture.length() > 0) {
            try {
                byte[] bytes = Base64.decode(picture, Base64.NO_WRAP);
                if (bytes.length > 0 && bytes.length <= 4 * 1024 * 1024) {
                    File file = avatar(context);
                    File dir = file.getParentFile();
                    if (dir != null) {
                        dir.mkdirs();
                    }
                    FileOutputStream out = new FileOutputStream(file);
                    out.write(bytes);
                    out.close();
                }
            } catch (Exception ignored) {
                // The settings are in; a picture that will not decode is left out.
            }
        }
    }

    private static File avatar(Context context) {
        return new File(new File(context.getFilesDir(), "profile"), "avatar.jpg");
    }

    private static byte[] read(File file) {
        try {
            java.io.FileInputStream in = new java.io.FileInputStream(file);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int count;
            while ((count = in.read(buffer)) > 0) {
                if (out.size() + count > MAX) {
                    in.close();
                    return null;
                }
                out.write(buffer, 0, count);
            }
            in.close();
            return out.toByteArray();
        } catch (Exception e) {
            return null;
        }
    }
}