package com.everythingmoe.app;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Bencode reader, the tiny format every .torrent file uses: integers, byte strings,
 * lists and dictionaries. Byte strings stay as bytes so the info hash is exact.
 */
final class Bencode {

    private final byte[] data;
    private int at;

    private Bencode(byte[] data) {
        this.data = data;
    }

    static Object decode(byte[] data) {
        Bencode reader = new Bencode(data);
        return reader.value();
    }

    /** The raw bytes of a dictionary value at the top level, used for the info hash. */
    static byte[] rawValue(byte[] data, String wantedKey) {
        try {
            Bencode reader = new Bencode(data);
            if (reader.peek() != 'd') {
                return null;
            }
            reader.at++;
            while (reader.at < data.length && reader.peek() != 'e') {
                byte[] key = reader.bytes();
                int start = reader.at;
                reader.value();
                int end = reader.at;
                if (wantedKey.equals(new String(key, "UTF-8"))) {
                    byte[] out = new byte[end - start];
                    System.arraycopy(data, start, out, 0, out.length);
                    return out;
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private Object value() {
        char c = peek();
        if (c == 'i') {
            at++;
            int end = indexOf((byte) 'e', at);
            long number = Long.parseLong(new String(data, at, end - at,
                    java.nio.charset.StandardCharsets.US_ASCII));
            at = end + 1;
            return number;
        }
        if (c == 'l') {
            at++;
            List<Object> list = new ArrayList<Object>();
            while (at < data.length && peek() != 'e') {
                list.add(value());
            }
            at++;
            return list;
        }
        if (c == 'd') {
            at++;
            Map<String, Object> map = new LinkedHashMap<String, Object>();
            while (at < data.length && peek() != 'e') {
                byte[] key = bytes();
                map.put(new String(key, java.nio.charset.StandardCharsets.UTF_8), value());
            }
            at++;
            return map;
        }
        return bytes();
    }

    private byte[] bytes() {
        int end = indexOf((byte) ':', at);
        int length = Integer.parseInt(new String(data, at, end - at,
                java.nio.charset.StandardCharsets.US_ASCII));
        int start = end + 1;
        byte[] out = new byte[length];
        System.arraycopy(data, start, out, 0, Math.min(length, Math.max(0, data.length - start)));
        at = Math.min(data.length, start + length);
        return out;
    }

    /** The offset just after one bencoded value, or -1 when the bytes are not bencode. */
    static int valueEnd(byte[] data, int at) {
        if (data == null || at < 0 || at >= data.length) {
            return -1;
        }
        char c = (char) (data[at] & 0xff);
        if (c == 'i') {
            int end = at + 1;
            while (end < data.length && data[end] != 'e') {
                end++;
            }
            return end < data.length ? end + 1 : -1;
        }
        if (c == 'l' || c == 'd') {
            int pos = at + 1;
            while (pos < data.length && data[pos] != 'e') {
                if (c == 'd') {
                    pos = skipString(data, pos);
                    if (pos < 0) {
                        return -1;
                    }
                }
                pos = valueEnd(data, pos);
                if (pos < 0) {
                    return -1;
                }
            }
            return pos < data.length ? pos + 1 : -1;
        }
        return skipString(data, at);
    }

    private static int skipString(byte[] data, int at) {
        int colon = at;
        while (colon < data.length && data[colon] != ':') {
            if (data[colon] < '0' || data[colon] > '9') {
                return -1;
            }
            colon++;
        }
        if (colon >= data.length || colon == at) {
            return -1;
        }
        int length;
        try {
            length = Integer.parseInt(new String(data, at, colon - at,
                    java.nio.charset.StandardCharsets.US_ASCII));
        } catch (NumberFormatException e) {
            return -1;
        }
        long end = (long) colon + 1 + length;
        return end > data.length ? -1 : (int) end;
    }

    private char peek() {
        return (char) (data[at] & 0xff);
    }

    private int indexOf(byte target, int from) {
        for (int i = from; i < data.length; i++) {
            if (data[i] == target) {
                return i;
            }
        }
        return data.length;
    }

    static String string(Object value) {
        if (value instanceof byte[]) {
            return new String((byte[]) value, java.nio.charset.StandardCharsets.UTF_8);
        }
        return value == null ? "" : String.valueOf(value);
    }

    static long number(Object value, long fallback) {
        return value instanceof Long ? ((Long) value).longValue() : fallback;
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> map(Object value) {
        return value instanceof Map ? (Map<String, Object>) value : new LinkedHashMap<String, Object>();
    }

    @SuppressWarnings("unchecked")
    static List<Object> list(Object value) {
        return value instanceof List ? (List<Object>) value : new ArrayList<Object>();
    }

    static byte[] hex(byte[] data) {
        return data;
    }

    static String hexText(byte[] data) {
        if (data == null) {
            return "";
        }
        StringBuilder out = new StringBuilder(data.length * 2);
        for (byte b : data) {
            out.append(String.format(java.util.Locale.US, "%02x", b & 0xff));
        }
        return out.toString();
    }

    static byte[] encodeBytes(byte[] value) throws java.io.IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(String.valueOf(value.length).getBytes("US-ASCII"));
        out.write(':');
        out.write(value);
        return out.toByteArray();
    }
}
