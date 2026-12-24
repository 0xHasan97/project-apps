package com.everythingmoe.app;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Plain-Java helper for the table view in FileViewerActivity: reads and writes CSV and TSV
 * text, and keeps quoted fields, escaped quotes and line breaks inside quotes intact.
 */
public final class CsvTable {

    /** Rows and columns shown as cells in the table view; edits still keep all rows. */
    static final int MAX_ROWS_SHOWN = 40;
    static final int MAX_COLS_SHOWN = 8;

    private CsvTable() {
    }

    /** True for .csv, .tsv and .tab files. */
    static boolean isTable(String fileName) {
        String ext = MediaFile.extension(fileName == null ? "" : fileName).toLowerCase(Locale.US);
        return ext.equals("csv") || ext.equals("tsv") || ext.equals("tab");
    }

    /** The field separator for a file name: a tab for TSV/TAB, a comma for CSV. */
    static char delimiter(String fileName) {
        String ext = MediaFile.extension(fileName == null ? "" : fileName).toLowerCase(Locale.US);
        return ext.equals("csv") ? ',' : '\t';
    }

    /** Splits the text into rows of fields. Quoted fields may hold separators and newlines. */
    static List<List<String>> parse(String text, char delimiter) {
        List<List<String>> rows = new ArrayList<List<String>>();
        if (text == null || text.length() == 0) {
            return rows;
        }
        List<String> row = new ArrayList<String>();
        StringBuilder field = new StringBuilder();
        boolean quoted = false;
        int i = 0;
        int n = text.length();
        while (i < n) {
            char c = text.charAt(i);
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < n && text.charAt(i + 1) == '"') {
                        field.append('"');
                        i++;
                    } else {
                        quoted = false;
                    }
                } else {
                    field.append(c);
                }
            } else if (c == '"' && field.length() == 0) {
                quoted = true;
            } else if (c == delimiter) {
                row.add(field.toString());
                field.setLength(0);
            } else if (c == '\n' || c == '\r') {
                if (c == '\r' && i + 1 < n && text.charAt(i + 1) == '\n') {
                    i++;
                }
                row.add(field.toString());
                field.setLength(0);
                rows.add(row);
                row = new ArrayList<String>();
            } else {
                field.append(c);
            }
            i++;
        }
        if (field.length() > 0 || row.size() > 0) {
            row.add(field.toString());
            rows.add(row);
        }
        return rows;
    }

    /** Writes rows back to CSV/TSV text. Only fields that need quotes get them. */
    static String join(List<List<String>> rows, char delimiter) {
        if (rows == null || rows.isEmpty()) {
            return "";
        }
        StringBuilder out = new StringBuilder();
        for (int r = 0; r < rows.size(); r++) {
            if (r > 0) {
                out.append('\n');
            }
            List<String> row = rows.get(r);
            if (row == null) {
                continue;
            }
            for (int c = 0; c < row.size(); c++) {
                if (c > 0) {
                    out.append(delimiter);
                }
                String value = row.get(c) == null ? "" : row.get(c);
                boolean quote = value.indexOf(delimiter) >= 0 || value.indexOf('"') >= 0
                        || value.indexOf('\n') >= 0 || value.indexOf('\r') >= 0;
                if (quote) {
                    out.append('"').append(value.replace("\"", "\"\"")).append('"');
                } else {
                    out.append(value);
                }
            }
        }
        return out.toString();
    }
}
