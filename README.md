# Voxen

Voxen adalah repositori contoh yang berisi proyek **Vox** – sebuah aplikasi open‑source untuk mengelola dan memanipulasi data suara dalam format WAV, MP3, dan format audio lainnya. Proyek ini ditulis dalam bahasa Kotlin/Java (untuk bagian backend) dan JavaScript/TypeScript (untuk CLI dan UI web) dan menggunakan beberapa library populer seperti **JLayer** untuk decoding MP3, **TarsosDSP** untuk pemrosesan audio real‑time, dan **Exposed** (jika menggunakan Kotlin) atau **Jackson** untuk serialisasi JSON.

## Fitur utama
- **Import & Export**: Mengimpor file audio ke dalam format WAV, MP3, OGG, FLAC, dan mengkonversinya antar format.
- **Preprocessing**: Normalisasi volume, penghapusan noise, dan filtering frekuensi.
- **Transkripsi**: Integrasi dengan Speech‑to‑Text API (Google Cloud Speech, Whisper, dll.) untuk menghasilkan teks.
- **Annotasi & Metadata**: Menambahkan tag metadata (artist, album, genre) serta anotasi transkripsi berbasis waktu.
- **CLI & Web UI**: Alat command‑line untuk automasi batch dan web interface berbasis React untuk interaksi manusia.

## Struktur Direktori
```
voxen/
├── src/
│   ├── main/
│   │   ├── kotlin/            # backend (Kotlin)
│   │   └── js/                # frontend (TypeScript/React)
│   └── test/                 # unit tests
├── resources/                 # konfigurasi dan asset
├── docs/                      # dokumentasi teknis
├── .github/                   # GitHub Actions workflows
└── README.md
```

## Cara Menjalankan
1. **Clone repositori**
   ```bash
   git clone https://github.com/<username>/voxen.git
   cd voxen
   ```
2. **Build**
   - Untuk backend (Kotlin) menggunakan Gradle:
     ```bash
     ./gradlew build
     ```
   - Untuk frontend (React):
     ```bash
     npm install
     npm run build
     ```
3. **Jalankan**
   ```bash
   java -jar build/libs/voxen.jar
   ```

## Kontribusi
Silakan buka issue atau pull request. Pastikan unit tests lulus dengan `./gradlew test` dan linting dijalankan via ESLint di frontend.

## Lisensi
MIT License. Lihat file `LICENSE`.
