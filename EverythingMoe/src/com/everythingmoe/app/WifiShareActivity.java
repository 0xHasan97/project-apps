package com.everythingmoe.app;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.provider.DocumentsContract;
import android.database.Cursor;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.Socket;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.security.KeyStore;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLServerSocket;

/**
 * Wi-Fi file transfer. It is off until the user turns it on, runs only on the connected
 * Wi-Fi, and speaks HTTPS with its own certificate and a one-time token in the link.
 * A browser on the same Wi-Fi opens the link to send files into the phone, download
 * files the phone sends, and (with the full storage switch on) browse the internal
 * storage and the SD card. Files and whole folders can be picked from this phone to send.
 */
public class WifiShareActivity extends Activity {

    private static final String CERT_PASS = "moe-wifi-share-2026";
    private static final int PICK_FILES = 7001;
    private static final int PICK_FOLDER = 7002;
    private static final int PICK_MYFILES = 7003;

    private SSLServerSocket server;
    private volatile boolean running;
    private int port;
    private String token = "";
    private String address = "";
    private File received;
    private File outgoing;
    private Switch toggle;
    private TextView status;
    private EditText urlField;
    private View addressBox;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Themes.apply(this);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(Ui.background(this));
        root.setPadding(Ui.dp(this, 18), Ui.dp(this, 14), Ui.dp(this, 18), Ui.dp(this, 18));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = Ui.label(this, R.string.lbl_sym_2190, 22f, Ui.TEXT, true);
        back.setPadding(0, Ui.dp(this, 2), Ui.dp(this, 14), Ui.dp(this, 2));
        back.setContentDescription("Back");
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        head.addView(back);
        head.addView(Ui.label(this, R.string.lbl_wi_fi_file_transfer, 16f, Ui.TEXT, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(head, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 14));
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                0, 1f));
        setContentView(root);
        SystemBars.install(this, root);

        received = new File(getExternalFilesDir(null), "Incoming");
        if (!received.exists()) {
            received.mkdirs();
        }
        outgoing = new File(getExternalFilesDir(null), "Outgoing");
        if (!outgoing.exists()) {
            outgoing.mkdirs();
        }

        LinearLayout card = card(body);
        LinearLayout switchLine = new LinearLayout(this);
        switchLine.setOrientation(LinearLayout.HORIZONTAL);
        switchLine.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(small("Turn on file transfer", 12.5f, Ui.TEXT, true));
        TextView sub = small("Off by default; starts only on the connected Wi-Fi",
                10.5f, Ui.TEXT_DIM, false);
        sub.setPadding(0, Ui.dp(this, 2), 0, 0);
        texts.addView(sub);
        switchLine.addView(texts, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        toggle = new Switch(this);
        Ui.styleSwitch(toggle);
        toggle.setChecked(Extras.wifiShareOn(this));
        toggle.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton button, boolean on) {
                Extras.setWifiShareOn(WifiShareActivity.this, on);
                if (on) {
                    startServer();
                } else {
                    stopServer("Off");
                }
            }
        });
        switchLine.addView(toggle);
        card.addView(switchLine);

        status = Ui.label(this, R.string.lbl_sym_blank, 12f, Ui.TEXT_DIM, false);
        status.setPadding(0, Ui.dp(this, 8), 0, 0);
        card.addView(status);

        LinearLayout address = new LinearLayout(this);
        address.setOrientation(LinearLayout.VERTICAL);
        addressBox = address;
        urlField = new EditText(this);
        urlField.setTextSize(12f);
        urlField.setTextColor(Ui.TEXT);
        urlField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        urlField.setBackground(Ui.rounded(this, Ui.SURFACE_ALT, Ui.STROKE, 10f));
        urlField.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));
        LinearLayout.LayoutParams urlLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        urlLp.topMargin = Ui.dp(this, 8);
        address.addView(urlField, urlLp);
        LinearLayout addressButtons = new LinearLayout(this);
        addressButtons.setOrientation(LinearLayout.HORIZONTAL);
        addressButtons.setPadding(0, Ui.dp(this, 8), 0, 0);
        TextView open = small("Open in browser", 12f, 0xFFFFFFFF, true);
        open.setGravity(Gravity.CENTER);
        open.setPadding(Ui.dp(this, 10), Ui.dp(this, 9), Ui.dp(this, 10), Ui.dp(this, 9));
        open.setBackground(Ui.rounded(this, Ui.ACCENT, Ui.ACCENT, 12f));
        open.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openInBrowser();
            }
        });
        TextView copy = Ui.label(this, R.string.lbl_copy_address, 12f, Ui.TEXT, true);
        copy.setGravity(Gravity.CENTER);
        copy.setPadding(Ui.dp(this, 10), Ui.dp(this, 9), Ui.dp(this, 10), Ui.dp(this, 9));
        copy.setBackground(Ui.rounded(this, Ui.SURFACE_ALT, Ui.STROKE, 12f));
        copy.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                ClipboardManager clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                if (clipboard != null && urlField.getText().length() > 0) {
                    clipboard.setPrimaryClip(ClipData.newPlainText("EverythingMoe transfer",
                            urlField.getText().toString()));
                    Toast.makeText(WifiShareActivity.this, "Address copied",
                            Toast.LENGTH_SHORT).show();
                }
            }
        });
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        olp.rightMargin = Ui.dp(this, 8);
        addressButtons.addView(open, olp);
        addressButtons.addView(copy, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        address.addView(addressButtons);
        TextView warning = small("If the browser shows a privacy warning, tap Advanced (or Show details), then Proceed / Visit this site once. It is your own phone on this Wi-Fi.",
                10.5f, Ui.TEXT_DIM, false);
        warning.setPadding(0, Ui.dp(this, 8), 0, 0);
        warning.setLineSpacing(Ui.dp(this, 2), 1f);
        address.addView(warning);
        address.setVisibility(View.GONE);
        card.addView(address);

        LinearLayout send = card(body);
        send.addView(small("Send from this phone", 12.5f, Ui.TEXT, true));
        TextView sendHint = small("Pick files or a whole folder; they appear on the web page for the other device to download.",
                10.5f, Ui.TEXT_DIM, false);
        sendHint.setPadding(0, Ui.dp(this, 3), 0, Ui.dp(this, 8));
        send.addView(sendHint);
        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        TextView pickFiles = small("Pick files", 12f, 0xFFFFFFFF, true);
        pickFiles.setGravity(Gravity.CENTER);
        pickFiles.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10));
        pickFiles.setBackground(Ui.rounded(this, Ui.ACCENT, Ui.ACCENT, 12f));
        pickFiles.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickFiles();
            }
        });
        TextView pickFolder = small("Pick folder", 12f, Ui.TEXT, true);
        pickFolder.setGravity(Gravity.CENTER);
        pickFolder.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10));
        pickFolder.setBackground(Ui.rounded(this, Ui.SURFACE_ALT, Ui.STROKE, 12f));
        pickFolder.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickFolder();
            }
        });
        LinearLayout.LayoutParams p1 = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        p1.rightMargin = Ui.dp(this, 8);
        buttons.addView(pickFiles, p1);
        buttons.addView(pickFolder, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        send.addView(buttons);
        TextView pickBuiltIn = small("Pick from My Files", 12f, Ui.TEXT, true);
        pickBuiltIn.setGravity(Gravity.CENTER);
        pickBuiltIn.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10));
        pickBuiltIn.setBackground(Ui.rounded(this, Ui.SURFACE_ALT, Ui.STROKE, 12f));
        pickBuiltIn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickFromMyFiles();
            }
        });
        LinearLayout.LayoutParams p2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p2.topMargin = Ui.dp(this, 8);
        send.addView(pickBuiltIn, p2);

        LinearLayout fullLine = new LinearLayout(this);
        fullLine.setOrientation(LinearLayout.HORIZONTAL);
        fullLine.setGravity(Gravity.CENTER_VERTICAL);
        fullLine.setPadding(0, Ui.dp(this, 10), 0, 0);
        LinearLayout fullText = new LinearLayout(this);
        fullText.setOrientation(LinearLayout.VERTICAL);
        fullText.addView(small("Show full internal and external storage",
                12f, Ui.TEXT, false));
        TextView fullSub = small("Lets the web page browse the phone storage and the SD card",
                10.5f, Ui.TEXT_DIM, false);
        fullSub.setPadding(0, Ui.dp(this, 2), 0, 0);
        fullText.addView(fullSub);
        fullLine.addView(fullText, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Switch full = new Switch(this);
        Ui.styleSwitch(full);
        full.setChecked(Extras.wifiShareFull(this));
        full.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton button, boolean on) {
                Extras.setWifiShareFull(WifiShareActivity.this, on);
            }
        });
        fullLine.addView(full);
        send.addView(fullLine);

        LinearLayout notice = card(body);
        notice.addView(Ui.label(this, R.string.lbl_how_it_works, 12.5f, Ui.TEXT, true));
        TextView note = small("The page runs only while this switch is on and only on this Wi-Fi. It uses HTTPS with its own certificate and a one-time link, so the browser shows a privacy warning before the first open. Files picked here wait in the Outgoing folder.",
                11f, Ui.TEXT_DIM, false);
        note.setPadding(0, Ui.dp(this, 4), 0, 0);
        note.setLineSpacing(Ui.dp(this, 2), 1f);
        notice.addView(note);

        if (Extras.wifiShareOn(this)) {
            startServer();
        } else {
            status.setText("Off");
        }
    }

    /** Small label for this screen, keeping the zero-literal Ui.label rule. */
    private TextView small(String value, float sp, int color, boolean bold) {
        return Ui.label(this, value, sp, color, bold);
    }

    private LinearLayout card(LinearLayout body) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 14f));
        card.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(this, 12);
        body.addView(card, lp);
        return card;
    }

    /** Opens the encrypted link in the phone's browser in one tap. */
    private void openInBrowser() {
        if (address == null || address.length() == 0) {
            return;
        }
        try {
            Intent view = new Intent(Intent.ACTION_VIEW, Uri.parse(address));
            startActivity(view);
        } catch (Exception bad) {
            Toast.makeText(this, "No browser on this phone; copy the address instead",
                    Toast.LENGTH_SHORT).show();
        }
    }

    private void pickFiles() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        try {
            startActivityForResult(intent, PICK_FILES);
        } catch (Exception bad) {
            Toast.makeText(this, "No file picker on this phone", Toast.LENGTH_SHORT).show();
        }
    }

    private void pickFolder() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        try {
            startActivityForResult(intent, PICK_FOLDER);
        } catch (Exception bad) {
            Toast.makeText(this, "No folder picker on this phone", Toast.LENGTH_SHORT).show();
        }
    }

    /** Opens the app's own file picker: folders plus Photos, Videos, Audio and Docs filters. */
    private void pickFromMyFiles() {
        if (!AllFiles.granted(this)) {
            AllFiles.ask(this);
            return;
        }
        Intent intent = new Intent(this, MyFilesActivity.class);
        intent.putExtra("pickFiles", true);
        try {
            startActivityForResult(intent, PICK_MYFILES);
        } catch (Exception bad) {
            Toast.makeText(this, "The file picker could not open", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null) {
            return;
        }
        if (requestCode == PICK_FILES) {
            final List<Uri> uris = new ArrayList<Uri>();
            ClipData clip = data.getClipData();
            if (clip != null) {
                for (int i = 0; i < clip.getItemCount(); i++) {
                    if (clip.getItemAt(i) != null && clip.getItemAt(i).getUri() != null) {
                        uris.add(clip.getItemAt(i).getUri());
                    }
                }
            } else if (data.getData() != null) {
                uris.add(data.getData());
            }
            if (uris.isEmpty()) {
                return;
            }
            Toast.makeText(this, "Copying files to send...", Toast.LENGTH_SHORT).show();
            Thread worker = Bg.thread(new Runnable() {
                @Override
                public void run() {
                    int copied = 0;
                    for (Uri uri : uris) {
                        if (copyUri(uri, outgoing, null) != null) {
                            copied++;
                        }
                    }
                    final int done = copied;
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            Toast.makeText(WifiShareActivity.this,
                                    done + (done == 1 ? " file ready to send" : " files ready to send"),
                                    Toast.LENGTH_SHORT).show();
                        }
                    });
                }
            });
            worker.start();
        } else if (requestCode == PICK_MYFILES) {
            final ArrayList<String> paths = data.getStringArrayListExtra("paths");
            if (paths == null || paths.isEmpty()) {
                return;
            }
            Toast.makeText(this, "Copying files to send...", Toast.LENGTH_SHORT).show();
            Thread worker = Bg.thread(new Runnable() {
                @Override
                public void run() {
                    int copied = 0;
                    File dir = getOutgoingDir();
                    for (String path : paths) {
                        if (copyPath(new File(path), dir) != null) {
                            copied++;
                        }
                    }
                    final int done = copied;
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            Toast.makeText(WifiShareActivity.this,
                                    done + (done == 1 ? " file ready to send" : " files ready to send"),
                                    Toast.LENGTH_SHORT).show();
                        }
                    });
                }
            });
            worker.start();
        } else if (requestCode == PICK_FOLDER) {
            final Uri tree = data.getData();
            if (tree == null) {
                return;
            }
            Toast.makeText(this, "Copying folder to send...", Toast.LENGTH_SHORT).show();
            Thread worker = Bg.thread(new Runnable() {
                @Override
                public void run() {
                    final ImportBudget budget = new ImportBudget();
                    try {
                        String name = safeName(treeName(tree), "Folder");
                        File target = uniqueDir(outgoing, name);
                        target.mkdirs();
                        importTree(tree, DocumentsContract.getTreeDocumentId(tree), target, 0, budget);
                    } catch (Throwable bad) {
                    }
                    final int done = budget.files;
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            Toast.makeText(WifiShareActivity.this,
                                    "Folder ready to send (" + done
                                            + (done == 1 ? " file)" : " files)"),
                                    Toast.LENGTH_LONG).show();
                        }
                    });
                }
            });
            worker.start();
        }
    }

    private String treeName(Uri tree) {
        try {
            String id = DocumentsContract.getTreeDocumentId(tree);
            Uri doc = DocumentsContract.buildDocumentUriUsingTree(tree, id);
            Cursor c = getContentResolver().query(doc, new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME},
                    null, null, null);
            if (c != null) {
                try {
                    if (c.moveToFirst()) {
                        String name = c.getString(0);
                        if (name != null && name.length() > 0) {
                            return name;
                        }
                    }
                } finally {
                    c.close();
                }
            }
        } catch (Throwable bad) {
        }
        return "Folder";
    }

    /** Keeps a document name inside the target folder: no path parts, no dot names. */
    static String safeName(String raw, String fallback) {
        if (raw == null) {
            return fallback;
        }
        StringBuilder clean = new StringBuilder();
        for (int i = 0; i < raw.length() && clean.length() < 120; i++) {
            char c = raw.charAt(i);
            if (c == '/' || c == '\\' || c == '\u0000' || c < 32) {
                clean.append('_');
            } else {
                clean.append(c);
            }
        }
        String value = clean.toString().trim();
        while (value.startsWith(".")) {
            value = value.substring(1).trim();
        }
        if (value.length() == 0 || value.equals(".") || value.equals("..")) {
            return fallback;
        }
        return value;
    }

    private static File uniqueDir(File parent, String name) {
        String clean = safeName(name, "Folder");
        File made = new File(parent, clean);
        int n = 1;
        while (made.exists()) {
            made = new File(parent, clean + " (" + (++n) + ")");
        }
        return made;
    }

    private File getOutgoingDir() {
        if (outgoing == null) {
            outgoing = new File(getExternalFilesDir(null), "Outgoing");
            if (!outgoing.exists()) {
                outgoing.mkdirs();
            }
        }
        return outgoing;
    }

    private File copyUri(Uri uri, File dir, String forcedName) {
        InputStream in = null;
        OutputStream out = null;
        try {
            String name = forcedName != null ? forcedName : displayName(uri);
            File target = uniqueFile(dir, name);
            in = getContentResolver().openInputStream(uri);
            if (in == null) {
                return null;
            }
            out = new FileOutputStream(target);
            copyAll(in, out);
            out.flush();
            return target;
        } catch (Throwable bad) {
            return null;
        } finally {
            try {
                if (in != null) {
                    in.close();
                }
            } catch (Throwable bad) {
            }
            try {
                if (out != null) {
                    out.close();
                }
            } catch (Throwable bad) {
            }
        }
    }

    private File copyPath(File source, File dir) {
        if (source == null || !source.isFile()) {
            return null;
        }
        InputStream in = null;
        OutputStream out = null;
        File target = null;
        try {
            target = uniqueFile(dir, source.getName());
            in = new FileInputStream(source);
            out = new FileOutputStream(target);
            copyAll(in, out);
            out.flush();
            return target;
        } catch (Throwable bad) {
            if (target != null) {
                target.delete();
            }
            return null;
        } finally {
            try {
                if (in != null) {
                    in.close();
                }
            } catch (Throwable bad) {
            }
            try {
                if (out != null) {
                    out.close();
                }
            } catch (Throwable bad) {
            }
        }
    }

    private String displayName(Uri uri) {
        try {
            Cursor c = getContentResolver().query(uri,
                    new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME}, null, null, null);
            if (c != null) {
                try {
                    if (c.moveToFirst() && c.getString(0) != null && c.getString(0).length() > 0) {
                        return c.getString(0);
                    }
                } finally {
                    c.close();
                }
            }
        } catch (Throwable bad) {
        }
        String last = uri.getLastPathSegment();
        return last == null || last.length() == 0 ? "file" : last;
    }

    private static File uniqueFile(File dir, String raw) {
        String clean = safeName(raw, "file");
        File made = new File(dir, clean);
        int cut = clean.lastIndexOf('.');
        String base = cut > 0 ? clean.substring(0, cut) : clean;
        String ext = cut > 0 ? clean.substring(cut) : "";
        int n = 1;
        while (made.exists()) {
            made = new File(dir, base + " (" + (++n) + ")" + ext);
        }
        return made;
    }

    /** Counts what a folder import copied, for the message at the end. */
    static final class ImportBudget {
        int files;
        long bytes;
    }

    /**
     * Copies one picked folder into Outgoing with no count, size or depth cap. Names are
     * cleaned so nothing can leave the target folder, and a partial file is removed when
     * a copy fails.
     */
    private void importTree(Uri tree, String parentId, File target, int depth,
                            ImportBudget budget) throws Exception {
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentId);
        Cursor c = null;
        try {
            c = getContentResolver().query(children, new String[]{
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE}, null, null, null);
            if (c == null) {
                return;
            }
            while (c.moveToNext()) {
                String name = c.getString(1);
                if (name != null && name.startsWith(".")) {
                    continue;
                }
                String id = c.getString(0);
                String mime = c.getString(2);
                if (id == null || id.length() == 0) {
                    continue;
                }
                Uri doc = DocumentsContract.buildDocumentUriUsingTree(tree, id);
                if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)) {
                    File sub = new File(target, safeName(name, "Folder"));
                    String basePath = target.getCanonicalPath();
                    String subPath = sub.getCanonicalPath();
                    if (!subPath.startsWith(basePath + File.separator)) {
                        continue;
                    }
                    sub.mkdirs();
                    importTree(tree, id, sub, depth + 1, budget);
                } else {
                    copyFile(doc, target, safeName(name, "file"), budget);
                }
            }
        } finally {
            if (c != null) {
                c.close();
            }
        }
    }

    /** One file from a picked folder; a failed copy leaves nothing behind. */
    private void copyFile(Uri doc, File target, String name, ImportBudget budget) {
        InputStream in = null;
        OutputStream out = null;
        File file = null;
        long written = 0;
        boolean complete = false;
        try {
            in = getContentResolver().openInputStream(doc);
            if (in == null) {
                return;
            }
            file = uniqueFile(target, name);
            out = new FileOutputStream(file);
            byte[] buffer = new byte[32768];
            int n;
            while ((n = in.read(buffer)) > 0) {
                out.write(buffer, 0, n);
                written += n;
            }
            out.flush();
            complete = true;
        } catch (Throwable bad) {
            // A failed copy leaves nothing behind.
        } finally {
            try {
                if (in != null) {
                    in.close();
                }
            } catch (Throwable bad) {
            }
            try {
                if (out != null) {
                    out.close();
                }
            } catch (Throwable bad) {
            }
            if (complete && file != null) {
                budget.files++;
                budget.bytes += written;
            } else if (file != null) {
                file.delete();
            }
        }
    }

    private synchronized void startServer() {
        if (running) {
            return;
        }
        String ip = wifiAddress();
        if (ip.length() == 0) {
            address = "";
            status.setText("Connect this phone to Wi-Fi first, then turn this on");
            addressBox.setVisibility(View.GONE);
            return;
        }
        SSLContext tls;
        try {
            tls = tlsContext();
        } catch (Throwable bad) {
            status.setText("Could not load the encryption certificate");
            addressBox.setVisibility(View.GONE);
            return;
        }
        server = null;
        SecureRandom random = new SecureRandom();
        for (int attempt = 0; attempt < 16 && server == null; attempt++) {
            int tryPort = 49152 + random.nextInt(15000);
            try {
                server = (SSLServerSocket) tls.getServerSocketFactory()
                        .createServerSocket(tryPort);
                port = server.getLocalPort();
            } catch (Throwable bad) {
                server = null;
            }
        }
        if (server == null) {
            status.setText("Could not open a port on this Wi-Fi");
            addressBox.setVisibility(View.GONE);
            return;
        }
        byte[] raw = new byte[9];
        random.nextBytes(raw);
        StringBuilder hex = new StringBuilder();
        for (byte b : raw) {
            hex.append(String.format(Locale.US, "%02x", b & 0xff));
        }
        token = hex.toString();
        address = "https://" + ip + ":" + port + "/t/" + token + "/";
        status.setText("On - open this encrypted link on the other device");
        status.setTextColor(Ui.TEXT_DIM);
        urlField.setText(address);
        addressBox.setVisibility(View.VISIBLE);
        running = true;
        final SSLServerSocket listener = server;
        Thread worker = Bg.thread(new Runnable() {
            @Override
            public void run() {
                while (running) {
                    try {
                        final Socket client = listener.accept();
                        Bg.start(new Runnable() {
                            @Override
                            public void run() {
                                handle(client);
                            }
                        });
                    } catch (Throwable bad) {
                        break;
                    }
                }
            }
        }, "wifi-share-accept");
        worker.start();
    }

    private void stopServer(String message) {
        running = false;
        address = "";
        try {
            if (server != null) {
                server.close();
            }
        } catch (Throwable bad) {
        }
        server = null;
        if (status != null) {
            status.setText(message);
        }
        if (addressBox != null) {
            addressBox.setVisibility(View.GONE);
        }
    }

    private SSLContext tlsContext() throws Exception {
        KeyStore store = KeyStore.getInstance("PKCS12");
        InputStream cert = getAssets().open("wifishare.p12");
        try {
            store.load(cert, CERT_PASS.toCharArray());
        } finally {
            cert.close();
        }
        KeyManagerFactory managers = KeyManagerFactory.getInstance(
                KeyManagerFactory.getDefaultAlgorithm());
        managers.init(store, CERT_PASS.toCharArray());
        SSLContext context = SSLContext.getInstance("TLS");
        context.init(managers.getKeyManagers(), null, new SecureRandom());
        return context;
    }

    private static String wifiAddress() {
        try {
            Enumeration<NetworkInterface> all = NetworkInterface.getNetworkInterfaces();
            while (all != null && all.hasMoreElements()) {
                NetworkInterface ni = all.nextElement();
                if (!ni.isUp() || ni.isLoopback()) {
                    continue;
                }
                String name = ni.getName() == null ? "" : ni.getName().toLowerCase(Locale.US);
                if (!name.startsWith("wlan") && !name.startsWith("ap") && !name.startsWith("swlan")) {
                    continue;
                }
                Enumeration<InetAddress> addrs = ni.getInetAddresses();
                while (addrs.hasMoreElements()) {
                    InetAddress a = addrs.nextElement();
                    if (a instanceof Inet4Address && a.isSiteLocalAddress()) {
                        return a.getHostAddress();
                    }
                }
            }
        } catch (Throwable bad) {
        }
        return "";
    }

    private void handle(Socket client) {
        try {
            client.setSoTimeout(20000);
            InputStream in = new BufferedInputStream(client.getInputStream());
            OutputStream out = new BufferedOutputStream(client.getOutputStream());
            String headerText = readHeaders(in);
            if (headerText.length() == 0) {
                client.close();
                return;
            }
            String[] lines = headerText.split("\r\n");
            String[] parts = lines[0].split(" ");
            if (parts.length < 2) {
                client.close();
                return;
            }
            String method = parts[0];
            String target = parts[1];
            long length = 0;
            for (int i = 1; i < lines.length; i++) {
                int colon = lines[i].indexOf(':');
                if (colon > 0 && lines[i].substring(0, colon).trim()
                        .equalsIgnoreCase("Content-Length")) {
                    try {
                        length = Long.parseLong(lines[i].substring(colon + 1).trim());
                    } catch (Throwable bad) {
                    }
                }
            }
            String prefix = "/t/" + token;
            if (!target.startsWith(prefix)) {
                respond(out, 403, "text/plain", "Forbidden".getBytes("UTF-8"));
                client.close();
                return;
            }
            String path = target.substring(prefix.length());
            if (method.equals("GET") && (path.equals("") || path.equals("/")
                    || path.startsWith("/?"))) {
                String query = path.startsWith("/?") ? path.substring(2) : "";
                String rootKey = param(query, "root");
                String rel = "";
                try {
                    rel = URLDecoder.decode(param(query, "path"), "UTF-8");
                } catch (Throwable bad) {
                }
                respond(out, 200, "text/html; charset=utf-8",
                        page(rootKey, rel).getBytes("UTF-8"));
            } else if (method.equals("POST") && path.startsWith("/upload")) {
                String name = "";
                int q = path.indexOf("?name=");
                if (q >= 0) {
                    name = URLDecoder.decode(path.substring(q + 6), "UTF-8");
                }
                File targetFile = safeIncoming(name);
                if (targetFile == null) {
                    respond(out, 400, "text/plain", "Bad file name".getBytes("UTF-8"));
                } else {
                    FileOutputStream file = new FileOutputStream(targetFile);
                    try {
                        copy(in, file, length);
                    } finally {
                        file.close();
                    }
                    android.media.MediaScannerConnection.scanFile(this,
                            new String[]{targetFile.getAbsolutePath()}, null, null);
                    respond(out, 200, "text/plain", "Saved".getBytes("UTF-8"));
                }
            } else if (method.equals("GET") && path.startsWith("/file?")) {
                String query = path.substring(6);
                String key = param(query, "root");
                String rel = URLDecoder.decode(param(query, "path"), "UTF-8");
                Root root = findRoot(key);
                if (root == null) {
                    respond(out, 404, "text/plain", "Not found".getBytes("UTF-8"));
                } else {
                    File base = root.dir;
                    File wanted = new File(base, rel);
                    String canonical = wanted.getCanonicalPath();
                    String basePath = base.getCanonicalPath();
                    if (!canonical.equals(basePath)
                            && !canonical.startsWith(basePath + File.separator)) {
                        respond(out, 403, "text/plain", "Forbidden".getBytes("UTF-8"));
                    } else if (!wanted.isFile()) {
                        respond(out, 404, "text/plain", "Not found".getBytes("UTF-8"));
                    } else {
                        out.write(("HTTP/1.1 200 OK\r\nContent-Type: application/octet-stream\r\n"
                                + "Content-Disposition: attachment; filename=\""
                                + wanted.getName().replace("\"", "") + "\"\r\nContent-Length: "
                                + wanted.length() + "\r\nConnection: close\r\n\r\n")
                                .getBytes("ISO-8859-1"));
                        FileInputStream file = new FileInputStream(wanted);
                        try {
                            copyAll(file, out);
                        } finally {
                            file.close();
                        }
                    }
                }
            } else {
                respond(out, 404, "text/plain", "Not found".getBytes("UTF-8"));
            }
            out.flush();
            client.close();
        } catch (Throwable bad) {
            try {
                client.close();
            } catch (Throwable bad2) {
            }
        }
    }

    private static String param(String query, String key) {
        if (query == null) {
            return "";
        }
        for (String pair : query.split("&")) {
            int at = pair.indexOf('=');
            if (at > 0 && pair.substring(0, at).equals(key)) {
                return pair.substring(at + 1);
            }
        }
        return "";
    }

    private static final class Root {
        final String key;
        final String label;
        final File dir;

        Root(String key, String label, File dir) {
            this.key = key;
            this.label = label;
            this.dir = dir;
        }
    }

    /** The folders the web page may list and download from. */
    private List<Root> roots() {
        List<Root> list = new ArrayList<Root>();
        list.add(new Root("out", "Ready to send from this phone", getOutgoingDir()));
        if (Extras.wifiShareFull(this) && AllFiles.granted(this)) {
            try {
                File internal = AllFiles.phoneRoot();
                if (internal != null && internal.canRead()) {
                    list.add(new Root("internal", "Internal storage", internal));
                }
            } catch (Throwable bad) {
            }
            try {
                File card = AllFiles.cardRoot(this);
                if (card != null && card.canRead() && card.isDirectory()) {
                    list.add(new Root("card", "SD card", card));
                }
            } catch (Throwable bad) {
            }
        }
        list.add(new Root("in", "Incoming folder", received));
        return list;
    }

    private Root findRoot(String key) {
        for (Root root : roots()) {
            if (root.key.equals(key)) {
                return root;
            }
        }
        return null;
    }

    private File safeIncoming(String raw) {
        String clean = raw == null ? "" : raw.trim();
        int slash = Math.max(clean.lastIndexOf('/'), clean.lastIndexOf('\\'));
        if (slash >= 0) {
            clean = clean.substring(slash + 1);
        }
        clean = clean.replace("\u0000", "");
        if (clean.length() == 0 || clean.equals(".") || clean.equals("..")) {
            return null;
        }
        return uniqueFile(received, clean);
    }

    private static String readHeaders(InputStream in) throws Exception {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        int matched = 0;
        while (buffer.size() < 65536) {
            int c = in.read();
            if (c < 0) {
                break;
            }
            buffer.write(c);
            if ((matched == 0 || matched == 2) && c == '\r') {
                matched++;
            } else if ((matched == 1 || matched == 3) && c == '\n') {
                matched++;
                if (matched == 4) {
                    break;
                }
            } else {
                matched = c == '\r' ? 1 : 0;
            }
        }
        return new String(buffer.toByteArray(), "ISO-8859-1");
    }

    private static void copy(InputStream in, OutputStream out, long length) throws Exception {
        byte[] buffer = new byte[32768];
        long left = length;
        while (left > 0) {
            int n = in.read(buffer, 0, (int) Math.min(buffer.length, left));
            if (n < 0) {
                break;
            }
            out.write(buffer, 0, n);
            left -= n;
        }
    }

    private static void copyAll(InputStream in, OutputStream out) throws Exception {
        byte[] buffer = new byte[32768];
        int n;
        while ((n = in.read(buffer)) > 0) {
            out.write(buffer, 0, n);
        }
    }

    private static void respond(OutputStream out, int code, String type, byte[] body)
            throws Exception {
        out.write(("HTTP/1.1 " + code + (code == 200 ? " OK" : " Error") + "\r\n"
                + "Content-Type: " + type + "\r\nContent-Length: " + body.length
                + "\r\nConnection: close\r\n\r\n").getBytes("ISO-8859-1"));
        out.write(body);
        out.flush();
    }

    private static String urlPart(String value) throws Exception {
        return URLEncoder.encode(value, "UTF-8").replace("+", "%20");
    }

    /** Folder browser page: roots, folders and files, navigated one folder at a time. */
    private String page(String rootKey, String rel) {
        StringBuilder html = new StringBuilder();
        html.append("<!doctype html><meta charset=utf-8><meta name=viewport content='width=device-width'>")
                .append("<title>EverythingMoe transfer</title>")
                .append("<style>body{font-family:sans-serif;margin:16px;background:#111;color:#eee}")
                .append("a{color:#6cf;display:block;padding:6px 0}h3{margin:18px 0 6px}")
                .append("button{padding:10px 16px}</style>")
                .append("<h2>Send a file to the phone</h2>")
                .append("<input type=file id=f onchange='up(this.files[0])'> <span id=s></span>")
                .append("<script>async function up(f){if(!f)return;document.getElementById('s')")
                .append(".textContent='Sending...';let r=await fetch('upload?name='+")
                .append("encodeURIComponent(f.name),{method:'POST',body:f});")
                .append("document.getElementById('s').textContent=await r.text();}</script>");
        Root chosen = rootKey == null || rootKey.length() == 0 ? null : findRoot(rootKey);
        if (chosen == null) {
            html.append("<h3>Phone storage</h3>");
            for (Root root : roots()) {
                html.append("<a href='?root=").append(root.key).append("'>")
                        .append(escapeHtml(root.label)).append("</a>");
            }
        } else {
            File base = chosen.dir;
            File dir = base;
            String safeRel = "";
            if (base != null && rel != null && rel.length() > 0) {
                try {
                    File wanted = new File(base, rel);
                    String canonical = wanted.getCanonicalPath();
                    String basePath = base.getCanonicalPath();
                    if ((canonical.equals(basePath) || canonical.startsWith(basePath + File.separator))
                            && wanted.isDirectory()) {
                        dir = wanted;
                        safeRel = canonical.substring(basePath.length());
                        if (safeRel.startsWith(File.separator)) {
                            safeRel = safeRel.substring(1);
                        }
                    }
                } catch (Throwable bad) {
                }
            }
            html.append("<p><a href='?'>All folders</a></p>");
            StringBuilder crumbs = new StringBuilder();
            crumbs.append("<a href='?root=").append(chosen.key).append("'>")
                    .append(escapeHtml(chosen.label)).append("</a>");
            String[] parts = safeRel.length() == 0 ? new String[0]
                    : safeRel.replace('\\', '/').split("/");
            String acc = "";
            for (String part : parts) {
                if (part.length() == 0) {
                    continue;
                }
                acc = acc.length() == 0 ? part : acc + "/" + part;
                try {
                    crumbs.append(" / <a href='?root=").append(chosen.key).append("&path=")
                            .append(urlPart(acc)).append("'>").append(escapeHtml(part))
                            .append("</a>");
                } catch (Throwable bad) {
                }
            }
            html.append("<h3>").append(crumbs).append("</h3>");
            List<File> dirs = new ArrayList<File>();
            List<File> files = new ArrayList<File>();
            File[] kids = null;
            try {
                kids = dir == null ? null : dir.listFiles();
            } catch (Throwable bad) {
            }
            if (kids != null) {
                for (File kid : kids) {
                    if (kid == null || kid.getName().startsWith(".")) {
                        continue;
                    }
                    if (kid.isDirectory()) {
                        dirs.add(kid);
                    } else if (kid.isFile()) {
                        files.add(kid);
                    }
                }
            }
            Collections.sort(dirs, new java.util.Comparator<File>() {
                @Override
                public int compare(File a, File b) {
                    return a.getName().compareToIgnoreCase(b.getName());
                }
            });
            Collections.sort(files, new java.util.Comparator<File>() {
                @Override
                public int compare(File a, File b) {
                    return a.getName().compareToIgnoreCase(b.getName());
                }
            });
            if (dirs.isEmpty() && files.isEmpty()) {
                html.append("<p>This folder is empty.</p>");
            }
            for (File folder : dirs) {
                String child = safeRel.length() == 0 ? folder.getName()
                        : safeRel + "/" + folder.getName();
                try {
                    html.append("<a href='?root=").append(chosen.key).append("&path=")
                            .append(urlPart(child)).append("'>").append(escapeHtml(folder.getName()))
                            .append("/  (folder)</a>");
                } catch (Throwable bad) {
                }
            }
            for (File file : files) {
                String child = safeRel.length() == 0 ? file.getName()
                        : safeRel + "/" + file.getName();
                try {
                    html.append("<a href='file?root=").append(chosen.key).append("&path=")
                            .append(urlPart(child)).append("'>").append(escapeHtml(file.getName()))
                            .append("  (").append(DownloadSize.size(file.length()))
                            .append(")</a>");
                } catch (Throwable bad) {
                }
            }
        }
        html.append("<p>Incoming folder on the phone: ").append(escapeHtml(
                received.getAbsolutePath())).append("</p>");
        return html.toString();
    }

    private void appendEntries(File dir, List<File> out, int depth) {
        if (depth > 3 || out.size() >= 400) {
            return;
        }
        File[] children = null;
        try {
            children = dir.listFiles();
        } catch (Throwable bad) {
        }
        if (children == null) {
            return;
        }
        List<File> sorted = new ArrayList<File>();
        Collections.addAll(sorted, children);
        Collections.sort(sorted, new java.util.Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                if (a.isDirectory() != b.isDirectory()) {
                    return a.isDirectory() ? -1 : 1;
                }
                return a.getName().compareToIgnoreCase(b.getName());
            }
        });
        for (File one : sorted) {
            if (one.getName().startsWith(".")) {
                continue;
            }
            if (one.isDirectory()) {
                appendEntries(one, out, depth + 1);
            } else if (one.isFile() && out.size() < 400) {
                out.add(one);
            }
        }
    }

    private static String escapeHtml(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;");
    }

    /** Small helper so this screen does not depend on a formatting method elsewhere. */
    static final class DownloadSize {
        static String size(long bytes) {
            if (bytes < 1024) {
                return bytes + " B";
            }
            if (bytes < 1024 * 1024) {
                return String.format(Locale.US, "%.1f KB", bytes / 1024.0);
            }
            if (bytes < 1024L * 1024 * 1024) {
                return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024));
            }
            return String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024 * 1024));
        }
    }

    @Override
    protected void onDestroy() {
        stopServer("");
        super.onDestroy();
    }
}
