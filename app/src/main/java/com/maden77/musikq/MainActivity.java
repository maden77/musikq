package com.maden77.musikq;

import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.AssetFileDescriptor;
import android.database.Cursor;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.text.InputType;
import android.util.Base64;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.MediaController;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity {

    /** Lokasi playlist dan berkas lagu/video yang disimpan di repo GitHub. */
    private static final String GITHUB_RAW_BASE =
            "https://raw.githubusercontent.com/maden77/musikq/main/";
    private static final String GITHUB_PLAYLIST = GITHUB_RAW_BASE + "playlist.json";

    private static final int REQ_PICK_VIDEO = 101;
    private static final long MAX_UPLOAD_BYTES = 20L * 1024 * 1024; // 20 MB aman untuk Contents API

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final List<Song> songs = new ArrayList<>();
    private final Handler seekHandler = new Handler(Looper.getMainLooper());

    private SharedPreferences prefs;
    private RecyclerView rvSongs;
    private SongAdapter adapter;
    private TextView tvStatus;
    private TextView tvPlayerTitle;
    private ImageButton ibPlay;
    private SeekBar seekBar;
    private FrameLayout videoFrame;
    private VideoView videoView;

    private MediaPlayer player;
    private MediaController mediaController;
    private int currentIndex = 0;
    private boolean currentIsVideo = false;

    private final Runnable seekTick = new Runnable() {
        @Override
        public void run() {
            if (currentIsVideo && videoView != null && videoView.isPlaying()) {
                seekBar.setProgress(videoView.getCurrentPosition());
            } else if (player != null && player.isPlaying()) {
                seekBar.setProgress(player.getCurrentPosition());
            }
            seekHandler.postDelayed(this, 500);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        prefs = getSharedPreferences("musikq", MODE_PRIVATE);

        rvSongs = findViewById(R.id.rvSongs);
        tvStatus = findViewById(R.id.tvStatus);
        tvPlayerTitle = findViewById(R.id.tvPlayerTitle);
        ibPlay = findViewById(R.id.ibPlay);
        seekBar = findViewById(R.id.seekProgress);
        videoFrame = findViewById(R.id.videoFrame);
        videoView = findViewById(R.id.videoView);
        Button btnUpload = findViewById(R.id.btnUpload);
        ImageButton ibPrev = findViewById(R.id.ibPrev);
        ImageButton ibNext = findViewById(R.id.ibNext);

        rvSongs.setLayoutManager(new LinearLayoutManager(this));
        adapter = new SongAdapter(songs, this::onSongClicked);
        rvSongs.setAdapter(adapter);

        ibPlay.setOnClickListener(v -> togglePlayPause());
        ibPrev.setOnClickListener(v -> playRelative(-1));
        ibNext.setOnClickListener(v -> playRelative(1));
        btnUpload.setOnClickListener(v -> pickVideo());

        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (!fromUser) return;
                if (currentIsVideo && videoView != null) videoView.seekTo(progress);
                else if (player != null) player.seekTo(progress);
            }
            @Override public void onStartTrackingTouch(SeekBar sb) { }
            @Override public void onStopTrackingTouch(SeekBar sb) { }
        });

        loadPlaylist();
    }

    private void onSongClicked(int position) {
        playSong(position);
    }

    private void playRelative(int delta) {
        if (songs.isEmpty()) return;
        int next = (currentIndex + delta + songs.size()) % songs.size();
        playSong(next);
    }

    private boolean isVideoUrl(String url) {
        if (url == null) return false;
        String u = url.toLowerCase();
        return u.endsWith(".mp4") || u.endsWith(".webm") || u.endsWith(".mov")
                || u.endsWith(".mkv") || u.endsWith(".3gp") || u.endsWith(".m4v");
    }

    private void togglePlayPause() {
        if (currentIsVideo) {
            if (videoView == null) return;
            if (videoView.isPlaying()) {
                videoView.pause();
                updatePlayButton(false);
            } else {
                videoView.start();
                updatePlayButton(true);
                seekHandler.post(seekTick);
            }
            return;
        }
        if (player == null) {
            if (!songs.isEmpty()) playSong(currentIndex);
            return;
        }
        if (player.isPlaying()) {
            player.pause();
            updatePlayButton(false);
        } else {
            player.start();
            updatePlayButton(true);
            seekHandler.post(seekTick);
        }
    }

    private void playSong(int index) {
        if (songs.isEmpty()) return;
        currentIndex = index;
        Song song = songs.get(index);

        releaseAudio();
        stopVideo();

        if (isVideoUrl(song.url)) {
            playVideo(song);
        } else {
            playAudio(song);
        }
    }

    private void playVideo(Song song) {
        currentIsVideo = true;
        videoFrame.setVisibility(View.VISIBLE);

        if (mediaController == null) {
            mediaController = new MediaController(this);
            mediaController.setAnchorView(videoFrame);
            videoView.setMediaController(mediaController);
        }

        String localPath = resolveAssetFile(song.url);
        if (localPath != null) {
            videoView.setVideoPath(localPath);
        } else {
            videoView.setVideoURI(Uri.parse(song.url));
        }

        videoView.setOnPreparedListener(mp -> {
            videoView.start();
            seekBar.setMax(mp.getDuration());
            tvPlayerTitle.setText(song.title);
            updatePlayButton(true);
            seekHandler.removeCallbacks(seekTick);
            seekHandler.post(seekTick);
        });
        videoView.setOnCompletionListener(mp -> playRelative(1));
        videoView.setOnErrorListener((mp, what, extra) -> {
            tvStatus.setVisibility(View.VISIBLE);
            tvStatus.setText("Gagal memutar video: " + song.title
                    + " (periksa URL di playlist.json)");
            return true;
        });
    }

    private void playAudio(Song song) {
        player = new MediaPlayer();
        try {
            if (song.url.startsWith("asset://")) {
                String path = song.url.substring("asset://".length());
                AssetFileDescriptor afd = getAssets().openFd(path);
                player.setDataSource(afd.getFileDescriptor(), afd.getStartOffset(), afd.getLength());
                afd.close();
            } else {
                player.setDataSource(song.url);
            }
            player.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build());

            player.setOnPreparedListener(mp -> {
                mp.start();
                seekBar.setMax(mp.getDuration());
                updatePlayButton(true);
                tvPlayerTitle.setText(song.title);
                seekHandler.removeCallbacks(seekTick);
                seekHandler.post(seekTick);
            });
            player.setOnCompletionListener(mp -> playRelative(1));
            player.setOnErrorListener((mp, what, extra) -> {
                tvStatus.setVisibility(View.VISIBLE);
                tvStatus.setText("Gagal memutar: " + song.title);
                return true;
            });
            player.prepareAsync();
        } catch (Exception e) {
            tvStatus.setVisibility(View.VISIBLE);
            tvStatus.setText("Error: " + e.getMessage());
        }
    }

    /** Salin berkas asset ke cache agar bisa diputar VideoView secara offline. */
    private String resolveAssetFile(String url) {
        if (!url.startsWith("asset://")) return null;
        String name = url.substring("asset://".length());
        File out = new File(getCacheDir(), name);
        if (!out.exists()) {
            try (InputStream in = getAssets().open(name);
                 FileOutputStream fos = new FileOutputStream(out)) {
                byte[] buf = new byte[4096];
                int n;
                while ((n = in.read(buf)) != -1) fos.write(buf, 0, n);
            } catch (Exception e) {
                return null;
            }
        }
        return out.getAbsolutePath();
    }

    // ===================== FITUR UPLOAD VIDEO =====================

    private void pickVideo() {
        String token = prefs.getString("gh_token", "");
        if (token.isEmpty()) {
            askTokenThen(this::openPicker);
            return;
        }
        openPicker();
    }

    private void openPicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.setType("video/*");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        try {
            startActivityForResult(intent, REQ_PICK_VIDEO);
        } catch (Exception e) {
            Toast.makeText(this, "Tidak ada aplikasi pemilih video", Toast.LENGTH_SHORT).show();
        }
    }

    private void askTokenThen(Runnable next) {
        EditText et = new EditText(this);
        et.setHint("ghp_... atau github_pat_...");
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        new AlertDialog.Builder(this)
                .setTitle("Token GitHub (scope repo)")
                .setMessage("Masukkan Personal Access Token akun maden77. Token hanya disimpan di HP ini, tidak dibagikan.")
                .setView(et)
                .setPositiveButton("Simpan & pilih video", (d, w) -> {
                    String t = et.getText().toString().trim();
                    if (t.isEmpty()) {
                        Toast.makeText(this, "Token kosong", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    prefs.edit().putString("gh_token", t).apply();
                    next.run();
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK_VIDEO && resultCode == RESULT_OK
                && data != null && data.getData() != null) {
            uploadVideo(data.getData());
        }
    }

    private void uploadVideo(Uri uri) {
        tvStatus.setVisibility(View.VISIBLE);
        tvStatus.setText("Menyiapkan upload…");
        io.execute(() -> {
            String error = null;
            String uploadedName = null;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                if (in == null) throw new IOException("Tidak bisa membuka file video");
                byte[] bytes = readBytes(in);
                if (bytes.length > MAX_UPLOAD_BYTES) {
                    throw new IOException("File lebih dari 20 MB (batas GitHub API untuk upload); ringkas dulu.");
                }
                String display = queryDisplayName(uri);
                String title = display.replaceAll("\\.[^.]+$", "").replace('_', ' ').trim();
                String name = sanitizeName(display);
                String token = prefs.getString("gh_token", "");
                String b64 = Base64.encodeToString(bytes, Base64.NO_WRAP);

                try {
                    GitHubUploader.putFile("music/" + name, "Upload video " + name, b64, token, null);
                } catch (IOException e) {
                    // 422 = nama sudah ada; pakai suffix waktu
                    if (e.getMessage() != null && e.getMessage().contains("HTTP 422")) {
                        name = name.replaceAll("\\.mp4$", "") + "-" + System.currentTimeMillis() + ".mp4";
                        GitHubUploader.putFile("music/" + name, "Upload video " + name, b64, token, null);
                    } else {
                        throw e;
                    }
                }

                String url = GITHUB_RAW_BASE + "music/" + name;
                GitHubUploader.addToPlaylist(token, title, "upload", url);
                uploadedName = name;
            } catch (Exception e) {
                error = e.getMessage() == null ? e.toString() : e.getMessage();
            }
            String finalError = error;
            String finalName = uploadedName;
            runOnUiThread(() -> {
                tvStatus.setVisibility(View.GONE);
                if (finalError != null) {
                    Toast.makeText(MainActivity.this, "Gagal upload: " + finalError, Toast.LENGTH_LONG).show();
                } else {
                    Toast.makeText(MainActivity.this, "Sukses upload: " + finalName, Toast.LENGTH_LONG).show();
                    loadPlaylist();
                }
            });
        });
    }

    private String queryDisplayName(Uri uri) {
        String name = "video.mp4";
        try (Cursor c = getContentResolver().query(uri, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (i >= 0 && c.getString(i) != null) name = c.getString(i);
            }
        } catch (Exception ignored) { }
        return name;
    }

    private String sanitizeName(String display) {
        String n = display.toLowerCase().trim()
                .replaceAll("[^a-z0-9._-]", "-")
                .replaceAll("-+", "-");
        if (!n.endsWith(".mp4")) n += ".mp4";
        return n;
    }

    // ===================== AKHIR FITUR UPLOAD =====================

    private void updatePlayButton(boolean playing) {
        ibPlay.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
    }

    private void releaseAudio() {
        seekHandler.removeCallbacks(seekTick);
        if (player != null) {
            try { player.reset(); } catch (Exception ignored) { }
            player.release();
            player = null;
        }
        updatePlayButton(false);
    }

    private void stopVideo() {
        currentIsVideo = false;
        if (videoView != null) videoView.stopPlayback();
        videoFrame.setVisibility(View.GONE);
        seekHandler.removeCallbacks(seekTick);
    }

    /** Ambil playlist.json dari GitHub; kalau gagal, pakai salinan di assets. */
    /**
     * Muat playlist utama, lalu semua playlist lain yang didaftarkan di field
     * "sources" (URL raw repo lain). Lagu digabung dan dihapus duplikatnya.
     */
    private void loadPlaylist() {
        tvStatus.setVisibility(View.VISIBLE);
        tvStatus.setText(R.string.loading);
        io.execute(() -> {
            List<Song> result = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            int sourceCount = 0;

            String primary = null;
            try {
                primary = httpGet(GITHUB_PLAYLIST);
            } catch (Exception ignored) { }
            if (primary == null) {
                try (InputStream in = getAssets().open("playlist.json")) {
                    primary = readAll(in);
                } catch (Exception ignored) { }
            }
            if (primary != null) {
                sourceCount += addSongs(result, seen, primary);
                try {
                    JSONObject root = new JSONObject(primary);
                    JSONArray sources = root.optJSONArray("sources");
                    if (sources != null) {
                        for (int i = 0; i < sources.length(); i++) {
                            String srcUrl = sources.optString(i, "");
                            if (srcUrl.isEmpty()) continue;
                            try {
                                sourceCount += addSongs(result, seen, httpGet(srcUrl));
                            } catch (Exception ignored) { }
                        }
                    }
                } catch (Exception ignored) { }
            }

            final int totalSources = sourceCount;
            runOnUiThread(() -> {
                songs.clear();
                songs.addAll(result);
                adapter.notifyDataSetChanged();
                if (songs.isEmpty()) {
                    tvStatus.setText(R.string.empty_playlist);
                } else {
                    tvStatus.setVisibility(View.GONE);
                    tvPlayerTitle.setText(R.string.now_playing);
                    Toast.makeText(MainActivity.this,
                            result.size() + " lagu dari " + totalSources + " sumber",
                            Toast.LENGTH_SHORT).show();
                }
            });
        });
    }

    /** Tambahkan lagu dari satu berkas playlist.json; kembalikan 1 bila valid. */
    private int addSongs(List<Song> out, Set<String> seen, String json) {
        try {
            JSONObject root = new JSONObject(json);
            JSONArray arr = root.optJSONArray("songs");
            if (arr == null) return 0;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                String url = o.optString("url", "");
                if (url.isEmpty() || seen.contains(url)) continue;
                seen.add(url);
                out.add(new Song(
                        o.optString("title", "Tanpa Judul"),
                        o.optString("artist", "musikq"),
                        url
                ));
            }
            return 1;
        } catch (Exception e) {
            return 0;
        }
    }

    private String httpGet(String urlStr) throws IOException {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(urlStr);
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(8000);
            conn.setRequestMethod("GET");
            conn.connect();
            if (conn.getResponseCode() != HttpURLConnection.HTTP_OK) {
                throw new IOException("HTTP " + conn.getResponseCode());
            }
            try (InputStream in = conn.getInputStream()) {
                return readAll(in);
            }
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private byte[] readBytes(InputStream in) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) != -1) bos.write(buf, 0, n);
        return bos.toByteArray();
    }

    private String readAll(InputStream in) throws IOException {
        return new String(readBytes(in), StandardCharsets.UTF_8);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        releaseAudio();
        stopVideo();
        io.shutdown();
    }
}
