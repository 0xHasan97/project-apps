package com.everythingmoe.app;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.Inflater;

/**
 * Reads and writes highlight marks directly inside a PDF file. Existing /Highlight
 * annotations are read back into the viewer's mark list, and Save rewrites the PDF with
 * the marks as real /Highlight annotation objects (yellow, half transparent) so every
 * PDF reader shows them. Handles PDFs with a classic cross-reference table as well as
 * those using cross-reference streams and object streams; encrypted PDFs and other
 * unsupported cases report that they cannot be edited directly.
 */
final class PdfMark {

    private PdfMark() {
    }

    static final class PageInfo {
        int number;
        int gen;
        double x0;
        double y0;
        double width;
        double height;
        int rotation;
    }

    static final class Doc {
        TreeMap<Integer, String> objects = new TreeMap<Integer, String>();
        TreeMap<Integer, Integer> gens = new TreeMap<Integer, Integer>();
        int rootNum = -1;
        int rootGen = 0;
        int infoNum = -1;
        int infoGen = 0;
        int maxObj = 0;
        List<PageInfo> pages = new ArrayList<PageInfo>();
        ArrayList<ArrayList<float[]>> marks = new ArrayList<ArrayList<float[]>>();
        String source = "";
    }

    /** Existing highlight marks in the PDF as fractions of each displayed page, or null. */
    static ArrayList<ArrayList<float[]>> read(byte[] data) {
        try {
            Doc doc = parse(data);
            return doc.marks;
        } catch (Throwable e) {
            return null;
        }
    }

    /**
     * Returns a new PDF with the marks written as /Highlight annotations, or null when
     * this file cannot be rewritten safely (encrypted, unusual structure, rotated mark).
     */
    static byte[] write(byte[] data, ArrayList<ArrayList<float[]>> marks) {
        try {
            return writeOrThrow(data, marks);
        } catch (Throwable e) {
            return null;
        }
    }

    private static byte[] writeOrThrow(byte[] data, ArrayList<ArrayList<float[]>> marks)
            throws Exception {
        Doc doc = parse(data);
        for (int i = 0; i < marks.size() && i < doc.pages.size(); i++) {
            ArrayList<float[]> list = marks.get(i);
            if (list != null && !list.isEmpty() && doc.pages.get(i).rotation != 0) {
                return null;
            }
        }
        TreeMap<Integer, String> out = new TreeMap<Integer, String>(doc.objects);
        TreeMap<Integer, Integer> gens = new TreeMap<Integer, Integer>(doc.gens);
        for (Integer num : new ArrayList<Integer>(out.keySet())) {
            String body = out.get(num);
            if (isType(body, "XRef") || isType(body, "ObjStm")) {
                out.remove(num);
                gens.remove(num);
            }
        }
        int next = doc.maxObj + 1;
        for (int p = 0; p < doc.pages.size(); p++) {
            PageInfo info = doc.pages.get(p);
            String body = out.get(info.number);
            if (body == null) {
                continue;
            }
            List<String> keep = new ArrayList<String>();
            String dict = dictOf(body);
            String annotsValue = value(dict, "Annots");
            for (int[] ref : annotRefs(annotsValue, doc)) {
                String annotBody = doc.objects.get(ref[0]);
                if (annotBody != null && !isHighlight(annotBody)) {
                    keep.add(ref[0] + " " + ref[1] + " R");
                }
            }
            ArrayList<float[]> list = p < marks.size() && marks.get(p) != null
                    ? marks.get(p) : new ArrayList<float[]>();
            for (float[] r : list) {
                double x1 = info.x0 + r[0] * info.width;
                double x2 = info.x0 + (r[0] + r[2]) * info.width;
                double yBottom = info.y0 + (1.0 - r[1] - r[3]) * info.height;
                double yTop = info.y0 + (1.0 - r[1]) * info.height;
                if (x2 - x1 < 0.5 || yTop - yBottom < 0.5) {
                    continue;
                }
                int num = next++;
                gens.put(num, 0);
                String annot = "<< /Type /Annot /Subtype /Highlight /Rect ["
                        + f(x1) + " " + f(yBottom) + " " + f(x2) + " " + f(yTop) + "]"
                        + " /QuadPoints [" + f(x1) + " " + f(yTop) + " " + f(x2) + " " + f(yTop)
                        + " " + f(x1) + " " + f(yBottom) + " " + f(x2) + " " + f(yBottom) + "]"
                        + " /C [1 1 0] /CA 0.45 /F 4 /T (EverythingMoe) /Contents (Highlight)"
                        + " /P " + info.number + " " + info.gen + " R >>";
                out.put(num, annot);
                keep.add(num + " 0 R");
            }
            String array = keep.isEmpty() ? null : "[ " + join(keep, " ") + " ]";
            out.put(info.number, replaceKey(body, "Annots", array));
        }

        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        bytes.write("%PDF-1.4\n".getBytes("ISO-8859-1"));
        int last = 0;
        for (Integer num : out.keySet()) {
            last = Math.max(last, num);
        }
        int[] offsets = new int[last + 1];
        int[] generations = new int[last + 1];
        for (int i = 0; i < offsets.length; i++) {
            offsets[i] = -1;
        }
        for (Map.Entry<Integer, String> entry : out.entrySet()) {
            int num = entry.getKey();
            int gen = gens.containsKey(num) ? gens.get(num) : 0;
            offsets[num] = bytes.size();
            generations[num] = gen;
            bytes.write((num + " " + gen + " obj\n").getBytes("ISO-8859-1"));
            bytes.write(entry.getValue().getBytes("ISO-8859-1"));
            bytes.write("\nendobj\n".getBytes("ISO-8859-1"));
        }
        int xref = bytes.size();
        StringBuilder tail = new StringBuilder();
        tail.append("xref\n0 ").append(last + 1).append('\n');
        tail.append("0000000000 65535 f \n");
        for (int num = 1; num <= last; num++) {
            if (offsets[num] < 0) {
                tail.append("0000000000 00000 f \n");
            } else {
                tail.append(String.format(Locale.US, "%010d %05d n \n", offsets[num],
                        generations[num]));
            }
        }
        tail.append("trailer\n<< /Size ").append(last + 1).append(" /Root ")
                .append(doc.rootNum).append(' ').append(doc.rootGen).append(" R");
        if (doc.infoNum >= 0) {
            tail.append(" /Info ").append(doc.infoNum).append(' ').append(doc.infoGen)
                    .append(" R");
        }
        tail.append(" >>\nstartxref\n").append(xref).append("\n%%EOF\n");
        bytes.write(tail.toString().getBytes("ISO-8859-1"));
        return bytes.toByteArray();
    }

    private static String f(double value) {
        String text = String.format(Locale.US, "%.2f", value);
        if (text.indexOf('.') >= 0) {
            while (text.endsWith("0")) {
                text = text.substring(0, text.length() - 1);
            }
            if (text.endsWith(".")) {
                text = text.substring(0, text.length() - 1);
            }
        }
        return text;
    }

    private static String join(List<String> parts, String between) {
        StringBuilder out = new StringBuilder();
        for (String part : parts) {
            if (out.length() > 0) {
                out.append(between);
            }
            out.append(part);
        }
        return out.toString();
    }

    // ------------------------------------------------------------------ parse

    static Doc parse(byte[] data) throws Exception {
        Doc doc = new Doc();
        String s = new String(data, "ISO-8859-1");
        doc.source = s;
        Parser p = new Parser(s);
        p.run(doc);
        return doc;
    }

    private static final class Parser {
        final String s;
        final Map<Integer, long[]> table = new HashMap<Integer, long[]>();
        final Set<Integer> scanned = new HashSet<Integer>();
        final Map<String, String> trailer = new LinkedHashMap<String, String>();
        final TreeMap<Integer, String> bodies = new TreeMap<Integer, String>();
        final TreeMap<Integer, Integer> gens = new TreeMap<Integer, Integer>();
        final Map<Integer, Map<Integer, String>> objStms =
                new HashMap<Integer, Map<Integer, String>>();

        Parser(String s) {
            this.s = s;
        }

        private int[] readIntToken(int pos) {
            return PdfMark.readIntToken(s, pos);
        }

        private int matchDict(int pos) {
            return matchDictIn(s, pos);
        }

        void run(Doc doc) throws Exception {
            int sx = s.lastIndexOf("startxref");
            if (sx < 0) {
                throw new IOException("no startxref");
            }
            int off = readInt(s, skipWs(s, sx + 9));
            int rounds = 0;
            while (off > 0 && off < s.length() && rounds++ < 64) {
                if (!scanned.add(off)) {
                    break;
                }
                int at = skipWs(s, off);
                if (s.startsWith("xref", at)) {
                    off = readClassicXref(at);
                } else {
                    off = readXrefStream(at);
                }
            }
            if (trailer.containsKey("Encrypt")) {
                throw new IOException("encrypted");
            }
            for (Integer num : new TreeSet<Integer>(table.keySet())) {
                long[] loc = table.get(num);
                if (loc[0] == 1) {
                    String body = readObjectAt((int) loc[1], num);
                    if (body != null) {
                        bodies.put(num, body);
                        gens.put(num, (int) loc[2]);
                    }
                }
            }
            for (Integer num : new TreeSet<Integer>(table.keySet())) {
                long[] loc = table.get(num);
                if (loc[0] != 2) {
                    continue;
                }
                Map<Integer, String> members = objStm((int) loc[1]);
                String body = members.get(num);
                if (body != null) {
                    bodies.put(num, body);
                    gens.put(num, 0);
                }
            }
            String root = trailer.get("Root");
            int[] rootRef = parseRef(root);
            if (rootRef == null || !bodies.containsKey(rootRef[0])) {
                throw new IOException("no catalog");
            }
            doc.rootNum = rootRef[0];
            doc.rootGen = rootRef[1];
            int[] infoRef = parseRef(trailer.get("Info"));
            if (infoRef != null && bodies.containsKey(infoRef[0])) {
                doc.infoNum = infoRef[0];
                doc.infoGen = infoRef[1];
            }
            doc.objects = bodies;
            doc.gens = gens;
            doc.maxObj = 0;
            for (Integer num : bodies.keySet()) {
                doc.maxObj = Math.max(doc.maxObj, num);
            }
            int size = parseIntToken(trailer.get("Size"), 0);
            if (size > 0) {
                doc.maxObj = Math.max(doc.maxObj, size - 1);
            }
            String catalog = bodies.get(rootRef[0]);
            String dict = dictOf(catalog);
            int[] pagesRef = refValue(dict, "Pages");
            if (pagesRef == null) {
                throw new IOException("no pages");
            }
            walkPages(pagesRef, null, 0, doc, new HashSet<Integer>());
            readMarks(doc);
        }

        private int readClassicXref(int at) throws Exception {
            int pos = skipWs(s, at + 4);
            while (pos < s.length() && !s.startsWith("trailer", pos)) {
                int[] first = readIntToken(pos);
                if (first == null) {
                    break;
                }
                int[] second = readIntToken(skipWs(s, first[1]));
                if (second == null) {
                    break;
                }
                pos = skipWs(s, second[1]);
                for (int k = 0; k < second[0]; k++) {
                    int entry = nextXrefEntry(pos);
                    if (entry < 0) {
                        break;
                    }
                    int num = first[0] + k;
                    if (table.containsKey(num)) {
                        continue;
                    }
                    if (s.length() - entry < 18) {
                        break;
                    }
                    try {
                        long offset = Long.parseLong(s.substring(entry, entry + 10).trim());
                        int gen = Integer.parseInt(s.substring(entry + 11, entry + 16).trim());
                        char kind = s.charAt(entry + 17);
                        if (kind == 'n') {
                            table.put(num, new long[]{1, offset, gen});
                        } else if (kind == 'f') {
                            table.put(num, new long[]{0, 0, gen});
                        }
                    } catch (NumberFormatException ignored) {
                    }
                    pos = entry + 20;
                }
                pos = skipWs(s, pos);
            }
            if (pos >= s.length()) {
                return 0;
            }
            int dictStart = skipWs(s, pos + 7);
            String dict = s.substring(dictStart, matchDict(dictStart));
            mergeTrailer(dict);
            int prev = parseIntToken(value(dict, "Prev"), 0);
            String hybrid = value(dict, "XRefStm");
            if (hybrid != null) {
                int streamAt = parseIntToken(hybrid, 0);
                if (streamAt > 0 && streamAt < s.length()) {
                    readXrefStream(streamAt);
                }
            }
            return prev;
        }

        /** Finds the start of the next 20-byte xref entry after whitespace. */
        private int nextXrefEntry(int pos) {
            while (pos < s.length() && (s.charAt(pos) == ' ' || s.charAt(pos) == '\r'
                    || s.charAt(pos) == '\n' || s.charAt(pos) == '\t')) {
                pos++;
            }
            if (pos + 17 >= s.length() || !Character.isDigit(s.charAt(pos))) {
                return -1;
            }
            return pos;
        }

        private int readXrefStream(int at) throws Exception {
            int[] head = readObjHeader(at);
            if (head == null) {
                throw new IOException("bad xref stream");
            }
            int bodyStart = skipWs(s, head[2]);
            if (!s.startsWith("<<", bodyStart)) {
                throw new IOException("bad xref stream dictionary");
            }
            int dictEnd = matchDict(bodyStart);
            String dict = s.substring(bodyStart, dictEnd);
            mergeTrailer(dict);
            byte[] raw = streamBytes(bodyStart, dict);
            if (raw == null) {
                throw new IOException("unsupported xref stream filter");
            }
            String data = new String(raw, "ISO-8859-1");
            int[] widths = intArray(value(dict, "W"));
            if (widths == null || widths.length < 3) {
                throw new IOException("bad W");
            }
            int[] index = intArray(value(dict, "Index"));
            int[] sizes = intArray(value(dict, "Size"));
            int size = sizes == null || sizes.length == 0 ? 0 : sizes[0];
            if (index == null) {
                index = new int[]{0, size};
            }
            int rowLen = widths[0] + widths[1] + widths[2];
            if (rowLen <= 0) {
                throw new IOException("bad W width");
            }
            int pos = 0;
            for (int pair = 0; pair + 1 < index.length; pair += 2) {
                int start = index[pair];
                int count = index[pair + 1];
                for (int k = 0; k < count && pos + rowLen <= data.length(); k++) {
                    long type = widths[0] == 0 ? 1 : readField(data, pos, widths[0]);
                    long f2 = readField(data, pos + widths[0], widths[1]);
                    long f3 = readField(data, pos + widths[0] + widths[1], widths[2]);
                    pos += rowLen;
                    int num = start + k;
                    if (table.containsKey(num)) {
                        continue;
                    }
                    if (type == 1) {
                        table.put(num, new long[]{1, f2, f3});
                    } else if (type == 2) {
                        table.put(num, new long[]{2, f2, f3});
                    } else {
                        table.put(num, new long[]{0, 0, 0});
                    }
                }
            }
            return parseIntToken(value(dict, "Prev"), 0);
        }

        private void mergeTrailer(String dict) {
            for (String key : new String[]{"Root", "Info", "Size", "Encrypt", "Prev"}) {
                if (!trailer.containsKey(key)) {
                    String v = value(dict, key);
                    if (v != null) {
                        trailer.put(key, v.trim());
                    }
                }
            }
        }

        /** Parses "N G obj" at an offset; returns {num, gen, index after "obj"} or null. */
        private int[] readObjHeader(int at) {
            int[] num = readIntToken(skipWs(s, at));
            if (num == null) {
                return null;
            }
            int[] gen = readIntToken(skipWs(s, num[1]));
            if (gen == null) {
                return null;
            }
            int p = skipWs(s, gen[1]);
            if (!s.startsWith("obj", p)) {
                return null;
            }
            return new int[]{num[0], gen[0], p + 3};
        }

        private String readObjectAt(int offset, int expected) throws Exception {
            int[] head = readObjHeader(offset);
            if (head == null || head[0] != expected) {
                return null;
            }
            int bodyStart = skipWs(s, head[2]);
            if (!s.startsWith("<<", bodyStart)) {
                int end = s.indexOf("endobj", bodyStart);
                if (end < 0) {
                    return null;
                }
                return s.substring(bodyStart, end).trim();
            }
            int dictEnd = matchDict(bodyStart);
            String dict = s.substring(bodyStart, dictEnd);
            int after = skipWs(s, dictEnd);
            if (s.startsWith("stream", after)) {
                int streamAt = after + 6;
                if (streamAt < s.length() && s.charAt(streamAt) == '\r') {
                    streamAt++;
                }
                if (streamAt < s.length() && s.charAt(streamAt) == '\n') {
                    streamAt++;
                }
                int length = lengthOf(dict);
                if (length < 0) {
                    throw new IOException("stream length missing");
                }
                int end = Math.min(s.length(), streamAt + length);
                int p = skipWs(s, end);
                if (s.startsWith("endstream", p)) {
                    end = p + 9;
                }
                return s.substring(bodyStart, end);
            }
            return s.substring(bodyStart, dictEnd);
        }

        private int lengthOf(String dict) throws Exception {
            String raw = value(dict, "Length");
            if (raw == null) {
                return -1;
            }
            int[] ref = parseRef(raw);
            if (ref == null) {
                return parseIntToken(raw, 0);
            }
            long[] loc = table.get(ref[0]);
            if (loc == null || loc[0] != 1) {
                return -1;
            }
            int[] head = readObjHeader((int) loc[1]);
            if (head == null) {
                return -1;
            }
            int[] value = readIntToken(skipWs(s, head[2]));
            return value == null ? -1 : value[0];
        }

        private Map<Integer, String> objStm(int container) {
            if (objStms.containsKey(container)) {
                return objStms.get(container);
            }
            Map<Integer, String> out = new HashMap<Integer, String>();
            objStms.put(container, out);
            try {
                String body = bodies.get(container);
                if (body == null) {
                    return out;
                }
                int at = body.indexOf("<<");
                if (at < 0) {
                    return out;
                }
                int dictEnd = matchDict(at);
                String dict = body.substring(at, dictEnd);
                byte[] raw = streamBytesIn(body, at, dict);
                if (raw == null) {
                    return out;
                }
                String data = new String(raw, "ISO-8859-1");
                int count = parseIntToken(value(dict, "N"), 0);
                int first = parseIntToken(value(dict, "First"), 0);
                int[] pairs = new int[count * 2];
                int pos = 0;
                for (int i = 0; i < count * 2; i++) {
                    int[] tok = readIntToken(pos);
                    if (tok == null) {
                        count = i / 2;
                        break;
                    }
                    pairs[i] = tok[0];
                    pos = tok[1];
                }
                for (int i = 0; i < count; i++) {
                    int objNum = pairs[i * 2];
                    int start = first + pairs[i * 2 + 1];
                    int end = i + 1 < count ? first + pairs[(i + 1) * 2 + 1] : data.length();
                    if (start >= 0 && end <= data.length() && end >= start) {
                        out.put(objNum, data.substring(start, end).trim());
                    }
                }
            } catch (Throwable ignored) {
            }
            return out;
        }

        private byte[] streamBytes(int bodyStart, String dict) throws Exception {
            return streamBytesIn(s, bodyStart, dict);
        }

        private byte[] streamBytesIn(String text, int bodyStart, String dict) throws Exception {
            int dictEnd = matchDict(bodyStart);
            int after = skipWs(text, dictEnd);
            if (!text.startsWith("stream", after)) {
                return null;
            }
            int start = after + 6;
            if (start < text.length() && text.charAt(start) == '\r') {
                start++;
            }
            if (start < text.length() && text.charAt(start) == '\n') {
                start++;
            }
            int length;
            try {
                length = lengthOf(dict);
            } catch (Throwable e) {
                length = -1;
            }
            if (length < 0) {
                int end = text.indexOf("endstream", start);
                if (end < 0) {
                    return null;
                }
                length = end - start;
            }
            int end = Math.min(text.length(), start + length);
            String filter = value(dict, "Filter");
            if (filter == null) {
                return text.substring(start, end).getBytes("ISO-8859-1");
            }
            if (!filter.contains("FlateDecode")) {
                return null;
            }
            byte[] packed = text.substring(start, end).getBytes("ISO-8859-1");
            byte[] inflated = inflate(packed);
            String parms = value(dict, "DecodeParms");
            int predictor = parms == null ? 1 : parseIntToken(elem(parms, "Predictor"), 1);
            if (predictor >= 10) {
                int columns = parms == null ? 1 : parseIntToken(elem(parms, "Columns"), 1);
                int colors = parms == null ? 1 : parseIntToken(elem(parms, "Colors"), 1);
                int bits = parms == null ? 8 : parseIntToken(elem(parms, "BitsPerComponent"), 8);
                inflated = unfilterPng(inflated, columns * colors * bits / 8);
            }
            return inflated;
        }

        private byte[] inflate(byte[] packed) throws Exception {
            Inflater inflater = new Inflater();
            inflater.setInput(packed);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[16384];
            try {
                while (!inflater.finished()) {
                    int n = inflater.inflate(buffer);
                    if (n == 0 && (inflater.needsInput() || inflater.needsDictionary())) {
                        break;
                    }
                    out.write(buffer, 0, n);
                }
            } finally {
                inflater.end();
            }
            return out.toByteArray();
        }

        private byte[] unfilterPng(byte[] data, int rowLen) {
            if (rowLen <= 0) {
                return data;
            }
            int rows = data.length / (rowLen + 1);
            byte[] out = new byte[rows * rowLen];
            byte[] prev = new byte[rowLen];
            for (int r = 0; r < rows; r++) {
                int type = data[r * (rowLen + 1)] & 0xff;
                int base = r * (rowLen + 1) + 1;
                byte[] row = new byte[rowLen];
                for (int i = 0; i < rowLen && base + i < data.length; i++) {
                    int raw = data[base + i] & 0xff;
                    int left = i > 0 ? row[i - 1] & 0xff : 0;
                    int up = prev[i] & 0xff;
                    int upLeft = i > 0 ? prev[i - 1] & 0xff : 0;
                    int value;
                    switch (type) {
                        case 1:
                            value = raw + left;
                            break;
                        case 2:
                            value = raw + up;
                            break;
                        case 3:
                            value = raw + ((left + up) >> 1);
                            break;
                        case 4: {
                            int p = left + up - upLeft;
                            int pa = Math.abs(p - left);
                            int pb = Math.abs(p - up);
                            int pc = Math.abs(p - upLeft);
                            int pred = (pa <= pb && pa <= pc) ? left : (pb <= pc ? up : upLeft);
                            value = raw + pred;
                            break;
                        }
                        default:
                            value = raw;
                            break;
                    }
                    row[i] = (byte) value;
                }
                System.arraycopy(row, 0, out, r * rowLen, rowLen);
                prev = row;
            }
            return out;
        }

        private void walkPages(int[] ref, String inheritedBox, int inheritedRotate, Doc doc,
                               Set<Integer> seen) throws Exception {
            if (ref == null || !seen.add(ref[0])) {
                return;
            }
            String body = bodies.get(ref[0]);
            if (body == null) {
                return;
            }
            String dict = dictOf(body);
            String box = value(dict, "MediaBox");
            if (box == null) {
                box = inheritedBox;
            }
            String rotate = value(dict, "Rotate");
            int rotation = inheritedRotate;
            if (rotate != null) {
                rotation = ((parseIntToken(rotate, 0) % 360) + 360) % 360;
            }
            if (value(dict, "Kids") != null) {
                for (int[] kid : refArray(dict, "Kids")) {
                    walkPages(kid, box, rotation, doc, seen);
                }
                return;
            }
            if (!isType(body, "Page")) {
                return;
            }
            double[] boxNumbers = doubleArray(box);
            PageInfo info = new PageInfo();
            info.number = ref[0];
            info.gen = gens.containsKey(ref[0]) ? gens.get(ref[0]) : 0;
            if (boxNumbers != null && boxNumbers.length >= 4) {
                info.x0 = Math.min(boxNumbers[0], boxNumbers[2]);
                info.y0 = Math.min(boxNumbers[1], boxNumbers[3]);
                info.width = Math.abs(boxNumbers[2] - boxNumbers[0]);
                info.height = Math.abs(boxNumbers[3] - boxNumbers[1]);
            } else {
                info.width = 595;
                info.height = 842;
            }
            info.rotation = rotation;
            doc.pages.add(info);
        }

        private void readMarks(Doc doc) {
            for (PageInfo info : doc.pages) {
                ArrayList<float[]> pageMarks = new ArrayList<float[]>();
                String body = bodies.get(info.number);
                if (body != null && info.rotation == 0 && info.width > 0 && info.height > 0) {
                    String dict = dictOf(body);
                    for (int[] ref : annotRefs(value(dict, "Annots"), doc)) {
                        String annot = bodies.get(ref[0]);
                        if (annot == null || !isHighlight(annot)) {
                            continue;
                        }
                        String adict = dictOf(annot);
                        double[] quad = doubleArray(value(adict, "QuadPoints"));
                        double minX = Double.MAX_VALUE;
                        double minY = Double.MAX_VALUE;
                        double maxX = -Double.MAX_VALUE;
                        double maxY = -Double.MAX_VALUE;
                        if (quad != null && quad.length >= 8) {
                            for (int i = 0; i + 1 < quad.length; i += 2) {
                                minX = Math.min(minX, quad[i]);
                                maxX = Math.max(maxX, quad[i]);
                                minY = Math.min(minY, quad[i + 1]);
                                maxY = Math.max(maxY, quad[i + 1]);
                            }
                        } else {
                            double[] rect = doubleArray(value(adict, "Rect"));
                            if (rect != null && rect.length >= 4) {
                                minX = Math.min(rect[0], rect[2]);
                                maxX = Math.max(rect[0], rect[2]);
                                minY = Math.min(rect[1], rect[3]);
                                maxY = Math.max(rect[1], rect[3]);
                            }
                        }
                        if (maxX <= minX || maxY <= minY) {
                            continue;
                        }
                        float fx = (float) ((minX - info.x0) / info.width);
                        float fw = (float) ((maxX - minX) / info.width);
                        float fh = (float) ((maxY - minY) / info.height);
                        float fy = (float) (1.0 - (maxY - info.y0) / info.height);
                        if (fx < -0.01f || fy < -0.01f || fx + fw > 1.01f || fy + fh > 1.01f) {
                            continue;
                        }
                        pageMarks.add(new float[]{clamp(fx), clamp(fy), clamp(fw), clamp(fh)});
                    }
                }
                doc.marks.add(pageMarks);
            }
        }

        private float clamp(float value) {
            return Math.max(0f, Math.min(1f, value));
        }
    }

    // --------------------------------------------------------------- helpers

    private static boolean isType(String body, String type) {
        if (body == null) {
            return false;
        }
        return Pattern.compile("/Type\\s*/" + Pattern.quote(type) + "(?![A-Za-z0-9])")
                .matcher(body).find();
    }

    private static boolean isHighlight(String annot) {
        return annot != null && Pattern.compile("/Subtype\\s*/Highlight(?![A-Za-z0-9])")
                .matcher(annot).find();
    }

    /** The dictionary part of an object body (up to the matching >>), or the body. */
    private static String dictOf(String body) {
        if (body == null) {
            return "";
        }
        int at = skipWs(body, 0);
        if (at + 1 < body.length() && body.charAt(at) == '<' && body.charAt(at + 1) == '<') {
            int end = matchDictIn(body, at);
            if (end > at) {
                return body.substring(at, end);
            }
        }
        int stream = body.indexOf("stream");
        return stream > 0 ? body.substring(0, stream) : body;
    }

    private static List<int[]> annotRefs(String annotsValue, Doc doc) {
        List<int[]> refs = new ArrayList<int[]>();
        if (annotsValue == null) {
            return refs;
        }
        String value = annotsValue.trim();
        if (!value.startsWith("[")) {
            int[] direct = parseRef(value);
            if (direct != null) {
                String arr = doc.objects.get(direct[0]);
                if (arr == null) {
                    return refs;
                }
                value = arr.trim();
            }
        }
        Matcher m = Pattern.compile("(\\d+)\\s+(\\d+)\\s+R").matcher(value);
        while (m.find()) {
            try {
                refs.add(new int[]{Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2))});
            } catch (NumberFormatException ignored) {
            }
        }
        return refs;
    }

    private static List<int[]> refArray(String dict, String key) {
        List<int[]> refs = new ArrayList<int[]>();
        String value = value(dict, key);
        if (value == null) {
            return refs;
        }
        Matcher m = Pattern.compile("(\\d+)\\s+(\\d+)\\s+R").matcher(value);
        while (m.find()) {
            try {
                refs.add(new int[]{Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2))});
            } catch (NumberFormatException ignored) {
            }
        }
        return refs;
    }

    private static int[] refValue(String dict, String key) {
        return parseRef(value(dict, key));
    }

    private static int[] parseRef(String raw) {
        if (raw == null) {
            return null;
        }
        Matcher m = Pattern.compile("^\\s*(\\d+)\\s+(\\d+)\\s+R\\s*$").matcher(raw);
        if (!m.find()) {
            return null;
        }
        try {
            return new int[]{Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2))};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Returns the raw value that follows /Key inside a dictionary. */
    private static String value(String dict, String key) {
        if (dict == null) {
            return null;
        }
        Pattern p = Pattern.compile("/" + Pattern.quote(key) + "(?=[\\s/\\[\\]<>()])");
        Matcher m = p.matcher(dict);
        if (!m.find()) {
            return null;
        }
        int at = skipWs(dict, m.end());
        int end = valueEnd(dict, at);
        if (end <= at) {
            return "";
        }
        return dict.substring(at, end);
    }

    private static String elem(String raw, String key) {
        if (raw == null) {
            return null;
        }
        Pattern p = Pattern.compile("/" + Pattern.quote(key) + "(?=[\\s/\\[\\]<>()])");
        Matcher m = p.matcher(raw);
        if (!m.find()) {
            return null;
        }
        int at = skipWs(raw, m.end());
        int end = valueEnd(raw, at);
        return raw.substring(at, end);
    }

    private static int valueEnd(String text, int pos) {
        pos = skipWs(text, pos);
        if (pos >= text.length()) {
            return pos;
        }
        char c = text.charAt(pos);
        if (c == '<' && pos + 1 < text.length() && text.charAt(pos + 1) == '<') {
            return matchDictIn(text, pos);
        }
        if (c == '[') {
            return matchArrayIn(text, pos);
        }
        if (c == '(') {
            return matchStringIn(text, pos);
        }
        if (c == '/') {
            int p = pos + 1;
            while (p < text.length() && !isDelim(text.charAt(p))) {
                p++;
            }
            return p;
        }
        int p = pos;
        while (p < text.length() && !isDelim(text.charAt(p))) {
            p++;
        }
        // "N G R" indirect reference takes three tokens.
        int g = skipWs(text, p);
        if (g > p && g < text.length() && Character.isDigit(text.charAt(g))) {
            int h = g;
            while (h < text.length() && !isDelim(text.charAt(h))) {
                h++;
            }
            int r = skipWs(text, h);
            if (r > h && r < text.length() && text.charAt(r) == 'R'
                    && (r + 1 >= text.length() || isDelim(text.charAt(r + 1)))) {
                return r + 1;
            }
        }
        return p;
    }

    static int skipWs(String text, int pos) {
        while (pos < text.length()) {
            char c = text.charAt(pos);
            if (c == ' ' || c == '\n' || c == '\r' || c == '\t' || c == '\f' || c == 0) {
                pos++;
            } else {
                break;
            }
        }
        return pos;
    }

    private static boolean isDelim(char c) {
        return c == ' ' || c == '\n' || c == '\r' || c == '\t' || c == '\f' || c == 0
                || c == '/' || c == '[' || c == ']' || c == '<' || c == '>' || c == '('
                || c == ')' || c == '%';
    }

    private static int matchDictIn(String text, int pos) {
        int depth = 0;
        int i = pos;
        while (i < text.length()) {
            char c = text.charAt(i);
            if (c == '(') {
                i = matchStringIn(text, i);
                continue;
            }
            if (c == '%') {
                while (i < text.length() && text.charAt(i) != '\n' && text.charAt(i) != '\r') {
                    i++;
                }
                continue;
            }
            if (c == '<' && i + 1 < text.length() && text.charAt(i + 1) == '<') {
                depth++;
                i += 2;
                continue;
            }
            if (c == '>' && i + 1 < text.length() && text.charAt(i + 1) == '>') {
                depth--;
                i += 2;
                if (depth <= 0) {
                    return i;
                }
                continue;
            }
            i++;
        }
        return i;
    }

    private static int matchArrayIn(String text, int pos) {
        int depth = 0;
        int i = pos;
        while (i < text.length()) {
            char c = text.charAt(i);
            if (c == '(') {
                i = matchStringIn(text, i);
                continue;
            }
            if (c == '<' && i + 1 < text.length() && text.charAt(i + 1) == '<') {
                i = matchDictIn(text, i);
                continue;
            }
            if (c == '[') {
                depth++;
            } else if (c == ']') {
                depth--;
                if (depth <= 0) {
                    return i + 1;
                }
            }
            i++;
        }
        return i;
    }

    private static int matchStringIn(String text, int pos) {
        int depth = 0;
        int i = pos;
        while (i < text.length()) {
            char c = text.charAt(i);
            if (c == '\\') {
                i += 2;
                continue;
            }
            if (c == '(') {
                depth++;
            } else if (c == ')') {
                depth--;
                if (depth <= 0) {
                    return i + 1;
                }
            }
            i++;
        }
        return i;
    }

    private static int[] readIntToken(String text, int pos) {
        pos = skipWs(text, pos);
        int start = pos;
        if (start >= text.length()) {
            return null;
        }
        while (pos < text.length() && Character.isDigit(text.charAt(pos))) {
            pos++;
        }
        if (pos == start) {
            return null;
        }
        try {
            return new int[]{Integer.parseInt(text.substring(start, pos)), pos};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static int readInt(String text, int pos) {
        int[] token = readIntToken(text, pos);
        return token == null ? 0 : token[0];
    }

    private static int parseIntToken(String raw, int fallback) {
        if (raw == null) {
            return fallback;
        }
        String value = raw.trim();
        int p = 0;
        while (p < value.length() && Character.isDigit(value.charAt(p))) {
            p++;
        }
        if (p == 0) {
            return fallback;
        }
        try {
            return Integer.parseInt(value.substring(0, p));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static long readField(String data, int pos, int width) {
        long value = 0;
        for (int i = 0; i < width; i++) {
            value = (value << 8) | (data.charAt(pos + i) & 0xff);
        }
        return value;
    }

    private static int[] intArray(String raw) {
        double[] values = doubleArray(raw);
        if (values == null) {
            return null;
        }
        int[] out = new int[values.length];
        for (int i = 0; i < values.length; i++) {
            out[i] = (int) values[i];
        }
        return out;
    }

    private static double[] doubleArray(String raw) {
        if (raw == null) {
            return null;
        }
        String inner = raw.trim();
        if (inner.startsWith("[")) {
            int end = inner.indexOf(']');
            inner = end > 0 ? inner.substring(1, end) : inner.substring(1);
        }
        String[] parts = inner.trim().split("\\s+");
        List<Double> values = new ArrayList<Double>();
        for (String part : parts) {
            if (part.length() == 0) {
                continue;
            }
            try {
                values.add(Double.parseDouble(part));
            } catch (NumberFormatException ignored) {
            }
        }
        double[] out = new double[values.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = values.get(i);
        }
        return out;
    }

    /** Replaces or removes a single entry in a dictionary (stream data stays untouched). */
    private static String replaceKey(String body, String key, String newValue) {
        int at = skipWs(body, 0);
        if (!(at + 1 < body.length() && body.charAt(at) == '<' && body.charAt(at + 1) == '<')) {
            return body;
        }
        int end = matchDictIn(body, at);
        String dict = body.substring(at, end);
        String rest = body.substring(end);
        Pattern p = Pattern.compile("/" + Pattern.quote(key)
                + "\\s*(\\[[^\\]]*\\]|\\d+\\s+\\d+\\s+R)");
        Matcher m = p.matcher(dict);
        if (newValue == null) {
            dict = m.replaceAll("");
        } else if (m.find()) {
            dict = m.replaceFirst(Matcher.quoteReplacement("/" + key + " " + newValue));
        } else {
            int close = dict.lastIndexOf(">>");
            if (close < 0) {
                return body;
            }
            dict = dict.substring(0, close) + " /" + key + " " + newValue + dict.substring(close);
        }
        return dict + rest;
    }
}
