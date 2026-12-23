package android.util;

/**
 * Test-only stand-in for android.util.Base64: android.jar on the JVM throws on every
 * call. The app's minSdk is 23, so it cannot use java.util.Base64 itself; the tests
 * can, and this shim uses it to give the same NO_WRAP output the phone gives.
 */
public final class Base64 {

    public static final int DEFAULT = 0;
    public static final int NO_PADDING = 1;
    public static final int NO_WRAP = 2;
    public static final int URL_SAFE = 8;

    private Base64() {
    }

    public static String encodeToString(byte[] input, int flags) {
        java.util.Base64.Encoder encoder = (flags & URL_SAFE) != 0
                ? java.util.Base64.getUrlEncoder() : java.util.Base64.getEncoder();
        if ((flags & NO_PADDING) != 0) {
            encoder = encoder.withoutPadding();
        }
        String text = encoder.encodeToString(input == null ? new byte[0] : input);
        if ((flags & NO_WRAP) != 0) {
            return text;
        }
        StringBuilder wrapped = new StringBuilder();
        for (int i = 0; i < text.length(); i += 76) {
            if (wrapped.length() > 0) {
                wrapped.append('\n');
            }
            wrapped.append(text, i, Math.min(text.length(), i + 76));
        }
        return wrapped.append('\n').toString();
    }
}
