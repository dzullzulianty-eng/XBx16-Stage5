# Pendekar Senja — Android

Repository ini digunakan untuk membangun game **Pendekar Senja** menjadi APK Android.

Pada commit bootstrap, source project dikirim sebagai arsip terkompresi `project-source.zip.b64`. Workflow GitHub Actions akan mengekstrak seluruh source ke root repository, meng-commit struktur project Android, lalu membangun APK debug.

## Build APK
1. Buka tab **Actions**.
2. Pilih workflow **Build Pendekar Senja APK**.
3. Tunggu job selesai.
4. Unduh artifact **PendekarSenja-debug-apk** dari halaman run.

Source Android menggunakan Java, Android Canvas, dan kontrol layar sentuh dalam orientasi landscape.