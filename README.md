# Voxen Browser

Voxen adalah browser Android ringan berbasis WebView, ditulis dengan Kotlin tanpa AndroidX.

## Fitur
- Multi-tab, bookmark, riwayat, dan unduhan.
- Blokir iklan, mode hemat (tanpa gambar), situs desktop, ukuran teks, dan JavaScript bisa diatur.
- Cari di halaman, bagikan halaman, dan tambah situs ke layar utama.
- Ekstensi: CSS dan JavaScript buatan sendiri per situs.
- DevTools: konsol, HTML halaman, info, menjalankan JavaScript, dan remote debugging.
- Tema otomatis, terang, atau gelap dengan tampilan bergaya kaca.

## Akun & sesi login
- **Menu > Akun**: simpan akun apa saja (nama, alamat, username, password). Password dienkripsi Android Keystore (Android 6+).
- **Hapus data penjelajahan** hanya menghapus cache dan riwayat; sesi login tetap ada.
- Aplikasi mengakhiri sesi hanya lewat **Akun > Keluar**. Server situs tetap bisa mengakhiri sesi sendiri, dan "Hapus data aplikasi"/uninstall menghapus semuanya.
- Satu situs menyimpan satu sesi aktif; untuk ganti akun, pilih **Keluar** dulu.

## Struktur Proyek
```
Voxen/
├── .github/workflows/build.yml
├── app/
│   ├── src/main/
│   │   ├── java/com/voxen/browser/   # kode Kotlin
│   │   ├── res/                       # sumber daya
│   │   └── AndroidManifest.xml
│   └── build.gradle
├── build.gradle
├── gradle.properties
├── settings.gradle
└── README.md
```

## Persyaratan
- Android 5.0 ke atas (minSdk 21)
- Untuk build: JDK 17, Android SDK 34, Gradle 8.2 (repo belum menyertakan Gradle wrapper)
- Android Gradle Plugin 8.1.4 dan Kotlin 1.9.10

## Cara Bangun
```sh
gradle assembleDebug --no-daemon
```
APK ada di `app/build/outputs/apk/debug/`. Bisa juga lewat **Actions > Build APK > Run workflow**, lalu unduh `Voxen-APK`.

## Kontribusi
Silakan kirim Pull Request untuk menambah fitur, memperbaiki bug, atau meningkatkan dokumentasi.

## Lisensi
Proyek ini dilisensikan di bawah MIT License.
