# Voxen Android

Voxen adalah aplikasi Android open‑source yang memudahkan pengguna mengelola dan memanipulasi berkas audio (WAV, MP3, OGG, FLAC) di perangkat Android. Aplikasi ini menyediakan fitur import, export, konversi format, dan pengeditan dasar seperti normalisasi volume.

## Fitur
- **Import** berkas audio dari penyimpanan lokal.
- **Export** berkas audio ke format WAV, MP3, OGG, atau FLAC.
- **Konversi** antar format audio.
- **Normalisasi** volume untuk meningkatkan kualitas.
- **Antarmuka sederhana** berbasis Material Design.

## Akun & sesi login
- **Menu > Akun**: simpan akun apa saja (nama, alamat, username, password). Password dienkripsi Android Keystore (Android 6+).
- **Hapus data penjelajahan** hanya menghapus cache dan riwayat; sesi login tetap ada.
- Aplikasi mengakhiri sesi hanya lewat **Akun > Keluar**. Server situs tetap bisa mengakhiri sesi sendiri, dan "Hapus data aplikasi"/uninstall menghapus semuanya.
- Satu situs menyimpan satu sesi aktif; untuk ganti akun, pilih **Keluar** dulu.

## Struktur Proyek
```
Voxen/
├── app/
│   ├── src/main/
│   │   ├── java/com/voxen/browser/   # kode Java
│   │   ├── res/                       # sumber daya
│   │   └── AndroidManifest.xml
│   └── build.gradle
├── gradle.properties
├── build.gradle
├── settings.gradle
└── README.md
```

## Persyaratan
- Android SDK 34 (compileSdk 34)
- Gradle 8.9
- Kotlin 1.9.24
- Gradle wrapper (jika tidak ada, jalankan `./gradlew wrapper --gradle-version 8.9`).

## Cara Bangun & Jalankan
1. Clone repo.
2. Jalankan di Android Studio atau perintah Gradle:
   ```sh
   ./gradlew assembleDebug --no-daemon
   ```
3. Install APK pada perangkat Android.

## Kontribusi
Silakan kirim Pull Request untuk menambah fitur, memperbaiki bug, atau meningkatkan dokumentasi.

## Lisensi
Proyek ini dilisensikan di bawah MIT License.
