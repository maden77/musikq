# musikq

Aplikasi pemutar musik Android berbahasa **Java**. Lagu dan daftar putar
disimpan langsung di dalam repo GitHub ini (`maden77/musikq`); aplikasi
mengambil `playlist.json` dan berkas audio dari URL `raw.githubusercontent.com`.
Kalau tidak ada internet, aplikasi memakai 3 sampel bawaan di folder `assets/`.

## Fitur

- Daftar lagu (RecyclerView) yang dimuat ulang dari GitHub setiap aplikasi dibuka
- Putar / jeda, lagu sebelumnya / berikutnya, baris progres (seek bar)
- Streaming audio dari URL raw GitHub (mendukung mp3, wav, m4a, ogg, dll. yang didukung Android)
- Fallback offline: sampel nada di `app/src/main/assets/samples/`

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

## Cara menambah lagu

1. Salin berkas lagu ke folder `music/`, misalnya `music/lagu-kamu.mp3`.
2. Edit `playlist.json`, tambahkan satu entri:

```json
{
  "title": "Judul Lagu",
  "artist": "Nama Penyanyi",
  "url": "https://raw.githubusercontent.com/maden77/musikq/main/music/lagu-kamu.mp3"
}
```

3. Commit dan push:

```bash
git add .
git commit -m "Tambah lagu lagu-kamu.mp3"
git push origin main
```

4. Buka ulang aplikasi; lagu baru langsung muncul.

> Catatan: URL raw memakai branch default `main`. Kalau memakai branch lain,
> ubah konstanta `GITHUB_RAW_BASE` di `MainActivity.java`.

## APK

Berkas `MusikQ-debug.apk` sudah jadi untuk instalasi langsung (signed debug).
Untuk rilis ke Play Store, buat keystore sendiri dan tanda tangani build release.
