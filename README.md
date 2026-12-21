# Naitss

Agen AI yang memakai HP seperti manusia: melihat layar, mengetuk, menggeser, dan mengetik di aplikasi apa pun.
Perintah lewat suara atau chat. Pakai API key sendiri, tanpa server dan tanpa database.

Terinspirasi OpenAI Skydive, tetapi untuk HP.

## Status

| Bagian | Status |
| --- | --- |
| `core/` inti agen (Rust) | selesai tahap 1, 12 tes lulus |
| Klien HTTPS nyata (`--features http`, ureq + rustls) | selesai, 3 tes lulus lawan server lokal tiruan |
| `android/` aplikasi (Kotlin) | belum |
| Overlay tombol muka dan kursor | belum (desain ada di `docs/ARCHITECTURE.md`) |
| Input suara | belum |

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
cargo test --features http    # + 3 tes klien HTTP
cargo build --release   # profil rilis sudah dioptimalkan untuk ukuran kecil
```

## Prinsip

- Semua izin dan koneksi manual dari pengguna
- Aksi sensitif selalu dikonfirmasi
- Tombol Stop darurat selalu ada
- UI clean, premium, minimalis; ikon vektor, tanpa emoji; responsif di semua ukuran layar
