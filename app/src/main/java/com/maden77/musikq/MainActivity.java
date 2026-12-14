package com.maden77.musikq;

import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.MediaController;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.VideoView;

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
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity {

    /** Lokasi playlist dan berkas lagu/video yang disimpan di repo GitHub. */
    private static final String GITHUB_RAW_BASE =
            "https://raw.githubusercontent.com/maden77/musikq/main/";
    private static final String GITHUB_PLAYLIST = GITHUB_RAW_BASE + "playlist.json";

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final List<Song> songs = new ArrayList<>();
    private final Handler seekHandler = new Handler(Looper.getMainLooper());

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

        rvSongs = findViewById(R.id.rvSongs);
        tvStatus = findViewById(R.id.tvStatus);
        tvPlayerTitle = findViewById(R.id.tvPlayerTitle);
        ibPlay = findViewById(R.id.ibPlay);
        seekBar = findViewById(R.id.seekProgress);
        videoFrame = findViewById(R.id.videoFrame);
        videoView = findViewById(R.id.videoView);
        ImageButton ibPrev = findViewById(R.id.ibPrev);
        ImageButton ibNext = findViewById(R.id.ibNext);

        rvSongs.setLayoutManager(new LinearLayoutManager(this));
        adapter = new SongAdapter(songs, this::onSongClicked);
        rvSongs.setAdapter(adapter);

        ibPlay.setOnClickListener(v -> togglePlayPause());
        ibPrev.setOnClickListener(v -> playRelative(-1));
        ibNext.setOnClickListener(v -> playRelative(1));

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
    private void loadPlaylist() {
        tvStatus.setVisibility(View.VISIBLE);
        tvStatus.setText(R.string.loading);
        io.execute(() -> {
            List<Song> result = new ArrayList<>();
            String json = null;
            try {
                json = httpGet(GITHUB_PLAYLIST);
            } catch (Exception ignored) { }
            if (json == null) {
                try (InputStream in = getAssets().open("playlist.json")) {
                    json = readAll(in);
                } catch (Exception ignored) { }
            }
            if (json != null) {
                try {
                    JSONObject root = new JSONObject(json);
                    JSONArray arr = root.getJSONArray("songs");
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject o = arr.getJSONObject(i);
                        result.add(new Song(
                                o.optString("title", "Tanpa Judul"),
                                o.optString("artist", "musikq"),
                                o.optString("url", "")
                        ));
                    }
                } catch (Exception ignored) { }
            }
            runOnUiThread(() -> {
                songs.clear();
                songs.addAll(result);
                adapter.notifyDataSetChanged();
                if (songs.isEmpty()) {
                    tvStatus.setText(R.string.empty_playlist);
                } else {
                    tvStatus.setVisibility(View.GONE);
                    tvPlayerTitle.setText(R.string.now_playing);
                }
            });
        });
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

    private String readAll(InputStream in) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) != -1) bos.write(buf, 0, n);
        return new String(bos.toByteArray(), StandardCharsets.UTF_8);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        releaseAudio();
        stopVideo();
        io.shutdown();
    }
}
