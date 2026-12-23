package org.json;

import java.util.HashMap;
import java.util.Map;

/**
 * Test-only stand-in for org.json.JSONObject, which android.jar only stubs. It reads
 * flat JSON objects (string, number, boolean and null members) the way the pack
 * manifest parser uses them: optInt, optLong, optString and has.
 */
public class JSONObject {

    private final Map<String, String> text = new HashMap<String, String>();
    private final Map<String, Boolean> numbers = new HashMap<String, Boolean>();

    public JSONObject(String source) {
        if (source == null) {
            throw new JSONException("null source");
        }
        String s = source.trim();
        if (!s.startsWith("{") || !s.endsWith("}")) {
            throw new JSONException("not an object");
        }
        int i = 1;
        int end = s.length() - 1;
        while (true) {
            i = skip(s, i, end);
            if (i >= end) {
                break;
            }
            if (s.charAt(i) == ',') {
                i++;
                continue;
            }
            if (s.charAt(i) != '"') {
                throw new JSONException("expected a key");
            }
            int[] next = new int[1];
            String key = readString(s, i, next);
            i = skip(s, next[0], end);
            if (i >= end || s.charAt(i) != ':') {
                throw new JSONException("expected ':'");
            }
            i = skip(s, i + 1, end);
            if (i >= end) {
                throw new JSONException("missing a value");
            }
            char c = s.charAt(i);
            if (c == '"') {
                String value = readString(s, i, next);
                text.put(key, value);
                i = next[0];
            } else {
                int start = i;
                while (i < end && s.charAt(i) != ',' && s.charAt(i) != '}'
                        && !Character.isWhitespace(s.charAt(i))) {
                    i++;
                }
                String raw = s.substring(start, i);
                if (raw.length() == 0) {
                    throw new JSONException("empty value");
                }
                if (raw.equals("null")) {
                    text.put(key, null);
                } else if (raw.equals("true") || raw.equals("false")) {
                    text.put(key, raw);
                } else {
                    try {
                        Long.parseLong(raw);
                    } catch (NumberFormatException e) {
                        try {
                            Double.parseDouble(raw);
                        } catch (NumberFormatException e2) {
                            throw new JSONException("bad number: " + raw);
                        }
                    }
                    text.put(key, raw);
                    numbers.put(key, Boolean.TRUE);
                }
            }
        }
    }

    public boolean has(String key) {
        return text.containsKey(key);
    }

    public String optString(String key, String fallback) {
        if (!text.containsKey(key)) {
            return fallback;
        }
        String value = text.get(key);
        return value == null ? fallback : value;
    }

    public int optInt(String key, int fallback) {
        String raw = text.get(key);
        if (raw == null || !numbers.containsKey(key)) {
            return fallback;
        }
        try {
            return (int) Double.parseDouble(raw);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    public long optLong(String key, long fallback) {
        String raw = text.get(key);
        if (raw == null || !numbers.containsKey(key)) {
            return fallback;
        }
        try {
            return Long.parseLong(raw);
        } catch (NumberFormatException e) {
            try {
                return (long) Double.parseDouble(raw);
            } catch (NumberFormatException e2) {
                return fallback;
            }
        }
    }

    private static int skip(String s, int i, int end) {
        while (i < end && Character.isWhitespace(s.charAt(i))) {
            i++;
        }
        return i;
    }

    private static String readString(String s, int start, int[] next) {
        StringBuilder out = new StringBuilder();
        int i = start + 1;
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c == '"') {
                next[0] = i + 1;
                return out.toString();
            }
            if (c == '\\') {
                i++;
                if (i >= s.length()) {
                    break;
                }
                char e = s.charAt(i);
                switch (e) {
                    case 'n': out.append('\n'); break;
                    case 't': out.append('\t'); break;
                    case 'r': out.append('\r'); break;
                    case 'b': out.append('\b'); break;
                    case 'f': out.append('\f'); break;
                    case 'u':
                        if (i + 4 < s.length()) {
                            out.append((char) Integer.parseInt(s.substring(i + 1, i + 5), 16));
                            i += 4;
                        }
                        break;
                    default: out.append(e); break;
                }
            } else {
                out.append(c);
            }
            i++;
        }
        throw new JSONException("unterminated string");
    }
}
