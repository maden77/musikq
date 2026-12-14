#!/usr/bin/env python3
"""Generator sampel nada WAV untuk repo musikq.

Menghasilkan beberapa nada pendek (piano-sine sederhana) ke folder music/
dan salinan offline ke app/src/main/assets/samples/. Tidak butuh dependency
luar (cukup modul standar Python: wave, math, struct).

Jalankan:  python3 tools/gen_samples.py
"""
import math
import os
import struct
import wave

SR = 22050  # sample rate
BASE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))

# (file, judul, [(frekuensi, durasi_detik), ...])
TRACKS = [
    ("nada-c.wav", "Nada C - Do", [(261.63, 1.7), (329.63, 1.7), (392.00, 1.9)]),
    ("nada-e.wav", "Nada E - Mi", [(329.63, 1.7), (392.00, 1.7), (493.88, 1.9)]),
    ("nada-g.wav", "Nada G - Sol", [(392.00, 1.7), (493.88, 1.7), (587.33, 1.9)]),
]


def synth_note(freq, seconds):
    frames = []
    n = int(SR * seconds)
    attack = int(SR * 0.04)
    release = int(SR * 0.25)
    for i in range(n):
        # envelope: naik cepat, turun halus
        if i < attack:
            env = i / attack
        elif i > n - release:
            env = (n - i) / release
        else:
            env = 1.0
        t = i / SR
        fundamental = math.sin(2 * math.pi * freq * t)
        harmonic = 0.25 * math.sin(2 * math.pi * 2 * freq * t)
        val = 0.6 * env * (fundamental + harmonic)
        frames.append(struct.pack("<h", int(max(-1.0, min(1.0, val)) * 32767)))
    return b"".join(frames)


def write_wav(path, data):
    with wave.open(path, "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(SR)
        w.writeframes(data)


def main():
    out_dirs = [
        os.path.join(BASE, "music"),
        os.path.join(BASE, "app", "src", "main", "assets", "samples"),
    ]
    for d in out_dirs:
        os.makedirs(d, exist_ok=True)
    for filename, _title, notes in TRACKS:
        data = b"".join(synth_note(f, s) for f, s in notes)
        for d in out_dirs:
            write_wav(os.path.join(d, filename), data)
        print("ok:", filename, len(data) // 2, "samples")


if __name__ == "__main__":
    main()
