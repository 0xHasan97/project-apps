package com.everythingmoe.app;

import android.content.Context;
import android.content.SharedPreferences;

import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Locale;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * The lock the app keeps on itself: which method is on, the salted hashes behind it, the
 * recovery code, and how long it waits after the app leaves the screen before it asks
 * again. No PIN, pattern or code is ever stored - only a PBKDF2 hash of it and a salt.
 */
final class Security {

    static final int NONE = 0;
    static final int PIN = 1;
    static final int PATTERN = 2;
    static final int FINGERPRINT = 3;
    static final int FINGERPRINT_PIN = 4;
    static final int FINGERPRINT_PATTERN = 5;

    private static final int ROUNDS = 120000;
    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    /** True while the app is waiting for the lock screen. */
    private static volatile boolean locked;

    private Security() {
    }

    static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("security", Context.MODE_PRIVATE);
    }

    static boolean enabled(Context context) {
        return prefs(context).getBoolean("enabled", false);
    }

    static boolean hasPin(Context context) {
        return prefs(context).getString("pinHash", null) != null;
    }

    static boolean hasPattern(Context context) {
        return prefs(context).getString("patternHash", null) != null;
    }

    /**
     * The method in use, reduced to what is actually set up: a fingerprint that was
     * switched off or a PIN that was never saved falls back to what is left.
     */
    static int method(Context context) {
        int method = prefs(context).getInt("method", NONE);
        if (!enabled(context)) {
            return NONE;
        }
        switch (method) {
            case PIN:
                return hasPin(context) ? PIN : NONE;
            case PATTERN:
                return hasPattern(context) ? PATTERN : NONE;
            case FINGERPRINT:
                return fingerprint(context) ? FINGERPRINT : NONE;
            case FINGERPRINT_PIN:
                return hasPin(context) ? FINGERPRINT_PIN : NONE;
            case FINGERPRINT_PATTERN:
                return hasPattern(context) ? FINGERPRINT_PATTERN : NONE;
            default:
                return NONE;
        }
    }

    static void setMethod(Context context, int method) {
        prefs(context).edit().putInt("method", method).apply();
        bump(context);
    }

    static String methodName(Context context) {
        switch (method(context)) {
            case PIN:
                return "PIN code";
            case PATTERN:
                return "Pattern";
            case FINGERPRINT:
                return "Fingerprint";
            case FINGERPRINT_PIN:
                return "Fingerprint, PIN as the fallback";
            case FINGERPRINT_PATTERN:
                return "Fingerprint, pattern as the fallback";
            default:
                return "Off";
        }
    }

    static boolean usesFingerprint(Context context) {
        int method = method(context);
        return method == FINGERPRINT || method == FINGERPRINT_PIN
                || method == FINGERPRINT_PATTERN;
    }

    static boolean fallbackToPattern(Context context) {
        return method(context) == FINGERPRINT_PATTERN || method(context) == PATTERN;
    }

    static boolean fingerprint(Context context) {
        return prefs(context).getBoolean("fingerprint", false);
    }

    static void setFingerprint(Context context, boolean value) {
        prefs(context).edit().putBoolean("fingerprint", value).apply();
        bump(context);
    }

    static void setEnabled(Context context, boolean value) {
        prefs(context).edit().putBoolean("enabled", value).apply();
        bump(context);
    }

    /** How long the app may stay in the background before it asks again. */
    static int delaySeconds(Context context) {
        return prefs(context).getInt("delay", 0);
    }

    static void setDelaySeconds(Context context, int seconds) {
        prefs(context).edit().putInt("delay", seconds).apply();
        bump(context);
    }

    static String delayName(Context context) {
        int seconds = delaySeconds(context);
        if (seconds <= 0) {
            return "Immediately";
        }
        if (seconds < 60) {
            return seconds + " seconds";
        }
        return (seconds / 60) + " minute" + (seconds == 60 ? "" : "s");
    }

    /** The length of the PIN in use, so the keypad draws the right number of dots. */
    static int pinLength(Context context) {
        return prefs(context).getInt("pinLength", 4);
    }

    /** Passwords are kept behind the lock too, whether or not the app itself is locked. */
    static boolean vaultLocked(Context context) {
        return prefs(context).getBoolean("vaultLocked", true);
    }

    static void setVaultLocked(Context context, boolean value) {
        prefs(context).edit().putBoolean("vaultLocked", value).apply();
        bump(context);
    }

    /** Seconds a copied password stays on the clipboard. */
    static int clipboardSeconds(Context context) {
        return prefs(context).getInt("clipboard", 30);
    }

    static void setClipboardSeconds(Context context, int seconds) {
        prefs(context).edit().putInt("clipboard", seconds).apply();
        bump(context);
    }

    static boolean locked() {
        return locked;
    }

    static void setLocked(boolean value) {
        locked = value;
    }

    static int version(Context context) {
        return prefs(context).getInt("version", 1);
    }

    private static void bump(Context context) {
        SharedPreferences.Editor editor = prefs(context).edit();
        editor.putInt("version", version(context) + 1);
        editor.apply();
    }

    // ---- the PIN and the pattern, salted and hashed

    static void setPin(Context context, String pin) {
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        byte[] hash = hash(pin.getBytes(java.nio.charset.Charset.forName("UTF-8")), salt);
        prefs(context).edit()
                .putString("pinSalt", Base64.encode(salt))
                .putString("pinHash", Base64.encode(hash))
                .putInt("pinLength", pin.length())
                .apply();
        bump(context);
    }

    static boolean verifyPin(Context context, String pin) {
        byte[] salt = Base64.decode(prefs(context).getString("pinSalt", null));
        byte[] expected = Base64.decode(prefs(context).getString("pinHash", null));
        if (salt == null || expected == null) {
            return false;
        }
        byte[] actual = hash(pin.getBytes(java.nio.charset.Charset.forName("UTF-8")), salt);
        return MessageDigest.isEqual(expected, actual);
    }

    static void clearPin(Context context) {
        prefs(context).edit().remove("pinSalt").remove("pinHash").apply();
        bump(context);
    }

    /** The pattern as the cells it walked through, e.g. "0-1-4-7". */
    static void setPattern(Context context, String pattern) {
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        byte[] hash = hash(pattern.getBytes(java.nio.charset.Charset.forName("UTF-8")), salt);
        prefs(context).edit()
                .putString("patternSalt", Base64.encode(salt))
                .putString("patternHash", Base64.encode(hash))
                .apply();
        bump(context);
    }

    static boolean verifyPattern(Context context, String pattern) {
        byte[] salt = Base64.decode(prefs(context).getString("patternSalt", null));
        byte[] expected = Base64.decode(prefs(context).getString("patternHash", null));
        if (salt == null || expected == null) {
            return false;
        }
        byte[] actual = hash(pattern.getBytes(java.nio.charset.Charset.forName("UTF-8")), salt);
        return MessageDigest.isEqual(expected, actual);
    }

    static void clearPattern(Context context) {
        prefs(context).edit().remove("patternSalt").remove("patternHash").apply();
        bump(context);
    }

    // ---- the recovery code the lock leaves behind

    static String newRecoveryCode() {
        SecureRandom random = new SecureRandom();
        StringBuilder code = new StringBuilder();
        for (int i = 0; i < 12; i++) {
            if (i > 0 && i % 4 == 0) {
                code.append('-');
            }
            code.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        return code.toString();
    }

    static void setRecovery(Context context, String code) {
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        byte[] hash = hash(normalise(code).getBytes(java.nio.charset.Charset.forName("UTF-8")),
                salt);
        prefs(context).edit()
                .putString("recoverySalt", Base64.encode(salt))
                .putString("recoveryHash", Base64.encode(hash))
                .apply();
        bump(context);
    }

    static boolean verifyRecovery(Context context, String code) {
        byte[] salt = Base64.decode(prefs(context).getString("recoverySalt", null));
        byte[] expected = Base64.decode(prefs(context).getString("recoveryHash", null));
        if (salt == null || expected == null) {
            return false;
        }
        byte[] actual = hash(normalise(code).getBytes(java.nio.charset.Charset.forName("UTF-8")),
                salt);
        return MessageDigest.isEqual(expected, actual);
    }

    static boolean hasRecovery(Context context) {
        return prefs(context).getString("recoveryHash", null) != null;
    }

    private static String normalise(String code) {
        return code.toUpperCase(Locale.US).replace("-", "").replace(" ", "").trim();
    }

    /** Turns the lock off and leaves only the recovery code behind. */
    static void clearLock(Context context) {
        prefs(context).edit()
                .putBoolean("enabled", false)
                .putInt("method", NONE)
                .remove("pinSalt").remove("pinHash")
                .remove("patternSalt").remove("patternHash")
                .putBoolean("fingerprint", false)
                .remove("recoverySalt").remove("recoveryHash")
                .apply();
        locked = false;
        bump(context);
    }

    private static byte[] hash(byte[] value, byte[] salt) {
        try {
            PBEKeySpec spec = new PBEKeySpec(new String(value, "UTF-8").toCharArray(), salt,
                    ROUNDS, 256);
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(spec)
                    .getEncoded();
        } catch (Exception e) {
            // A device without PBKDF2 cannot verify anything; an empty hash never matches.
            return new byte[0];
        }
    }

    /** Base64 without pulling in android.util.Base64 where a caller wants none. */
    static final class Base64 {
        private static final char[] MAP =
                "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".toCharArray();

        private Base64() {
        }

        static String encode(byte[] data) {
            if (data == null) {
                return null;
            }
            StringBuilder out = new StringBuilder();
            for (int i = 0; i < data.length; i += 3) {
                int a = data[i] & 0xFF;
                int b = i + 1 < data.length ? data[i + 1] & 0xFF : 0;
                int c = i + 2 < data.length ? data[i + 2] & 0xFF : 0;
                out.append(MAP[a >> 2]);
                out.append(MAP[((a & 0x03) << 4) | (b >> 4)]);
                out.append(i + 1 < data.length ? MAP[((b & 0x0F) << 2) | (c >> 6)] : '=');
                out.append(i + 2 < data.length ? MAP[c & 0x3F] : '=');
            }
            return out.toString();
        }

        static byte[] decode(String text) {
            if (text == null) {
                return null;
            }
            int padding = text.endsWith("==") ? 2 : (text.endsWith("=") ? 1 : 0);
            int length = text.length() * 3 / 4 - padding;
            byte[] out = new byte[Math.max(0, length)];
            int buffer = 0;
            int bits = 0;
            int index = 0;
            for (int i = 0; i < text.length(); i++) {
                char c = text.charAt(i);
                if (c == '=') {
                    break;
                }
                int value = indexOf(c);
                if (value < 0) {
                    continue;
                }
                buffer = (buffer << 6) | value;
                bits += 6;
                if (bits >= 8) {
                    bits -= 8;
                    if (index < out.length) {
                        out[index++] = (byte) ((buffer >> bits) & 0xFF);
                    }
                }
            }
            return out;
        }

        private static int indexOf(char c) {
            for (int i = 0; i < MAP.length; i++) {
                if (MAP[i] == c) {
                    return i;
                }
            }
            return -1;
        }
    }
}
