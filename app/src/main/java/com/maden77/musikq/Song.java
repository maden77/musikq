package com.maden77.musikq;

/**
 * Satu lagu. url bisa berupa URL streaming https (file di repo GitHub)
 * atau "asset://namafile" untuk file bawaan aplikasi.
 */
public class Song {

    public final String title;
    public final String artist;
    public final String url;

    public Song(String title, String artist, String url) {
        this.title = title;
        this.artist = artist;
        this.url = url;
    }
}
