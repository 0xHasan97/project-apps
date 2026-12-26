package com.everythingmoe.app;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Builds Word, PowerPoint and Excel files from plain text that came out of a PDF. A small
 * blank package from Office.create supplies the structure (themes, layouts, content
 * types), and only the document, slide or sheet parts are replaced.
 */
final class OfficeFromText {

    private OfficeFromText() {
    }

    static byte[] docx(String title, List<String> lines) throws Exception {
        byte[] base = Office.create("docx", title);
        StringBuilder body = new StringBuilder();
        String heading = title == null || title.trim().length() == 0 ? "Document" : title.trim();
        body.append("<w:p><w:r><w:rPr><w:b/></w:rPr><w:t xml:space=\"preserve\">")
                .append(xml(heading)).append("</w:t></w:r></w:p>");
        body.append("<w:p><w:r><w:t xml:space=\"preserve\"></w:t></w:r></w:p>");
        if (lines != null) {
            for (String line : lines) {
                String text = line == null ? "" : line;
                body.append("<w:p><w:r><w:t xml:space=\"preserve\">")
                        .append(xml(text)).append("</w:t></w:r></w:p>");
            }
        }
        String document = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\">"
                + "<w:body>" + body
                + "<w:sectPr><w:pgSz w:w=\"11906\" w:h=\"16838\"/></w:sectPr>"
                + "</w:body></w:document>";
        Map<String, String> replace = new LinkedHashMap<String, String>();
        replace.put("word/document.xml", document);
        return rewrite(base, replace);
    }

    static byte[] xlsx(String title, List<List<String>> rows) throws Exception {
        byte[] base = Office.create("xlsx", title);
        StringBuilder sheet = new StringBuilder();
        int rowNumber = 0;
        for (List<String> row : rows) {
            rowNumber++;
            sheet.append("<row r=\"").append(rowNumber).append("\">");
            for (int c = 0; c < row.size() && c < 16384; c++) {
                String cell = row.get(c) == null ? "" : row.get(c);
                sheet.append("<c r=\"").append(column(c)).append(rowNumber)
                        .append("\" t=\"inlineStr\"><is><t xml:space=\"preserve\">")
                        .append(xml(cell)).append("</t></is></c>");
            }
            sheet.append("</row>");
            if (rowNumber >= 100000) {
                break;
            }
        }
        if (rowNumber == 0) {
            sheet.append("<row r=\"1\"><c r=\"A1\" t=\"inlineStr\"><is><t xml:space=\"preserve\">")
                    .append(xml(title == null ? "" : title)).append("</t></is></c></row>");
        }
        String worksheet = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">"
                + "<sheetData>" + sheet + "</sheetData></worksheet>";
        Map<String, String> replace = new LinkedHashMap<String, String>();
        replace.put("xl/worksheets/sheet1.xml", worksheet);
        return rewrite(base, replace);
    }

    static byte[] pptx(String title, List<String> slides) throws Exception {
        String heading = title == null || title.trim().length() == 0 ? "Presentation"
                : title.trim();
        byte[] base = Office.create("pptx", heading);
        List<String> texts = new ArrayList<String>();
        if (slides != null) {
            for (String slide : slides) {
                if (slide != null && slide.trim().length() > 0) {
                    texts.add(slide.trim());
                }
            }
        }
        if (texts.isEmpty()) {
            texts.add(heading);
        }
        int count = Math.min(texts.size(), 500);
        String spine = "<p:nvGrpSpPr><p:cNvPr id=\"1\" name=\"\"/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>"
                + "<p:grpSpPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"0\" cy=\"0\"/>"
                + "<a:chOff x=\"0\" y=\"0\"/><a:chExt cx=\"0\" cy=\"0\"/></a:xfrm></p:grpSpPr>";
        StringBuilder ids = new StringBuilder();
        StringBuilder rels = new StringBuilder();
        rels.append("<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideMaster\" Target=\"slideMasters/slideMaster1.xml\"/>");
        Map<String, String> add = new LinkedHashMap<String, String>();
        String contentTypes;
        Map<String, String> replace = new LinkedHashMap<String, String>();
        StringBuilder overrides = new StringBuilder();
        for (int i = 0; i < count; i++) {
            int number = i + 1;
            String relId = "rId" + (i + 2);
            ids.append("<p:sldId id=\"").append(255 + number).append("\" r:id=\"")
                    .append(relId).append("\"/>");
            rels.append("<Relationship Id=\"").append(relId)
                    .append("\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide\" Target=\"slides/slide")
                    .append(number).append(".xml\"/>");
            overrides.append("<Override PartName=\"/ppt/slides/slide").append(number)
                    .append(".xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.slide+xml\"/>");
            add.put("ppt/slides/slide" + number + ".xml", slideXml(spine, texts.get(i)));
            add.put("ppt/slides/_rels/slide" + number + ".xml.rels", slideRels());
        }
        String presentation = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<p:presentation xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\" xmlns:p=\"http://schemas.openxmlformats.org/presentationml/2006/main\">"
                + "<p:sldMasterIdLst><p:sldMasterId id=\"2147483648\" r:id=\"rId1\"/></p:sldMasterIdLst>"
                + "<p:sldIdLst>" + ids + "</p:sldIdLst>"
                + "<p:sldSz cx=\"9144000\" cy=\"6858000\"/>"
                + "<p:notesSz cx=\"6858000\" cy=\"9144000\"/></p:presentation>";
        String presentationRels = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                + rels + "</Relationships>";
        replace.put("ppt/presentation.xml", presentation);
        replace.put("ppt/_rels/presentation.xml.rels", presentationRels);
        byte[] withSlides = rewrite(base, replace, add, overrides.toString());
        return withSlides;
    }

    private static String slideXml(String spine, String text) {
        String[] lines = text.split("\n", -1);
        String title = lines.length > 0 && lines[0].trim().length() > 0 ? lines[0].trim()
                : "Slide";
        StringBuilder body = new StringBuilder();
        for (int i = 1; i < lines.length; i++) {
            body.append("<a:p><a:r><a:rPr lang=\"en-US\" sz=\"1800\" dirty=\"0\"/><a:t>")
                    .append(xml(lines[i])).append("</a:t></a:r></a:p>");
        }
        if (body.length() == 0) {
            body.append("<a:p><a:r><a:rPr lang=\"en-US\" sz=\"1800\" dirty=\"0\"/><a:t></a:t></a:r></a:p>");
        }
        return "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<p:sld xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\" xmlns:p=\"http://schemas.openxmlformats.org/presentationml/2006/main\">"
                + "<p:cSld><p:spTree>" + spine
                + "<p:sp><p:nvSpPr><p:cNvPr id=\"2\" name=\"Title\"/><p:cNvSpPr><a:spLocks noGrp=\"1\"/></p:cNvSpPr><p:nvPr><p:ph type=\"title\"/></p:nvPr></p:nvSpPr>"
                + "<p:spPr><a:xfrm><a:off x=\"457200\" y=\"274638\"/><a:ext cx=\"8229600\" cy=\"1143000\"/></a:xfrm><a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></p:spPr>"
                + "<p:txBody><a:bodyPr anchor=\"ctr\"/><a:lstStyle/><a:p><a:r><a:rPr lang=\"en-US\" sz=\"3200\" dirty=\"0\"/><a:t>"
                + xml(title) + "</a:t></a:r></a:p></p:txBody></p:sp>"
                + "<p:sp><p:nvSpPr><p:cNvPr id=\"3\" name=\"Content\"/><p:cNvSpPr><a:spLocks noGrp=\"1\"/></p:cNvSpPr><p:nvPr><p:ph idx=\"1\"/></p:nvPr></p:nvSpPr>"
                + "<p:spPr><a:xfrm><a:off x=\"457200\" y=\"1600200\"/><a:ext cx=\"8229600\" cy=\"4525963\"/></a:xfrm><a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></p:spPr>"
                + "<p:txBody><a:bodyPr anchor=\"t\"/><a:lstStyle/>" + body + "</p:txBody></p:sp>"
                + "</p:spTree></p:cSld><p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr></p:sld>";
    }

    private static String slideRels() {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout\" Target=\"../slideLayouts/slideLayout1.xml\"/>"
                + "</Relationships>";
    }

    private static byte[] rewrite(byte[] base, Map<String, String> replace) throws Exception {
        return rewrite(base, replace, null, null);
    }

    private static byte[] rewrite(byte[] base, Map<String, String> replace,
                                  Map<String, String> add, String extraOverrides)
            throws Exception {
        Map<String, byte[]> parts = readZip(base);
        for (Map.Entry<String, String> entry : replace.entrySet()) {
            parts.put(entry.getKey(), entry.getValue().getBytes("UTF-8"));
        }
        if (add != null) {
            for (Map.Entry<String, String> entry : add.entrySet()) {
                parts.put(entry.getKey(), entry.getValue().getBytes("UTF-8"));
            }
        }
        if (extraOverrides != null && extraOverrides.length() > 0) {
            byte[] types = parts.get("[Content_Types].xml");
            if (types != null) {
                String xml = new String(types, "UTF-8");
                int at = xml.lastIndexOf("</Types>");
                if (at >= 0) {
                    xml = xml.substring(0, at) + extraOverrides + xml.substring(at);
                    parts.put("[Content_Types].xml", xml.getBytes("UTF-8"));
                }
            }
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ZipOutputStream out = new ZipOutputStream(bytes);
        try {
            for (Map.Entry<String, byte[]> entry : parts.entrySet()) {
                ZipEntry zipEntry = new ZipEntry(entry.getKey());
                zipEntry.setTime(1700000000000L);
                out.putNextEntry(zipEntry);
                out.write(entry.getValue());
                out.closeEntry();
            }
        } finally {
            out.close();
        }
        return bytes.toByteArray();
    }

    private static Map<String, byte[]> readZip(byte[] data) throws IOException {
        Map<String, byte[]> parts = new LinkedHashMap<String, byte[]>();
        ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(data));
        try {
            ZipEntry entry;
            while ((entry = in.getNextEntry()) != null) {
                if (entry.isDirectory()) {
                    continue;
                }
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                int read;
                while ((read = in.read(buffer)) > 0) {
                    bytes.write(buffer, 0, read);
                }
                parts.put(entry.getName(), bytes.toByteArray());
            }
        } finally {
            in.close();
        }
        return parts;
    }

    private static String column(int index) {
        StringBuilder out = new StringBuilder();
        int at = index;
        while (at >= 0) {
            out.insert(0, (char) ('A' + (at % 26)));
            at = at / 26 - 1;
        }
        return out.toString();
    }

    static String xml(String raw) {
        String text = raw == null ? "" : raw;
        StringBuilder out = new StringBuilder(text.length() + 16);
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '&') {
                out.append("&amp;");
            } else if (c == '<') {
                out.append("&lt;");
            } else if (c == '>') {
                out.append("&gt;");
            } else if (c == '"') {
                out.append("&quot;");
            } else if (c == '\'') {
                out.append("&apos;");
            } else if (c < 0x20 && c != '\t' && c != '\n' && c != '\r') {
                out.append(' ');
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    /** Plain text split into Excel rows; columns are separated by runs of two spaces or tabs. */
    static List<List<String>> rowsFromText(List<String> pages) {
        List<List<String>> rows = new ArrayList<List<String>>();
        if (pages == null) {
            return rows;
        }
        for (String page : pages) {
            if (page == null) {
                continue;
            }
            String[] lines = page.split("\r?\n");
            for (String line : lines) {
                if (line.trim().length() == 0) {
                    continue;
                }
                String[] cells = line.trim().split("\\t| {2,}");
                List<String> row = new ArrayList<String>();
                for (String cell : cells) {
                    row.add(cell.trim());
                }
                rows.add(row);
            }
        }
        return rows;
    }

    /** Two-column rows for the table view in Excel: every line stays in one cell. */
    static List<List<String>> singleColumnRows(List<String> pages) {
        List<List<String>> rows = new ArrayList<List<String>>();
        if (pages == null) {
            return rows;
        }
        for (String page : pages) {
            if (page == null) {
                continue;
            }
            String[] lines = page.split("\r?\n");
            for (String line : lines) {
                if (line.trim().length() > 0) {
                    List<String> row = new ArrayList<String>();
                    row.add(line.trim());
                    rows.add(row);
                }
            }
        }
        return rows;
    }

    static String formatStamp(int number) {
        return String.format(Locale.US, "%02d", number);
    }
}
