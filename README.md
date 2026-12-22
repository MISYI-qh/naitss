# Naitss

Agen AI yang memakai HP seperti manusia: melihat layar, mengetuk, menggeser, dan mengetik di aplikasi apa pun.
Perintah lewat suara atau chat. Pakai API key sendiri, tanpa server dan tanpa database.

Terinspirasi OpenAI Skydive, tetapi untuk HP.

## Status

| Bagian | Status |
| --- | --- |
| `core/` inti agen (Rust) | selesai tahap 1, 12 tes lulus |
| Klien HTTPS nyata (`--features http`, ureq + rustls) | selesai, 3 tes lulus lawan server lokal tiruan |
| Jembatan JSON Rust-Kotlin (`core/src/bridge.rs`) | selesai, 6 tes lulus |
| Lapisan JNI (`android-bridge/`) | selesai, diuji di JVM sungguhan (`tests/jvm/run.sh`) |
| `android/` aplikasi (Kotlin + Compose) | ditulis, belum pernah dijalankan di HP |
| Overlay tombol muka dan kursor | ditulis, belum pernah dijalankan di HP |
| Input suara dan chat | ditulis, belum pernah dijalankan di HP |
| Build APK otomatis (GitHub Actions) | ada, lihat di bawah |

## Inti agen (`core/`)

Loop: lihat layar, putuskan, aksi, ulangi sampai selesai.

- `agent.rs`: loop agen, deteksi buntu, batas langkah, pembatalan, riwayat hemat token
- `safety.rs`: tombol sensitif (kirim, bayar, hapus, dan sebagainya) butuh konfirmasi; kolom sandi diblokir
- `provider.rs`: OpenAI-compatible (OpenAI, OpenRouter, DeepSeek, Kimi, Qwen, Groq), Anthropic, Gemini
- `screen.rs`: pohon layar jadi teks ringkas dengan id elemen
- `action.rs`: aksi tap, ketik, geser, back, home, buka app, tunggu, tanya, selesai
- Galat dari penyedia (mis. kunci API salah) diteruskan apa adanya ke pengguna
- Perangkat, jaringan, dan pengguna masuk lewat trait (`Device`, `HttpClient`, `UserChannel`), jadi semua logika bisa dites di PC

```
cd core
cargo test                    # 12 tes inti
cargo test --features http    # + 3 tes klien HTTP (total 21)
cargo build --release   # profil rilis sudah dioptimalkan untuk ukuran kecil
```

## Jembatan ke Android

Semua lalu lintas antara Kotlin dan Rust berupa string JSON lewat satu pintu: `bridge::run_json`.
Kotlin menyediakan `NativeBridge` (`observe`, `perform`, `confirm`, `ask`, `notify`, `http`).
HTTP dikerjakan sisi Kotlin, jadi Rust di Android tidak perlu membawa TLS (ukuran lebih kecil).
Metode yang mengembalikan String boleh mengembalikan teks berawalan `!ERR:` untuk menandakan gagal.

```
cd android-bridge && ./tests/jvm/run.sh
```

## Membangun APK (tanpa Android Studio)

Setiap push ke `main` menjalankan workflow **Build APK** (`.github/workflows/build-apk.yml`):
menguji inti Rust, mengompilasi Rust untuk Android (arm64 dan armv7), lalu membangun APK dengan Gradle.

1. Buka tab **Actions** di GitHub, pilih run terbaru yang hijau
2. Unduh artefak **naitss-apk** (berisi `app-debug.apk`)
3. Pasang di HP (izinkan pemasangan dari sumber tidak dikenal)
4. Buka Naitss, isi penyedia AI, model, dan API key, lalu **Aktifkan** layanan aksesibilitas
5. Izinkan mikrofon kalau ingin perintah suara

Tombol muka melayang muncul setelah aksesibilitas aktif. Ketuk untuk memberi perintah; ketuk saat bekerja atau tekan lama untuk menghentikan.

## Prinsip

- Semua izin dan koneksi manual dari pengguna
- Aksi sensitif selalu dikonfirmasi
- Tombol Stop darurat selalu ada
- UI clean, premium, minimalis; ikon vektor, tanpa emoji; responsif di semua ukuran layar
