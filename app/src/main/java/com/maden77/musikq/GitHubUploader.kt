package com.maden77.musikq

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

/**
 * GitHub Contents API: upload file dan perbarui playlist.json.
 * Dipakai fitur upload video dari dalam aplikasi.
 */
object GitHubUploader {

    private const val API = "https://api.github.com/repos/maden77/musikq/contents/"

    @Throws(IOException::class)
    fun putFile(path: String, message: String, base64: String, token: String, sha: String?): String {
        var c: HttpURLConnection? = null
        try {
            val body = JSONObject()
            body.put("message", message)
            body.put("content", base64)
            if (!sha.isNullOrEmpty()) body.put("sha", sha)

            c = (URL(API + path).openConnection() as HttpURLConnection).apply {
                requestMethod = "PUT"
                setRequestProperty("Authorization", "token $token")
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("Content-Type", "application/json")
                connectTimeout = 10000
                readTimeout = 30000
                doOutput = true
            }
            c.outputStream.write(body.toString().toByteArray(StandardCharsets.UTF_8))

            val code = c.responseCode
            val resp = readStream(if (code < 400) c.inputStream else c.errorStream)
            if (code != 200 && code != 201) throw IOException("GitHub HTTP $code : ${truncate(resp)}")
            return resp
        } finally {
            c?.disconnect()
        }
    }

    @Throws(IOException::class)
    fun getFile(path: String, token: String): JSONObject {
        var c: HttpURLConnection? = null
        try {
            c = (URL(API + path).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("Authorization", "token $token")
                setRequestProperty("Accept", "application/vnd.github+json")
                connectTimeout = 10000
                readTimeout = 15000
            }
            val code = c.responseCode
            val resp = readStream(if (code == 200) c.inputStream else c.errorStream)
            if (code != 200) throw IOException("GitHub HTTP $code : ${truncate(resp)}")
            return JSONObject(resp)
        } finally {
            c?.disconnect()
        }
    }

    /** Entri baru disisipkan di depan; entri lama tetap ada (bukan menggantikan). */
    @Throws(Exception::class)
    fun addToPlaylist(token: String, title: String, artist: String, url: String) {
        val file = getFile("playlist.json", token)
        val sha = file.getString("sha")
        val content = String(
            Base64.decode(file.getString("content").replace("\\s".toRegex(), ""), Base64.DEFAULT),
            StandardCharsets.UTF_8
        )

        val root = JSONObject(content)
        val old: JSONArray? = root.optJSONArray("songs")

        val entry = JSONObject().apply {
            put("title", title)
            put("artist", artist)
            put("url", url)
        }

        val next = JSONArray().put(entry)
        if (old != null) for (i in 0 until old.length()) next.put(old.get(i))
        root.put("songs", next)

        val newContent = Base64.encodeToString(
            root.toString(2).toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP
        )
        putFile("playlist.json", "Tambah: $title", newContent, token, sha)
    }

    private fun readStream(inp: InputStream?): String {
        if (inp == null) return ""
        val bos = ByteArrayOutputStream()
        val buf = ByteArray(4096)
        var n: Int
        while (inp.read(buf).also { n = it } != -1) bos.write(buf, 0, n)
        return String(bos.toByteArray(), StandardCharsets.UTF_8)
    }

    private fun truncate(s: String): String = if (s.length > 200) s.substring(0, 200) else s
}
