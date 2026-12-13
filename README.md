<div align="center">

# VOXEN

**Browser Android ringan dengan tampilan kaca ala iOS, hanya hitam & putih polos.**

[![Build APK](https://github.com/honysepele/voxen/actions/workflows/build.yml/badge.svg)](https://github.com/honysepele/voxen/actions/workflows/build.yml)
![Platform](https://img.shields.io/badge/Android-5.0%2B-000000?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-1.9-000000?logo=kotlin&logoColor=white)
![Tema](https://img.shields.io/badge/Tema-Hitam%20%2F%20Putih-000000)
![Lisensi](https://img.shields.io/badge/Lisensi-MIT-000000)

[Fitur](#-fitur) · [Instal & update](#-instal--update) · [Ekstensi](#-ekstensi) · [DevTools](#-devtools) · [Bangun sendiri](#-bangun-sendiri) · [Struktur](#-struktur-proyek)

</div>

---

## ✨ Fitur

### Tampilan
- **Kaca iOS, polos hitam/putih**: panel transparan dengan sudut besar, tanpa gradasi. Di Android 12+ latar panel ikut diburamkan.
- Kolom alamat berbentuk kapsul dan **bilah bawah kapsul melayang**.
- Tema **Otomatis / Putih / Hitam**, bisa diganti di Pengaturan.
- **Banner** di beranda dengan keterangan aplikasi.
- Menu titik 3 dan semua pop-up **tanpa indikator scrollbar**.

### Beranda & tab
- **Situs di beranda dengan logo asli situs** (favicon, di-cache), bukan huruf. Tekan **+ Tambah** untuk menambah, **tekan lama** ikon untuk membuka, mengubah, atau menghapus.
- Menu **Tambah ke beranda Voxen** untuk menyimpan halaman yang sedang dibuka.
- **Pemilih tab modern**: kartu 2 kolom dengan pratinjau halaman web, logo, judul, dan tombol tutup. Pratinjau tab aktif diperbarui langsung selama pemilih terbuka.
- Sesi tab dipulihkan saat aplikasi dibuka lagi.

### Akun & privasi
- **Akun otomatis masuk**: cookie dan data login tersimpan permanen, jadi tidak perlu masuk manual setiap kali.
- **Hapus otomatis saat keluar**: membersihkan cache, riwayat, dan tab, **tanpa** menghapus login akun.
- **Keluar dari semua akun** dan **hapus cache & riwayat** tersedia terpisah di Pengaturan.
- **Blokir iklan dan pelacak** umum.

### Lainnya
Bookmark · Riwayat · Unduhan · Cari di halaman · Situs desktop · Ukuran teks · Mode hemat (tanpa gambar) · Matikan JavaScript · Bagikan halaman · Tambah ke layar utama · Layar penuh untuk video

---

## 🧩 Ekstensi

Ekstensi berupa **userscript (.user.js / .js)**, **CSS**, atau **.json** yang berjalan di situs pilihan Anda.

| Cara | Keterangan |
| --- | --- |
| **Cari dari sumbernya** | Menu *Ekstensi → Cari* mengambil langsung dari [Greasy Fork](https://greasyfork.org). Otomatis menampilkan skrip untuk situs yang sedang dibuka, bisa dicari dengan kata kunci. Satu ketukan: unduh dan pasang. |
| **Dari URL** | Tempel tautan `.user.js`, `.js`, `.css`, atau `.json`. Membuka tautan `.user.js` di browser juga langsung menawarkan pemasangan. |
| **Dari berkas** | Pilih berkas ekstensi dari penyimpanan HP. |
| **Tulis manual** | Buat sendiri CSS / JavaScript per situs. |

- **Pembaruan otomatis dari sumber**: ekstensi yang dipasang dari URL atau Greasy Fork diperiksa ulang tiap 12 jam.
- **Hapus manual**: tombol ✕ di tiap ekstensi langsung menghapusnya.
- **Hapus otomatis**: saat memasang, pilih kedaluwarsa 1, 7, atau 30 hari.
- Tersedia pengganti fungsi `GM_*` dasar (`GM_addStyle`, `GM_getValue`, `GM_setValue`, dll.) agar banyak skrip Greasy Fork bisa berjalan.

> Skrip yang butuh fitur Tampermonkey lanjutan seperti `GM_xmlhttpRequest` atau `@require` bisa tidak berjalan.

---

## 🛠 DevTools

Menu titik 3 → **DevTools**:

- **Konsol**: lihat log halaman dan jalankan JavaScript di situs. Kode bisa langsung **disimpan jadi ekstensi** untuk situs itu.
- **Edit HTML / elemen**: ubah seluruh halaman atau satu elemen lewat CSS selector, lalu terapkan atau hapus elemen.
- **Edit langsung**: ketuk teks di situs untuk mengubahnya.
- **Info halaman** dan **remote debugging** lewat `chrome://inspect` (USB debugging).

Perubahan hanya berlaku di halaman yang sedang dibuka dan hilang saat dimuat ulang, kecuali disimpan sebagai ekstensi.

---

## 📲 Instal & update

APK dibangun otomatis oleh **GitHub Actions** setiap ada perubahan di `main`.

1. Buka tab [**Actions**](https://github.com/honysepele/voxen/actions), pilih build terbaru yang hijau.
2. Unduh artifact **Voxen-APK**, ekstrak zip-nya, lalu pasang file `.apk`.

**Update tanpa hapus aplikasi**: semua APK ditandatangani dengan kunci yang sama dan nomor versi naik otomatis di tiap build (`versionCode` = nomor run CI, `versionName` = `1.0.N`). Cukup pasang APK baru di atas yang lama; tab, bookmark, ekstensi, dan login tetap ada.

> APK dari sebelum kunci tetap diterapkan memakai tanda tangan berbeda. Hapus aplikasi lama **satu kali saja**, setelah itu update selalu bisa menimpa.

---

## 🔧 Bangun sendiri

**Kebutuhan:** JDK 17 · Android SDK 34 · Gradle 8.2 · Android Gradle Plugin 8.1.4 · Kotlin 1.9.10 · `minSdk 21` (Android 5.0).

Repo ini belum menyertakan Gradle wrapper, jadi gunakan Gradle 8.2 yang terpasang, atau buka langsung di Android Studio:

```sh
git clone https://github.com/honysepele/voxen.git
cd voxen
gradle assembleDebug --no-daemon
```

Hasilnya ada di `app/build/outputs/apk/debug/`.

**Penandatanganan:** `app/build.gradle` men-decode kunci dari `app/voxen.jks.b64` secara otomatis. Untuk memakai kunci sendiri, set variabel lingkungan `KEYSTORE_FILE`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, dan `KEY_PASSWORD`. Nomor versi bisa diatur lewat `-PverCode=N -PverName=1.0.N`.

> ⚠️ Kunci bawaan ada di repo publik, jadi cocok untuk pemakaian pribadi. Untuk rilis serius, ganti dengan kunci Anda sendiri dan simpan sebagai GitHub Secrets.

---

## 📁 Struktur proyek

```
voxen/
├── .github/workflows/build.yml          # build APK otomatis
├── app/
│   ├── build.gradle                     # versi otomatis + kunci tetap
│   ├── voxen.jks.b64                    # kunci tanda tangan (base64)
│   └── src/main/
│       ├── java/com/voxen/browser/
│       │   └── MainActivity.kt          # seluruh UI & logika browser
│       ├── res/                         # ikon & banner
│       └── AndroidManifest.xml
├── build.gradle
├── settings.gradle
└── gradle.properties
```

---

## 🤝 Kontribusi

Pull Request dan laporan masalah sangat diterima. Untuk perubahan besar, buka issue dulu agar bisa didiskusikan.

## 📄 Lisensi

MIT License.

<div align="center">

**VOXEN** · by honysepele × devnsepele

</div>
