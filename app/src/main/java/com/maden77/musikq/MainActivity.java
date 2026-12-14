package com.maden77.musikq;

import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.ImageButton;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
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

    /** Lokasi playlist dan berkas musik yang disimpan di repo GitHub. */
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

    private MediaPlayer player;
    private int currentIndex = 0;

    private final Runnable seekTick = new Runnable() {
        @Override
        public void run() {
            if (player != null && player.isPlaying()) {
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
        ImageButton ibPrev = findViewById(R.id.ibPrev);
        ImageButton ibNext = findViewById(R.id.ibNext);

        rvSongs.setLayoutManager(new LinearLayoutManager(this));
        adapter = new SongAdapter(songs, this::onSongClicked);
        rvSongs.setAdapter(adapter);

        ibPlay.setOnClickListener(v -> togglePlayPause());
        ibPrev.setOnClickListener(v -> playRelative(-1));
        ibNext.setOnClickListener(v -> playRelative(1));

        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (fromUser && player != null) player.seekTo(progress);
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

    private void togglePlayPause() {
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

        releasePlayer();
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
                tvStatus.setText("Gagal memutar: " + song.title
                        + " (periksa URL di playlist.json)");
                return true;
            });
            player.prepareAsync();
        } catch (Exception e) {
            tvStatus.setVisibility(View.VISIBLE);
            tvStatus.setText("Error: " + e.getMessage());
        }
    }

    private void updatePlayButton(boolean playing) {
        ibPlay.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
    }

    private void releasePlayer() {
        seekHandler.removeCallbacks(seekTick);
        if (player != null) {
            try { player.reset(); } catch (Exception ignored) { }
            player.release();
            player = null;
        }
        updatePlayButton(false);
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
        releasePlayer();
        io.shutdown();
    }
}
