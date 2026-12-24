package com.everythingmoe.app;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Environment;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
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
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;

/**
 * A tiny web page served from this phone while the screen is open. A computer or another
 * phone on the same Wi-Fi opens the address in a browser, picks files to send into the
 * app's Incoming folder, and downloads files from this phone's storage.
 */
public class WifiShareActivity extends Activity {

    private ServerSocket server;
    private volatile boolean running;
    private int port;
    private String token = "";
    private String address = "";
    private File received;
    private Thread worker;
    private TextView status;
    private EditText urlField;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Themes.apply(this);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(Ui.background(this));
        root.setPadding(Ui.dp(this, 18), Ui.dp(this, 18), Ui.dp(this, 18), Ui.dp(this, 18));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(android.view.Gravity.CENTER_VERTICAL);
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
        head.addView(Ui.label(this, R.string.lbl_wi_fi_file_transfer, 20f, Ui.TEXT, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(head, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, Ui.dp(this, 14), 0, Ui.dp(this, 14));
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                0, 1f));
        setContentView(root);

        received = new File(getExternalFilesDir(null), "Incoming");
        if (!received.exists()) {
            received.mkdirs();
        }

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 14f));
        card.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 14));
        body.addView(card);

        card.addView(Ui.label(this, R.string.lbl_open_this_address_in,
                14f, Ui.TEXT, true));
        status = Ui.label(this, R.string.lbl_starting_the_server, 13f, Ui.ACCENT, true);
        status.setTextIsSelectable(true);
        status.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 6));
        card.addView(status);

        final EditText url = new EditText(this);
        urlField = url;
        url.setTextSize(13f);
        url.setTextColor(Ui.TEXT);
        url.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        url.setBackground(Ui.rounded(this, Ui.SURFACE_ALT, Ui.STROKE, 10f));
        url.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));
        card.addView(url, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        View copy = Ui.label(this, R.string.lbl_copy_address, 12f, Ui.ACCENT, true);
        copy.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 4));
        copy.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                android.content.ClipboardManager clipboard =
                        (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                if (clipboard != null && url.getText().length() > 0) {
                    clipboard.setPrimaryClip(android.content.ClipData.newPlainText(
                            "EverythingMoe transfer", url.getText().toString()));
                    Toast.makeText(WifiShareActivity.this, "Address copied",
                            Toast.LENGTH_SHORT).show();
                }
            }
        });
        card.addView(copy);

        LinearLayout notice = new LinearLayout(this);
        notice.setOrientation(LinearLayout.VERTICAL);
        notice.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 14f));
        notice.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 14));
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        np.topMargin = Ui.dp(this, 12);
        body.addView(notice, np);
        notice.addView(Ui.label(this, R.string.lbl_how_it_works, 14f, Ui.TEXT, true));
        notice.addView(Ui.label(this,
                "The page shows the files on this phone. Tap a file to download it. "
                        + "Use Send a file on the page to upload from the other device; "
                        + "received files land in Incoming and show in the Files room. "
                        + "The server stops when you leave this screen, and anyone on the "
                        + "same Wi-Fi with the address can open it.", 12.5f, Ui.TEXT_DIM, false));
        TextView where = Ui.label(this,
                getString(R.string.lbl_incoming_folder, received.getAbsolutePath()),
                12f, Ui.HINT, false);
        where.setPadding(0, Ui.dp(this, 8), 0, 0);
        where.setTextIsSelectable(true);
        notice.addView(where);

        startServer();
    }

    private void startServer() {
        for (int tryPort : new int[]{8080, 8081, 0}) {
            try {
                server = new ServerSocket(tryPort);
                port = server.getLocalPort();
                break;
            } catch (Throwable ignored) {
                server = null;
            }
        }
        if (server == null) {
            status.setText("Could not start the server");
            return;
        }
        byte[] raw = new byte[9];
        new SecureRandom().nextBytes(raw);
        StringBuilder hex = new StringBuilder();
        for (byte b : raw) {
            hex.append(String.format(Locale.US, "%02x", b & 0xff));
        }
        token = hex.toString();
        String ip = wifiAddress();
        address = ip.length() > 0
                ? "http://" + ip + ":" + port + "/t/" + token + "/"
                : "";
        if (address.length() == 0) {
            status.setText("Connect this phone to Wi-Fi first, then come back");
        } else {
            status.setText(address);
            if (urlField != null) {
                urlField.setText(address);
            }
        }
        running = true;
        worker = Bg.thread(new Runnable() {
            @Override
            public void run() {
                while (running) {
                    try {
                        final Socket client = server.accept();
                        Bg.start(new Runnable() {
                            @Override
                            public void run() {
                                handle(client);
                            }
                        });
                    } catch (Throwable ignored) {
                        break;
                    }
                }
            }
        }, "wifi-share-accept");
        worker.start();
    }

    private static String wifiAddress() {
        try {
            Enumeration<NetworkInterface> all = NetworkInterface.getNetworkInterfaces();
            while (all != null && all.hasMoreElements()) {
                NetworkInterface ni = all.nextElement();
                if (!ni.isUp() || ni.isLoopback()) {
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
        } catch (Throwable ignored) {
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
                    } catch (Throwable ignored) {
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
            if (method.equals("GET") && (path.equals("") || path.equals("/"))) {
                respond(out, 200, "text/html; charset=utf-8", page().getBytes("UTF-8"));
            } else if (method.equals("POST") && path.startsWith("/upload")) {
                String name = "";
                int q = path.indexOf("?name=");
                if (q >= 0) {
                    name = URLDecoder.decode(path.substring(q + 6), "UTF-8");
                }
                File targetFile = safeIncoming(name);
                if (targetFile == null) {
                    respond(out, 400, "text/plain", "Bad file name".getBytes("UTF-8"));
                } else if (length > 500L * 1024L * 1024L) {
                    respond(out, 413, "text/plain", "File is too large".getBytes("UTF-8"));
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
            } else if (method.equals("GET") && path.startsWith("/file?path=")) {
                String rel = URLDecoder.decode(path.substring(11), "UTF-8");
                File base = browseRoot();
                File wanted = new File(base, rel);
                String canonical = wanted.getCanonicalPath();
                String basePath = base.getCanonicalPath();
                if (!canonical.equals(basePath) && !canonical.startsWith(basePath + File.separator)) {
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
            } else {
                respond(out, 404, "text/plain", "Not found".getBytes("UTF-8"));
            }
            out.flush();
            client.close();
        } catch (Throwable ignored) {
            try {
                client.close();
            } catch (Throwable ignored2) {
            }
        }
    }

    private File browseRoot() {
        try {
            File storage = Environment.getExternalStorageDirectory();
            if (AllFiles.granted(this) && storage != null && storage.canRead()) {
                return storage;
            }
        } catch (Throwable ignored) {
        }
        File external = getExternalFilesDir(null);
        return external != null ? external : getFilesDir();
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
        File made = new File(received, clean);
        String base = received.getAbsolutePath();
        while (made.exists()) {
            made = new File(received, "1_" + clean);
            if (made.getParentFile() == null
                    || !made.getParentFile().getAbsolutePath().equals(base)) {
                return null;
            }
        }
        return made;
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

    private String page() {
        StringBuilder html = new StringBuilder();
        html.append("<!doctype html><meta name=viewport content='width=device-width'>")
                .append("<title>EverythingMoe transfer</title>")
                .append("<style>body{font-family:sans-serif;margin:16px;background:#111;color:#eee}")
                .append("a{color:#6cf;display:block;padding:6px 0}button{padding:10px 16px}</style>")
                .append("<h2>Send a file to the phone</h2>")
                .append("<input type=file id=f onchange='up(this.files[0])'> <span id=s></span>")
                .append("<script>async function up(f){if(!f)return;document.getElementById('s')")
                .append(".textContent='Sending...';let r=await fetch('upload?name='+")
                .append("encodeURIComponent(f.name),{method:'POST',body:f});")
                .append("document.getElementById('s').textContent=await r.text();}</script>")
                .append("<h2>Files on the phone</h2>");
        File base = browseRoot();
        List<File> entries = new ArrayList<File>();
        appendEntries(base, entries, 0);
        if (entries.isEmpty()) {
            html.append("<p>No files to show.</p>");
        }
        for (File file : entries) {
            String rel;
            try {
                rel = base.toURI().relativize(file.toURI()).getPath();
            } catch (Throwable e) {
                rel = file.getName();
            }
            try {
                html.append("<a href='file?path=")
                        .append(URLEncoder.encode(rel, "UTF-8").replace("+", "%20"))
                        .append("'>").append(escapeHtml(rel)).append("  (")
                        .append(DownloadSize.size(file.length())).append(")</a>");
            } catch (Throwable ignored) {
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
        } catch (Throwable ignored) {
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
        running = false;
        try {
            if (server != null) {
                server.close();
            }
        } catch (Throwable ignored) {
        }
        super.onDestroy();
    }
}
