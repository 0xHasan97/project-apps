package com.everythingmoe.app;

import android.app.Activity;
import android.content.Intent;
import android.database.Cursor;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.StatFs;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebSettings;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * One screen for three jobs: the diagnostics panel (version, WebView, memory and the
 * catalog audit), the storage breakdown by media type, and the command palette that
 * jumps to any main screen. On wide screens it splits into two panes.
 */
public class DiagnosticsActivity extends Activity {

    private final List<TextView> commandRows = new ArrayList<TextView>();
    private final List<String> commandNames = new ArrayList<String>();
    private final List<Class<?>> commandTargets = new ArrayList<Class<?>>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Themes.apply(this);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(Ui.background(this));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 8));
        TextView back = Ui.label(this, R.string.lbl_sym_2190, 22f, Ui.TEXT, true);
        back.setPadding(0, 0, Ui.dp(this, 12), 0);
        back.setContentDescription("Back");
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        head.addView(back);
        head.addView(Ui.label(this, R.string.lbl_diagnostics, 20f, Ui.TEXT, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(head);

        LinearLayout body;
        boolean wide = getResources().getConfiguration().screenWidthDp >= 720;
        if (wide) {
            // Two-pane layout: the diagnostics and command palette on the left, storage on the right.
            body = new LinearLayout(this);
            body.setOrientation(LinearLayout.HORIZONTAL);
            body.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 14), Ui.dp(this, 14));
            LinearLayout left = new LinearLayout(this);
            left.setOrientation(LinearLayout.VERTICAL);
            LinearLayout right = new LinearLayout(this);
            right.setOrientation(LinearLayout.VERTICAL);
            right.setPadding(Ui.dp(this, 14), 0, 0, 0);
            body.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
            body.addView(right, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
            root.addView(body, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            fillDiagnostics(left);
            fillPalette(left);
            fillStorage(right);
        } else {
            ScrollView scroll = new ScrollView(this);
            body = new LinearLayout(this);
            body.setOrientation(LinearLayout.VERTICAL);
            body.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 14), Ui.dp(this, 24));
            scroll.addView(body);
            root.addView(scroll, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            fillDiagnostics(body);
            fillStorage(body);
            fillPalette(body);
        }
        setContentView(root);
    }

    private TextView card(LinearLayout parent) {
        TextView view = new TextView(this);
        view.setTextSize(12f);
        view.setTextColor(Ui.TEXT);
        view.setTypeface(android.graphics.Typeface.MONOSPACE);
        view.setLineSpacing(Ui.dp(this, 2), 1f);
        view.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 14f));
        view.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(this, 12);
        parent.addView(view, lp);
        return view;
    }

    private TextView heading(LinearLayout parent, int label) {
        TextView view = Ui.label(this, label, 11f, Ui.TEXT_DIM, true);
        view.setLetterSpacing(0.12f);
        view.setPadding(Ui.dp(this, 4), Ui.dp(this, 2), 0, Ui.dp(this, 8));
        parent.addView(view);
        return view;
    }

    private void fillDiagnostics(LinearLayout parent) {
        heading(parent, R.string.lbl_diagnostics);
        StringBuilder out = new StringBuilder();
        String version = "?";
        try {
            version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Throwable bad) {
        }
        String ua = "";
        try {
            ua = WebSettings.getDefaultUserAgent(this);
        } catch (Throwable bad) {
        }
        Runtime rt = Runtime.getRuntime();
        long used = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024);
        out.append("App: ").append(getPackageName()).append("  ").append(version).append('\n');
        out.append("Android: ").append(Build.VERSION.RELEASE).append(" (API ")
                .append(Build.VERSION.SDK_INT).append(")\n");
        out.append("WebView: ").append(ua.length() > 0 ? ua : "unknown").append('\n');
        out.append(String.format(Locale.US, "Java heap: %d MB used of %d MB%n",
                used, rt.totalMemory() / (1024 * 1024)));
        out.append("Glass blur: ").append(Glass.available() ? "available" : "not available").append('\n');
        out.append("Catalog audit:\n").append(Catalog.audit(this));
        card(parent).setText(out.toString());
    }

    private void fillStorage(LinearLayout parent) {
        heading(parent, R.string.lbl_storage_breakdown);
        StringBuilder out = new StringBuilder();
        long total = 0;
        long free = 0;
        try {
            StatFs stat = new StatFs(Environment.getDataDirectory().getAbsolutePath());
            total = stat.getTotalBytes();
            free = stat.getAvailableBytes();
        } catch (Throwable bad) {
        }
        out.append("This phone: ").append(MediaFile.size(total - free)).append(" used  \u00b7  ")
                .append(MediaFile.size(total)).append(" total\n\n");
        if (!MediaLibraryActivity.mediaPermitted(this)) {
            out.append("Allow media access to see the breakdown by type.");
            card(parent).setText(out.toString());
            return;
        }
        long[] counts = new long[4];
        long[] bytes = new long[4];
        Cursor cursor = null;
        try {
            cursor = getContentResolver().query(MediaStore.Files.getContentUri("external"),
                    new String[]{MediaStore.Files.FileColumns.MEDIA_TYPE,
                            MediaStore.Files.FileColumns.SIZE}, null, null, null);
            while (cursor != null && cursor.moveToNext()) {
                int type = cursor.getInt(0);
                long size = Math.max(0, cursor.getLong(1));
                int at = type == MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE ? 0
                        : type == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO ? 1
                        : type == MediaStore.Files.FileColumns.MEDIA_TYPE_AUDIO ? 2 : 3;
                counts[at]++;
                bytes[at] += size;
            }
        } catch (Throwable bad) {
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        String[] names = {"Photos", "Videos", "Audio", "Other files"};
        for (int i = 0; i < names.length; i++) {
            out.append(String.format(Locale.US, "%-12s %6d  %s%n",
                    names[i], counts[i], MediaFile.size(bytes[i])));
        }
        card(parent).setText(out.toString());
    }

    private void fillPalette(LinearLayout parent) {
        heading(parent, R.string.lbl_command_palette);
        final EditText filter = new EditText(this);
        filter.setHint("Type a screen name");
        filter.setTextColor(Ui.TEXT);
        filter.setHintTextColor(Ui.HINT);
        filter.setTextSize(13f);
        filter.setSingleLine(true);
        filter.setInputType(InputType.TYPE_CLASS_TEXT);
        filter.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 10f));
        filter.setPadding(Ui.dp(this, 12), Ui.dp(this, 9), Ui.dp(this, 12), Ui.dp(this, 9));
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        flp.bottomMargin = Ui.dp(this, 8);
        parent.addView(filter, flp);

        addCommand(parent, "Browser", BrowserActivity.class);
        addCommand(parent, "Files", MyFilesActivity.class);
        addCommand(parent, "Media library", MediaLibraryActivity.class);
        addCommand(parent, "Downloads", DownloadsActivity.class);
        addCommand(parent, "Offline toolbox", OfflineToolboxActivity.class);
        addCommand(parent, "Themes", ThemesActivity.class);
        addCommand(parent, "Settings", SettingsActivity.class);

        filter.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                String needle = s.toString().trim().toLowerCase(Locale.US);
                for (int i = 0; i < commandRows.size(); i++) {
                    String name = commandNames.get(i).toLowerCase(Locale.US);
                    commandRows.get(i).setVisibility(
                            needle.length() == 0 || name.contains(needle) ? View.VISIBLE : View.GONE);
                }
            }
        });
    }

    private void addCommand(LinearLayout parent, String name, final Class<?> target) {
        TextView row = new TextView(this);
        row.setText(name);
        row.setTextSize(13f);
        row.setTextColor(Ui.TEXT);
        row.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 10f));
        row.setPadding(Ui.dp(this, 12), Ui.dp(this, 11), Ui.dp(this, 12), Ui.dp(this, 11));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(this, 6);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(DiagnosticsActivity.this, target));
            }
        });
        parent.addView(row, lp);
        commandRows.add(row);
        commandNames.add(name);
        commandTargets.add(target);
    }
}
