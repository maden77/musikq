package com.maden77.musikq;

import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * Minimal GitHub Contents API: upload file dan perbarui playlist.json.
 * Dipakai fitur upload video dari dalam aplikasi.
 */
final class GitHubUploader {

    private static final String API =
            "https://api.github.com/repos/maden77/musikq/contents/";

    private GitHubUploader() { }

    /** PUT /contents/<path>; sha wajib saat memperbarui berkas yang sudah ada. */
    static String putFile(String path, String message, String base64,
                          String token, String sha) throws IOException {
        HttpURLConnection c = null;
        try {
            JSONObject body = new JSONObject();
            body.put("message", message);
            body.put("content", base64);
            if (sha != null && !sha.isEmpty()) body.put("sha", sha);

            c = (HttpURLConnection) new URL(API + path).openConnection();
            c.setRequestMethod("PUT");
            c.setRequestProperty("Authorization", "token " + token);
            c.setRequestProperty("Accept", "application/vnd.github+json");
            c.setRequestProperty("Content-Type", "application/json");
            c.setConnectTimeout(10000);
            c.setReadTimeout(30000);
            c.setDoOutput(true);
            c.getOutputStream().write(body.toString().getBytes(StandardCharsets.UTF_8));

            int code = c.getResponseCode();
            String resp = readStream(code < 400 ? c.getInputStream() : c.getErrorStream());
            if (code != 200 && code != 201) {
                throw new IOException("GitHub HTTP " + code + " : " + truncate(resp));
            }
            return resp;
        } catch (Exception e) {
            if (e instanceof IOException) throw (IOException) e;
            throw new IOException(e.getMessage(), e);
        } finally {
            if (c != null) c.disconnect();
        }
    }

    /** GET /contents/<path>; respons berisi sha dan content (base64). */
    static JSONObject getFile(String path, String token) throws IOException {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(API + path).openConnection();
            c.setRequestMethod("GET");
            c.setRequestProperty("Authorization", "token " + token);
            c.setRequestProperty("Accept", "application/vnd.github+json");
            c.setConnectTimeout(10000);
            c.setReadTimeout(15000);
            int code = c.getResponseCode();
            String resp = readStream(code == 200 ? c.getInputStream() : c.getErrorStream());
            if (code != 200) throw new IOException("GitHub HTTP " + code + " : " + truncate(resp));
            return new JSONObject(resp);
        } catch (Exception e) {
            if (e instanceof IOException) throw (IOException) e;
            throw new IOException(e.getMessage(), e);
        } finally {
            if (c != null) c.disconnect();
        }
    }

    /** Tambah entri lagu/video di awal playlist.json lalu PUT ulang (pakai sha lama). */
    static void addToPlaylist(String token, String title, String artist, String url) throws Exception {
        JSONObject file = getFile("playlist.json", token);
        String sha = file.getString("sha");
        String content = new String(
                Base64.decode(file.getString("content").replaceAll("\\s", ""), Base64.DEFAULT),
                StandardCharsets.UTF_8);

        JSONObject root = new JSONObject(content);
        JSONArray old = root.optJSONArray("songs");

        JSONObject entry = new JSONObject();
        entry.put("title", title);
        entry.put("artist", artist);
        entry.put("url", url);

        // Susun ulang: entri baru di depan, entri lama tetap di belakang (jangan digantikan)
        JSONArray next = new JSONArray();
        next.put(entry);
        if (old != null) {
            for (int i = 0; i < old.length(); i++) next.put(old.get(i));
        }
        root.put("songs", next);

        String newContent = Base64.encodeToString(
                root.toString(2).getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
        putFile("playlist.json", "Tambah: " + title, newContent, token, sha);
    }

    private static String readStream(InputStream in) throws IOException {
        if (in == null) return "";
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) != -1) bos.write(buf, 0, n);
        return new String(bos.toByteArray(), StandardCharsets.UTF_8);
    }

    private static String truncate(String s) {
        return s.length() > 200 ? s.substring(0, 200) : s;
    }
}
