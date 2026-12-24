package com.everythingmoe.app;

import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/** The CSV/TSV table view: builds the editable cell grid and writes edits back into the text editor. */
final class FileTable {
    private final FileViewerActivity host;

    FileTable(FileViewerActivity host) {
        this.host = host;
    }

    /** Adds the Show as table button above a CSV or TSV host.editor. */
    void addTableToggle() {
        host.tableToggle = Ui.label(host, R.string.lbl_show_as_table, 12f, Ui.ON_ACCENT, true);
        host.tableToggle.setGravity(Gravity.CENTER);
        host.tableToggle.setBackground(Ui.rounded(host, Ui.ACCENT, Ui.ACCENT, 12f));
        host.tableToggle.setPadding(Ui.dp(host, 14), Ui.dp(host, 8), Ui.dp(host, 14), Ui.dp(host, 8));
        host.tableToggle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleTable();
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(host, 8);
        host.content.addView(host.tableToggle, lp);
    }

    /** Switches between the table grid and the plain text host.editor. */
    private void toggleTable() {
        boolean showTable = host.tableBox == null || host.tableBox.getVisibility() != View.VISIBLE;
        if (showTable) {
            buildTableView();
            if (host.tableBox == null) {
                return;
            }
        }
        if (host.editor != null) {
            host.editor.setVisibility(showTable ? View.GONE : View.VISIBLE);
        }
        if (host.tableBox != null) {
            host.tableBox.setVisibility(showTable ? View.VISIBLE : View.GONE);
        }
        if (host.tableToggle != null) {
            host.tableToggle.setText(showTable ? R.string.lbl_show_as_text : R.string.lbl_show_as_table);
        }
    }

    /** Builds the table grid from the host.editor text; cell edits write back into the host.editor. */
    void buildTableView() {
        if (host.editor == null) {
            return;
        }
        final char delimiter = CsvTable.delimiter(host.name);
        final List<List<String>> rows = CsvTable.parse(host.editor.getText().toString(), delimiter);
        if (host.tableBox != null && host.tableBox.getParent() instanceof ViewGroup) {
            ((ViewGroup) host.tableBox.getParent()).removeView(host.tableBox);
        }
        host.tableBox = new LinearLayout(host);
        host.tableBox.setOrientation(LinearLayout.VERTICAL);
        host.tableBox.setBackground(Ui.rounded(host, Ui.SURFACE, Ui.STROKE, 14f));
        host.tableBox.setPadding(Ui.dp(host, 10), Ui.dp(host, 10), Ui.dp(host, 10), Ui.dp(host, 10));
        int shownRows = Math.min(rows.size(), CsvTable.MAX_ROWS_SHOWN);
        int shownCols = 0;
        for (int r = 0; r < shownRows; r++) {
            List<String> row = rows.get(r);
            shownCols = Math.max(shownCols, Math.min(row == null ? 0 : row.size(),
                    CsvTable.MAX_COLS_SHOWN));
        }
        if (shownRows > 0 && shownCols > 0) {
            HorizontalScrollView across = new HorizontalScrollView(host);
            across.setHorizontalScrollBarEnabled(true);
            LinearLayout grid = new LinearLayout(host);
            grid.setOrientation(LinearLayout.VERTICAL);
            for (int r = 0; r < shownRows; r++) {
                final int rowAt = r;
                while (rows.get(rowAt).size() < shownCols) {
                    rows.get(rowAt).add("");
                }
                LinearLayout line = new LinearLayout(host);
                line.setOrientation(LinearLayout.HORIZONTAL);
                for (int c = 0; c < shownCols; c++) {
                    final int colAt = c;
                    EditText cell = new EditText(host);
                    cell.setText(rows.get(rowAt).get(colAt));
                    cell.setTextSize(12f);
                    cell.setTypeface(Typeface.MONOSPACE);
                    cell.setTextColor(Ui.TEXT);
                    cell.setSingleLine(true);
                    cell.setBackground(Ui.rounded(host, Ui.BG, Ui.STROKE, 6f));
                    cell.setPadding(Ui.dp(host, 6), Ui.dp(host, 6), Ui.dp(host, 6), Ui.dp(host, 6));
                    cell.setInputType(InputType.TYPE_CLASS_TEXT
                            | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
                    cell.addTextChangedListener(new TextWatcher() {
                        @Override
                        public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                        }

                        @Override
                        public void onTextChanged(CharSequence s, int start, int before, int count) {
                        }

                        @Override
                        public void afterTextChanged(Editable s) {
                            if (host.tableUpdating) {
                                return;
                            }
                            rows.get(rowAt).set(colAt, s.toString());
                            host.tableUpdating = true;
                            host.editor.setText(CsvTable.join(rows, delimiter));
                            host.tableUpdating = false;
                        }
                    });
                    line.addView(cell, new LinearLayout.LayoutParams(Ui.dp(host, 120),
                            ViewGroup.LayoutParams.WRAP_CONTENT));
                }
                grid.addView(line, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            }
            across.addView(grid, new HorizontalScrollView.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            host.tableBox.addView(across, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        } else {
            host.tableBox.addView(Ui.label(host, R.string.lbl_table_empty, 12f, Ui.TEXT_DIM, false));
        }
        if (rows.size() > shownRows || shownCols >= CsvTable.MAX_COLS_SHOWN) {
            TextView cut = Ui.label(host, host.getString(R.string.lbl_table_cut,
                    CsvTable.MAX_ROWS_SHOWN, CsvTable.MAX_COLS_SHOWN), 11f, Ui.TEXT_DIM, false);
            cut.setPadding(0, Ui.dp(host, 8), 0, 0);
            host.tableBox.addView(cut);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(host, 10);
        int at = host.content.indexOfChild(host.editor) + 1;
        host.content.addView(host.tableBox, Math.max(0, at), lp);
    }
}
