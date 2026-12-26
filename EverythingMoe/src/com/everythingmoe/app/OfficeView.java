package com.everythingmoe.app;

import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/**
 * Rich view and editor for Word, Excel and PowerPoint. It sits beside the viewer's hidden
 * text editor, keeps that text in step with paragraph, slide and cell edits, and saves
 * rich text styles back into the Office file.
 */
final class OfficeView {

    private static final String RULE = "\u2500\u2500";
    private static final int MAX_ROWS = 200;
    private static final int MAX_COLS = 24;

    private static final class Row {
        EditText field;
        int mask;
        int orig;
        int slide;
        boolean title;
    }

    private static final class SlideCard {
        int number;
        final List<Row> rows = new ArrayList<Row>();
    }

    private static final class SheetModel {
        String name = "";
        final List<List<String>> rows = new ArrayList<List<String>>();
    }

    private final FileViewerActivity host;
    private final EditText editor;
    private final String ext;
    private final LinearLayout content;
    private LinearLayout root;
    private LinearLayout body;
    private LinearLayout toolbar;
    private final List<Row> rows = new ArrayList<Row>();
    private final List<SlideCard> slides = new ArrayList<SlideCard>();
    private final List<SheetModel> sheets = new ArrayList<SheetModel>();
    private int currentSheet;
    private Row activeRow;
    private boolean syncing;
    private boolean styleDirty;

    OfficeView(FileViewerActivity host, Office.Doc doc, String ext, EditText editor,
               LinearLayout content) {
        this.host = host;
        this.editor = editor;
        this.ext = ext;
        this.content = content;
        editor.setVisibility(View.GONE);
        root = new LinearLayout(host);
        root.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(host, 8);
        content.addView(root, lp);
        if ("xlsx".equals(ext)) {
            loadSheets(doc);
            renderXlsx();
            return;
        }
        toolbar = new LinearLayout(host);
        toolbar.setOrientation(LinearLayout.HORIZONTAL);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.setPadding(0, 0, 0, Ui.dp(host, 8));
        root.addView(toolbar);
        body = new LinearLayout(host);
        body.setOrientation(LinearLayout.VERTICAL);
        root.addView(body);
        if ("docx".equals(ext)) {
            buildDocx(doc);
        } else {
            buildPptx(doc);
        }
    }

    private TextView button(String label, boolean active) {
        TextView view = Ui.label(host, R.string.lbl_sym_blank, 13f,
                active ? Ui.ON_ACCENT : Ui.TEXT, true);
        view.setText(label);
        view.setGravity(Gravity.CENTER);
        view.setPadding(Ui.dp(host, 12), Ui.dp(host, 7), Ui.dp(host, 12), Ui.dp(host, 7));
        view.setBackground(Ui.rounded(host, active ? Ui.ACCENT : Ui.SURFACE,
                active ? Ui.ACCENT : Ui.STROKE, 10f));
        view.setClickable(true);
        return view;
    }

    private TextView heading(String label) {
        TextView view = Ui.label(host, R.string.lbl_sym_blank, 12f, Ui.TEXT_DIM, false);
        view.setText(label);
        view.setPadding(0, Ui.dp(host, 4), 0, Ui.dp(host, 4));
        return view;
    }

    private LinearLayout.LayoutParams wide(int bottom) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(host, bottom);
        return lp;
    }

    // ------------------------------------------------------------------ docx

    private void buildDocx(Office.Doc doc) {
        buildTextToolbar(true);
        if (doc != null && !doc.blocks.isEmpty()) {
            for (Office.Block block : doc.blocks) {
                addDocxRow(block.text, block.style, block.style);
            }
        } else {
            for (String line : editor.getText().toString().split("\n", -1)) {
                addDocxRow(line, Office.STYLE_HEADING, -1);
            }
        }
        TextView add = button("+ Paragraph", false);
        add.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Row row = addDocxRow("", Office.STYLE_BOLD, -1);
                applyDocxMask(row);
                activeRow = row;
                row.field.requestFocus();
                pushDocx();
            }
        });
        body.addView(add, wide(8));
    }

    private void buildTextToolbar(final boolean heading) {
        final String[] labels = heading ? new String[]{"B", "I", "U", "H1"}
                : new String[]{"B", "I", "U"};
        final int[] bits = {Office.STYLE_BOLD, Office.STYLE_ITALIC,
                Office.STYLE_UNDERLINE, Office.STYLE_HEADING};
        for (int i = 0; i < labels.length; i++) {
            final int bit = bits[i];
            TextView view = button(labels[i], false);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = Ui.dp(host, 6);
            view.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (activeRow == null && !rows.isEmpty()) {
                        activeRow = rows.get(0);
                    }
                    if (activeRow == null) {
                        return;
                    }
                    activeRow.mask = activeRow.mask ^ bit;
                    if ((bit & Office.STYLE_HEADING) != 0) {
                        if ((activeRow.mask & Office.STYLE_HEADING) != 0) {
                            activeRow.mask |= Office.STYLE_BOLD;
                        } else {
                            activeRow.mask &= ~Office.STYLE_BOLD;
                        }
                    }
                    applyDocxMask(activeRow);
                    activeRow.field.requestFocus();
                    styleDirty = true;
                    pushDocx();
                }
            });
            toolbar.addView(view, lp);
        }
    }

    private Row addDocxRow(String text, int mask, int orig) {
        final Row row = new Row();
        row.mask = mask;
        row.orig = orig;
        EditText field = new EditText(host);
        field.setText(text);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setHorizontallyScrolling(false);
        field.setMaxLines(20);
        row.field = field;
        applyDocxMask(row);
        field.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                if (hasFocus) {
                    activeRow = row;
                }
            }
        });
        field.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (syncing) {
                    return;
                }
                String clean = s.toString().replace('\n', ' ').replace('\r', ' ');
                if (!clean.equals(s.toString())) {
                    syncing = true;
                    row.field.setText(clean);
                    row.field.setSelection(Math.min(clean.length(),
                            row.field.getSelectionStart() < 0 ? clean.length()
                                    : row.field.getSelectionStart()));
                    syncing = false;
                }
                styleDirty = true;
                pushDocx();
            }
        });
        rows.add(row);
        body.addView(field, wide(7));
        return row;
    }

    private void applyDocxMask(Row row) {
        int mask = row.mask;
        int face = Typeface.NORMAL;
        if ((mask & Office.STYLE_BOLD) != 0) {
            face |= Typeface.BOLD;
        }
        if ((mask & Office.STYLE_ITALIC) != 0) {
            face |= Typeface.ITALIC;
        }
        boolean head = (mask & Office.STYLE_HEADING) != 0;
        row.field.setTypeface(Typeface.SERIF, face);
        row.field.setTextSize(head ? 18f : 14.5f);
        row.field.setTextColor(Ui.TEXT);
        int flags = row.field.getPaintFlags() & ~Paint.UNDERLINE_TEXT_FLAG;
        if ((mask & Office.STYLE_UNDERLINE) != 0) {
            flags |= Paint.UNDERLINE_TEXT_FLAG;
        }
        row.field.setPaintFlags(flags);
        row.field.setBackground(Ui.rounded(host, head ? Ui.SURFACE_ALT : Ui.SURFACE,
                Ui.STROKE, 10f));
        row.field.setPadding(Ui.dp(host, 12), Ui.dp(host, head ? 12 : 9),
                Ui.dp(host, 12), Ui.dp(host, head ? 12 : 9));
    }

    private void pushDocx() {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < rows.size(); i++) {
            if (i > 0) {
                out.append('\n');
            }
            out.append(rows.get(i).field.getText().toString());
        }
        setEditorText(out.toString());
    }

    private int[] docxStyles() {
        int[] out = new int[rows.size()];
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            out[i] = row.orig >= 0 && row.mask == row.orig ? -1 : row.mask;
        }
        return out;
    }

    // ------------------------------------------------------------------ pptx

    private void buildPptx(Office.Doc doc) {
        buildTextToolbar(false);
        if (doc != null && !doc.blocks.isEmpty()) {
            int number = -1;
            SlideCard card = null;
            for (Office.Block block : doc.blocks) {
                if (card == null || block.slide != number) {
                    number = block.slide;
                    card = new SlideCard();
                    card.number = number;
                    slides.add(card);
                }
                addSlideRow(card, block.text, block.style, block.style, block.title);
            }
        } else {
            for (String line : editor.getText().toString().split("\n", -1)) {
                Integer num = slideNumber(line);
                if (num != null) {
                    SlideCard card = new SlideCard();
                    card.number = num;
                    slides.add(card);
                } else if (!slides.isEmpty() && line.length() > 0) {
                    SlideCard card = slides.get(slides.size() - 1);
                    addSlideRow(card, line, 0, -1, card.rows.isEmpty());
                }
            }
        }
        for (SlideCard card : slides) {
            addSlideCardBody(card);
        }
    }

    private void addSlideCardBody(final SlideCard card) {
        LinearLayout box = new LinearLayout(host);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(Ui.rounded(host, Ui.SURFACE_ALT, Ui.STROKE, 12f));
        box.setPadding(Ui.dp(host, 10), Ui.dp(host, 9), Ui.dp(host, 10), Ui.dp(host, 9));
        TextView title = heading("Slide " + card.number);
        title.setTextColor(Ui.ACCENT);
        box.addView(title);
        for (Row row : card.rows) {
            box.addView(row.field, wide(6));
        }
        TextView add = button("+ Line", false);
        add.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Row row = addSlideRow(card, "", 0, -1, false);
                applyPptxMask(row);
                activeRow = row;
                row.field.requestFocus();
                styleDirty = true;
                pushPptx();
                // Add the new field to the card that is already on screen.
                if (row.field.getParent() == null) {
                    ViewGroup owner = (ViewGroup) add.getParent();
                    owner.addView(row.field, owner.getChildCount() - 1, wide(6));
                }
            }
        });
        box.addView(add);
        body.addView(box, wide(10));
    }

    private Row addSlideRow(SlideCard card, String text, int mask, int orig, boolean isTitle) {
        final Row row = new Row();
        row.mask = mask;
        row.orig = orig;
        row.title = isTitle;
        row.slide = card.number;
        EditText field = new EditText(host);
        field.setText(text);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setHorizontallyScrolling(false);
        field.setMaxLines(20);
        row.field = field;
        applyPptxMask(row);
        field.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                if (hasFocus) {
                    activeRow = row;
                }
            }
        });
        field.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (syncing) {
                    return;
                }
                String clean = s.toString().replace('\n', ' ').replace('\r', ' ');
                if (!clean.equals(s.toString())) {
                    syncing = true;
                    row.field.setText(clean);
                    syncing = false;
                }
                styleDirty = true;
                pushPptx();
            }
        });
        card.rows.add(row);
        rows.add(row);
        return row;
    }

    private void applyPptxMask(Row row) {
        int mask = row.mask;
        int face = Typeface.NORMAL;
        if ((mask & Office.STYLE_BOLD) != 0 || row.title) {
            face |= Typeface.BOLD;
        }
        if ((mask & Office.STYLE_ITALIC) != 0) {
            face |= Typeface.ITALIC;
        }
        row.field.setTypeface(Typeface.SANS_SERIF, face);
        row.field.setTextSize(row.title ? 18f : 14f);
        row.field.setTextColor(Ui.TEXT);
        int flags = row.field.getPaintFlags() & ~Paint.UNDERLINE_TEXT_FLAG;
        if ((mask & Office.STYLE_UNDERLINE) != 0) {
            flags |= Paint.UNDERLINE_TEXT_FLAG;
        }
        row.field.setPaintFlags(flags);
        row.field.setBackground(Ui.rounded(host, Ui.BG, Ui.STROKE, 8f));
        row.field.setPadding(Ui.dp(host, 10), Ui.dp(host, 8), Ui.dp(host, 10), Ui.dp(host, 8));
    }

    private void pushPptx() {
        StringBuilder out = new StringBuilder();
        for (SlideCard card : slides) {
            if (out.length() > 0) {
                out.append('\n');
            }
            out.append(RULE).append(" Slide ").append(card.number).append(' ')
                    .append(RULE);
            for (Row row : card.rows) {
                out.append('\n').append(row.field.getText().toString());
            }
        }
        setEditorText(out.toString());
    }

    private int[] pptxStyles() {
        List<Integer> list = new ArrayList<Integer>();
        for (SlideCard card : slides) {
            list.add(-1);
            for (Row row : card.rows) {
                list.add(row.orig >= 0 && row.mask == row.orig ? -1 : row.mask);
            }
        }
        int[] out = new int[list.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = list.get(i);
        }
        return out;
    }

    private static Integer slideNumber(String line) {
        String trimmed = line.trim();
        if (!trimmed.startsWith(RULE + " Slide ") || !trimmed.endsWith(RULE)) {
            return null;
        }
        try {
            String mid = trimmed.substring((RULE + " Slide ").length(),
                    trimmed.length() - RULE.length()).trim();
            return Integer.parseInt(mid);
        } catch (Throwable e) {
            return null;
        }
    }

    // ------------------------------------------------------------------ xlsx

    private void loadSheets(Office.Doc doc) {
        if (doc != null && !doc.sheets.isEmpty()) {
            for (Office.SheetData data : doc.sheets) {
                SheetModel sheet = new SheetModel();
                sheet.name = data.name;
                for (List<String> source : data.rows) {
                    sheet.rows.add(new ArrayList<String>(source));
                }
                sheets.add(sheet);
            }
        } else {
            parseSheets(editor.getText().toString());
        }
        if (sheets.isEmpty()) {
            SheetModel sheet = new SheetModel();
            sheet.name = "Sheet1";
            sheet.rows.add(new ArrayList<String>());
            sheets.add(sheet);
        }
    }

    private void parseSheets(String text) {
        SheetModel current = null;
        for (String line : text.split("\n", -1)) {
            String name = sheetName(line);
            if (name != null) {
                current = new SheetModel();
                current.name = name;
                sheets.add(current);
            } else if (current != null) {
                if (line.length() == 0 && current.rows.isEmpty()) {
                    continue;
                }
                List<String> cells = new ArrayList<String>();
                for (String cell : line.split("\t", -1)) {
                    cells.add(cell);
                }
                current.rows.add(cells);
            }
        }
    }

    private static String sheetName(String line) {
        String trimmed = line.trim();
        if (!trimmed.startsWith(RULE + " Sheet: ") || !trimmed.endsWith(RULE)) {
            return null;
        }
        return trimmed.substring((RULE + " Sheet: ").length(),
                trimmed.length() - RULE.length()).trim();
    }

    private void renderXlsx() {
        root.removeAllViews();
        final SheetModel sheet = sheets.get(Math.max(0, Math.min(sheets.size() - 1, currentSheet)));
        HorizontalScrollView tabsScroll = new HorizontalScrollView(host);
        tabsScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout tabs = new LinearLayout(host);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < sheets.size(); i++) {
            final int which = i;
            TextView tab = button(sheets.get(i).name, i == currentSheet);
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tp.rightMargin = Ui.dp(host, 6);
            tab.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    currentSheet = which;
                    renderXlsx();
                }
            });
            tabs.addView(tab, tp);
        }
        tabsScroll.addView(tabs);
        root.addView(tabsScroll, wide(8));
        if (sheet.rows.isEmpty()) {
            TextView empty = heading("No rows yet. Tap Add row to start.");
            root.addView(empty);
        } else {
            int shownRows = Math.min(sheet.rows.size(), MAX_ROWS);
            int shownCols = 1;
            for (int r = 0; r < shownRows; r++) {
                shownCols = Math.max(shownCols, Math.min(MAX_COLS, sheet.rows.get(r).size()));
            }
            HorizontalScrollView across = new HorizontalScrollView(host);
            across.setHorizontalScrollBarEnabled(true);
            LinearLayout grid = new LinearLayout(host);
            grid.setOrientation(LinearLayout.VERTICAL);
            LinearLayout head = new LinearLayout(host);
            head.setOrientation(LinearLayout.HORIZONTAL);
            TextView corner = heading("");
            corner.setWidth(Ui.dp(host, 34));
            head.addView(corner);
            for (int c = 0; c < shownCols; c++) {
                TextView letter = heading(columnLetter(c));
                letter.setGravity(Gravity.CENTER);
                letter.setWidth(Ui.dp(host, 104));
                head.addView(letter);
            }
            grid.addView(head);
            for (int r = 0; r < shownRows; r++) {
                final int rowAt = r;
                LinearLayout line = new LinearLayout(host);
                line.setOrientation(LinearLayout.HORIZONTAL);
                TextView index = heading(String.valueOf(r + 1));
                index.setWidth(Ui.dp(host, 34));
                line.addView(index);
                for (int c = 0; c < shownCols; c++) {
                    final int colAt = c;
                    EditText cell = new EditText(host);
                    while (sheet.rows.get(rowAt).size() <= colAt) {
                        sheet.rows.get(rowAt).add("");
                    }
                    cell.setText(sheet.rows.get(rowAt).get(colAt));
                    cell.setTextSize(12f);
                    cell.setTypeface(Typeface.MONOSPACE);
                    cell.setTextColor(Ui.TEXT);
                    cell.setSingleLine(true);
                    cell.setBackground(Ui.rounded(host, Ui.BG, Ui.STROKE, 5f));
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
                            if (syncing) {
                                return;
                            }
                            List<String> target = sheet.rows.get(rowAt);
                            while (target.size() <= colAt) {
                                target.add("");
                            }
                            target.set(colAt, s.toString());
                            styleDirty = true;
                            pushXlsx();
                        }
                    });
                    line.addView(cell, new LinearLayout.LayoutParams(Ui.dp(host, 104),
                            ViewGroup.LayoutParams.WRAP_CONTENT));
                }
                grid.addView(line);
            }
            across.addView(grid);
            root.addView(across, wide(6));
            if (sheet.rows.size() > shownRows) {
                root.addView(heading("Showing the first " + shownRows + " rows."));
            }
        }
        TextView addRow = button("+ Add row", false);
        addRow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sheet.rows.add(new ArrayList<String>());
                styleDirty = true;
                pushXlsx();
                renderXlsx();
            }
        });
        root.addView(addRow);
    }

    private void pushXlsx() {
        StringBuilder out = new StringBuilder();
        for (SheetModel sheet : sheets) {
            if (out.length() > 0) {
                out.append('\n');
            }
            out.append(RULE).append(" Sheet: ").append(sheet.name).append(' ')
                    .append(RULE);
            for (List<String> row : sheet.rows) {
                out.append('\n');
                for (int c = 0; c < row.size(); c++) {
                    if (c > 0) {
                        out.append('\t');
                    }
                    out.append(row.get(c) == null ? "" : row.get(c)
                            .replace('\t', ' ').replace('\n', ' '));
                }
            }
        }
        setEditorText(out.toString());
    }

    private static String columnLetter(int index) {
        StringBuilder out = new StringBuilder();
        int n = index;
        while (n >= 0) {
            out.insert(0, (char) ('A' + (n % 26)));
            n = n / 26 - 1;
        }
        return out.toString();
    }

    // ------------------------------------------------------------- shared

    private void setEditorText(String text) {
        syncing = true;
        int keep = editor.getSelectionStart();
        editor.setText(text);
        if (keep >= 0 && keep <= text.length()) {
            editor.setSelection(keep);
        }
        syncing = false;
    }

    boolean isDirty() {
        return styleDirty;
    }

    void saved() {
        styleDirty = false;
    }

    File saveStyled(File local, String ext, String text, TreeSet<Integer> marks) throws Exception {
        int[] styles = null;
        if ("docx".equals(ext)) {
            styles = docxStyles();
        } else if ("pptx".equals(ext)) {
            styles = pptxStyles();
        }
        return Office.saveStyled(local, ext, text, marks, styles);
    }

    /** Rebuilds the rich view after undo, redo or a text change from outside. */
    void refresh() {
        if (editor == null) {
            return;
        }
        syncing = true;
        String text = editor.getText().toString();
        if ("xlsx".equals(ext)) {
            sheets.clear();
            parseSheets(text);
            if (sheets.isEmpty()) {
                SheetModel sheet = new SheetModel();
                sheet.name = "Sheet1";
                sheet.rows.add(new ArrayList<String>());
                sheets.add(sheet);
            }
            currentSheet = Math.max(0, Math.min(sheets.size() - 1, currentSheet));
            syncing = false;
            renderXlsx();
            return;
        }
        if ("docx".equals(ext)) {
            List<Row> old = new ArrayList<Row>(rows);
            rows.clear();
            body.removeAllViews();
            String[] lines = text.split("\n", -1);
            for (int i = 0; i < lines.length; i++) {
                int mask = i < old.size() ? old.get(i).mask : 0;
                int orig = i < old.size() ? old.get(i).orig : -1;
                addDocxRow(lines[i], mask, orig);
            }
            TextView add = button("+ Paragraph", false);
            add.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Row row = addDocxRow("", Office.STYLE_BOLD, -1);
                    applyDocxMask(row);
                    activeRow = row;
                    row.field.requestFocus();
                    styleDirty = true;
                    pushDocx();
                }
            });
            body.addView(add, wide(8));
        } else {
            slides.clear();
            rows.clear();
            body.removeAllViews();
            String[] lines = text.split("\n", -1);
            for (String line : lines) {
                Integer num = slideNumber(line);
                if (num != null) {
                    SlideCard card = new SlideCard();
                    card.number = num;
                    slides.add(card);
                } else if (!slides.isEmpty()) {
                    SlideCard card = slides.get(slides.size() - 1);
                    addSlideRow(card, line, 0, -1, card.rows.isEmpty());
                }
            }
            for (SlideCard card : slides) {
                addSlideCardBody(card);
            }
        }
        syncing = false;
    }
}
