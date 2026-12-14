# musikq

Aplikasi pemutar musik Android berbahasa **Java**. Lagu dan daftar putar
disimpan langsung di dalam repo GitHub ini (`maden77/musikq`); aplikasi
mengambil `playlist.json` dan berkas audio dari URL `raw.githubusercontent.com`.
Kalau tidak ada internet, aplikasi memakai 3 sampel bawaan di folder `assets/`.

## Fitur

- Daftar lagu/video (RecyclerView) yang dimuat ulang dari GitHub setiap aplikasi dibuka
- **Pemutar video musik (VideoView)** untuk berkas `mp4/webm/mov/mkv/m4v`: tampil gambar + suara
- Berkas audio (`mp3/wav/m4a/ogg/...`) tetap diputar sebagai lagu tanpa tampilan video
- Putar / jeda, lagu/video sebelumnya / berikutnya, baris progres (seek bar)
- Streaming dari URL raw GitHub; fallback offline berkas sampel di `app/src/main/assets/samples/`
- **Upload video langsung dari APK**: tombol Upload → pilih MP4 dari galeri → terkirim ke `music/` dan masuk playlist otomatis (pakai token PAT scope `repo` yang disimpan lokal)

## Teknologi

- Bahasa: Java (JDK 17)
- compileSdk 34, minSdk 21, targetSdk 34
- AndroidX AppCompat + Material Components + RecyclerView + ConstraintLayout
- Pemutar: `MediaPlayer` bawaan Android (tanpa dependency pemutar eksternal)
- Build: Gradle 8.7 + Android Gradle Plugin 8.5.2

## Struktur folder

```
musikq/
├── playlist.json                 # daftar lagu yang diambil aplikasi dari GitHub
├── music/                        # berkas lagu yang DISIMPAN DI GITHUB
│   ├── nada-c.wav
│   ├── nada-e.wav
│   └── nada-g.wav
├── app/
│   ├── build.gradle
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── assets/
│       │   ├── playlist.json     # cadangan offline
│       │   └── samples/          # lagu cadangan offline
│       ├── java/com/maden77/musikq/
│       │   ├── MainActivity.java
│       │   ├── Song.java
│       │   └── SongAdapter.java
│       └── res/                  # layout, drawable, tema, warna
├── tools/gen_samples.py          # pembuat sampel WAV (opsional)
└── README.md
```

## Cara build

Android Studio: buka folder ini lalu tekan Run.

Lewat terminal (JDK 17 + Android SDK Platform 34):

```bash
./gradlew assembleDebug
# hasil: app/build/outputs/apk/debug/app-debug.apk
```

## Cara push ke GitHub `maden77/musikq`

Repo `maden77/musikq` belum dibuat otomatis dari lingkungan build ini, jadi
ikuti langkah ini sekali:

1. Buka https://github.com/new, buat repo nama **musikq** (Public),
   **jangan** centang "Add a README file".
2. Buat token: GitHub → Settings → Developer settings → Personal access tokens
   → Tokens (classic) → Generate new token, centang scope **`repo`**, salin token.
3. Jalankan di folder proyek:

```bash
git init
git add .
git commit -m "musikq: aplikasi pemutar musik Java, lagu disimpan di GitHub"
git branch -M main
git remote add origin https://github.com/maden77/musikq.git
git push -u origin main
# saat diminta password, tempel Personal Access Token (bukan password akun)
```

atau langsung dengan token di URL:

```bash
git push https://<TOKEN_KAMU>@github.com/maden77/musikq.git main
```

Setelah ter-push, buka aplikasi → daftar lagu otomatis diambil dari
`https://raw.githubusercontent.com/maden77/musikq/main/playlist.json`.

## Cara menambah lagu / video musik

1. Salin berkas ke folder `music/` — audio mis. `music/lagu-kamu.mp3`, video mis. `music/klip-kamu.mp4` (nama tanpa spasi).
2. Edit `playlist.json`, tambahkan satu entri (video otomatis tampil di layar, audio diputar sebagai lagu):

```json
{
  "title": "Judul Lagu / Video",
  "artist": "Nama Penyanyi",
  "url": "https://raw.githubusercontent.com/maden77/musikq/main/music/klip-kamu.mp4"
}
```

3. Commit dan push:

```bash
git add .
git commit -m "Tambah lagu lagu-kamu.mp3"
git push origin main
```

4. Buka ulang aplikasi; lagu/video baru langsung muncul.

## Upload langsung dari dalam APK

1. Buka aplikasi, tekan tombol **Upload Video** di bar atas.
2. Masukkan Personal Access Token GitHub (scope **`repo`**) sekali; token hanya disimpan lokal di HP (SharedPreferences).
3. Pilih video MP4 dari galeri (maksimal sekitar 20 MB agar lolos endpoint Contents API GitHub).
4. Aplikasi mengunggah file ke folder `music/`, menambahkan entri ke `playlist.json`, lalu menyegarkan daftar putar otomatis.

Catatan:
- Untuk video besar (>20 MB) tetap upload lewat situs GitHub (`Add file → Upload files`).
- Disarankan format MP4 H.264/AAC agar diputar di semua HP Android.
- Token boleh dicabut kapan saja di GitHub → Settings → Developer settings → Personal access tokens.

## Menggabungkan beberapa repo musik (mis. 10 repo sekaligus)

Aplikasi bisa memutar lagu/video dari banyak repo sekaligus tanpa memindahkan berkas. Tiap repo lain cukup punya `playlist.json` sendiri dengan format yang sama.

1. Buka `playlist.json` repo ini.
2. Isi field `sources` dengan URL raw playlist repo lain:

```json
"sources": [
  "https://raw.githubusercontent.com/USER1/repo-a/main/playlist.json",
  "https://raw.githubusercontent.com/USER2/repo-b/main/playlist.json"
]
```

3. Commit & push. Buka aplikasi: semua lagu dari semua sumber digabung otomatis, duplikat URL dihilangkan, dan jumlah sumber ditampilkan sebentar di layar.

Syarat repo sumber: **public**, berisi `playlist.json`, dan tiap entri punya `url` berupa link raw berkas musik/video.

> Catatan: URL raw memakai branch default `main`. Kalau memakai branch lain,
> ubah konstanta `GITHUB_RAW_BASE` di `MainActivity.java`.

## APK

Berkas `MusikQ-debug.apk` sudah jadi untuk instalasi langsung (signed debug).
Untuk rilis ke Play Store, buat keystore sendiri dan tanda tangani build release.
