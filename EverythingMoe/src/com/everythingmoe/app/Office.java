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

    static final int STYLE_BOLD = 1;
    static final int STYLE_ITALIC = 2;
    static final int STYLE_UNDERLINE = 4;
    static final int STYLE_HEADING = 8;

    static final class Block {
        String text = "";
        int style;
        int slide;
        boolean title;
    }

    static final class SheetData {
        String name = "";
        final List<List<String>> rows = new ArrayList<List<String>>();
    }

    static final class Doc {
        String kind = "";
        String text = "";
        boolean editable;
        String note = "";
        /** Line indexes of the text above that carry a yellow highlight in the file. */
        final TreeSet<Integer> marks = new TreeSet<Integer>();
        /** Rich paragraph data for Word and PowerPoint, and cell data for Excel. */
        final List<Block> blocks = new ArrayList<Block>();
        final List<SheetData> sheets = new ArrayList<SheetData>();
    }

    private Office() {
    }

    static boolean handles(String ext) {
        return ext.equals("docx") || ext.equals("xlsx") || ext.equals("pptx");
    }

    // ------------------------------------------------------------------ create

    /**
     * Builds a small, valid new package for the given kind with the title as its first
     * line, so a document created in the app opens in it and in the usual desktop apps.
     */
    static byte[] create(String ext, String title) throws Exception {
        String safe = title == null || title.trim().length() == 0 ? "Untitled" : title.trim();
        if (ext.equals("docx")) {
            return createDocx(safe);
        }
        if (ext.equals("pptx")) {
            return createPptx(safe);
        }
        return createXlsx(safe);
    }

    private static byte[] createDocx(String title) throws Exception {
        Map<String, String> parts = new java.util.LinkedHashMap<String, String>();
        parts.put("[Content_Types].xml",
                "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                        + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
                        + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
                        + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
                        + "<Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/>"
                        + "</Types>");
        parts.put("_rels/.rels",
                "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                        + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                        + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/>"
                        + "</Relationships>");
        parts.put("word/document.xml",
                "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                        + "<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"><w:body>"
                        + "<w:p><w:r><w:rPr><w:b/></w:rPr><w:t xml:space=\"preserve\">" + escape(title) + "</w:t></w:r></w:p>"
                        + "<w:p><w:r><w:t xml:space=\"preserve\"></w:t></w:r></w:p>"
                        + "<w:sectPr><w:pgSz w:w=\"12240\" w:h=\"15840\"/></w:sectPr>"
                        + "</w:body></w:document>");
        return zipOf(parts);
    }

    private static byte[] createXlsx(String title) throws Exception {
        Map<String, String> parts = new java.util.LinkedHashMap<String, String>();
        parts.put("[Content_Types].xml",
                "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                        + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
                        + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
                        + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
                        + "<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>"
                        + "<Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>"
                        + "</Types>");
        parts.put("_rels/.rels",
                "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                        + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                        + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/>"
                        + "</Relationships>");
        parts.put("xl/workbook.xml",
                "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                        + "<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">"
                        + "<sheets><sheet name=\"Sheet1\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>");
        parts.put("xl/_rels/workbook.xml.rels",
                "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                        + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                        + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet1.xml\"/>"
                        + "</Relationships>");
        parts.put("xl/worksheets/sheet1.xml",
                "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                        + "<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData>"
                        + "<row r=\"1\"><c r=\"A1\" t=\"inlineStr\"><is><t xml:space=\"preserve\">" + escape(title) + "</t></is></c></row>"
                        + "<row r=\"2\"><c r=\"A2\" t=\"inlineStr\"><is><t xml:space=\"preserve\"></t></is></c></row>"
                        + "</sheetData></worksheet>");
        return zipOf(parts);
    }

    private static byte[] createPptx(String title) throws Exception {
        String spine = "<p:nvGrpSpPr><p:cNvPr id=\"1\" name=\"\"/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>"
                + "<p:grpSpPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"0\" cy=\"0\"/><a:chOff x=\"0\" y=\"0\"/><a:chExt cx=\"0\" cy=\"0\"/></a:xfrm></p:grpSpPr>";
        Map<String, String> parts = new java.util.LinkedHashMap<String, String>();
        parts.put("[Content_Types].xml",
                "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                        + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
                        + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
                        + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
                        + "<Override PartName=\"/ppt/presentation.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml\"/>"
                        + "<Override PartName=\"/ppt/slideMasters/slideMaster1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.slideMaster+xml\"/>"
                        + "<Override PartName=\"/ppt/slideLayouts/slideLayout1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.slideLayout+xml\"/>"
                        + "<Override PartName=\"/ppt/slides/slide1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.slide+xml\"/>"
                        + "<Override PartName=\"/ppt/theme/theme1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.theme+xml\"/>"
                        + "</Types>");
        parts.put("_rels/.rels",
                "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                        + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                        + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"ppt/presentation.xml\"/>"
                        + "</Relationships>");
        parts.put("ppt/presentation.xml",
                "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                        + "<p:presentation xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\" xmlns:p=\"http://schemas.openxmlformats.org/presentationml/2006/main\">"
                        + "<p:sldMasterIdLst><p:sldMasterId id=\"2147483648\" r:id=\"rId1\"/></p:sldMasterIdLst>"
                        + "<p:sldIdLst><p:sldId id=\"256\" r:id=\"rId2\"/></p:sldIdLst>"
                        + "<p:sldSz cx=\"9144000\" cy=\"6858000\"/>"
                        + "<p:notesSz cx=\"6858000\" cy=\"9144000\"/>"
                        + "</p:presentation>");
        parts.put("ppt/_rels/presentation.xml.rels",
                "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                        + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                        + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideMaster\" Target=\"slideMasters/slideMaster1.xml\"/>"
                        + "<Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide\" Target=\"slides/slide1.xml\"/>"
                        + "</Relationships>");
        parts.put("ppt/slides/slide1.xml",
                "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                        + "<p:sld xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\" xmlns:p=\"http://schemas.openxmlformats.org/presentationml/2006/main\">"
                        + "<p:cSld><p:spTree>" + spine
                        + "<p:sp><p:nvSpPr><p:cNvPr id=\"2\" name=\"Title\"/><p:cNvSpPr><a:spLocks noGrp=\"1\"/></p:cNvSpPr><p:nvPr><p:ph type=\"title\"/></p:nvPr></p:nvSpPr>"
                        + "<p:spPr><a:xfrm><a:off x=\"457200\" y=\"274638\"/><a:ext cx=\"8229600\" cy=\"1143000\"/></a:xfrm><a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></p:spPr>"
                        + "<p:txBody><a:bodyPr anchor=\"ctr\"/><a:lstStyle/><a:p><a:r><a:rPr lang=\"en-US\" dirty=\"0\"/><a:t>" + escape(title) + "</a:t></a:r></a:p></p:txBody></p:sp>"
                        + "</p:spTree></p:cSld><p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr></p:sld>");
        parts.put("ppt/slides/_rels/slide1.xml.rels",
                "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                        + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                        + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout\" Target=\"../slideLayouts/slideLayout1.xml\"/>"
                        + "</Relationships>");
        parts.put("ppt/slideLayouts/slideLayout1.xml",
                "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                        + "<p:sldLayout xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\" xmlns:p=\"http://schemas.openxmlformats.org/presentationml/2006/main\" type=\"title\" preserve=\"1\">"
                        + "<p:cSld name=\"Title\"><p:spTree>" + spine + "</p:spTree></p:cSld>"
                        + "<p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr></p:sldLayout>");
        parts.put("ppt/slideLayouts/_rels/slideLayout1.xml.rels",
                "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                        + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                        + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideMaster\" Target=\"../slideMasters/slideMaster1.xml\"/>"
                        + "</Relationships>");
        parts.put("ppt/slideMasters/slideMaster1.xml",
                "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                        + "<p:sldMaster xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\" xmlns:p=\"http://schemas.openxmlformats.org/presentationml/2006/main\">"
                        + "<p:cSld><p:spTree>" + spine + "</p:spTree></p:cSld>"
                        + "<p:clrMap bg1=\"lt1\" tx1=\"dk1\" bg2=\"lt2\" tx2=\"dk2\" accent1=\"accent1\" accent2=\"accent2\" accent3=\"accent3\" accent4=\"accent4\" accent5=\"accent5\" accent6=\"accent6\" hlink=\"hlink\" folHlink=\"folHlink\"/>"
                        + "<p:sldLayoutIdLst><p:sldLayoutId id=\"2147483649\" r:id=\"rId1\"/></p:sldLayoutIdLst>"
                        + "<p:txStyles><p:titleStyle><a:lvl1pPr><a:defRPr sz=\"4400\"/></a:lvl1pPr></p:titleStyle><p:bodyStyle><a:lvl1pPr><a:defRPr sz=\"3200\"/></a:lvl1pPr></p:bodyStyle><p:otherStyle><a:lvl1pPr><a:defRPr sz=\"1800\"/></a:lvl1pPr></p:otherStyle></p:txStyles>"
                        + "</p:sldMaster>");
        parts.put("ppt/slideMasters/_rels/slideMaster1.xml.rels",
                "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                        + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                        + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout\" Target=\"../slideLayouts/slideLayout1.xml\"/>"
                        + "<Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/theme\" Target=\"../theme/theme1.xml\"/>"
                        + "</Relationships>");
        parts.put("ppt/theme/theme1.xml",
                "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                        + "<a:theme xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" name=\"Office\"><a:themeElements>"
                        + "<a:clrScheme name=\"Office\"><a:dk1><a:sysClr val=\"windowText\" lastClr=\"000000\"/></a:dk1><a:lt1><a:sysClr val=\"window\" lastClr=\"FFFFFF\"/></a:lt1><a:dk2><a:srgbClr val=\"44546A\"/></a:dk2><a:lt2><a:srgbClr val=\"E7E6E6\"/></a:lt2><a:accent1><a:srgbClr val=\"4472C4\"/></a:accent1><a:accent2><a:srgbClr val=\"ED7D31\"/></a:accent2><a:accent3><a:srgbClr val=\"A5A5A5\"/></a:accent3><a:accent4><a:srgbClr val=\"FFC000\"/></a:accent4><a:accent5><a:srgbClr val=\"5B9BD5\"/></a:accent5><a:accent6><a:srgbClr val=\"70AD47\"/></a:accent6><a:hlink><a:srgbClr val=\"0563C1\"/></a:hlink><a:folHlink><a:srgbClr val=\"954F72\"/></a:folHlink></a:clrScheme>"
                        + "<a:fontScheme name=\"Office\"><a:majorFont><a:latin typeface=\"Calibri Light\"/><a:ea typeface=\"\"/><a:cs typeface=\"\"/></a:majorFont><a:minorFont><a:latin typeface=\"Calibri\"/><a:ea typeface=\"\"/><a:cs typeface=\"\"/></a:minorFont></a:fontScheme>"
                        + "<a:fmtScheme name=\"Office\"><a:fillStyleLst><a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill><a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill><a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill></a:fillStyleLst>"
                        + "<a:lnStyleLst><a:ln w=\"6350\"><a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill></a:ln><a:ln w=\"12700\"><a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill></a:ln><a:ln w=\"19050\"><a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill></a:ln></a:lnStyleLst>"
                        + "<a:effectStyleLst><a:effectStyle><a:effectLst/></a:effectStyle><a:effectStyle><a:effectLst/></a:effectStyle><a:effectStyle><a:effectLst/></a:effectStyle></a:effectStyleLst>"
                        + "<a:bgFillStyleLst><a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill><a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill><a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill></a:bgFillStyleLst></a:fmtScheme>"
                        + "</a:themeElements></a:theme>");
        return zipOf(parts);
    }

    private static byte[] zipOf(Map<String, String> parts) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ZipOutputStream out = new ZipOutputStream(bytes);
        for (Map.Entry<String, String> part : parts.entrySet()) {
            ZipEntry entry = new ZipEntry(part.getKey());
            entry.setTime(1700000000000L);
            out.putNextEntry(entry);
            out.write(part.getValue().getBytes("UTF-8"));
            out.closeEntry();
        }
        out.close();
        return bytes.toByteArray();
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
        int line = 0;
        while (m.find()) {
            if (!first) {
                out.append('\n');
            }
            first = false;
            if (hasWordHighlight(m.group())) {
                doc.marks.add(line);
            }
            Block block = new Block();
            block.text = paragraphText(m.group(), DOCX_T);
            block.style = wordStyle(m.group());
            doc.blocks.add(block);
            out.append(block.text);
            line++;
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
        int newlines = 0;
        boolean firstSlide = true;
        for (Map.Entry<Integer, String> slide : slides.entrySet()) {
            if (!firstSlide) {
                out.append("\n\n");
                newlines += 2;
            }
            firstSlide = false;
            out.append(SLIDE_MARK).append(" Slide ").append(slide.getKey()).append(' ')
                    .append(SLIDE_MARK).append('\n');
            newlines++;
            Matcher m = SLIDE_P.matcher(slide.getValue());
            boolean first = true;
            while (m.find()) {
                if (!first) {
                    out.append('\n');
                    newlines++;
                }
                if (hasSlideHighlight(m.group())) {
                    doc.marks.add(newlines);
                }
                Block block = new Block();
                block.text = paragraphText(m.group(), SLIDE_T);
                block.style = slideStyle(m.group());
                block.slide = slide.getKey();
                block.title = first;
                doc.blocks.add(block);
                out.append(block.text);
                first = false;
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
        int newlines = 0;
        boolean firstSheet = true;
        XlsxStyles styles = xlsxStyles(source);
        for (String[] sheet : sheets) {
            if (!firstSheet) {
                out.append("\n\n");
                newlines += 2;
            }
            firstSheet = false;
            out.append(SHEET_PREFIX).append(sheet[0]).append(' ').append(SLIDE_MARK).append('\n');
            newlines++;
            SheetData sd = new SheetData();
            sd.name = sheet[0];
            String xml = readEntry(source, sheet[1]);
            if (xml == null) {
                doc.sheets.add(sd);
                continue;
            }
            Matcher row = ROW.matcher(xml);
            boolean firstRow = true;
            while (row.find()) {
                if (!firstRow) {
                    out.append('\n');
                    newlines++;
                }
                firstRow = false;
                if (rowIsYellow(row.group(), styles)) {
                    doc.marks.add(newlines);
                }
                List<String> cells = rowValues(row.group(), shared);
                sd.rows.add(new ArrayList<String>(cells));
                for (int i = 0; i < cells.size(); i++) {
                    if (i > 0) {
                        out.append('\t');
                    }
                    out.append(cells.get(i).replace('\t', ' ').replace('\n', ' '));
                }
            }
            doc.sheets.add(sd);
        }
        doc.text = out.toString();
        doc.note = "Excel workbook  \u00b7  editable  \u00b7  grid, sheet tabs and cell edits";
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

    /** Rewrites the document text and highlighted lines in place; returns a temp file. */
    static File save(File source, String ext, String edited) throws Exception {
        return save(source, ext, edited, null);
    }

    /**
     * Saves the edited text and writes the marked lines into the file as native
     * highlights (Word w:highlight, PowerPoint a:highlight, Excel yellow cell fill), so
     * the marks travel with the document and show in other apps too.
     */
    static File save(File source, String ext, String edited, TreeSet<Integer> marks)
            throws Exception {
        if (ext.equals("docx")) {
            return saveDocx(source, edited, marks);
        }
        if (ext.equals("pptx")) {
            return savePptx(source, edited, marks);
        }
        return saveXlsx(source, edited, marks);
    }

    /** Saves text and per-line style masks (-1 keeps the file's own formatting). */
    static File saveStyled(File source, String ext, String edited, TreeSet<Integer> marks,
                           int[] styles) throws Exception {
        if (ext.equals("docx")) {
            return saveDocx(source, edited, marks, styles);
        }
        if (ext.equals("pptx")) {
            return savePptx(source, edited, marks, styles);
        }
        return saveXlsx(source, edited, marks);
    }

    private static File saveDocx(File source, String edited, TreeSet<Integer> marks)
            throws Exception {
        return saveDocx(source, edited, marks, null);
    }

    private static File saveDocx(File source, String edited, TreeSet<Integer> marks,
                                 int[] styles) throws Exception {
        String xml = readEntry(source, "word/document.xml");
        if (xml == null) {
            throw new IOException("This Word file has no document body");
        }
        TreeSet<Integer> wanted = marks == null ? new TreeSet<Integer>() : marks;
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
                boolean highlight = wanted.contains(index);
                int style = styles != null && index < styles.length ? styles[index] : -1;
                boolean keepStyle = style < 0 || wordStyle(block) == style;
                if (index < original.size() && original.get(index).equals(line) && keepStyle) {
                    boolean had = hasWordHighlight(block);
                    if (highlight == had) {
                        out.append(block);
                    } else {
                        out.append(highlight ? highlightWordParagraph(block)
                                : unhighlightWordParagraph(block));
                    }
                } else {
                    out.append(rebuildWordParagraph(block, line, highlight, style));
                }
            }
            last = walk.end();
            index++;
        }
        out.append(xml, last, xml.length());
        String resultXml = out.toString();
        if (lines.size() > original.size() && original.size() > 0) {
            StringBuilder extra = new StringBuilder();
            String lastBlock = lastWordBlock(xml);
            for (int i = original.size(); i < lines.size(); i++) {
                int style = styles != null && i < styles.length ? styles[i] : -1;
                extra.append(rebuildWordParagraph(lastBlock, lines.get(i), wanted.contains(i), style));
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

    private static boolean hasWordHighlight(String block) {
        return block.contains("<w:highlight");
    }

    /** Adds <w:highlight w:val="yellow"/> to a run's properties in schema order. */
    private static String addWordHighlight(String rPr) {
        String tag = "<w:highlight w:val=\"yellow\"/>";
        if (rPr == null || rPr.length() == 0) {
            return "<w:rPr>" + tag + "</w:rPr>";
        }
        if (rPr.contains("<w:highlight")) {
            return rPr;
        }
        if (rPr.matches("(?s)<w:rPr\\s*/>")) {
            return "<w:rPr>" + tag + "</w:rPr>";
        }
        int close = rPr.lastIndexOf("</w:rPr>");
        int head = rPr.indexOf('>');
        if (close < 0 || head < 0) {
            return rPr;
        }
        String inner = rPr.substring(head + 1, close);
        String[] after = {"<w:u ", "<w:u>", "<w:effect", "<w:bdr", "<w:shd", "<w:fitText",
                "<w:vertAlign", "<w:rtl", "<w:cs", "<w:em", "<w:lang", "<w:eastAsianLayout",
                "<w:specVanish", "<w:oMath"};
        int at = -1;
        for (String marker : after) {
            int found = inner.indexOf(marker);
            if (found >= 0 && (at < 0 || found < at)) {
                at = found;
            }
        }
        if (at >= 0) {
            return rPr.substring(0, head + 1 + at) + tag + rPr.substring(head + 1 + at);
        }
        return rPr.substring(0, close) + tag + rPr.substring(close);
    }

    /** Puts a yellow highlight on every run of a paragraph, keeping all other formatting. */
    private static String highlightWordParagraph(String block) {
        Matcher run = Pattern.compile("(?s)<w:r(\\s[^>]*)?>(.*?)</w:r>").matcher(block);
        StringBuffer out = new StringBuffer();
        while (run.find()) {
            String whole = run.group();
            int gt = whole.indexOf('>');
            String open = whole.substring(0, gt + 1);
            String inner = whole.substring(gt + 1, whole.length() - "</w:r>".length());
            Matcher r = Pattern.compile("(?s)<w:rPr(?:\\s[^>]*)?/>|<w:rPr(?:\\s[^>]*)?>.*?</w:rPr>")
                    .matcher(inner);
            String replaced;
            if (r.find()) {
                String rPr = r.group();
                replaced = open + inner.substring(0, r.start()) + addWordHighlight(rPr)
                        + inner.substring(r.end()) + "</w:r>";
            } else {
                replaced = open + "<w:rPr><w:highlight w:val=\"yellow\"/></w:rPr>"
                        + inner + "</w:r>";
            }
            run.appendReplacement(out, Matcher.quoteReplacement(replaced));
        }
        run.appendTail(out);
        return out.toString();
    }

    private static String unhighlightWordParagraph(String block) {
        return block.replaceAll("<w:highlight\\b[^>]*/>", "");
    }

    private static String rebuildWordParagraph(String block, String text, boolean highlight,
                                               int style) {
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
        if (style >= 0) {
            if ((style & STYLE_HEADING) != 0) {
                if (pPr.length() == 0) {
                    pPr = "<w:pPr><w:pStyle w:val=\"Heading1\"/></w:pPr>";
                } else if (!pPr.contains("<w:pStyle")) {
                    pPr = pPr.replaceFirst("<w:pPr[^>]*>", "$0<w:pStyle w:val=\"Heading1\"/>");
                }
            } else if (pPr.contains("Heading") || pPr.contains("Title")) {
                pPr = "";
            }
            rPr = rPr.replaceAll("<w:b\\b[^>]*/>", "").replaceAll("<w:i\\b[^>]*/>", "")
                    .replaceAll("<w:u\\b[^>]*/>", "");
            String props = "";
            if ((style & STYLE_BOLD) != 0) {
                props += "<w:b/>";
            }
            if ((style & STYLE_ITALIC) != 0) {
                props += "<w:i/>";
            }
            if ((style & STYLE_UNDERLINE) != 0) {
                props += "<w:u w:val=\"single\"/>";
            }
            if ((style & STYLE_HEADING) != 0) {
                props += "<w:sz w:val=\"32\"/>";
            }
            if (props.length() > 0) {
                if (rPr.length() == 0) {
                    rPr = "<w:rPr>" + props + "</w:rPr>";
                } else if (rPr.endsWith("/>")) {
                    rPr = rPr.substring(0, rPr.length() - 2) + ">" + props + "</w:rPr>";
                } else if (rPr.contains("</w:rPr>")) {
                    rPr = rPr.replace("</w:rPr>", props + "</w:rPr>");
                }
            }
        }
        if (highlight) {
            rPr = addWordHighlight(rPr);
        }
        if (text.length() == 0) {
            return open + pPr + "</w:p>";
        }
        return open + pPr + "<w:r>" + rPr + "<w:t xml:space=\"preserve\">"
                + escape(text) + "</w:t></w:r></w:p>";
    }

    private static File savePptx(File source, String edited, TreeSet<Integer> marks)
            throws Exception {
        return savePptx(source, edited, marks, null);
    }

    private static File savePptx(File source, String edited, TreeSet<Integer> marks,
                                 int[] styles) throws Exception {
        TreeSet<Integer> wanted = marks == null ? new TreeSet<Integer>() : marks;
        Map<Integer, List<String>> editedSlides = new HashMap<Integer, List<String>>();
        Map<Integer, List<Boolean>> wantedSlides = new HashMap<Integer, List<Boolean>>();
        Map<Integer, List<Integer>> styleSlides = new HashMap<Integer, List<Integer>>();
        int current = -1;
        List<String> rawLines = splitLines(edited);
        for (int lineNo = 0; lineNo < rawLines.size(); lineNo++) {
            String line = rawLines.get(lineNo);
            Integer header = slideHeader(line);
            if (header != null) {
                current = header;
                editedSlides.put(current, new ArrayList<String>());
                wantedSlides.put(current, new ArrayList<Boolean>());
                styleSlides.put(current, new ArrayList<Integer>());
            } else if (current >= 0) {
                editedSlides.get(current).add(line);
                wantedSlides.get(current).add(wanted.contains(lineNo));
                styleSlides.get(current).add(styles != null && lineNo < styles.length
                        ? styles[lineNo] : -1);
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
            List<Boolean> flags = wantedSlides.get(slide.getKey());
            List<Integer> lineStyles = styleSlides.get(slide.getKey());
            StringBuilder out = new StringBuilder();
            Matcher walk = SLIDE_P.matcher(xml);
            int last = 0;
            int index = 0;
            while (walk.find()) {
                out.append(xml, last, walk.start());
                String block = walk.group();
                if (index < lines.size()) {
                    String line = lines.get(index);
                    boolean highlight = flags != null && index < flags.size()
                            && flags.get(index) != null && flags.get(index);
                    int style = lineStyles != null && index < lineStyles.size()
                            && lineStyles.get(index) != null ? lineStyles.get(index) : -1;
                    boolean keepStyle = style < 0 || slideStyle(block) == style;
                    if (index < original.size() && original.get(index).equals(line) && keepStyle) {
                        boolean had = hasSlideHighlight(block);
                        if (highlight == had) {
                            out.append(block);
                        } else {
                            out.append(highlight ? highlightSlideParagraph(block)
                                    : unhighlightSlideParagraph(block));
                        }
                    } else {
                        out.append(rebuildSlideParagraph(block, line, highlight, style));
                    }
                }
                last = walk.end();
                index++;
            }
            out.append(xml, last, xml.length());
            String result = out.toString();
            if (lines.size() > original.size() && original.size() > 0) {
                StringBuilder extra = new StringBuilder();
                String lastBlock = lastSlideBlock(xml);
                for (int i = original.size(); i < lines.size(); i++) {
                    boolean highlight = flags != null && i < flags.size()
                            && flags.get(i) != null && flags.get(i);
                    int style = lineStyles != null && i < lineStyles.size()
                            && lineStyles.get(i) != null ? lineStyles.get(i) : -1;
                    extra.append(rebuildSlideParagraph(lastBlock, lines.get(i), highlight, style));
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

    private static boolean hasSlideHighlight(String block) {
        return block.contains("<a:highlight");
    }

    private static final String SLIDE_HIGHLIGHT =
            "<a:highlight><a:srgbClr val=\"FFFF00\"/></a:highlight>";

    /** Adds a yellow highlight to a run's properties, after any fill and effect. */
    private static String addSlideHighlight(String rPr) {
        if (rPr == null || rPr.length() == 0) {
            return "<a:rPr lang=\"en-US\">" + SLIDE_HIGHLIGHT + "</a:rPr>";
        }
        if (rPr.contains("<a:highlight")) {
            return rPr;
        }
        if (rPr.matches("(?s)<a:rPr(?:\\s[^>]*)?/>")) {
            String open = rPr.substring(0, rPr.length() - 2).trim() + ">";
            return open + SLIDE_HIGHLIGHT + "</a:rPr>";
        }
        int close = rPr.lastIndexOf("</a:rPr>");
        int head = rPr.indexOf('>');
        if (close < 0 || head < 0) {
            return rPr;
        }
        String inner = rPr.substring(head + 1, close);
        String[] before = {"<a:latin", "<a:ea", "<a:cs", "<a:sym", "<a:hlink", "<a:uLn",
                "<a:uFill", "<a:rtl"};
        int at = -1;
        for (String marker : before) {
            int found = inner.indexOf(marker);
            if (found >= 0 && (at < 0 || found < at)) {
                at = found;
            }
        }
        if (at >= 0) {
            return rPr.substring(0, head + 1 + at) + SLIDE_HIGHLIGHT + rPr.substring(head + 1 + at);
        }
        return rPr.substring(0, close) + SLIDE_HIGHLIGHT + rPr.substring(close);
    }

    /** Puts a yellow highlight on every run of a slide paragraph, keeping its formatting. */
    private static String highlightSlideParagraph(String block) {
        Matcher run = Pattern.compile("(?s)<a:r>(.*?)</a:r>").matcher(block);
        StringBuffer out = new StringBuffer();
        while (run.find()) {
            String inner = run.group(1);
            Matcher r = Pattern.compile(
                    "(?s)<a:rPr(?:\\s[^>]*)?/>|<a:rPr(?:\\s[^>]*)?>.*?</a:rPr>").matcher(inner);
            String replaced;
            if (r.find()) {
                replaced = "<a:r>" + inner.substring(0, r.start()) + addSlideHighlight(r.group())
                        + inner.substring(r.end()) + "</a:r>";
            } else {
                replaced = "<a:r>" + addSlideHighlight("") + inner + "</a:r>";
            }
            run.appendReplacement(out, Matcher.quoteReplacement(replaced));
        }
        run.appendTail(out);
        return out.toString();
    }

    private static String unhighlightSlideParagraph(String block) {
        return block.replaceAll("<a:highlight>.*?</a:highlight>", "");
    }

    private static String rebuildSlideParagraph(String block, String text, boolean highlight,
                                                int style) {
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
        Matcher r = Pattern.compile("(?s)<a:rPr(?:\\s[^>]*)?/>|<a:rPr(?:\\s[^>]*)?>.*?</a:rPr>")
                .matcher(inner);
        if (r.find()) {
            rPr = r.group();
        }
        if (style >= 0) {
            String add = "";
            if ((style & STYLE_BOLD) != 0) {
                add += " b=\"1\"";
            }
            if ((style & STYLE_ITALIC) != 0) {
                add += " i=\"1\"";
            }
            if ((style & STYLE_UNDERLINE) != 0) {
                add += " u=\"sng\"";
            }
            if (rPr.length() == 0) {
                rPr = "<a:rPr lang=\"en-US\"" + add + "/>" ;
            } else {
                Matcher openTag = Pattern.compile("<a:rPr([^>]*?)(/?)>").matcher(rPr);
                if (openTag.find()) {
                    String attrs = openTag.group(1)
                            .replaceAll("\\s+(b|i|u)=\"[^\"]*\"", "");
                    if ("/".equals(openTag.group(2))) {
                        rPr = "<a:rPr" + attrs + add + "/>";
                    } else {
                        rPr = "<a:rPr" + attrs + add + ">" + rPr.substring(openTag.end());
                    }
                }
            }
        }
        if (text.length() == 0) {
            return open + pPr + "</a:p>";
        }
        if (highlight) {
            rPr = addSlideHighlight(rPr);
        }
        return open + pPr + "<a:r>" + rPr + "<a:t>" + escape(text) + "</a:t></a:r></a:p>";
    }

    private static File saveXlsx(File source, String edited, TreeSet<Integer> marks) throws Exception {
        TreeSet<Integer> wanted = marks == null ? new TreeSet<Integer>() : marks;
        Map<String, List<String>> editedSheets = new HashMap<String, List<String>>();
        Map<String, List<Boolean>> wantedSheets = new HashMap<String, List<Boolean>>();
        String current = null;
        List<String> rawLines = splitLines(edited);
        for (int lineNo = 0; lineNo < rawLines.size(); lineNo++) {
            String line = rawLines.get(lineNo);
            String name = sheetHeader(line);
            if (name != null) {
                current = name;
                editedSheets.put(current, new ArrayList<String>());
                wantedSheets.put(current, new ArrayList<Boolean>());
            } else if (current != null) {
                editedSheets.get(current).add(line);
                wantedSheets.get(current).add(wanted.contains(lineNo));
            }
        }
        List<String> shared = sharedStrings(source);
        List<String[]> sheets = workbookSheets(source);
        XlsxStyles styles = xlsxStyles(source);
        Map<String, String> changed = new HashMap<String, String>();
        int highlightStyle = -1;
        for (String[] sheet : sheets) {
            List<String> lines = editedSheets.get(sheet[0]);
            List<Boolean> flags = wantedSheets.get(sheet[0]);
            String xml = readEntry(source, sheet[1]);
            if (lines == null || xml == null) {
                continue;
            }
            List<String> original = new ArrayList<String>();
            List<String> originals = new ArrayList<String>();
            Matcher m = ROW.matcher(xml);
            while (m.find()) {
                originals.add(m.group());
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
            boolean grew = lines.size() > original.size();
            StringBuilder out = new StringBuilder();
            Matcher walk = ROW.matcher(xml);
            int last = 0;
            int index = 0;
            while (walk.find()) {
                out.append(xml, last, walk.start());
                String block = walk.group();
                if (index < lines.size()) {
                    boolean want = flags != null && index < flags.size()
                            && flags.get(index) != null && flags.get(index);
                    boolean had = index < originals.size()
                            && rowIsYellow(originals.get(index), styles);
                    String line = lines.get(index);
                    if (original.get(index).equals(line)) {
                        if (want == had) {
                            out.append(block);
                        } else if (want) {
                            if (highlightStyle < 0) {
                                highlightStyle = ensureXlsxHighlightStyle(source, changed);
                            }
                            out.append(setRowStyle(block, highlightStyle));
                        } else {
                            out.append(clearRowStyle(block));
                        }
                    } else {
                        int forced = -1;
                        if (want) {
                            if (highlightStyle < 0) {
                                highlightStyle = ensureXlsxHighlightStyle(source, changed);
                            }
                            forced = highlightStyle;
                        } else if (had) {
                            forced = -2;
                        }
                        out.append(rebuildRow(block, line, index + 1, shared, forced));
                    }
                }
                last = walk.end();
                index++;
            }
            out.append(xml, last, xml.length());
            String sheetXml = out.toString();
            if (grew) {
                // New rows are appended after the last existing row, so a reader can add
                // rows to a sheet as well as change or empty the rows already there.
                int lastRow = 0;
                Matcher nums = Pattern.compile("<row[^>]*\\br=\"(\\d+)\"").matcher(xml);
                while (nums.find()) {
                    try {
                        lastRow = Math.max(lastRow, Integer.parseInt(nums.group(1)));
                    } catch (NumberFormatException ignored) {
                    }
                }
                lastRow = Math.max(lastRow, original.size());
                StringBuilder extra = new StringBuilder();
                for (int i = original.size(); i < lines.size(); i++) {
                    lastRow++;
                    boolean want = flags != null && i < flags.size()
                            && flags.get(i) != null && flags.get(i);
                    int style = -1;
                    if (want) {
                        if (highlightStyle < 0) {
                            highlightStyle = ensureXlsxHighlightStyle(source, changed);
                        }
                        style = highlightStyle;
                    }
                    extra.append(newRow(lines.get(i), lastRow, style));
                }
                int cut = sheetXml.lastIndexOf("</sheetData>");
                if (cut >= 0) {
                    sheetXml = sheetXml.substring(0, cut) + extra + sheetXml.substring(cut);
                }
            }
            changed.put(sheet[1], sheetXml);
        }
        return repackMany(source, changed);
    }

    /** One plain new row from a tab-separated editor line; style < 0 means no fill. */
    private static String newRow(String line, int rowNumber, int style) {
        String[] values = line.split("\t", -1);
        StringBuilder out = new StringBuilder("<row r=\"" + rowNumber + "\">");
        for (int col = 0; col < values.length; col++) {
            String value = values[col];
            if (value.length() == 0) {
                continue;
            }
            String ref = columnLetter(col) + rowNumber;
            String s = style >= 0 ? " s=\"" + style + "\"" : "";
            if (isNumber(value)) {
                out.append("<c r=\"").append(ref).append('"').append(s).append("><v>")
                        .append(value).append("</v></c>");
            } else {
                out.append("<c r=\"").append(ref).append('"').append(s)
                        .append(" t=\"inlineStr\"><is><t xml:space=\"preserve\">")
                        .append(escape(value)).append("</t></is></c>");
            }
        }
        out.append("</row>");
        return out.toString();
    }

    // ------------------------------------------------------- xlsx highlight style

    private static final String XLSX_HIGHLIGHT_FILL = "<fill><patternFill patternType=\"solid\">"
            + "<fgColor rgb=\"FFFFFF00\"/><bgColor indexed=\"64\"/></patternFill></fill>";

    private static final class XlsxStyles {
        int[] xfFill = new int[0];
        boolean[] fillYellow = new boolean[0];
    }

    /** Maps each cell style index to its fill, and marks the fills that paint yellow. */
    private static XlsxStyles xlsxStyles(File source) {
        XlsxStyles out = new XlsxStyles();
        try {
            String xml = readEntry(source, "xl/styles.xml");
            if (xml == null) {
                return out;
            }
            List<Boolean> yellows = new ArrayList<Boolean>();
            Matcher fills = Pattern.compile("(?s)<fills[^>]*>(.*?)</fills>").matcher(xml);
            if (fills.find()) {
                Matcher fill = Pattern.compile("(?s)<fill\\b[^>]*/>|<fill\\b[^>]*>.*?</fill>")
                        .matcher(fills.group(1));
                while (fill.find()) {
                    String one = fill.group();
                    yellows.add(one.contains("patternType=\"solid\"") && one.contains("FFFF00"));
                }
            }
            out.fillYellow = new boolean[yellows.size()];
            for (int i = 0; i < out.fillYellow.length; i++) {
                out.fillYellow[i] = yellows.get(i);
            }
            List<Integer> fillsOf = new ArrayList<Integer>();
            Matcher xfs = Pattern.compile("(?s)<cellXfs[^>]*>(.*?)</cellXfs>").matcher(xml);
            if (xfs.find()) {
                Matcher xf = Pattern.compile("(?s)<xf\\b[^>]*/>|<xf\\b[^>]*>.*?</xf>")
                        .matcher(xfs.group(1));
                while (xf.find()) {
                    Map<String, String> attrs = attrs(xf.group());
                    int fillId = 0;
                    try {
                        fillId = Integer.parseInt(attrs.get("fillId") == null ? "0"
                                : attrs.get("fillId"));
                    } catch (NumberFormatException ignored) {
                    }
                    fillsOf.add(fillId);
                }
            }
            out.xfFill = new int[fillsOf.size()];
            for (int i = 0; i < out.xfFill.length; i++) {
                out.xfFill[i] = fillsOf.get(i);
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    private static boolean styleIsYellow(int style, XlsxStyles styles) {
        return styles != null && style >= 0 && style < styles.xfFill.length
                && styles.xfFill[style] >= 0 && styles.xfFill[style] < styles.fillYellow.length
                && styles.fillYellow[styles.xfFill[style]];
    }

    private static boolean rowIsYellow(String rowBlock, XlsxStyles styles) {
        Matcher cell = CELL.matcher(rowBlock);
        while (cell.find()) {
            Map<String, String> attrs = attrs(cell.group(1) == null ? "" : cell.group(1));
            String s = attrs.get("s");
            if (s == null) {
                continue;
            }
            try {
                if (styleIsYellow(Integer.parseInt(s), styles)) {
                    return true;
                }
            } catch (NumberFormatException ignored) {
            }
        }
        return false;
    }

    private static String setRowStyle(String block, int style) {
        String cleared = block.replaceAll("\\s+s=\"\\d+\"", "");
        return cleared.replace("<c ", "<c s=\"" + style + "\" ").replace("<c>",
                "<c s=\"" + style + "\">");
    }

    private static String clearRowStyle(String block) {
        return block.replaceAll("\\s+s=\"\\d+\"", "");
    }

    /** Returns a cell style index that paints yellow, adding the style to the package if needed. */
    private static int ensureXlsxHighlightStyle(File source, Map<String, String> changed)
            throws Exception {
        String styles = changed.containsKey("xl/styles.xml") ? changed.get("xl/styles.xml")
                : readEntry(source, "xl/styles.xml");
        if (styles == null) {
            String xf = "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"2\" borderId=\"0\" xfId=\"0\" applyFill=\"1\"/>";
            styles = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                    + "<styleSheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">"
                    + "<fonts count=\"1\"><font><sz val=\"11\"/><name val=\"Calibri\"/></font></fonts>"
                    + "<fills count=\"3\"><fill><patternFill patternType=\"none\"/></fill>"
                    + "<fill><patternFill patternType=\"gray125\"/></fill>" + XLSX_HIGHLIGHT_FILL
                    + "</fills>"
                    + "<borders count=\"1\"><border><left/><right/><top/><bottom/><diagonal/></border></borders>"
                    + "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>"
                    + "<cellXfs count=\"2\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/>"
                    + xf + "</cellXfs>"
                    + "<cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles>"
                    + "</styleSheet>";
            changed.put("xl/styles.xml", styles);
            linkXlsxStylesPart(source, changed);
            return 1;
        }
        // 1. Find or add a yellow solid fill.
        int fillIndex = -1;
        int fillCount = 0;
        Matcher fills = Pattern.compile("(?s)(<fills\\b[^>]*>)(.*?)(</fills>)").matcher(styles);
        if (fills.find()) {
            Matcher fill = Pattern.compile("(?s)<fill\\b[^>]*/>|<fill\\b[^>]*>.*?</fill>")
                    .matcher(fills.group(2));
            while (fill.find()) {
                String one = fill.group();
                if (one.contains("patternType=\"solid\"") && one.contains("FFFF00")) {
                    fillIndex = fillCount;
                }
                fillCount++;
            }
            if (fillIndex < 0) {
                fillIndex = fillCount;
                fillCount++;
                String open = fills.group(1).replaceAll("count=\"\\d+\"",
                        "count=\"" + fillCount + "\"");
                if (!open.contains("count=")) {
                    open = open.replace("<fills", "<fills count=\"" + fillCount + "\"");
                }
                String rebuilt = open + fills.group(2) + XLSX_HIGHLIGHT_FILL + fills.group(3);
                styles = styles.substring(0, fills.start()) + rebuilt
                        + styles.substring(fills.end());
                fills = Pattern.compile("(?s)<fills\\b[^>]*>.*?</fills>").matcher(styles);
            }
        }
        // 2. Find or add a cell format that uses that fill.
        int xfIndex = -1;
        int xfCount = 0;
        Matcher xfs = Pattern.compile("(?s)(<cellXfs\\b[^>]*>)(.*?)(</cellXfs>)").matcher(styles);
        if (xfs.find()) {
            Matcher xf = Pattern.compile("(?s)<xf\\b[^>]*/>|<xf\\b[^>]*>.*?</xf>")
                    .matcher(xfs.group(2));
            while (xf.find()) {
                Map<String, String> attrs = attrs(xf.group());
                String f = attrs.get("fillId");
                if (fillIndex >= 0 && f != null && f.equals(String.valueOf(fillIndex))) {
                    xfIndex = xfCount;
                    break;
                }
                xfCount++;
            }
            if (xfIndex < 0) {
                xfIndex = xfCount;
                xfCount++;
                String open = xfs.group(1).replaceAll("count=\"\\d+\"",
                        "count=\"" + xfCount + "\"");
                if (!open.contains("count=")) {
                    open = open.replace("<cellXfs", "<cellXfs count=\"" + xfCount + "\"");
                }
                String entry = "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"" + fillIndex
                        + "\" borderId=\"0\" xfId=\"0\" applyFill=\"1\"/>";
                String rebuilt = open + xfs.group(2) + entry + xfs.group(3);
                styles = styles.substring(0, xfs.start()) + rebuilt
                        + styles.substring(xfs.end());
            }
        }
        changed.put("xl/styles.xml", styles);
        if (xfIndex < 0) {
            throw new IOException("This workbook has no cell styles part to add a highlight to");
        }
        return xfIndex;
    }

    /** Makes xl/styles.xml a known part of the package when a new one had to be added. */
    private static void linkXlsxStylesPart(File source, Map<String, String> changed)
            throws Exception {
        String types = changed.containsKey("[Content_Types].xml")
                ? changed.get("[Content_Types].xml") : readEntry(source, "[Content_Types].xml");
        if (types != null && !types.contains("/xl/styles.xml")) {
            int cut = types.lastIndexOf("</Types>");
            if (cut >= 0) {
                types = types.substring(0, cut)
                        + "<Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>"
                        + types.substring(cut);
                changed.put("[Content_Types].xml", types);
            }
        }
        String rels = changed.containsKey("xl/_rels/workbook.xml.rels")
                ? changed.get("xl/_rels/workbook.xml.rels")
                : readEntry(source, "xl/_rels/workbook.xml.rels");
        if (rels != null && !rels.contains("styles.xml")) {
            int cut = rels.lastIndexOf("</Relationships>");
            if (cut >= 0) {
                String id = "rIdStyles";
                while (rels.contains("Id=\"" + id + "\"")) {
                    id = id + "1";
                }
                rels = rels.substring(0, cut)
                        + "<Relationship Id=\"" + id
                        + "\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>"
                        + rels.substring(cut);
                changed.put("xl/_rels/workbook.xml.rels", rels);
            }
        }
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
                                    List<String> shared, int forcedStyle) {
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
            if (forcedStyle >= 0) {
                style = String.valueOf(forcedStyle);
            } else if (forcedStyle == -2) {
                style = null;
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
            Set<String> seen = new HashSet<String>();
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                seen.add(entry.getName());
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
            // Parts added by the editor (a new styles part, for one) are written here.
            for (Map.Entry<String, String> item : changed.entrySet()) {
                if (seen.contains(item.getKey())) {
                    continue;
                }
                ZipEntry added = new ZipEntry(item.getKey());
                added.setTime(1700000000000L);
                out.putNextEntry(added);
                out.write(item.getValue().getBytes("UTF-8"));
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

    private static boolean wordTagOn(String block, String tag) {
        Matcher m = Pattern.compile("<" + tag + "(?:\\s([^>]*))?/?>").matcher(block);
        while (m.find()) {
            String attrs = m.group(1);
            if (attrs == null) {
                return true;
            }
            if (!attrs.contains("val=\"0\"") && !attrs.contains("val=\"false\"")
                    && !attrs.contains("val=\"none\"")) {
                return true;
            }
        }
        return false;
    }

    private static int wordStyle(String block) {
        int style = 0;
        if (wordTagOn(block, "w:b")) {
            style |= STYLE_BOLD;
        }
        if (wordTagOn(block, "w:i")) {
            style |= STYLE_ITALIC;
        }
        if (wordTagOn(block, "w:u")) {
            style |= STYLE_UNDERLINE;
        }
        Matcher h = Pattern.compile("<w:pStyle[^>]*w:val=\"([^\"]+)\"").matcher(block);
        if (h.find() && (h.group(1).contains("Heading") || h.group(1).contains("heading")
                || h.group(1).contains("Title") || h.group(1).contains("title"))) {
            style |= STYLE_HEADING | STYLE_BOLD;
        }
        return style;
    }

    private static boolean slideAttrOn(String block, String attr) {
        return Pattern.compile("<a:rPr[^>]*\\b" + attr
                + "=\"(?:1|true|sng|dbl|heavy)\"").matcher(block).find();
    }

    private static int slideStyle(String block) {
        int style = 0;
        if (slideAttrOn(block, "b")) {
            style |= STYLE_BOLD;
        }
        if (slideAttrOn(block, "i")) {
            style |= STYLE_ITALIC;
        }
        if (slideAttrOn(block, "u")) {
            style |= STYLE_UNDERLINE;
        }
        return style;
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
