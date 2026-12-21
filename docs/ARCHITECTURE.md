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

1. Proyek Android (sisi Kotlin dari `NativeBridge`) + AccessibilityService yang mengimplementasikan `Device`
2. Overlay muka dan kursor
3. Suara (speech-to-text di HP) dan chat
4. Layar pengaturan API key multi-provider (disimpan terenkripsi di HP)
5. Screenshot opsional untuk layar yang pohon aksesibilitasnya miskin

Catatan build: `Cargo.lock` di-commit dengan versi dependensi yang dikunci (mis. `url 2.5.0`) agar bisa dibangun dengan Rust/Cargo 1.75. Dengan toolchain yang lebih baru kunci ini boleh dilonggarkan.
