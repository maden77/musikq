package com.maden77.musikq

/** Satu lagu/video. url bisa URL GitHub atau "asset://namafile" untuk bawaan aplikasi. */
data class Song(
    val title: String,
    val artist: String,
    val url: String
)
