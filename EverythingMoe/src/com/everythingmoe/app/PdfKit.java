package com.everythingmoe.app;

import android.content.Context;

import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.pdmodel.PDDocumentInformation;
import com.tom_roush.pdfbox.pdmodel.PDPage;
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream;
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle;
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission;
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font;
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDAcroForm;
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDCheckBox;
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDComboBox;
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDField;
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDListBox;
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField;
import com.tom_roush.pdfbox.text.PDFTextStripper;
import com.tom_roush.pdfbox.text.TextPosition;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * PDF operations that work on the real PDF objects: reading text, repairing the file
 * structure, passwords, page boxes, form fields, adding text, text positions for
 * redaction, and text comparison. Built on PdfBox-Android. All methods block, so callers
 * run them on a background thread.
 */
final class PdfKit {

    private static boolean ready;

    private PdfKit() {
    }

    static synchronized void init(Context context) {
        if (ready) {
            return;
        }
        try {
            PDFBoxResourceLoader.init(context.getApplicationContext());
        } catch (Throwable e) {
            PDFBoxResourceLoader.init(context);
        }
        ready = true;
    }

    static PDDocument load(File file, String password) throws IOException {
        if (password == null || password.length() == 0) {
            return PDDocument.load(file);
        }
        return PDDocument.load(file, password);
    }

    static String friendly(Throwable error, String fallback) {
        if (error == null) {
            return fallback;
        }
        String message = error.getMessage();
        if (message == null || message.trim().length() == 0) {
            return fallback;
        }
        String lower = message.toLowerCase(Locale.US);
        if (lower.contains("password") || lower.contains("decrypt")
                || lower.contains("security")) {
            return "Wrong password, or this PDF is locked";
        }
        return message;
    }

    // ---------------------------------------------------------------- text

    static List<String> pageTexts(File file, String password) throws IOException {
        PDDocument doc = load(file, password);
        try {
            int pages = doc.getNumberOfPages();
            List<String> out = new ArrayList<String>();
            for (int i = 1; i <= pages; i++) {
                PDFTextStripper stripper = new PDFTextStripper();
                stripper.setSortByPosition(true);
                stripper.setStartPage(i);
                stripper.setEndPage(i);
                String text = stripper.getText(doc);
                out.add(text == null ? "" : text.replace("\r\n", "\n").replace('\r', '\n')
                        .trim());
            }
            return out;
        } finally {
            close(doc);
        }
    }

    static String join(List<String> pages) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < pages.size(); i++) {
            if (i > 0) {
                out.append("\n\n");
            }
            out.append(pages.get(i));
        }
        return out.toString();
    }

    static boolean hasText(List<String> pages) {
        for (String page : pages) {
            if (page != null && page.trim().length() > 0) {
                return true;
            }
        }
        return false;
    }

    static String toMarkdown(List<String> pages, String title) {
        StringBuilder out = new StringBuilder();
        if (title != null && title.trim().length() > 0) {
            out.append("# ").append(title.trim()).append("\n\n");
        }
        for (int i = 0; i < pages.size(); i++) {
            out.append("## Page ").append(i + 1).append("\n\n");
            String[] lines = pages.get(i).split("\n", -1);
            boolean previousBlank = true;
            for (String raw : lines) {
                String line = raw.replace('\t', ' ').trim();
                if (line.length() == 0) {
                    if (!previousBlank) {
                        out.append("\n");
                        previousBlank = true;
                    }
                    continue;
                }
                previousBlank = false;
                if (line.startsWith("- ") || line.startsWith("* ") || line.startsWith("\u2022 ")) {
                    out.append("- ").append(line.substring(2).trim()).append("\n");
                } else if (looksLikeHeading(line)) {
                    out.append("### ").append(line).append("\n");
                } else {
                    out.append(line).append("\n");
                }
            }
            out.append("\n");
        }
        return out.toString();
    }

    private static boolean looksLikeHeading(String line) {
        if (line.length() < 3 || line.length() > 70) {
            return false;
        }
        char last = line.charAt(line.length() - 1);
        if (last == '.' || last == ',' || last == ';' || last == ':' || last == '-') {
            return false;
        }
        boolean hasLower = false;
        boolean hasLetter = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (Character.isLetter(c)) {
                hasLetter = true;
                if (Character.isLowerCase(c)) {
                    hasLower = true;
                    break;
                }
            }
        }
        return hasLetter && !hasLower;
    }

    // ---------------------------------------------------------------- repair / security

    static byte[] repair(File file) throws IOException {
        PDDocument doc = PDDocument.load(file);
        try {
            if (doc.isEncrypted()) {
                throw new IOException("This PDF is locked; use Unlock first");
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.save(out);
            byte[] bytes = out.toByteArray();
            PDDocument check = PDDocument.load(bytes);
            try {
                if (check.getNumberOfPages() < 1) {
                    throw new IOException("No readable pages in this PDF");
                }
            } finally {
                close(check);
            }
            return bytes;
        } finally {
            close(doc);
        }
    }

    static byte[] protect(File file, String userPassword, String ownerPassword)
            throws IOException {
        if (userPassword == null || userPassword.length() == 0) {
            throw new IOException("Type a password");
        }
        String owner = ownerPassword == null || ownerPassword.length() == 0
                ? userPassword : ownerPassword;
        PDDocument doc = PDDocument.load(file);
        try {
            if (doc.isEncrypted()) {
                throw new IOException("This PDF is already protected");
            }
            AccessPermission permission = new AccessPermission();
            permission.setCanPrint(true);
            permission.setCanExtractContent(true);
            permission.setCanModify(true);
            permission.setCanModifyAnnotations(true);
            permission.setCanFillInForm(true);
            permission.setCanAssembleDocument(true);
            StandardProtectionPolicy policy = new StandardProtectionPolicy(owner, userPassword,
                    permission);
            policy.setEncryptionKeyLength(128);
            policy.setPreferAES(true);
            doc.protect(policy);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.save(out);
            return out.toByteArray();
        } finally {
            close(doc);
        }
    }

    static byte[] unlock(File file, String password) throws IOException {
        PDDocument doc;
        try {
            doc = load(file, password);
        } catch (IOException e) {
            String lower = e.getMessage() == null ? "" : e.getMessage().toLowerCase(Locale.US);
            if (lower.contains("password") || lower.contains("decrypt")
                    || lower.contains("security") || lower.contains("permission")) {
                throw new IOException("Wrong password");
            }
            throw e;
        }
        try {
            if (!doc.isEncrypted()) {
                throw new IOException("This PDF is not password protected");
            }
            doc.setAllSecurityToBeRemoved(true);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.save(out);
            return out.toByteArray();
        } finally {
            close(doc);
        }
    }

    static boolean isEncrypted(File file) {
        try {
            PDDocument doc = PDDocument.load(file);
            try {
                return doc.isEncrypted();
            } finally {
                close(doc);
            }
        } catch (Throwable e) {
            return true;
        }
    }

    // ---------------------------------------------------------------- crop / edit

    static byte[] crop(File file, String password, float left, float top, float right,
                       float bottom) throws IOException {
        if (left < 0 || top < 0 || right < 0 || bottom < 0
                || left + right >= 90 || top + bottom >= 90) {
            throw new IOException("Keep the margins between 0 and 45 percent");
        }
        PDDocument doc = load(file, password);
        try {
            if (doc.getNumberOfPages() < 1) {
                throw new IOException("This PDF has no pages");
            }
            for (int i = 0; i < doc.getNumberOfPages(); i++) {
                PDPage page = doc.getPage(i);
                PDRectangle box = page.getCropBox();
                if (box == null) {
                    box = page.getMediaBox();
                }
                float w = box.getWidth();
                float h = box.getHeight();
                float x = box.getLowerLeftX() + w * (left / 100f);
                float y = box.getLowerLeftY() + h * (bottom / 100f);
                float nw = w * (1f - (left + right) / 100f);
                float nh = h * (1f - (top + bottom) / 100f);
                if (nw < 10f || nh < 10f) {
                    throw new IOException("The margins are too large for a page");
                }
                page.setCropBox(new PDRectangle(x, y, x + nw, y + nh));
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.save(out);
            return out.toByteArray();
        } finally {
            close(doc);
        }
    }

    static byte[] addText(File file, String password, int pageNumber, float xPercent,
                          float yPercent, float fontSize, String text) throws IOException {
        if (text == null || text.trim().length() == 0) {
            throw new IOException("Type some text");
        }
        if (fontSize < 4f || fontSize > 200f) {
            throw new IOException("Use a text size from 4 to 200");
        }
        if (xPercent < 0f || xPercent > 100f || yPercent < 0f || yPercent > 100f) {
            throw new IOException("Use a position from 0 to 100 percent");
        }
        PDDocument doc = load(file, password);
        try {
            int pages = doc.getNumberOfPages();
            if (pageNumber < 1 || pageNumber > pages) {
                throw new IOException("Page " + pageNumber + " is not in this PDF");
            }
            PDPage page = doc.getPage(pageNumber - 1);
            PDRectangle box = page.getCropBox();
            if (box == null) {
                box = page.getMediaBox();
            }
            float x = box.getLowerLeftX() + box.getWidth() * (xPercent / 100f);
            float y = box.getLowerLeftY() + box.getHeight() * (1f - yPercent / 100f);
            String[] lines = text.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
            PDPageContentStream stream = new PDPageContentStream(doc, page,
                    PDPageContentStream.AppendMode.APPEND, true, true);
            try {
                stream.beginText();
                stream.setFont(PDType1Font.HELVETICA, fontSize);
                stream.setNonStrokingColor(0, 0, 0);
                float leading = fontSize * 1.25f;
                for (int i = 0; i < lines.length; i++) {
                    float lineY = y - leading * i;
                    if (lineY < box.getLowerLeftY()) {
                        break;
                    }
                    stream.newLineAtOffset(x, lineY);
                    stream.showText(pdfText(lines[i]));
                }
                stream.endText();
            } finally {
                stream.close();
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.save(out);
            return out.toByteArray();
        } finally {
            close(doc);
        }
    }

    /** Keeps only characters the built-in Helvetica font can draw. */
    static String pdfText(String raw) {
        String text = raw == null ? "" : raw.replace('\t', ' ');
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= 32 && c <= 126) {
                out.append(c);
            } else if (c >= 160 && c <= 255) {
                out.append(c);
            } else if (c == '\u2018' || c == '\u2019') {
                out.append('\'');
            } else if (c == '\u201C' || c == '\u201D') {
                out.append('"');
            } else if (c == '\u2013' || c == '\u2014') {
                out.append('-');
            } else if (c == '\u2022') {
                out.append('-');
            } else if (Character.isWhitespace(c)) {
                out.append(' ');
            } else {
                out.append('?');
            }
        }
        return out.toString();
    }

    // ---------------------------------------------------------------- forms

    static final class Field {
        String name = "";
        String kind = "text";
        String value = "";
    }

    static List<Field> fields(File file, String password) throws IOException {
        PDDocument doc = load(file, password);
        try {
            List<Field> out = new ArrayList<Field>();
            PDAcroForm form = doc.getDocumentCatalog().getAcroForm();
            if (form == null) {
                return out;
            }
            for (PDField field : form.getFieldTree()) {
                String kind = "";
                String value = "";
                if (field instanceof PDTextField) {
                    kind = "text";
                    value = field.getValueAsString();
                } else if (field instanceof PDCheckBox) {
                    kind = "check";
                    value = ((PDCheckBox) field).isChecked() ? "yes" : "no";
                } else if (field instanceof PDComboBox) {
                    kind = "choice";
                    value = field.getValueAsString();
                } else if (field instanceof PDListBox) {
                    kind = "choice";
                    value = field.getValueAsString();
                } else {
                    continue;
                }
                String name = field.getFullyQualifiedName();
                if (name == null || name.trim().length() == 0) {
                    name = field.getPartialName();
                }
                if (name == null || name.trim().length() == 0) {
                    continue;
                }
                Field item = new Field();
                item.name = name;
                item.kind = kind;
                item.value = value == null ? "" : value;
                out.add(item);
            }
            return out;
        } finally {
            close(doc);
        }
    }

    static byte[] fillForm(File file, String password, Map<String, String> values)
            throws IOException {
        PDDocument doc = load(file, password);
        try {
            PDAcroForm form = doc.getDocumentCatalog().getAcroForm();
            if (form == null) {
                throw new IOException("This PDF has no form fields");
            }
            for (Map.Entry<String, String> entry : values.entrySet()) {
                PDField field = form.getField(entry.getKey());
                if (field == null) {
                    continue;
                }
                String value = entry.getValue() == null ? "" : entry.getValue();
                if (field instanceof PDCheckBox) {
                    PDCheckBox box = (PDCheckBox) field;
                    String lower = value.trim().toLowerCase(Locale.US);
                    if (lower.equals("yes") || lower.equals("true") || lower.equals("on")
                            || lower.equals("1") || lower.equals("checked")) {
                        box.check();
                    } else {
                        box.setValue("Off");
                    }
                } else if (field instanceof PDTextField) {
                    ((PDTextField) field).setValue(value);
                } else if (field instanceof PDComboBox) {
                    ((PDComboBox) field).setValue(value);
                } else if (field instanceof PDListBox) {
                    ((PDListBox) field).setValue(value);
                }
            }
            boolean appearances = false;
            try {
                form.refreshAppearances();
                appearances = true;
            } catch (Throwable e) {
                appearances = false;
            }
            if (!appearances) {
                try {
                    form.setNeedAppearances(Boolean.TRUE);
                } catch (Throwable e) {
                    appearances = false;
                }
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.save(out);
            return out.toByteArray();
        } finally {
            close(doc);
        }
    }

    // ---------------------------------------------------------------- redaction positions

    /**
     * Finds every occurrence of the text on unrotated pages. Each rectangle is
     * {x, y, width, height} as fractions of the page from its top-left corner.
     */
    static List<List<float[]>> findTextRects(File file, String password, String needle)
            throws IOException {
        final String wanted = needle == null ? "" : needle.toLowerCase(Locale.US).trim();
        final List<List<float[]>> pages = new ArrayList<List<float[]>>();
        if (wanted.length() == 0) {
            return pages;
        }
        PDDocument doc = load(file, password);
        try {
            int count = doc.getNumberOfPages();
            for (int p = 1; p <= count; p++) {
                final List<float[]> rects = new ArrayList<float[]>();
                PDPage page = doc.getPage(p - 1);
                int rotation = ((page.getRotation() % 360) + 360) % 360;
                if (rotation == 0) {
                    final PDRectangle box = page.getCropBox() == null ? page.getMediaBox()
                            : page.getCropBox();
                    final float pageWidth = Math.max(1f, box.getWidth());
                    final float pageHeight = Math.max(1f, box.getHeight());
                    PDFTextStripper stripper = new PDFTextStripper() {
                        @Override
                        protected void writeString(String text, List<TextPosition> positions)
                                throws IOException {
                            if (positions == null || positions.isEmpty()) {
                                return;
                            }
                            StringBuilder line = new StringBuilder();
                            List<float[]> charRects = new ArrayList<float[]>();
                            for (TextPosition tp : positions) {
                                String unicode = tp.getUnicode();
                                if (unicode == null) {
                                    unicode = "";
                                }
                                float x = tp.getXDirAdj();
                                float yTop = tp.getYDirAdj() - tp.getHeightDir();
                                float w = tp.getWidthDirAdj();
                                float h = tp.getHeightDir();
                                for (int k = 0; k < Math.max(1, unicode.length()); k++) {
                                    line.append(k < unicode.length() ? unicode.charAt(k) : ' ');
                                    charRects.add(new float[]{
                                            x / pageWidth,
                                            yTop / pageHeight,
                                            Math.max(w, 0.8f) / pageWidth,
                                            Math.max(h, 0.8f) / pageHeight});
                                }
                            }
                            String lower = line.toString().toLowerCase(Locale.US);
                            int from = 0;
                            while (true) {
                                int at = lower.indexOf(wanted, from);
                                if (at < 0) {
                                    break;
                                }
                                int end = Math.min(at + wanted.length(), charRects.size());
                                if (at < charRects.size() && end > at) {
                                    float x1 = Float.MAX_VALUE;
                                    float y1 = Float.MAX_VALUE;
                                    float x2 = 0f;
                                    float y2 = 0f;
                                    for (int i = at; i < end; i++) {
                                        float[] r = charRects.get(i);
                                        x1 = Math.min(x1, r[0]);
                                        y1 = Math.min(y1, r[1]);
                                        x2 = Math.max(x2, r[0] + r[2]);
                                        y2 = Math.max(y2, r[1] + r[3]);
                                    }
                                    if (x2 > x1 && y2 > y1) {
                                        rects.add(new float[]{Math.max(0f, x1),
                                                Math.max(0f, y1),
                                                Math.min(1f, x2) - Math.max(0f, x1),
                                                Math.min(1f, y2) - Math.max(0f, y1)});
                                    }
                                }
                                from = at + Math.max(1, wanted.length());
                            }
                        }
                    };
                    stripper.setSortByPosition(true);
                    stripper.setStartPage(p);
                    stripper.setEndPage(p);
                    stripper.getText(doc);
                }
                pages.add(rects);
            }
            return pages;
        } finally {
            close(doc);
        }
    }

    // ---------------------------------------------------------------- compare

    static String compare(File first, File second, String passwordFirst,
                          String passwordSecond, String nameFirst, String nameSecond)
            throws IOException {
        List<String> firstPages = pageTexts(first, passwordFirst);
        List<String> secondPages = pageTexts(second, passwordSecond);
        StringBuilder out = new StringBuilder();
        out.append("PDF compare\n");
        out.append("A: ").append(nameFirst).append(" (").append(firstPages.size())
                .append(firstPages.size() == 1 ? " page)\n" : " pages)\n");
        out.append("B: ").append(nameSecond).append(" (").append(secondPages.size())
                .append(secondPages.size() == 1 ? " page)\n" : " pages)\n\n");
        if (!hasText(firstPages) && !hasText(secondPages)) {
            out.append("Both PDFs have no text layer (scanned pages).\n");
            out.append(firstPages.size() == secondPages.size()
                    ? "Both have the same number of pages.\n"
                    : "The page counts are different.\n");
            return out.toString();
        }
        int total = Math.max(firstPages.size(), secondPages.size());
        int changed = 0;
        for (int i = 0; i < total; i++) {
            if (i >= firstPages.size()) {
                out.append("Page ").append(i + 1).append(": only in B\n\n");
                changed++;
                continue;
            }
            if (i >= secondPages.size()) {
                out.append("Page ").append(i + 1).append(": only in A\n\n");
                changed++;
                continue;
            }
            String a = firstPages.get(i);
            String b = secondPages.get(i);
            if (a.equals(b)) {
                out.append("Page ").append(i + 1).append(": same\n\n");
                continue;
            }
            changed++;
            out.append("Page ").append(i + 1).append(": different\n");
            List<String> aLines = lines(a);
            List<String> bLines = lines(b);
            if (aLines.size() <= 600 && bLines.size() <= 600) {
                List<String> diff = diffLines(aLines, bLines);
                for (String line : diff) {
                    out.append(line).append("\n");
                }
            } else {
                out.append("- A has ").append(aLines.size()).append(" lines\n");
                out.append("+ B has ").append(bLines.size()).append(" lines\n");
            }
            out.append("\n");
        }
        out.append(changed == 0 ? "No page text differences were found.\n"
                : changed + (changed == 1 ? " page differs.\n" : " pages differ.\n"));
        return out.toString();
    }

    private static List<String> lines(String text) {
        List<String> out = new ArrayList<String>();
        if (text == null) {
            return out;
        }
        for (String line : text.split("\n", -1)) {
            out.add(line.trim());
        }
        while (!out.isEmpty() && out.get(out.size() - 1).length() == 0) {
            out.remove(out.size() - 1);
        }
        return out;
    }

    private static List<String> diffLines(List<String> a, List<String> b) {
        int n = a.size();
        int m = b.size();
        int[][] lcs = new int[n + 1][m + 1];
        for (int i = n - 1; i >= 0; i--) {
            for (int j = m - 1; j >= 0; j--) {
                if (a.get(i).equals(b.get(j))) {
                    lcs[i][j] = lcs[i + 1][j + 1] + 1;
                } else {
                    lcs[i][j] = Math.max(lcs[i + 1][j], lcs[i][j + 1]);
                }
            }
        }
        List<String> out = new ArrayList<String>();
        int i = 0;
        int j = 0;
        while (i < n && j < m) {
            if (a.get(i).equals(b.get(j))) {
                out.add("  " + a.get(i));
                i++;
                j++;
            } else if (lcs[i + 1][j] >= lcs[i][j + 1]) {
                out.add("- " + a.get(i));
                i++;
            } else {
                out.add("+ " + b.get(j));
                j++;
            }
        }
        while (i < n) {
            out.add("- " + a.get(i));
            i++;
        }
        while (j < m) {
            out.add("+ " + b.get(j));
            j++;
        }
        return out;
    }

    // ---------------------------------------------------------------- summary

    private static final Set<String> STOP = new HashSet<String>(Arrays.asList(
            "the", "a", "an", "and", "or", "but", "if", "then", "so", "of", "to", "in",
            "on", "at", "by", "for", "with", "from", "as", "is", "are", "was", "were", "be",
            "been", "being", "it", "its", "this", "that", "these", "those", "there", "here",
            "we", "you", "they", "he", "she", "i", "me", "my", "our", "your", "their", "his",
            "her", "not", "no", "do", "does", "did", "has", "have", "had", "will", "would",
            "can", "could", "should", "may", "might", "must", "than", "also", "into", "about",
            "which", "who", "whom", "what", "when", "where", "why", "how", "all", "any",
            "each", "more", "most", "some", "such", "only", "very", "just", "one", "two"));

    /** Extractive summary: picks the sentences with the most repeated useful words. */
    static String summary(List<String> pages, int maxSentences) {
        String text = join(pages).replace('\n', ' ').replaceAll("\\s+", " ").trim();
        if (text.length() == 0) {
            return "";
        }
        List<String> sentences = new ArrayList<String>();
        StringBuilder current = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            current.append(c);
            boolean end = c == '.' || c == '!' || c == '?';
            if (end && (i + 1 >= text.length() || Character.isWhitespace(text.charAt(i + 1)))) {
                String sentence = current.toString().trim();
                if (sentence.length() >= 20 && sentence.length() <= 600) {
                    sentences.add(sentence);
                }
                current.setLength(0);
            }
            if (current.length() > 800) {
                current.setLength(0);
            }
        }
        if (sentences.size() <= maxSentences) {
            StringBuilder out = new StringBuilder();
            for (String sentence : sentences) {
                out.append("- ").append(sentence).append("\n");
            }
            if (out.length() == 0) {
                out.append(text.substring(0, Math.min(text.length(), 700)));
            }
            return out.toString().trim();
        }
        Map<String, Integer> freq = new HashMap<String, Integer>();
        for (String word : words(text)) {
            if (STOP.contains(word) || word.length() < 3) {
                continue;
            }
            Integer count = freq.get(word);
            freq.put(word, count == null ? 1 : count + 1);
        }
        final List<String> candidates = sentences;
        final Map<String, Integer> counts = freq;
        final Map<String, Double> scores = new HashMap<String, Double>();
        for (String sentence : candidates) {
            double score = 0;
            int useful = 0;
            for (String word : words(sentence)) {
                if (STOP.contains(word) || word.length() < 3) {
                    continue;
                }
                Integer count = counts.get(word);
                if (count != null) {
                    score += count;
                }
                useful++;
            }
            scores.put(sentence, useful == 0 ? 0 : score / Math.sqrt(useful + 4));
        }
        List<String> ranked = new ArrayList<String>(candidates);
        Collections.sort(ranked, new Comparator<String>() {
            @Override
            public int compare(String left, String right) {
                double a = scores.get(left) == null ? 0 : scores.get(left);
                double b = scores.get(right) == null ? 0 : scores.get(right);
                if (a == b) {
                    return candidates.indexOf(left) - candidates.indexOf(right);
                }
                return a > b ? -1 : 1;
            }
        });
        Set<String> picked = new HashSet<String>();
        for (int i = 0; i < ranked.size() && picked.size() < maxSentences; i++) {
            picked.add(ranked.get(i));
        }
        StringBuilder out = new StringBuilder();
        for (String sentence : candidates) {
            if (picked.contains(sentence)) {
                out.append("- ").append(sentence).append("\n");
            }
        }
        return out.toString().trim();
    }

    private static List<String> words(String text) {
        List<String> out = new ArrayList<String>();
        StringBuilder word = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isLetterOrDigit(c)) {
                word.append(Character.toLowerCase(c));
            } else if (word.length() > 0) {
                out.add(word.toString());
                word.setLength(0);
            }
        }
        if (word.length() > 0) {
            out.add(word.toString());
        }
        return out;
    }

    // ---------------------------------------------------------------- metadata

    /** Adds a title and producer to a rebuilt PDF, used by the archive copy. */
    static byte[] withMetadata(byte[] pdf, String title, String producer) {
        try {
            PDDocument doc = PDDocument.load(pdf);
            try {
                PDDocumentInformation info = doc.getDocumentInformation();
                if (title != null && title.length() > 0) {
                    info.setTitle(title);
                }
                info.setProducer(producer);
                info.setCreator("EverythingMoe");
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                doc.save(out);
                return out.toByteArray();
            } finally {
                close(doc);
            }
        } catch (Throwable e) {
            return pdf;
        }
    }

    static void close(PDDocument doc) {
        if (doc != null) {
            try {
                doc.close();
            } catch (Throwable e) {
                doc = null;
            }
        }
    }
}
