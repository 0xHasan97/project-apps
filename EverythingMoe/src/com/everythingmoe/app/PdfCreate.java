package com.everythingmoe.app;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Writes a small new PDF with one A4 page and a heading, so the reader can open it in the
 * app (and in any other PDF reader) and start marking it. The file is plain PDF 1.4 with
 * the built-in Helvetica font, so it needs no library and no embedded font file.
 */
final class PdfCreate {

    private PdfCreate() {
    }

    static byte[] create(String title) throws IOException {
        String safe = title == null || title.trim().length() == 0 ? "Untitled" : title.trim();
        String content = "BT\n/F1 24 Tf\n72 760 Td\n(" + escape(safe) + ") Tj\nET\n"
                + "BT\n/F1 11 Tf\n72 736 Td\n(EverythingMoe) Tj\nET\n";
        int streamLength = content.getBytes("US-ASCII").length;

        List<String> objects = new ArrayList<String>();
        objects.add("<< /Type /Catalog /Pages 2 0 R >>");
        objects.add("<< /Type /Pages /Kids [3 0 R] /Count 1 >>");
        objects.add("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] "
                + "/Resources << /Font << /F1 4 0 R >> >> /Contents 5 0 R >>");
        objects.add("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>");
        objects.add("<< /Length " + streamLength + " >>\nstream\n" + content + "endstream");

        StringBuilder pdf = new StringBuilder();
        pdf.append("%PDF-1.4\n");
        List<Integer> offsets = new ArrayList<Integer>();
        for (int i = 0; i < objects.size(); i++) {
            offsets.add(pdf.length());
            pdf.append(i + 1).append(" 0 obj\n").append(objects.get(i)).append("\nendobj\n");
        }
        int xref = pdf.length();
        pdf.append("xref\n0 ").append(objects.size() + 1).append('\n');
        pdf.append("0000000000 65535 f \n");
        for (Integer offset : offsets) {
            pdf.append(String.format(Locale.US, "%010d 00000 n \n", offset));
        }
        pdf.append("trailer\n<< /Size ").append(objects.size() + 1)
                .append(" /Root 1 0 R >>\nstartxref\n").append(xref).append("\n%%EOF\n");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(pdf.toString().getBytes("US-ASCII"));
        return out.toByteArray();
    }

    /** Standard PDF string escaping; characters outside ASCII become '?'. */
    private static String escape(String text) {
        StringBuilder out = new StringBuilder(text.length() + 8);
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\\' || c == '(' || c == ')') {
                out.append('\\').append(c);
            } else if (c == '\r' || c == '\n') {
                out.append(' ');
            } else if (c >= 32 && c < 127) {
                out.append(c);
            } else {
                out.append('?');
            }
        }
        return out.toString();
    }
}
