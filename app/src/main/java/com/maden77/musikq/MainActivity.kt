package com.maden77.musikq

import android.content.Intent
import android.content.SharedPreferences
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.text.InputType
import android.util.Base64
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.MediaController
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import android.widget.VideoView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    companion object {
        private const val GITHUB_RAW_BASE = "https://raw.githubusercontent.com/maden77/musikq/main/"
        private const val GITHUB_PLAYLIST = GITHUB_RAW_BASE + "playlist.json"
        private const val REQ_PICK_VIDEO = 101
        private const val MAX_UPLOAD_BYTES = 20L * 1024 * 1024
        const val REPO_DEFAULT = "musikq"
        val REPO_CHOICES = listOf("musikq", "musikq01", "musikq02")
    }

    private val targetRepo: String
        get() = prefs.getString("gh_repo", REPO_DEFAULT) ?: REPO_DEFAULT

    private val io = Executors.newSingleThreadExecutor()
    private val songs = mutableListOf<Song>()
    private val seekHandler = Handler(Looper.getMainLooper())

    private lateinit var prefs: SharedPreferences
    private lateinit var rvSongs: RecyclerView
    private lateinit var adapter: SongAdapter
    private lateinit var tvStatus: TextView
    private lateinit var tvPlayerTitle: TextView
    private lateinit var ibPlay: ImageButton
    private lateinit var seekBar: SeekBar
    private lateinit var videoFrame: FrameLayout
    private lateinit var videoView: VideoView

    private var player: MediaPlayer? = null
    private var mediaController: MediaController? = null
    private var currentIndex = 0
    private var currentIsVideo = false

    private val seekTick = object : Runnable {
        override fun run() {
            when {
                currentIsVideo && videoView.isPlaying -> seekBar.progress = videoView.currentPosition
                player?.isPlaying == true -> seekBar.progress = player!!.currentPosition
            }
            seekHandler.postDelayed(this, 500)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        prefs = getSharedPreferences("musikq", MODE_PRIVATE)
        rvSongs = findViewById(R.id.rvSongs)
        tvStatus = findViewById(R.id.tvStatus)
        tvPlayerTitle = findViewById(R.id.tvPlayerTitle)
        ibPlay = findViewById(R.id.ibPlay)
        seekBar = findViewById(R.id.seekProgress)
        videoFrame = findViewById(R.id.videoFrame)
        videoView = findViewById(R.id.videoView)
        val btnUpload = findViewById<Button>(R.id.btnUpload)
        refreshUploadLabel(btnUpload)
        val ibPrev = findViewById<ImageButton>(R.id.ibPrev)
        val ibNext = findViewById<ImageButton>(R.id.ibNext)

        rvSongs.layoutManager = LinearLayoutManager(this)
        adapter = SongAdapter(
            songs,
            onClick = { pos -> onSongClicked(pos) },
            onDelete = { pos -> askDeleteVideo(pos) }
        )
        rvSongs.adapter = adapter

        ibPlay.setOnClickListener { togglePlayPause() }
        ibPrev.setOnClickListener { playRelative(-1) }
        ibNext.setOnClickListener { playRelative(1) }
        btnUpload.setOnClickListener { pickVideo() }

        seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                if (currentIsVideo) videoView.seekTo(progress) else player?.seekTo(progress)
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })

        loadPlaylist()
    }

    private fun onSongClicked(position: Int) = playSong(position)

    private fun playRelative(delta: Int) {
        if (songs.isEmpty()) return
        playSong((currentIndex + delta + songs.size) % songs.size)
    }

    private fun isVideoUrl(url: String?): Boolean {
        if (url.isNullOrEmpty()) return false
        val u = url.lowercase()
        return u.endsWith(".mp4") || u.endsWith(".webm") || u.endsWith(".mov")
                || u.endsWith(".mkv") || u.endsWith(".3gp") || u.endsWith(".m4v")
    }

    private fun togglePlayPause() {
        if (currentIsVideo) {
            if (videoView.isPlaying) {
                videoView.pause(); updatePlayButton(false)
            } else {
                videoView.start(); updatePlayButton(true); seekHandler.post(seekTick)
            }
            return
        }
        val p = player
        if (p == null) {
            if (songs.isNotEmpty()) playSong(currentIndex)
            return
        }
        if (p.isPlaying) {
            p.pause(); updatePlayButton(false)
        } else {
            p.start(); updatePlayButton(true); seekHandler.post(seekTick)
        }
    }

    private fun playSong(index: Int) {
        if (songs.isEmpty()) return
        currentIndex = index
        val song = songs[index]
        releaseAudio()
        stopVideo()
        if (isVideoUrl(song.url)) playVideo(song) else playAudio(song)
    }

    private fun playVideo(song: Song) {
        currentIsVideo = true
        videoFrame.visibility = View.VISIBLE

        if (mediaController == null) {
            mediaController = MediaController(this).apply {
                setAnchorView(videoFrame)
                videoView.setMediaController(this)
            }
        }

        val localPath = resolveAssetFile(song.url)
        if (localPath != null) videoView.setVideoPath(localPath)
        else videoView.setVideoURI(Uri.parse(song.url))

        videoView.setOnPreparedListener { mp ->
            videoView.start()
            seekBar.max = mp.duration
            tvPlayerTitle.text = song.title
            updatePlayButton(true)
            seekHandler.removeCallbacks(seekTick)
            seekHandler.post(seekTick)
        }
        videoView.setOnCompletionListener { playRelative(1) }
        videoView.setOnErrorListener { _, _, _ ->
            tvStatus.visibility = View.VISIBLE
            tvStatus.text = "Gagal memutar video: ${song.title}"
            true
        }
    }

    private fun playAudio(song: Song) {
        player = MediaPlayer().apply {
            try {
                if (song.url.startsWith("asset://")) {
                    val path = song.url.substring("asset://".length)
                    val afd = assets.openFd(path)
                    setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                    afd.close()
                } else {
                    setDataSource(song.url)
                }
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                setOnPreparedListener { mp ->
                    mp.start()
                    seekBar.max = mp.duration
                    updatePlayButton(true)
                    tvPlayerTitle.text = song.title
                    seekHandler.removeCallbacks(seekTick)
                    seekHandler.post(seekTick)
                }
                setOnCompletionListener { playRelative(1) }
                setOnErrorListener { _, _, _ ->
                    tvStatus.visibility = View.VISIBLE
                    tvStatus.text = "Gagal memutar: ${song.title}"
                    true
                }
                prepareAsync()
            } catch (e: Exception) {
                tvStatus.visibility = View.VISIBLE
                tvStatus.text = "Error: ${e.message}"
            }
        }
    }

    /** Salin berkas asset ke cache agar VideoView bisa memutarnya offline. */
    private fun resolveAssetFile(url: String): String? {
        if (!url.startsWith("asset://")) return null
        val name = url.substring("asset://".length)
        val out = File(cacheDir, name)
        if (!out.exists()) {
            try {
                assets.open(name).use { input ->
                    FileOutputStream(out).use { fos ->
                        input.copyTo(fos)
                    }
                }
            } catch (e: Exception) {
                return null
            }
        }
        return out.absolutePath
    }

    // ===================== FITUR UPLOAD VIDEO =====================

    private fun pickVideo() {
        val token = prefs.getString("gh_token", "") ?: ""
        if (token.isEmpty()) askTokenThen { showRepoChooser { openPicker() } }
        else showRepoChooser { openPicker() }
    }

    private fun refreshUploadLabel(btn: Button) {
        btn.text = "Upload: $targetRepo"
    }

    /** Pilih tujuan upload: musikq / musikq01 / musikq02. */
    private fun showRepoChooser(next: () -> Unit) {
        val checked = REPO_CHOICES.indexOf(targetRepo).coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle("Upload video ke repo mana?")
            .setSingleChoiceItems(REPO_CHOICES.toTypedArray(), checked) { dialog, which ->
                prefs.edit().putString("gh_repo", REPO_CHOICES[which]).apply()
                refreshUploadLabel(findViewById(R.id.btnUpload))
                dialog.dismiss()
                next()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun openPicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            type = "video/*"
            addCategory(Intent.CATEGORY_OPENABLE)
        }
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQ_PICK_VIDEO)
        } catch (e: Exception) {
            Toast.makeText(this, "Tidak ada aplikasi pemilih video", Toast.LENGTH_SHORT).show()
        }
    }

    private fun askTokenThen(next: () -> Unit) {
        val et = EditText(this).apply {
            hint = "ghp_... atau github_pat_..."
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        AlertDialog.Builder(this)
            .setTitle("Token GitHub (scope repo)")
            .setMessage("Masukkan Personal Access Token akun maden77. Token hanya disimpan di HP ini.")
            .setView(et)
            .setPositiveButton("Simpan & pilih video") { _, _ ->
                val t = et.text.toString().trim()
                if (t.isEmpty()) {
                    Toast.makeText(this, "Token kosong", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                prefs.edit().putString("gh_token", t).apply()
                next()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    @Deprecated("Deprecated in API 30, dipakai untuk pemilih file sederhana")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_PICK_VIDEO && resultCode == RESULT_OK && data?.data != null) {
            uploadVideo(data.data!!)
        }
    }

    private fun uploadVideo(uri: Uri) {
        tvStatus.visibility = View.VISIBLE
        tvStatus.setText(R.string.loading)
        io.execute {
            var error: String? = null
            var uploadedName: String? = null
            try {
                val bytes = contentResolver.openInputStream(uri)?.use { readBytes(it) }
                    ?: throw IOException("Tidak bisa membuka file video")
                if (bytes.size > MAX_UPLOAD_BYTES) {
                    throw IOException("File lebih dari 20 MB (batas GitHub API untuk upload).")
                }
                val display = queryDisplayName(uri)
                val title = display.replace(Regex("\\.[^.]+$"), "").replace('_', ' ').trim()
                var name = sanitizeName(display)
                val repo = targetRepo
                val token = prefs.getString("gh_token", "") ?: ""
                val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)

                try {
                    GitHubUploader.putFile(repo, "music/$name", "Upload video $name", b64, token, null)
                } catch (e: IOException) {
                    if (e.message?.contains("HTTP 422") == true) {
                        name = name.replace(Regex("\\.mp4$"), "") + "-" + System.currentTimeMillis() + ".mp4"
                        GitHubUploader.putFile(repo, "music/$name", "Upload video $name", b64, token, null)
                    } else throw e
                }
                val url = "https://raw.githubusercontent.com/maden77/$repo/main/music/$name"
                GitHubUploader.addToPlaylist(repo, token, title, "upload@$repo", url)
                uploadedName = "$repo/$name"
            } catch (e: Exception) {
                error = e.message ?: e.toString()
            }
            val finalError = error
            val finalName = uploadedName
            runOnUiThread {
                tvStatus.visibility = View.GONE
                if (finalError != null) {
                    Toast.makeText(this, "Gagal upload: $finalError", Toast.LENGTH_LONG).show()
                } else {
                    Toast.makeText(this, "Sukses upload: $finalName", Toast.LENGTH_LONG).show()
                    loadPlaylist()
                }
            }
        }
    }

    private fun queryDisplayName(uri: Uri): String {
        var name = "video.mp4"
        contentResolver.query(uri, null, null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (i >= 0 && c.getString(i) != null) name = c.getString(i)!!
            }
        }
        return name
    }

    private fun sanitizeName(display: String): String {
        var n = display.lowercase().trim()
            .replace(Regex("[^a-z0-9._-]"), "-")
            .replace(Regex("-+"), "-")
        if (!n.endsWith(".mp4")) n += ".mp4"
        return n
    }

    // ===================== FITUR HAPUS VIDEO =====================

    private fun askDeleteVideo(position: Int) {
        val song = songs[position]
        if (song.url.startsWith("asset://")) {
            Toast.makeText(this, "Lagu bawaan aplikasi tidak bisa dihapus", Toast.LENGTH_SHORT).show()
            return
        }
        val repo = repoFromUrl(song.url)
        if (repo == null) {
            Toast.makeText(this, "Alamat video tidak dikenali", Toast.LENGTH_SHORT).show()
            return
        }
        val token = prefs.getString("gh_token", "") ?: ""
        if (token.isEmpty()) {
            askTokenThen { doDeleteVideo(repo, song) }
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Hapus video ini?")
            .setMessage("\"${song.title}\" akan dihapus dari repo $repo: file video dan entri di playlist.")
            .setPositiveButton("Hapus") { _, _ -> doDeleteVideo(repo, song) }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun doDeleteVideo(repo: String, song: Song) {
        tvStatus.visibility = View.VISIBLE
        tvStatus.setText(R.string.loading)
        io.execute {
            var error: String? = null
            try {
                val token = prefs.getString("gh_token", "") ?: ""
                val name = song.url.substringAfterLast('/')
                val meta = GitHubUploader.getFile(repo, "music/$name", token)
                GitHubUploader.deleteFile(repo, "music/$name", "Hapus: $name", token, meta.getString("sha"))
                GitHubUploader.removeFromPlaylist(repo, token, song.url)
            } catch (e: Exception) {
                error = e.message ?: e.toString()
            }
            val finalError = error
            runOnUiThread {
                tvStatus.visibility = View.GONE
                if (finalError != null) {
                    Toast.makeText(this, "Gagal hapus: $finalError", Toast.LENGTH_LONG).show()
                } else {
                    Toast.makeText(this, "Dihapus dari $repo", Toast.LENGTH_SHORT).show()
                    loadPlaylist()
                }
            }
        }
    }

    /** Ambil nama repo dari URL raw GitHub, mis. musikq01. */
    private fun repoFromUrl(url: String): String? {
        val m = Regex("raw\\.githubusercontent\\.com/maden77/([^/]+)/").find(url)
        return m?.groupValues?.get(1)
    }

    // ===================== AKHIR FITUR UPLOAD =====================

    private fun updatePlayButton(playing: Boolean) {
        ibPlay.setImageResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play)
    }

    private fun releaseAudio() {
        seekHandler.removeCallbacks(seekTick)
        player?.let {
            try { it.reset() } catch (_: Exception) {}
            it.release()
        }
        player = null
        updatePlayButton(false)
    }

    private fun stopVideo() {
        currentIsVideo = false
        videoView.stopPlayback()
        videoFrame.visibility = View.GONE
        seekHandler.removeCallbacks(seekTick)
    }

    /** Muat playlist utama, lalu semua playlist di field "sources"; duplikat URL dibuang. */
    private fun loadPlaylist() {
        tvStatus.visibility = View.VISIBLE
        tvStatus.setText(R.string.loading)
        io.execute {
            val result = mutableListOf<Song>()
            val seen = HashSet<String>()
            var sourceCount = 0

            var primary: String? = try { httpGet(GITHUB_PLAYLIST) } catch (_: Exception) { null }
            if (primary == null) {
                try { assets.open("playlist.json").use { primary = readAll(it) } } catch (_: Exception) {}
            }
            if (primary != null) {
                sourceCount += addSongs(result, seen, primary!!)
                try {
                    val sources = JSONObject(primary!!).optJSONArray("sources")
                    if (sources != null) for (i in 0 until sources.length()) {
                        val srcUrl = sources.optString(i, "")
                        if (srcUrl.isEmpty()) continue
                        try { sourceCount += addSongs(result, seen, httpGet(srcUrl)) } catch (_: Exception) {}
                    }
                } catch (_: Exception) {}
            }
            val totalSources = sourceCount
            runOnUiThread {
                songs.clear()
                songs.addAll(result)
                adapter.notifyDataSetChanged()
                if (songs.isEmpty()) {
                    tvStatus.setText(R.string.empty_playlist)
                } else {
                    tvStatus.visibility = View.GONE
                    tvPlayerTitle.setText(R.string.now_playing)
                    Toast.makeText(
                        this, "${result.size} lagu dari $totalSources sumber", Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    /** Tambahkan lagu dari satu playlist.json; kembalikan 1 bila valid. */
    private fun addSongs(out: MutableList<Song>, seen: MutableSet<String>, json: String): Int {
        return try {
            val arr = JSONObject(json).optJSONArray("songs") ?: return 0
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val url = o.optString("url", "")
                if (url.isEmpty() || seen.contains(url)) continue
                seen.add(url)
                out.add(Song(o.optString("title", "Tanpa Judul"), o.optString("artist", "musikq"), url))
            }
            1
        } catch (e: Exception) {
            0
        }
    }

    @Throws(IOException::class)
    private fun httpGet(urlStr: String): String {
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 8000
                requestMethod = "GET"
                connect()
            }
            if (conn.responseCode != HttpURLConnection.HTTP_OK) {
                throw IOException("HTTP ${conn.responseCode}")
            }
            conn.inputStream.use { return readAll(it) }
        } finally {
            conn?.disconnect()
        }
    }

    @Throws(IOException::class)
    private fun readBytes(inp: InputStream): ByteArray {
        val bos = ByteArrayOutputStream()
        val buf = ByteArray(4096)
        var n: Int
        while (inp.read(buf).also { n = it } != -1) bos.write(buf, 0, n)
        return bos.toByteArray()
    }

    @Throws(IOException::class)
    private fun readAll(inp: InputStream): String =
        String(readBytes(inp), StandardCharsets.UTF_8)

    override fun onDestroy() {
        super.onDestroy()
        releaseAudio()
        stopVideo()
        io.shutdown()
    }
}
