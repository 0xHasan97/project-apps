package com.everythingmoe.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Environment;
import android.provider.DocumentsContract;

import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Folder access through the Storage Access Framework. EverythingMoe asks Android for
 * folders with its own system picker and keeps the grant across restarts. No broad
 * "All files access" permission is declared or requested; media still comes from
 * MediaStore and the raw roots below only label those media paths.
 */
final class AllFiles {

    /** Request code for ACTION_OPEN_DOCUMENT_TREE. */
    static final int REQ_TREE = 7102;

    /** One folder entry read from a granted folder tree. */
    static final class Doc {
        String id = "";
        String name = "";
        boolean dir;
        long size;
        long mtime;

        String key() {
            return id;
        }
    }

    private AllFiles() {
    }

    // ------------------------------------------------------------- the grant

    /** Every folder the reader allowed, newest grant first, read and write only. */
    static List<Uri> trees(Context context) {
        List<Uri> out = new ArrayList<Uri>();
        if (context == null) {
            return out;
        }
        try {
            for (android.content.UriPermission one
                    : context.getContentResolver().getPersistedUriPermissions()) {
                if (one != null && one.isReadPermission() && one.isWritePermission()
                        && one.getUri() != null) {
                    out.add(one.getUri());
                }
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    static boolean granted(Activity activity) {
        return activity != null && !trees(activity).isEmpty();
    }

    /** True when this exact tree still has a saved grant. */
    static boolean hasTree(Context context, Uri tree) {
        if (context == null || tree == null) {
            return false;
        }
        for (Uri one : trees(context)) {
            if (one.equals(tree)) {
                return true;
            }
        }
        return false;
    }

    /** Opens Android's own folder picker. The result comes back to onActivityResult. */
    static void ask(Activity activity) {
        if (activity == null) {
            return;
        }
        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                    | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            activity.startActivityForResult(intent, REQ_TREE);
        } catch (Throwable ignored) {
            try {
                activity.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE),
                        REQ_TREE);
            } catch (Throwable ignoredToo) {
            }
        }
    }

    /** Saves the grant from a folder picker result. Null when nothing usable came back. */
    static Uri take(Activity activity, int request, int result, Intent data) {
        if (activity == null || request != REQ_TREE || result != Activity.RESULT_OK
                || data == null || data.getData() == null) {
            return null;
        }
        Uri tree = data.getData();
        try {
            activity.getContentResolver().takePersistableUriPermission(tree,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        } catch (Throwable ignored) {
            try {
                activity.getContentResolver().takePersistableUriPermission(tree,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Throwable ignoredToo) {
                return null;
            }
        }
        return tree;
    }

    /** The tree that belongs to volume 0 (this phone) or 1 (the card), or null. */
    static Uri treeFor(Context context, int volume) {
        for (Uri one : trees(context)) {
            if (volumeIndex(context, one) == volume) {
                return one;
            }
        }
        return null;
    }

    /** 0 when the tree lives on built-in storage, 1 for a card. */
    static int volumeIndex(Context context, Uri tree) {
        String id = rootId(tree);
        String lower = id == null ? "" : id.toLowerCase(Locale.US);
        if (lower.startsWith("primary:") || lower.equals("primary")) {
            return 0;
        }
        return 1;
    }

    // ---------------------------------------------------------- tree helpers

    static String rootId(Uri tree) {
        if (tree == null) {
            return "";
        }
        try {
            return DocumentsContract.getTreeDocumentId(tree);
        } catch (Throwable ignored) {
            return "";
        }
    }

    static Uri docUri(Uri tree, String docId) {
        if (tree == null) {
            return null;
        }
        String id = docId == null || docId.length() == 0 ? rootId(tree) : docId;
        return DocumentsContract.buildDocumentUriUsingTree(tree, id);
    }

    /** The display name of a tree root, e.g. "Internal storage" or "Download". */
    static String treeName(Context context, Uri tree) {
        if (context == null || tree == null) {
            return "";
        }
        Cursor cursor = null;
        try {
            Uri root = docUri(tree, "");
            cursor = context.getContentResolver().query(root,
                    new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME}, null, null, null);
            if (cursor != null && cursor.moveToFirst() && !cursor.isNull(0)) {
                return cursor.getString(0);
            }
        } catch (Throwable ignored) {
        } finally {
            if (cursor != null) {
                try {
                    cursor.close();
                } catch (Throwable ignored) {
                }
            }
        }
        int volume = volumeIndex(context, tree);
        return volume == 1 ? "SD card" : "Internal storage";
    }

    private static Doc readDoc(Cursor cursor, int idCol, int nameCol, int mimeCol,
            int sizeCol, int dateCol) {
        Doc doc = new Doc();
        doc.id = cursor.isNull(idCol) ? "" : cursor.getString(idCol);
        doc.name = cursor.isNull(nameCol) ? "" : cursor.getString(nameCol);
        String mime = cursor.isNull(mimeCol) ? "" : cursor.getString(mimeCol);
        doc.dir = DocumentsContract.Document.MIME_TYPE_DIR.equals(mime);
        doc.size = cursor.isNull(sizeCol) ? 0 : cursor.getLong(sizeCol);
        doc.mtime = cursor.isNull(dateCol) ? 0 : cursor.getLong(dateCol);
        return doc;
    }

    /** Every entry inside one folder, folders first, then by name. */
    static List<Doc> children(Context context, Uri tree, String parentId) {
        List<Doc> out = new ArrayList<Doc>();
        if (context == null || tree == null) {
            return out;
        }
        String parent = parentId == null || parentId.length() == 0 ? rootId(tree) : parentId;
        Uri uri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parent);
        Cursor cursor = null;
        try {
            cursor = context.getContentResolver().query(uri, new String[]{
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                    DocumentsContract.Document.COLUMN_SIZE,
                    DocumentsContract.Document.COLUMN_LAST_MODIFIED}, null, null, null);
            if (cursor != null) {
                while (cursor.moveToNext()) {
                    Doc doc = readDoc(cursor, 0, 1, 2, 3, 4);
                    if (doc.id.length() > 0) {
                        out.add(doc);
                    }
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (cursor != null) {
                try {
                    cursor.close();
                } catch (Throwable ignored) {
                }
            }
        }
        sortDocs(out);
        return out;
    }

    static void sortDocs(List<Doc> docs) {
        Collections.sort(docs, new Comparator<Doc>() {
            @Override
            public int compare(Doc a, Doc b) {
                if (a.dir != b.dir) {
                    return a.dir ? -1 : 1;
                }
                return a.name.compareToIgnoreCase(b.name);
            }
        });
    }

    /** One entry of a folder by name, or null. */
    static Doc child(Context context, Uri tree, String parentId, String name) {
        if (name == null) {
            return null;
        }
        for (Doc one : children(context, tree, parentId)) {
            if (one.name.equals(name)) {
                return one;
            }
        }
        return null;
    }

    /** Walks a "Download/Bluetooth" style path from the tree root. Null when missing. */
    static Doc findByPath(Context context, Uri tree, String[] relPaths) {
        if (tree == null || relPaths == null) {
            return null;
        }
        for (String rel : relPaths) {
            if (rel == null || rel.length() == 0) {
                continue;
            }
            String parent = "";
            Doc last = null;
            boolean ok = true;
            for (String part : rel.split("/")) {
                if (part.length() == 0) {
                    continue;
                }
                Doc next = child(context, tree, parent, part);
                if (next == null) {
                    ok = false;
                    break;
                }
                parent = next.id;
                last = next;
            }
            if (ok && last != null) {
                return last;
            }
        }
        return null;
    }

    /** A folder's chain of names from the tree root, e.g. "Internal storage/Download". */
    static String displayPath(Context context, Uri tree, String docId) {
        String treeLabel = treeName(context, tree);
        if (docId == null || docId.length() == 0 || docId.equals(rootId(tree))
                || docId.equals(rootId(tree) + "/")) {
            return treeLabel;
        }
        String rel = docId;
        String root = rootId(tree);
        if (rel.startsWith(root + "/")) {
            rel = rel.substring(root.length() + 1);
        } else if (rel.startsWith(root + ":")) {
            rel = rel.substring(root.length() + 1);
        }
        int colon = rel.indexOf(':');
        if (colon >= 0) {
            rel = rel.substring(colon + 1);
        }
        while (rel.startsWith("/")) {
            rel = rel.substring(1);
        }
        if (rel.length() == 0) {
            return treeLabel;
        }
        return treeLabel + "/" + rel;
    }

    static String nameOf(String docId) {
        if (docId == null) {
            return "";
        }
        int cut = Math.max(docId.lastIndexOf('/'), docId.lastIndexOf(':'));
        return cut >= 0 ? docId.substring(cut + 1) : docId;
    }

    // ------------------------------------------------------------- changing

    static Doc mkdir(Context context, Uri tree, String parentId, String name) {
        if (context == null || tree == null || name == null || name.trim().length() == 0) {
            return null;
        }
        try {
            Uri parent = docUri(tree, parentId);
            Uri made = DocumentsContract.createDocument(context.getContentResolver(), parent,
                    DocumentsContract.Document.MIME_TYPE_DIR, name.trim());
            if (made == null) {
                return null;
            }
            return docByUri(context, tree, made);
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** Creates an empty document and returns its entry, or null. */
    static Doc createFile(Context context, Uri tree, String parentId, String mime, String name) {
        if (context == null || tree == null || name == null || name.trim().length() == 0) {
            return null;
        }
        String type = mime == null || mime.length() == 0 ? "application/octet-stream" : mime;
        try {
            Uri parent = docUri(tree, parentId);
            Uri made = DocumentsContract.createDocument(context.getContentResolver(), parent,
                    type, name.trim());
            if (made == null) {
                return null;
            }
            return docByUri(context, tree, made);
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** Creates a document whose bytes come from an input stream. */
    static Doc writeFile(Context context, Uri tree, String parentId, String mime, String name,
            InputStream data) {
        Doc doc = createFile(context, tree, parentId, mime, name);
        if (doc == null || data == null) {
            return null;
        }
        OutputStream out = null;
        try {
            out = context.getContentResolver().openOutputStream(docUri(tree, doc.id));
            if (out == null) {
                return null;
            }
            byte[] buffer = new byte[32768];
            int read;
            while ((read = data.read(buffer)) > 0) {
                out.write(buffer, 0, read);
            }
            out.flush();
            return doc;
        } catch (Throwable ignored) {
            return null;
        } finally {
            try {
                if (out != null) {
                    out.close();
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private static Doc docByUri(Context context, Uri tree, Uri doc) {
        Cursor cursor = null;
        try {
            cursor = context.getContentResolver().query(doc, new String[]{
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                    DocumentsContract.Document.COLUMN_SIZE,
                    DocumentsContract.Document.COLUMN_LAST_MODIFIED}, null, null, null);
            if (cursor != null && cursor.moveToFirst()) {
                return readDoc(cursor, 0, 1, 2, 3, 4);
            }
        } catch (Throwable ignored) {
        } finally {
            if (cursor != null) {
                try {
                    cursor.close();
                } catch (Throwable ignored) {
                }
            }
        }
        Doc doc2 = new Doc();
        try {
            doc2.id = DocumentsContract.getDocumentId(doc);
        } catch (Throwable ignored) {
        }
        doc2.name = nameOf(doc2.id);
        return doc2.id.length() == 0 ? null : doc2;
    }

    static boolean rename(Context context, Uri tree, Doc doc, String newName) {
        if (context == null || tree == null || doc == null || newName == null
                || newName.trim().length() == 0) {
            return false;
        }
        try {
            return DocumentsContract.renameDocument(context.getContentResolver(),
                    docUri(tree, doc.id), newName.trim()) != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    static boolean remove(Context context, Uri tree, Doc doc) {
        if (context == null || tree == null || doc == null) {
            return false;
        }
        try {
            return DocumentsContract.deleteDocument(context.getContentResolver(),
                    docUri(tree, doc.id));
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Copies one document (or folder) into another folder of a granted tree. */
    static boolean copy(Context context, Uri srcTree, Doc src, Uri dstTree, String dstParentId) {
        if (context == null || srcTree == null || src == null || dstTree == null) {
            return false;
        }
        if (src.dir) {
            Doc made = mkdir(context, dstTree, dstParentId, src.name);
            if (made == null) {
                return false;
            }
            boolean all = true;
            for (Doc kid : children(context, srcTree, src.id)) {
                if (!copy(context, srcTree, kid, dstTree, made.id)) {
                    all = false;
                }
            }
            return all;
        }
        InputStream in = null;
        try {
            in = context.getContentResolver().openInputStream(docUri(srcTree, src.id));
            if (in == null) {
                return false;
            }
            String mime = MediaFile.mime(src.name);
            return writeFile(context, dstTree, dstParentId, mime, src.name, in) != null;
        } catch (Throwable ignored) {
            return false;
        } finally {
            try {
                if (in != null) {
                    in.close();
                }
            } catch (Throwable ignored) {
            }
        }
    }

    /** A free name in a folder: "name", "name (2)", "name (3)" ... */
    static String uniqueName(Context context, Uri tree, String parentId, String name) {
        if (child(context, tree, parentId, name) == null) {
            return name;
        }
        String stem = name;
        String ext = "";
        int dot = name.lastIndexOf('.');
        if (dot > 0) {
            stem = name.substring(0, dot);
            ext = name.substring(dot);
        }
        for (int n = 2; n < 500; n++) {
            String guess = stem + " (" + n + ")" + ext;
            if (child(context, tree, parentId, guess) == null) {
                return guess;
            }
        }
        return stem + "_" + System.currentTimeMillis() + ext;
    }

    /** Writes one zip holding the given documents into a folder of their own tree. */
    static Doc zip(Context context, Uri tree, List<Doc> docs, String parentId, String zipName)
            throws Exception {
        if (context == null || tree == null || docs == null || docs.isEmpty()) {
            return null;
        }
        String name = uniqueName(context, tree, parentId, zipName);
        Doc target = createFile(context, tree, parentId, "application/zip", name);
        if (target == null) {
            throw new java.io.IOException("Could not create the zip");
        }
        OutputStream raw = context.getContentResolver().openOutputStream(docUri(tree, target.id));
        if (raw == null) {
            throw new java.io.IOException("Could not write the zip");
        }
        ZipOutputStream out = new ZipOutputStream(new java.io.BufferedOutputStream(raw));
        try {
            byte[] buffer = new byte[32768];
            for (Doc doc : docs) {
                addToZip(context, tree, doc, doc.name, out, buffer);
            }
        } finally {
            out.close();
        }
        return target;
    }

    private static void addToZip(Context context, Uri tree, Doc doc, String name,
            ZipOutputStream out, byte[] buffer) throws Exception {
        if (doc.dir) {
            ZipEntry dir = new ZipEntry(name.endsWith("/") ? name : name + "/");
            if (doc.mtime > 0) {
                dir.setTime(doc.mtime);
            }
            out.putNextEntry(dir);
            out.closeEntry();
            for (Doc kid : children(context, tree, doc.id)) {
                addToZip(context, tree, kid, name + "/" + kid.name, out, buffer);
            }
            return;
        }
        ZipEntry entry = new ZipEntry(name);
        if (doc.mtime > 0) {
            entry.setTime(doc.mtime);
        }
        out.putNextEntry(entry);
        InputStream in = null;
        try {
            in = context.getContentResolver().openInputStream(docUri(tree, doc.id));
            if (in != null) {
                int n;
                while ((n = in.read(buffer)) > 0) {
                    out.write(buffer, 0, n);
                }
            }
        } finally {
            if (in != null) {
                in.close();
            }
            out.closeEntry();
        }
    }

    // ------------------------------------------- raw roots for media paths

    /** The built-in storage root. Used only to label MediaStore paths, never to list them. */
    static File phoneRoot() {
        try {
            return Environment.getExternalStorageDirectory();
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** The card's top folder, e.g. /storage/1234-5678, found from the app's own card dir. */
    static File cardRoot(Activity activity) {
        try {
            File[] dirs = activity.getExternalFilesDirs(null);
            if (dirs != null) {
                for (int i = 1; i < dirs.length; i++) {
                    File one = dirs[i];
                    if (one == null) {
                        continue;
                    }
                    String path = one.getAbsolutePath();
                    int cut = path.indexOf("/Android/");
                    if (cut > 0) {
                        return new File(path.substring(0, cut));
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    /** True when a path sits on the card rather than in this phone's built-in storage. */
    static boolean isExternal(Activity activity, String path) {
        if (path == null || path.length() == 0) {
            return false;
        }
        String value = path.replace('\\', '/');
        if (value.startsWith("/storage/emulated/") || value.startsWith("/storage/self/")) {
            return false;
        }
        File card = cardRoot(activity);
        if (card != null) {
            String prefix = card.getAbsolutePath();
            return value.equals(prefix) || value.startsWith(prefix + "/");
        }
        return value.startsWith("/storage/");
    }
}
