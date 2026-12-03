package com.everythingmoe.app;

import android.content.Context;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** The few Drive v3 calls this app needs: one private file in appDataFolder. */
final class DriveApi {

    private static final String BASE = "https://www.googleapis.com/drive/v3";
    private static final String UPLOAD = "https://www.googleapis.com/upload/drive/v3";
    private static final int MAX = 8 * 1024 * 1024;

    private DriveApi() {
    }

    static JSONObject find(Context context, String name) throws Exception {
        String url = Uri.parse(BASE + "/files").buildUpon()
                .appendQueryParameter("spaces", "appDataFolder")
                .appendQueryParameter("q", "name = '" + name + "' and trashed = false")
                .appendQueryParameter("fields", "files(id,name,modifiedTime,size)")
                .build().toString();
        JSONObject answer = new JSONObject(new String(request(context, "GET", url, null, null),
                "UTF-8"));
        JSONArray files = answer.optJSONArray("files");
        if (files == null || files.length() == 0) {
            return null;
        }
        return files.optJSONObject(0);
    }

    static byte[] download(Context context, String id) throws Exception {
        String url = Uri.parse(BASE + "/files/" + Uri.encode(id)).buildUpon()
                .appendQueryParameter("alt", "media")
                .build().toString();
        return request(context, "GET", url, null, null);
    }

    static JSONObject create(Context context, String name, byte[] body) throws Exception {
        String boundary = "----EverythingMoe" + System.nanoTime();
        JSONObject meta = new JSONObject();
        meta.put("name", name);
        JSONArray parents = new JSONArray();
        parents.put("appDataFolder");
        meta.put("parents", parents);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        write(out, ("--" + boundary + "\r\n").getBytes("UTF-8"));
        write(out, "Content-Type: application/json; charset=UTF-8\r\n\r\n".getBytes("UTF-8"));
        write(out, meta.toString().getBytes("UTF-8"));
        write(out, "\r\n".getBytes("UTF-8"));
        write(out, ("--" + boundary + "\r\n").getBytes("UTF-8"));
        write(out, "Content-Type: application/octet-stream\r\n\r\n".getBytes("UTF-8"));
        write(out, body);
        write(out, ("\r\n--" + boundary + "--\r\n").getBytes("UTF-8"));
        String url = Uri.parse(UPLOAD + "/files").buildUpon()
                .appendQueryParameter("uploadType", "multipart")
                .appendQueryParameter("fields", "id,name,modifiedTime,size")
                .build().toString();
        byte[] answer = request(context, "POST", url,
                "multipart/related; boundary=" + boundary, out.toByteArray());
        return new JSONObject(new String(answer, "UTF-8"));
    }

    static JSONObject update(Context context, String id, byte[] body) throws Exception {
        String url = Uri.parse(UPLOAD + "/files/" + Uri.encode(id)).buildUpon()
                .appendQueryParameter("uploadType", "media")
                .appendQueryParameter("fields", "id,name,modifiedTime,size")
                .build().toString();
        byte[] answer = request(context, "PATCH", url, "application/octet-stream", body);
        return new JSONObject(new String(answer, "UTF-8"));
    }

    private static byte[] request(Context context, String method, String address, String type,
            byte[] body) throws Exception {
        return request(context, method, address, type, body, false);
    }

    private static byte[] request(Context context, String method, String address, String type,
            byte[] body, boolean retried) throws Exception {
        String token = DriveAuth.token(context, retried);
        HttpURLConnection connection = (HttpURLConnection) new URL(address).openConnection();
        connection.setRequestMethod(method);
        connection.setConnectTimeout(20000);
        connection.setReadTimeout(30000);
        connection.setRequestProperty("Authorization", "Bearer " + token);
        connection.setRequestProperty("Accept", "application/json");
        if (type != null) {
            connection.setRequestProperty("Content-Type", type);
        }
        if (body != null) {
            connection.setDoOutput(true);
            connection.setFixedLengthStreamingMode(body.length);
            OutputStream out = connection.getOutputStream();
            out.write(body);
            out.close();
        }
        int status = connection.getResponseCode();
        if (status == 401 && !retried) {
            connection.disconnect();
            DriveAuth.forgetAccess(context);
            return request(context, method, address, type, body, true);
        }
        InputStream in = status >= 400 ? connection.getErrorStream() : connection.getInputStream();
        byte[] answer = read(in);
        connection.disconnect();
        if (status < 200 || status >= 300) {
            String message = "Drive answered " + status;
            try {
                JSONObject error = new JSONObject(new String(answer, "UTF-8"))
                        .optJSONObject("error");
                if (error != null && error.optString("message").length() > 0) {
                    message = error.optString("message");
                }
            } catch (Exception ignored) {
            }
            throw new IOException(message);
        }
        return answer;
    }

    private static byte[] read(InputStream in) throws Exception {
        if (in == null) {
            return new byte[0];
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int count;
        while ((count = in.read(buffer)) > 0) {
            if (out.size() + count > MAX) {
                in.close();
                throw new IOException("That Drive file is too large for this app");
            }
            out.write(buffer, 0, count);
        }
        in.close();
        return out.toByteArray();
    }

    private static void write(ByteArrayOutputStream out, byte[] bytes) throws Exception {
        out.write(bytes);
    }
}
