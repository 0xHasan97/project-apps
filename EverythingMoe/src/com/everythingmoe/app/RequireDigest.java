package com.everythingmoe.app;

import java.io.UnsupportedEncodingException;
import java.security.MessageDigest;

/**
 * Checks the @require pin in a userscript address: sha256-, sha384- or sha512- followed by
 * the base64 digest. Plain Java, so the tests run without Android.
 */
final class RequireDigest {

    private static final char[] B64 =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".toCharArray();

    private RequireDigest() {
    }

    static boolean verify(String address, String code) {
        int hash = address == null ? -1 : address.indexOf('#');
        if (hash < 0 || hash == address.length() - 1) {
            // No pin in the @require line: the file is blocked unless the reader allows it.
            return false;
        }
        String fragment = address.substring(hash + 1);
        String algorithm = null;
        String expected = null;
        if (fragment.startsWith("sha512-")) {
            algorithm = "SHA-512";
            expected = fragment.substring(7);
        } else if (fragment.startsWith("sha384-")) {
            algorithm = "SHA-384";
            expected = fragment.substring(7);
        } else if (fragment.startsWith("sha256-")) {
            algorithm = "SHA-256";
            expected = fragment.substring(7);
        }
        if (algorithm == null || expected == null || expected.length() == 0) {
            return false;
        }
        try {
            MessageDigest digest = MessageDigest.getInstance(algorithm);
            byte[] out = digest.digest(code.getBytes("UTF-8"));
            String actual = base64(out);
            if (actual.equals(expected)) {
                return true;
            }
            try {
                String plain = expected.replace("+", "%2B");
                return actual.equals(java.net.URLDecoder.decode(plain, "UTF-8"));
            } catch (Exception e) {
                return false;
            }
        } catch (UnsupportedEncodingException e) {
            return false;
        } catch (Exception e) {
            return false;
        }
    }

    /** Standard base64 with padding and no line breaks. */
    static String base64(byte[] data) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < data.length; i += 3) {
            int b0 = data[i] & 0xFF;
            int b1 = i + 1 < data.length ? data[i + 1] & 0xFF : 0;
            int b2 = i + 2 < data.length ? data[i + 2] & 0xFF : 0;
            out.append(B64[b0 >> 2]);
            out.append(B64[((b0 & 3) << 4) | (b1 >> 4)]);
            out.append(i + 1 < data.length ? B64[((b1 & 15) << 2) | (b2 >> 6)] : '=');
            out.append(i + 2 < data.length ? B64[b2 & 63] : '=');
        }
        return out.toString();
    }
}
