package com.everythingmoe.app;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.net.URL;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The SnapTube-style downloader in Tools: paste a YouTube link, a website page, a
 * direct video file or an HLS/DASH stream, pick what to save from a popup with a
 * thumbnail or logo, and the download runs through the app's Downloads queue.
 */
public class DownloaderActivity extends Activity {

    private EditText input;
    private TextView status;
    private View findButton;
    private boolean busy;
    private boolean gone;
    private int paintedTheme;
    private final Handler main = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Themes.apply(this);
        paintedTheme = Themes.stamp(this);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(Ui.background(this));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 8));
        TextView back = Ui.label(this, "\u2190", 22f, Ui.TEXT, false);
        back.setPadding(Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 4));
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        bar.addView(back);
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.addView(Ui.label(this, "Media downloader", 20f, Ui.TEXT, true));
        titles.addView(Ui.label(this, "YouTube, any website, and direct video links",
                11f, Ui.TEXT_DIM, false));
        bar.addView(titles);
        root.addView(bar);

        ScrollView scroll = new ScrollView(this);
        scroll.setClipToPadding(false);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(Ui.dp(this, 16), Ui.dp(this, 0), Ui.dp(this, 16), Ui.dp(this, 28));
        scroll.addView(content, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        section(content, "Link");
        LinearLayout linkCard = card();
        input = new EditText(this);
        input.setHint("Paste a YouTube, website or video link");
        input.setHintTextColor(Ui.HINT);
        input.setTextColor(Ui.TEXT);
        input.setTextSize(14f);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        input.setImeOptions(EditorInfo.IME_ACTION_GO);
        input.setBackground(Ui.rounded(this, Ui.SURFACE_ALT, Ui.STROKE, 12f));
        input.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        input.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, android.view.KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE) {
                    search();
                    return true;
                }
                return false;
            }
        });
        LinearLayout.LayoutParams inputLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        inputLp.setMargins(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 4));
        linkCard.addView(input, inputLp);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setPadding(Ui.dp(this, 12), Ui.dp(this, 4), Ui.dp(this, 12), Ui.dp(this, 10));
        TextView paste = button("Paste", false);
        paste.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pasteClipboard();
            }
        });
        findButton = button("Find downloads", true);
        findButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                search();
            }
        });
        LinearLayout.LayoutParams pasteLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        pasteLp.rightMargin = Ui.dp(this, 10);
        actions.addView(paste, pasteLp);
        actions.addView(findButton, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 2f));
        linkCard.addView(actions);
        content.addView(linkCard);

        status = Ui.label(this, "", 12f, Ui.TEXT_DIM, false);
        status.setPadding(Ui.dp(this, 4), Ui.dp(this, 6), Ui.dp(this, 4), Ui.dp(this, 4));
        status.setVisibility(View.GONE);
        content.addView(status);

        section(content, "Downloads");
        LinearLayout downloadsCard = card();
        LinearLayout openRow = rowWithText("Download manager",
                "See progress, pause, resume and open saved files");
        openRow.addView(Ui.label(this, "\u203A", 20f, Ui.TEXT_DIM, false));
        openRow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(DownloaderActivity.this, DownloadsActivity.class));
            }
        });
        openRow.setClickable(true);
        downloadsCard.addView(openRow);
        content.addView(downloadsCard);

        section(content, "What can be downloaded");
        LinearLayout about = new LinearLayout(this);
        about.setOrientation(LinearLayout.VERTICAL);
        about.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 16f));
        about.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 14));
        about.addView(Ui.label(this, "Any video, any website", 14f, Ui.TEXT, true));
        TextView body = Ui.label(this,
                "YouTube videos open with every picture quality and a sound track. "
                        + "A website link is scanned for video tags, HLS playlists (.m3u8), "
                        + "DASH manifests (.mpd), direct files and embedded players. "
                        + "Direct video, audio and playlist links download straight away.\n\n"
                        + "While browsing, a round download button appears whenever the page "
                        + "has a video you can save. Tap it to open the same download popup.",
                11.5f, Ui.TEXT_DIM, false);
        body.setLineSpacing(Ui.dp(this, 2), 1f);
        body.setPadding(0, Ui.dp(this, 6), 0, 0);
        about.addView(body);
        content.addView(about);

        setContentView(root);
        SystemBars.install(this, root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (paintedTheme != Themes.stamp(this)) {
            recreate();
        }
    }

    @Override
    protected void onDestroy() {
        gone = true;
        super.onDestroy();
    }

    private void search() {
        if (busy) {
            return;
        }
        String link = input.getText() == null ? "" : input.getText().toString().trim();
        if (link.length() == 0) {
            String pasted = clipboardLink();
            if (pasted.length() == 0) {
                showStatus("Paste a link first, or copy one and tap Paste.", true);
                return;
            }
            link = pasted;
            input.setText(link);
            input.setSelection(link.length());
        }
        final String wanted = Downloader.normalize(link);
        if (wanted.length() == 0) {
            showStatus("That does not look like a link.", true);
            return;
        }
        hideKeyboard();
        setBusy(true);
        showStatus("Looking for media\u2026", false);
        final String query = wanted;
        Thread worker = new Thread(new Runnable() {
            @Override
            public void run() {
                Downloader.Result result = null;
                YouTube.Info youtube = null;
                String failure = null;
                try {
                    result = Downloader.find(query);
                    if (result.picks.isEmpty() && result.youtubeId.length() > 0) {
                        youtube = YouTube.load(result.youtubeId);
                    } else if (result.picks.isEmpty()) {
                        throw new java.io.IOException("Nothing downloadable was found at this link");
                    }
                } catch (Exception e) {
                    String message = e.getMessage();
                    failure = message == null || message.length() == 0
                            ? "Could not read this link" : message;
                }
                final Downloader.Result found = result;
                final YouTube.Info info = youtube;
                final String error = failure;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (gone || isFinishing()) {
                            return;
                        }
                        setBusy(false);
                        if (error != null) {
                            showStatus(error, true);
                            return;
                        }
                        if (info != null) {
                            showStatus("Choose a quality or sound track", false);
                            YouTube.present(DownloaderActivity.this, info);
                            return;
                        }
                        if (found != null && found.picks.size() > 0) {
                            showStatus("Choose what to download", false);
                            showPicks(found);
                            return;
                        }
                        showStatus("Nothing downloadable was found", true);
                    }
                });
            }
        });
        worker.setDaemon(true);
        worker.start();
    }

    private void showPicks(final Downloader.Result result) {
        if (result == null || result.picks.isEmpty()) {
            return;
        }
        final String name = result.title == null || result.title.length() == 0
                ? "Download" : result.title;
        String[] labels = new String[result.picks.size()];
        for (int i = 0; i < labels.length; i++) {
            labels[i] = result.picks.get(i).label;
        }
        String detail = "Choose what to download";
        try {
            String host = new URL(result.pageUrl).getHost();
            if (host != null && host.length() > 0) {
                detail = (host.startsWith("www.") ? host.substring(4) : host)
                        + " \u00b7 choose what to download";
            }
        } catch (Exception ignored) {
        }
        Menus.sheetPicture(this, name, detail, result.imageUrl, labels, -1,
                new Menus.Choice() {
            @Override
            public void picked(int which) {
                if (isFinishing() || which < 0 || which >= result.picks.size()) {
                    return;
                }
                Sniff.Pick pick = result.picks.get(which);
                if (pick.url == null || pick.url.length() == 0) {
                    Toast.makeText(DownloaderActivity.this, pick.label,
                            Toast.LENGTH_LONG).show();
                    return;
                }
                if (pick.dash) {
                    Downloads.startDash(DownloaderActivity.this, name, pick.url, pick.height,
                            result.pageUrl, result.agent);
                } else if (pick.stream) {
                    Downloads.startHls(DownloaderActivity.this, name, pick.url, pick.audioUrl,
                            result.pageUrl, result.agent);
                } else {
                    Downloads.start(DownloaderActivity.this, pick.url,
                            Sniff.nameWith(name, pick.url), pick.mime, result.pageUrl);
                }
            }
        });
    }

    private void pasteClipboard() {
        String text = clipboardText();
        if (text.length() == 0) {
            Toast.makeText(this, "Clipboard is empty", Toast.LENGTH_SHORT).show();
            return;
        }
        input.setText(text);
        input.setSelection(text.length());
    }

    private String clipboardText() {
        try {
            ClipboardManager manager = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (manager == null || !manager.hasPrimaryClip()) {
                return "";
            }
            ClipData clip = manager.getPrimaryClip();
            if (clip == null || clip.getItemCount() == 0) {
                return "";
            }
            CharSequence text = clip.getItemAt(0).coerceToText(this);
            return text == null ? "" : text.toString().trim();
        } catch (Exception e) {
            return "";
        }
    }

    private String clipboardLink() {
        String text = clipboardText();
        if (text.length() == 0) {
            return "";
        }
        Matcher m = Pattern.compile("(?i)https?://[^\\s]+").matcher(text);
        return m.find() ? m.group() : "";
    }

    private void setBusy(boolean value) {
        busy = value;
        if (findButton != null) {
            findButton.setAlpha(value ? 0.45f : 1f);
            findButton.setEnabled(!value);
        }
    }

    private void showStatus(String text, boolean error) {
        if (status == null) {
            return;
        }
        status.setText(text);
        status.setTextColor(error ? Ui.RED : Ui.TEXT_DIM);
        status.setVisibility(text == null || text.length() == 0 ? View.GONE : View.VISIBLE);
    }

    private void hideKeyboard() {
        try {
            InputMethodManager imm = (InputMethodManager) getSystemService(
                    Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.hideSoftInputFromWindow(input.getWindowToken(), 0);
            }
        } catch (Exception ignored) {
        }
    }

    private TextView button(String label, boolean primary) {
        TextView view = Ui.label(this, label, 14f,
                primary ? 0xFFFFFFFF : Ui.TEXT, true);
        view.setGravity(Gravity.CENTER);
        view.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        view.setBackground(primary
                ? Ui.rounded(this, Ui.ACCENT, Ui.ACCENT, 12f)
                : Ui.rounded(this, Ui.SURFACE_ALT, Ui.STROKE, 12f));
        view.setClickable(true);
        return view;
    }

    private void section(LinearLayout parent, String title) {
        TextView label = Ui.label(this, title.toUpperCase(Locale.US), 11f,
                Ui.TEXT_DIM, true);
        label.setLetterSpacing(0.14f);
        label.setPadding(Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 4), Ui.dp(this, 8));
        parent.addView(label);
    }

    private LinearLayout card() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 16f));
        card.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
        return card;
    }

    private LinearLayout rowWithText(String title, String subtitle) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        LinearLayout block = new LinearLayout(this);
        block.setOrientation(LinearLayout.VERTICAL);
        block.addView(Ui.label(this, title, 14f, Ui.TEXT, false));
        if (subtitle != null) {
            TextView sub = Ui.label(this, subtitle, 11f, Ui.TEXT_DIM, false);
            sub.setPadding(0, Ui.dp(this, 3), 0, 0);
            block.addView(sub);
        }
        row.addView(block, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return row;
    }
}
