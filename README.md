# Pendekar Senja — Android

Game bela diri arena yang diadaptasi dari Java desktop menjadi aplikasi Android native dengan Java dan Android Canvas.

## Fitur
- Arena pseudo-3D dengan perspektif, ubin, pilar, dan suasana senja.
- Tiga gelombang musuh, termasuk Guru Besar pada gelombang terakhir.
- Serangan cepat/berat, hindaran, tangkisan, lompat, tunduk, dan finisher.
- Nyawa, fokus, kombo, stagger, dan perilaku serang musuh.
- Kontrol multi-touch: joystick kiri serta tombol aksi di kanan.
- Landscape layar penuh; minimum Android 6.0 (API 23).

## Kontrol
| Tombol | Fungsi |
|---|---|
| Joystick kiri | Bergerak |
| PUKUL | Serangan cepat |
| BERAT | Serangan kuat |
| HINDAR | Menghindari serangan |
| TANGKIS | Menahan serangan |
| LOMPAT / TUNDUK | Menghindari serangan tertentu |
| FINISH | Takedown saat musuh runtuh atau fokus penuh |
| ULANG | Mulai ulang |

## Membuat APK
Workflow GitHub Actions **Build Pendekar Senja APK** otomatis berjalan saat ada push ke `main`. Workflow juga dapat dijalankan dari tab **Actions** melalui **Run workflow**.

Setelah workflow sukses:
1. Buka run terbaru di tab **Actions**.
2. Unduh artifact **PendekarSenja-debug-apk**.
3. Ekstrak ZIP artifact dan pasang `app-debug.apk di perangkat Android.

## Build settings
- JDK 17, Gradle 8.9, Android Gradle Plugin 8.7.3.
- Compile SDK 35, target SDK 35, min SDK 23.
- Package: `com.noval.pendekarsenja`.

Source Java desktop awal disimpan di `reference/PendekarSenjaDesktop.java`.
