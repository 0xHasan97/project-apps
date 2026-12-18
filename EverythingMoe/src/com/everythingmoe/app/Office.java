package com.everythingmoe.app;

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * Opens Word (.docx), Excel (.xlsx) and PowerPoint (.pptx) files inside the app. They are
 * zip packages of XML, so the text is read straight from the document parts and, when the
 * reader saves an edit, written back into the same package without touching anything else.
 */
final class Office {

    private static final Pattern DOCX_P = Pattern.compile("(?s)<w:p(?:\\s[^>]*)?>.*?</w:p>");
    private static final Pattern DOCX_T = Pattern.compile("(?s)<w:t(?:\\s[^>]*)?>(.*?)</w:t>");
    private static final Pattern SLIDE_P = Pattern.compile("(?s)<a:p(?:\\s[^>]*)?>.*?</a:p>");
    private static final Pattern SLIDE_T = Pattern.compile("(?s)<a:t(?:\\s[^>]*)?>(.*?)</a:t>");
    private static final Pattern ATTR = Pattern.compile("([\\w:]+)=\"([^\"]*)\"");
    private static final Pattern ROW = Pattern.compile("(?s)<row(\\s[^>]*)?>.*?</row>");
    private static final Pattern CELL = Pattern.compile("(?s)<c(\\s[^>]*)?(?:/>|>(.*?)</c>)");
    private static final Pattern T_TEXT = Pattern.compile("(?s)<t(?:\\s[^>]*)?>(.*?)</t>");
    private static final Pattern V_TEXT = Pattern.compile("(?s)<v>(.*?)</v>");
    private static final Pattern SI = Pattern.compile("(?s)<si>(.*?)</si>");
    private static final Pattern SHEET_TAG = Pattern.compile("<sheet\\s+([^>]*?)/?>");
    private static final Pattern REL_TAG = Pattern.compile("<Relationship\\s+([^>]*?)/?>");
    private static final Pattern SLIDE_FILE = Pattern.compile("ppt/slides/slide(\\d+)\\.xml");

    private static final String SLIDE_MARK = "\u2500\u2500";
    private static final String SHEET_PREFIX = "\u2500\u2500 Sheet: ";

    static final class Doc {
        String kind = "";
        String text = "";
        boolean editable;
        String note = "";
    }

    private Office() {
    }

    static boolean handles(String ext) {
        return ext.equals("docx") || ext.equals("xlsx") || ext.equals("pptx");
    }

    // ------------------------------------------------------------------ read

    static Doc read(File source, String ext) throws Exception {
        if (ext.equals("docx")) {
            return readDocx(source);
        }
        if (ext.equals("pptx")) {
            return readPptx(source);
        }
        return readXlsx(source);
    }

    private static Doc readDocx(File source) throws Exception {
        String xml = readEntry(source, "word/document.xml");
        if (xml == null) {
            throw new IOException("This Word file has no document body");
        }
        Doc doc = new Doc();
        doc.kind = "docx";
        doc.editable = true;
        StringBuilder out = new StringBuilder();
        Matcher m = DOCX_P.matcher(xml);
        boolean first = true;
        while (m.find()) {
            if (!first) {
                out.append('\n');
            }
            first = false;
            out.append(paragraphText(m.group(), DOCX_T));
        }
        doc.text = out.toString();
        doc.note = "Word document  \u00b7  editable";
        return doc;
    }

    private static Doc readPptx(File source) throws Exception {
        TreeMap<Integer, String> slides = new TreeMap<Integer, String>();
        ZipFile zip = new ZipFile(source);
        try {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                Matcher m = SLIDE_FILE.matcher(entry.getName());
                if (!m.matches()) {
                    continue;
                }
                int number;
                try {
                    number = Integer.parseInt(m.group(1));
                } catch (NumberFormatException e) {
                    continue;
                }
                slides.put(number, readEntry(zip, entry.getName()));
            }
        } finally {
            closeQuietly(zip);
        }
        if (slides.isEmpty()) {
            throw new IOException("This PowerPoint file has no slides");
        }
        Doc doc = new Doc();
        doc.kind = "pptx";
        doc.editable = true;
        StringBuilder out = new StringBuilder();
        boolean firstSlide = true;
        for (Map.Entry<Integer, String> slide : slides.entrySet()) {
            if (!firstSlide) {
                out.append("\n\n");
            }
            firstSlide = false;
            out.append(SLIDE_MARK).append(" Slide ").append(slide.getKey()).append(' ')
                    .append(SLIDE_MARK).append('\n');
            Matcher m = SLIDE_P.matcher(slide.getValue());
            boolean first = true;
            while (m.find()) {
                if (!first) {
                    out.append('\n');
                }
                first = false;
                out.append(paragraphText(m.group(), SLIDE_T));
            }
        }
        doc.text = out.toString();
        doc.note = "PowerPoint  \u00b7  editable  \u00b7  keep slide headings and line counts";
        return doc;
    }

    private static List<String> sharedStrings(File source) throws Exception {
        List<String> shared = new ArrayList<String>();
        String sharedXml = readEntry(source, "xl/sharedStrings.xml");
        if (sharedXml != null) {
            Matcher si = SI.matcher(sharedXml);
            while (si.find()) {
                shared.add(allText(si.group(1), T_TEXT));
            }
        }
        return shared;
    }

    private static Doc readXlsx(File source) throws Exception {
        List<String> shared = sharedStrings(source);
        List<String[]> sheets = workbookSheets(source);
        if (sheets.isEmpty()) {
            throw new IOException("This Excel file has no sheets");
        }
        Doc doc = new Doc();
        doc.kind = "xlsx";
        doc.editable = true;
        StringBuilder out = new StringBuilder();
        boolean firstSheet = true;
        for (String[] sheet : sheets) {
            if (!firstSheet) {
                out.append("\n\n");
            }
            firstSheet = false;
            out.append(SHEET_PREFIX).append(sheet[0]).append(' ').append(SLIDE_MARK).append('\n');
            String xml = readEntry(source, sheet[1]);
            if (xml == null) {
                continue;
            }
            Matcher row = ROW.matcher(xml);
            boolean firstRow = true;
            while (row.find()) {
                if (!firstRow) {
                    out.append('\n');
                }
                firstRow = false;
                List<String> cells = rowValues(row.group(), shared);
                for (int i = 0; i < cells.size(); i++) {
                    if (i > 0) {
                        out.append('\t');
                    }
                    out.append(cells.get(i).replace('\t', ' ').replace('\n', ' '));
                }
            }
        }
        doc.text = out.toString();
        doc.note = "Excel workbook  \u00b7  editable  \u00b7  keep sheet headings, tabs between cells";
        return doc;
    }

    private static List<String[]> workbookSheets(File source) throws Exception {
        List<String[]> sheets = new ArrayList<String[]>();
        String workbook = readEntry(source, "xl/workbook.xml");
        if (workbook == null) {
            return sheets;
        }
        Map<String, String> rels = new HashMap<String, String>();
        String relXml = readEntry(source, "xl/_rels/workbook.xml.rels");
        if (relXml != null) {
            Matcher m = REL_TAG.matcher(relXml);
            while (m.find()) {
                Map<String, String> attrs = attrs(m.group(1));
                String id = attrs.get("Id");
                String target = attrs.get("Target");
                if (id != null && target != null) {
                    while (target.startsWith("/")) {
                        target = target.substring(1);
                    }
                    rels.put(id, target.startsWith("xl/") ? target : "xl/" + target);
                }
            }
        }
        Matcher sheet = SHEET_TAG.matcher(workbook);
        while (sheet.find()) {
            Map<String, String> attrs = attrs(sheet.group(1));
            String name = attrs.get("name");
            String rid = attrs.get("r:id");
            if (rid == null) {
                rid = attrs.get("id");
            }
            String target = rid == null ? null : rels.get(rid);
            if (name != null && target != null) {
                sheets.add(new String[]{unescape(name), target});
            }
        }
        return sheets;
    }

    private static List<String> rowValues(String rowXml, List<String> shared) {
        int start = rowXml.indexOf('>');
        int end = rowXml.lastIndexOf("</row>");
        String inner = start >= 0 && end > start ? rowXml.substring(start + 1, end) : "";
        List<String> values = new ArrayList<String>();
        Matcher cell = CELL.matcher(inner);
        while (cell.find()) {
            Map<String, String> attrs = attrs(cell.group(1) == null ? "" : cell.group(1));
            String ref = attrs.get("r");
            int col = columnIndex(ref);
            if (col < 0) {
                col = values.size();
            }
            while (values.size() <= col) {
                values.add("");
            }
            String type = attrs.get("t");
            String body = cell.group(2) == null ? "" : cell.group(2);
            String value = "";
            if ("s".equals(type)) {
                Matcher v = V_TEXT.matcher(body);
                if (v.find()) {
                    try {
                        int index = Integer.parseInt(unescape(v.group(1)).trim());
                        if (index >= 0 && index < shared.size()) {
                            value = shared.get(index);
                        }
                    } catch (NumberFormatException ignored) {
                    }
                }
            } else if ("inlineStr".equals(type)) {
                value = allText(body, T_TEXT);
            } else {
                Matcher v = V_TEXT.matcher(body);
                if (v.find()) {
                    value = unescape(v.group(1));
                }
            }
            values.set(col, value);
        }
        return values;
    }

    private static String paragraphText(String block, Pattern textPattern) {
        int open = block.indexOf('>');
        int close = block.lastIndexOf("</");
        String inner = open >= 0 && close > open ? block.substring(open + 1, close) : "";
        inner = inner.replace("<w:tab/>", "\t").replace("<w:tab />", "\t")
                .replace("<w:br/>", " ").replace("<w:br />", " ")
                .replace("<w:cr/>", " ").replace("<a:br/>", " ").replace("<a:br />", " ");
        return allText(inner, textPattern).replace('\n', ' ').replace('\r', ' ').trim();
    }

    private static String allText(String xml, Pattern textPattern) {
        StringBuilder out = new StringBuilder();
        Matcher m = textPattern.matcher(xml);
        while (m.find()) {
            out.append(unescape(m.group(1)));
        }
        return out.toString();
    }

    // ------------------------------------------------------------------ save

    /** Rewrites the document text in place; returns the new package in a temp file. */
    static File save(File source, String ext, String edited) throws Exception {
        if (ext.equals("docx")) {
            return saveDocx(source, edited);
        }
        if (ext.equals("pptx")) {
            return savePptx(source, edited);
        }
        return saveXlsx(source, edited);
    }

    private static File saveDocx(File source, String edited) throws Exception {
        String xml = readEntry(source, "word/document.xml");
        if (xml == null) {
            throw new IOException("This Word file has no document body");
        }
        List<String> original = new ArrayList<String>();
        Matcher m = DOCX_P.matcher(xml);
        while (m.find()) {
            original.add(paragraphText(m.group(), DOCX_T));
        }
        List<String> lines = splitLines(edited);
        StringBuilder out = new StringBuilder();
        Matcher walk = DOCX_P.matcher(xml);
        int last = 0;
        int index = 0;
        while (walk.find()) {
            out.append(xml, last, walk.start());
            String block = walk.group();
            if (index < lines.size()) {
                String line = lines.get(index);
                if (index < original.size() && original.get(index).equals(line)) {
                    out.append(block);
                } else {
                    out.append(rebuildWordParagraph(block, line));
                }
            }
            last = walk.end();
            index++;
        }
        out.append(xml, last, xml.length());
        String resultXml = out.toString();
        if (lines.size() > original.size() && original.size() > 0) {
            StringBuilder extra = new StringBuilder();
            for (int i = original.size(); i < lines.size(); i++) {
                extra.append(rebuildWordParagraph(lastWordBlock(xml), lines.get(i)));
            }
            int cut = resultXml.lastIndexOf("</w:p>");
            if (cut >= 0) {
                cut += "</w:p>".length();
                resultXml = resultXml.substring(0, cut) + extra + resultXml.substring(cut);
            } else {
                int body = resultXml.lastIndexOf("</w:body>");
                if (body >= 0) {
                    resultXml = resultXml.substring(0, body) + extra + resultXml.substring(body);
                }
            }
        }
        return repack(source, "word/document.xml", resultXml);
    }

    private static String lastWordBlock(String xml) {
        String last = "";
        Matcher m = DOCX_P.matcher(xml);
        while (m.find()) {
            last = m.group();
        }
        if (last.length() == 0) {
            last = "<w:p></w:p>";
        }
        return last;
    }

    private static String rebuildWordParagraph(String block, String text) {
        int openEnd = block.indexOf('>');
        String open = openEnd > 0 ? block.substring(0, openEnd + 1) : "<w:p>";
        String inner = openEnd > 0 ? block.substring(openEnd + 1) : "";
        String pPr = "";
        Matcher p = Pattern.compile("(?s)<w:pPr>.*?</w:pPr>").matcher(inner);
        if (p.find()) {
            pPr = p.group();
        }
        String rPr = "";
        Matcher r = Pattern.compile("(?s)<w:rPr>.*?</w:rPr>").matcher(inner);
        if (r.find()) {
            rPr = r.group();
        }
        if (text.length() == 0) {
            return open + pPr + "</w:p>";
        }
        return open + pPr + "<w:r>" + rPr + "<w:t xml:space=\"preserve\">"
                + escape(text) + "</w:t></w:r></w:p>";
    }

    private static File savePptx(File source, String edited) throws Exception {
        Map<Integer, List<String>> editedSlides = new HashMap<Integer, List<String>>();
        int current = -1;
        for (String line : splitLines(edited)) {
            Integer header = slideHeader(line);
            if (header != null) {
                current = header;
                editedSlides.put(current, new ArrayList<String>());
            } else if (current >= 0) {
                editedSlides.get(current).add(line);
            }
        }
        TreeMap<Integer, String> slides = new TreeMap<Integer, String>();
        ZipFile zip = new ZipFile(source);
        try {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                Matcher m = SLIDE_FILE.matcher(entry.getName());
                if (!m.matches()) {
                    continue;
                }
                try {
                    slides.put(Integer.parseInt(m.group(1)), readEntry(zip, entry.getName()));
                } catch (NumberFormatException ignored) {
                }
            }
        } finally {
            closeQuietly(zip);
        }
        Map<String, String> changed = new HashMap<String, String>();
        for (Map.Entry<Integer, String> slide : slides.entrySet()) {
            String xml = slide.getValue();
            List<String> lines = editedSlides.get(slide.getKey());
            if (lines == null) {
                continue;
            }
            List<String> original = new ArrayList<String>();
            Matcher m = SLIDE_P.matcher(xml);
            while (m.find()) {
                original.add(paragraphText(m.group(), SLIDE_T));
            }
            StringBuilder out = new StringBuilder();
            Matcher walk = SLIDE_P.matcher(xml);
            int last = 0;
            int index = 0;
            while (walk.find()) {
                out.append(xml, last, walk.start());
                String block = walk.group();
                if (index < lines.size()) {
                    String line = lines.get(index);
                    if (index < original.size() && original.get(index).equals(line)) {
                        out.append(block);
                    } else {
                        out.append(rebuildSlideParagraph(block, line));
                    }
                }
                last = walk.end();
                index++;
            }
            out.append(xml, last, xml.length());
            String result = out.toString();
            if (lines.size() > original.size() && original.size() > 0) {
                StringBuilder extra = new StringBuilder();
                for (int i = original.size(); i < lines.size(); i++) {
                    extra.append(rebuildSlideParagraph(lastSlideBlock(xml), lines.get(i)));
                }
                int cut = result.lastIndexOf("</a:p>");
                if (cut >= 0) {
                    cut += "</a:p>".length();
                    result = result.substring(0, cut) + extra + result.substring(cut);
                }
            }
            changed.put("ppt/slides/slide" + slide.getKey() + ".xml", result);
        }
        return repackMany(source, changed);
    }

    private static String lastSlideBlock(String xml) {
        String last = "";
        Matcher m = SLIDE_P.matcher(xml);
        while (m.find()) {
            last = m.group();
        }
        return last.length() == 0 ? "<a:p></a:p>" : last;
    }

    private static Integer slideHeader(String line) {
        String trimmed = line.trim();
        if (!trimmed.startsWith(SLIDE_MARK + " Slide ") || !trimmed.endsWith(SLIDE_MARK)) {
            return null;
        }
        String mid = trimmed.substring((SLIDE_MARK + " Slide ").length(),
                trimmed.length() - SLIDE_MARK.length()).trim();
        try {
            return Integer.parseInt(mid);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String rebuildSlideParagraph(String block, String text) {
        int openEnd = block.indexOf('>');
        String open = openEnd > 0 ? block.substring(0, openEnd + 1) : "<a:p>";
        String inner = openEnd > 0 ? block.substring(openEnd + 1) : "";
        int close = inner.lastIndexOf("</");
        if (close >= 0) {
            inner = inner.substring(0, close);
        }
        String pPr = "";
        Matcher p = Pattern.compile("(?s)<a:pPr>.*?</a:pPr>").matcher(inner);
        if (p.find()) {
            pPr = p.group();
        }
        String rPr = "";
        Matcher r = Pattern.compile("(?s)<a:rPr>.*?</a:rPr>").matcher(inner);
        if (r.find()) {
            rPr = r.group();
        }
        if (text.length() == 0) {
            return open + pPr + "</a:p>";
        }
        return open + pPr + "<a:r>" + rPr + "<a:t>" + escape(text) + "</a:t></a:r></a:p>";
    }

    private static File saveXlsx(File source, String edited) throws Exception {
        Map<String, List<String>> editedSheets = new HashMap<String, List<String>>();
        String current = null;
        for (String line : splitLines(edited)) {
            String name = sheetHeader(line);
            if (name != null) {
                current = name;
                editedSheets.put(current, new ArrayList<String>());
            } else if (current != null) {
                editedSheets.get(current).add(line);
            }
        }
        List<String> shared = sharedStrings(source);
        List<String[]> sheets = workbookSheets(source);
        Map<String, String> changed = new HashMap<String, String>();
        for (String[] sheet : sheets) {
            List<String> lines = editedSheets.get(sheet[0]);
            String xml = readEntry(source, sheet[1]);
            if (lines == null || xml == null) {
                continue;
            }
            List<String> original = new ArrayList<String>();
            Matcher m = ROW.matcher(xml);
            while (m.find()) {
                List<String> cells = rowValues(m.group(), shared);
                StringBuilder joined = new StringBuilder();
                for (int i = 0; i < cells.size(); i++) {
                    if (i > 0) {
                        joined.append('\t');
                    }
                    joined.append(cells.get(i).replace('\t', ' ').replace('\n', ' '));
                }
                original.add(joined.toString());
            }
            if (lines.size() > original.size()) {
                throw new IOException("Keep the same number of rows in each sheet, "
                        + "or fewer rows, when you edit an Excel file here.");
            }
            StringBuilder out = new StringBuilder();
            Matcher walk = ROW.matcher(xml);
            int last = 0;
            int index = 0;
            while (walk.find()) {
                out.append(xml, last, walk.start());
                String block = walk.group();
                if (index < lines.size()) {
                    if (original.get(index).equals(lines.get(index))) {
                        out.append(block);
                    } else {
                        out.append(rebuildRow(block, lines.get(index), index + 1, shared));
                    }
                }
                last = walk.end();
                index++;
            }
            out.append(xml, last, xml.length());
            changed.put(sheet[1], out.toString());
        }
        return repackMany(source, changed);
    }

    private static String sheetHeader(String line) {
        String trimmed = line.trim();
        if (!trimmed.startsWith(SHEET_PREFIX) || !trimmed.endsWith(SLIDE_MARK)) {
            return null;
        }
        return trimmed.substring(SHEET_PREFIX.length(),
                trimmed.length() - SLIDE_MARK.length()).trim();
    }

    private static String rebuildRow(String block, String line, int rowNumber,
                                    List<String> shared) {
        int openEnd = block.indexOf('>');
        String open = openEnd > 0 ? block.substring(0, openEnd + 1) : "<row>";
        String inner = openEnd > 0 ? block.substring(openEnd + 1) : "";
        int close = inner.lastIndexOf("</row>");
        if (close >= 0) {
            inner = inner.substring(0, close);
        }
        List<String> oldValues = rowValues(block, shared);
        Map<Integer, String> oldCells = new HashMap<Integer, String>();
        Matcher cell = CELL.matcher(inner);
        while (cell.find()) {
            String attrsText = cell.group(1) == null ? "" : cell.group(1);
            Map<String, String> attrs = attrs(attrsText);
            int col = columnIndex(attrs.get("r"));
            if (col < 0) {
                col = oldCells.size();
            }
            oldCells.put(col, cell.group());
        }
        String[] values = line.split("\t", -1);
        StringBuilder out = new StringBuilder(open);
        int rowNum = rowNumber;
        Map<String, String> rowAttrs = attrs(open.substring(open.indexOf("<row") + 4,
                Math.max(0, open.length() - 1)));
        if (rowAttrs.containsKey("r")) {
            try {
                rowNum = Integer.parseInt(rowAttrs.get("r"));
            } catch (NumberFormatException ignored) {
            }
        }
        for (int col = 0; col < values.length; col++) {
            String value = values[col];
            boolean same = col < oldValues.size() && oldValues.get(col).equals(value);
            if (same && oldCells.containsKey(col)) {
                out.append(oldCells.get(col));
                continue;
            }
            if (value.length() == 0) {
                continue;
            }
            String oldAttrsText = "";
            String old = oldCells.get(col);
            String style = null;
            if (old != null) {
                int space = old.indexOf(' ');
                int gt = old.indexOf('>');
                int end = Math.min(space > 0 ? space : Integer.MAX_VALUE,
                        gt > 0 ? gt : Integer.MAX_VALUE);
                if (end != Integer.MAX_VALUE) {
                    oldAttrsText = old.substring(old.indexOf("<c") + 2, end)
                            .replace("/", " ").trim();
                }
                style = attrs(oldAttrsText).get("s");
            }
            String ref = columnLetter(col) + rowNum;
            out.append("<c r=\"").append(ref).append('"');
            if (style != null && style.length() > 0) {
                out.append(" s=\"").append(style).append('"');
            }
            if (isNumber(value)) {
                out.append("><v>").append(value).append("</v></c>");
            } else {
                out.append(" t=\"inlineStr\"><is><t xml:space=\"preserve\">")
                        .append(escape(value)).append("</t></is></c>");
            }
        }
        out.append("</row>");
        return out.toString();
    }

    private static boolean isNumber(String value) {
        return value.matches("-?(\\d+\\.?\\d*|\\.\\d+)([eE][+-]?\\d+)?");
    }

    private static String columnLetter(int col) {
        StringBuilder out = new StringBuilder();
        int n = col;
        while (n >= 0) {
            out.insert(0, (char) ('A' + (n % 26)));
            n = n / 26 - 1;
        }
        return out.toString();
    }

    private static int columnIndex(String ref) {
        if (ref == null) {
            return -1;
        }
        int value = 0;
        boolean any = false;
        for (int i = 0; i < ref.length(); i++) {
            char c = ref.charAt(i);
            if (c >= 'A' && c <= 'Z') {
                value = value * 26 + (c - 'A' + 1);
                any = true;
            } else if (c >= 'a' && c <= 'z') {
                value = value * 26 + (c - 'a' + 1);
                any = true;
            } else {
                break;
            }
        }
        return any ? value - 1 : -1;
    }

    // ------------------------------------------------------------- zip plumbing

    private static File repack(File source, String entryName, String newXml) throws Exception {
        Map<String, String> changed = new HashMap<String, String>();
        changed.put(entryName, newXml);
        return repackMany(source, changed);
    }

    private static File repackMany(File source, Map<String, String> changed) throws Exception {
        File temp = new File(source.getParentFile(),
                source.getName() + ".edit-" + System.nanoTime());
        ZipFile zip = new ZipFile(source);
        ZipOutputStream out = new ZipOutputStream(
                new BufferedOutputStream(new FileOutputStream(temp)));
        try {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                ZipEntry copy = new ZipEntry(entry.getName());
                if (entry.getTime() > 0) {
                    copy.setTime(entry.getTime());
                }
                out.putNextEntry(copy);
                String replacement = changed.get(entry.getName());
                if (replacement != null) {
                    out.write(replacement.getBytes("UTF-8"));
                } else {
                    InputStream in = zip.getInputStream(entry);
                    try {
                        byte[] buffer = new byte[65536];
                        int read;
                        while ((read = in.read(buffer)) > 0) {
                            out.write(buffer, 0, read);
                        }
                    } finally {
                        in.close();
                    }
                }
                out.closeEntry();
            }
        } catch (Throwable e) {
            closeQuietly(out);
            closeQuietly(zip);
            temp.delete();
            throw new IOException("This document could not be saved");
        }
        closeQuietly(out);
        closeQuietly(zip);
        return temp;
    }

    private static String readEntry(File source, String name) throws Exception {
        ZipFile zip = new ZipFile(source);
        try {
            return readEntry(zip, name);
        } finally {
            closeQuietly(zip);
        }
    }

    private static String readEntry(ZipFile zip, String name) throws Exception {
        ZipEntry entry = zip.getEntry(name);
        return entry == null ? null : readEntry(zip, entry);
    }

    private static String readEntry(ZipFile zip, ZipEntry entry) throws Exception {
        InputStream in = zip.getInputStream(entry);
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[16384];
            int read;
            while (out.size() < 8 * 1024 * 1024 && (read = in.read(buffer)) > 0) {
                out.write(buffer, 0, read);
            }
            return out.toString("UTF-8");
        } finally {
            in.close();
        }
    }

    private static void closeQuietly(ZipFile zip) {
        try {
            if (zip != null) {
                zip.close();
            }
        } catch (Throwable ignored) {
        }
    }

    private static void closeQuietly(ZipOutputStream out) {
        try {
            if (out != null) {
                out.close();
            }
        } catch (Throwable ignored) {
        }
    }

    // ------------------------------------------------------------------ xml

    private static List<String> splitLines(String text) {
        List<String> lines = new ArrayList<String>();
        String clean = text == null ? "" : text.replace("\r\n", "\n").replace('\r', '\n');
        int start = 0;
        for (int i = 0; i <= clean.length(); i++) {
            if (i == clean.length() || clean.charAt(i) == '\n') {
                lines.add(clean.substring(start, i));
                start = i + 1;
            }
        }
        return lines;
    }

    private static Map<String, String> attrs(String text) {
        Map<String, String> out = new HashMap<String, String>();
        Matcher m = ATTR.matcher(text);
        while (m.find()) {
            out.put(m.group(1), m.group(2));
        }
        return out;
    }

    static String escape(String text) {
        StringBuilder out = new StringBuilder(text.length() + 16);
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
                case '&':
                    out.append("&amp;");
                    break;
                case '<':
                    out.append("&lt;");
                    break;
                case '>':
                    out.append("&gt;");
                    break;
                case '"':
                    out.append("&quot;");
                    break;
                default:
                    out.append(c);
            }
        }
        return out.toString();
    }

    static String unescape(String text) {
        if (text.indexOf('&') < 0) {
            return text;
        }
        StringBuilder out = new StringBuilder(text.length());
        int i = 0;
        while (i < text.length()) {
            char c = text.charAt(i);
            if (c != '&') {
                out.append(c);
                i++;
                continue;
            }
            int semi = text.indexOf(';', i);
            if (semi < 0 || semi - i > 10) {
                out.append(c);
                i++;
                continue;
            }
            String entity = text.substring(i + 1, semi);
            if (entity.equals("amp")) {
                out.append('&');
            } else if (entity.equals("lt")) {
                out.append('<');
            } else if (entity.equals("gt")) {
                out.append('>');
            } else if (entity.equals("quot")) {
                out.append('"');
            } else if (entity.equals("apos")) {
                out.append('\'');
            } else if (entity.startsWith("#x") || entity.startsWith("#X")) {
                try {
                    out.append((char) Integer.parseInt(entity.substring(2), 16));
                } catch (Throwable e) {
                    out.append(text, i, semi + 1);
                }
            } else if (entity.startsWith("#")) {
                try {
                    out.append((char) Integer.parseInt(entity.substring(1)));
                } catch (Throwable e) {
                    out.append(text, i, semi + 1);
                }
            } else {
                out.append(text, i, semi + 1);
            }
            i = semi + 1;
        }
        return out.toString();
    }
}
