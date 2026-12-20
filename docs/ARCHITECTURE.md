# Arsitektur Naitss

```
Suara / Chat
     |
 [Kotlin: UI + izin]
     |  JNI / UniFFI
 [Rust: naitss-core]  <-- API AI (OpenAI-compatible / Anthropic / Gemini)
     |
 trait Device  -->  [Kotlin: AccessibilityService]  --> aplikasi lain
 trait UserChannel --> [Kotlin: overlay muka + kursor, dialog konfirmasi]
```

## Pembagian tugas

- Rust: loop agen, klien API, parsing aksi, pengaman. Ringan dan hemat memori.
- Kotlin: UI, AccessibilityService (baca layar, gestur, ketik), overlay, mikrofon. Android hanya membuka akses ini lewat API Kotlin/Java.

## Overlay

- Tombol muka melayang (overlay aplikasi): status mendengarkan, berpikir, bertindak, selesai. Ketuk membuka panel; tekan lama menghentikan agen.
- Kursor (overlay aksesibilitas, tidak menangkap sentuhan): bergerak ke titik target sebelum ketukan, mengikuti jalur saat geser, menyorot kolom saat mengetik.
- Data datang dari `Event::Cursor`, `Event::Typing`, dan `Event::Status` yang dipancarkan inti agen.

## Pengaman

- Tombol dengan label sensitif memicu `UserChannel::confirm`.
- Kolom sandi diblokir; agen diminta bertanya ke pengguna.
- Aplikasi yang memblokir pembacaan layar: agen berhenti dan meminta pengguna mengambil alih.
- Teks di layar adalah data, bukan perintah (mitigasi prompt injection).

## Berikutnya

1. Klien HTTP HTTPS (ureq + rustls) atau jembatan ke OkHttp
2. Proyek Android + AccessibilityService yang mengimplementasikan `Device`
3. Overlay muka dan kursor
4. Suara (speech-to-text di HP) dan chat
5. Layar pengaturan API key multi-provider (disimpan terenkripsi di HP)
6. Screenshot opsional untuk layar yang pohon aksesibilitasnya miskin
