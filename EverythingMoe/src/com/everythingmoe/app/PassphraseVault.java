package com.everythingmoe.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * The passphrase an automatic Drive backup needs while the app is not asking. It is
 * sealed by a key that only this app and this phone can use, so the preference file
 * alone does not open the backup. Clearing the app data or uninstalling deletes the
 * key with it; the file then opens only with the passphrase typed by hand.
 */
final class PassphraseVault {

    private static final String KEY = "everythingmoe-backup";
    private static final String PREFS = "sync";

    private PassphraseVault() {
    }

    static void store(Context context, String passphrase) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key());
        byte[] body = cipher.doFinal(passphrase.getBytes("UTF-8"));
        SharedPreferences.Editor editor = prefs(context).edit();
        editor.putString("passIv", Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP));
        editor.putString("passBody", Base64.encodeToString(body, Base64.NO_WRAP));
        editor.apply();
    }

    /** The saved passphrase, or null when there is none or its key has gone. */
    static String load(Context context) {
        try {
            String iv = prefs(context).getString("passIv", "");
            String body = prefs(context).getString("passBody", "");
            if (iv.length() == 0 || body.length() == 0) {
                return null;
            }
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key(),
                    new GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)));
            byte[] plain = cipher.doFinal(Base64.decode(body, Base64.NO_WRAP));
            return new String(plain, "UTF-8");
        } catch (Exception e) {
            return null;
        }
    }

    static void clear(Context context) {
        prefs(context).edit().remove("passIv").remove("passBody").apply();
        try {
            KeyStore store = KeyStore.getInstance("AndroidKeyStore");
            store.load(null);
            if (store.containsAlias(KEY)) {
                store.deleteEntry(KEY);
            }
        } catch (Exception ignored) {
        }
    }

    private static SecretKey key() throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (!store.containsAlias(KEY)) {
            KeyGenerator generator = KeyGenerator.getInstance(
                    KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
            generator.init(new KeyGenParameterSpec.Builder(KEY,
                    KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build());
            generator.generateKey();
        }
        return (SecretKey) store.getKey(KEY, null);
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}