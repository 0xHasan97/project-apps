package com.everythingmoe.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Online subtitle search through the OpenSubtitles REST API. It needs the user's own free
 * API key (Settings or the prompt in the subtitle menu); the key is stored in the app's
 * private settings and sent only to api.opensubtitles.com.
 */
final class SubtitleSearch {

    private static final String API = "https://api.opensubtitles.com/api/v1/";

    private SubtitleSearch() {
    }

    static final class Result {
        long fileId;
        String label = "";
        String language = "";
        String release = "";
    }

    static List<Result> search(String apiKey, String query) throws IOException {
        List<Result> out = new ArrayList<Result>();
        if (apiKey == null || apiKey.trim().length() == 0) {
            throw new IOException("Add an OpenSubtitles API key first");
        }
        String q = query == null ? "" : query.trim();
        if (q.length() == 0) {
            throw new IOException("Type the film or show name first");
        }
        HttpURLConnection connection = null;
        try {
            URL url = new URL(API + "subtitles?query="
                    + URLEncoder.encode(q, "UTF-8") + "&languages=en");
            connection = (HttpURLConnection) url.openConnection();
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(20000);
            connection.setRequestProperty("Api-Key", apiKey.trim());
            connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("User-Agent", "EverythingMoe v1.159");
            int code = connection.getResponseCode();
            if (code != 200) {
                throw new IOException("Subtitle service answered " + code
                        + (code == 401 || code == 403 ? " (check the API key)" : ""));
            }
            JSONObject root = new JSONObject(readText(connection.getInputStream()));
            JSONArray data = root.optJSONArray("data");
            if (data == null) {
                return out;
            }
            for (int i = 0; i < data.length() && out.size() < 15; i++) {
                JSONObject entry = data.optJSONObject(i);
                if (entry == null) {
                    continue;
                }
                JSONObject attributes = entry.optJSONObject("attributes");
                if (attributes == null) {
                    continue;
                }
                JSONArray files = attributes.optJSONArray("files");
                if (files == null || files.length() == 0) {
                    continue;
                }
                JSONObject file = files.optJSONObject(0);
                if (file == null) {
                    continue;
                }
                long id = file.optLong("file_id", 0);
                if (id <= 0) {
                    continue;
                }
                String name = attributes.optString("movie_name", "");
                if (name.length() == 0) {
                    JSONObject details = attributes.optJSONObject("feature_details");
                    if (details != null) {
                        name = details.optString("movie_name", "");
                        if (name.length() == 0) {
                            name = details.optString("title", "");
                        }
                    }
                }
                String language = attributes.optString("language", "");
                String release = attributes.optString("release", "");
                Result result = new Result();
                result.fileId = id;
                result.language = language;
                result.release = release;
                String label = name.length() > 0 ? name : "Subtitle " + id;
                if (language.length() > 0) {
                    label += " \u00b7 " + language.toUpperCase(Locale.US);
                }
                if (release.length() > 0) {
                    label += " \u00b7 " + release;
                }
                result.label = label;
                out.add(result);
            }
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException(e.getMessage() == null ? "Subtitle search failed" : e.getMessage());
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
        return out;
    }

    static byte[] download(String apiKey, long fileId) throws IOException {
        HttpURLConnection connection = null;
        try {
            URL url = new URL(API + "download");
            connection = (HttpURLConnection) url.openConnection();
            connection.setRequestMethod("POST");
            connection.setDoOutput(true);
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(30000);
            connection.setRequestProperty("Api-Key", apiKey.trim());
            connection.setRequestProperty("Content-Type", "application/json");
            connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("User-Agent", "EverythingMoe v1.159");
            OutputStream out = connection.getOutputStream();
            try {
                out.write(("{\"file_id\":" + fileId + "}").getBytes("UTF-8"));
            } finally {
                out.close();
            }
            int code = connection.getResponseCode();
            if (code != 200) {
                throw new IOException("Subtitle service answered " + code);
            }
            JSONObject root = new JSONObject(readText(connection.getInputStream()));
            String link = root.optString("link", "");
            if (link.length() == 0) {
                throw new IOException("The subtitle file has no download link");
            }
            connection.disconnect();
            connection = null;
            HttpURLConnection fileConnection =
                    (HttpURLConnection) new URL(link).openConnection();
            try {
                fileConnection.setConnectTimeout(15000);
                fileConnection.setReadTimeout(30000);
                fileConnection.setRequestProperty("User-Agent", "EverythingMoe v1.159");
                int fileCode = fileConnection.getResponseCode();
                if (fileCode != 200 && fileCode != 206) {
                    throw new IOException("Subtitle file answered " + fileCode);
                }
                return readBytes(fileConnection.getInputStream());
            } finally {
                fileConnection.disconnect();
            }
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException(e.getMessage() == null ? "Subtitle download failed" : e.getMessage());
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private static String readText(InputStream in) throws IOException {
        return new String(readBytes(in), "UTF-8");
    }

    private static byte[] readBytes(InputStream in) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try {
            byte[] chunk = new byte[16384];
            int n;
            while ((n = in.read(chunk)) > 0) {
                buffer.write(chunk, 0, n);
            }
        } finally {
            in.close();
        }
        return buffer.toByteArray();
    }
}
