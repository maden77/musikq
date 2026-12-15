package com.maden77.musikq

/**
 * Identitas repo untuk APK ini.
 * - musikq  -> "musikq"
 * - musikq01 -> "musikq01"
 * - musikq02 -> "musikq02"
 * Satu-satunya nilai yang berbeda di tiap repo adalah [REPO].
 */
object AppConfig {
    const val REPO = "musikq"

    val rawBase: String get() = "https://raw.githubusercontent.com/maden77/$REPO/main/"
    val playlistUrl: String get() = rawBase + "playlist.json"

    /** Dipakai cadangan bila playlist utama tidak memuat field "sources". */
    val allPlaylistUrls = listOf(
        "https://raw.githubusercontent.com/maden77/musikq/main/playlist.json",
        "https://raw.githubusercontent.com/maden77/musikq01/main/playlist.json",
        "https://raw.githubusercontent.com/maden77/musikq02/main/playlist.json"
    )
}
