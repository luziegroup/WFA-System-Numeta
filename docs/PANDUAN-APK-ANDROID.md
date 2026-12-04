# Panduan Build APK Android (GitHub Actions & Android Studio)

Proyek ini sudah dilengkapi kerangka **Capacitor 7** dan kode native **Kotlin** di folder `android/` sehingga aplikasi WFA System dapat di-build menjadi file `.apk` untuk HP Android dengan fitur yang mendekati aplikasi desktop:

## Fitur Native di APK Android
1. **Portal WFA Lengkap:** Login, Absensi GPS, To-Do List + Foto Bukti, Google Meet, Dashboard, Rekap, Performa, Kirim Teguran, dan Manajemen Akun.
2. **Timer Hubstaff di Latar Belakang (`WfaTrackingService.kt`):** Berjalan sebagai *Foreground Service* dengan notifikasi aktif agar timer tidak dihentikan Android saat karyawan berpindah aplikasi.
3. **Tangkap Layar Otomatis (`MediaProjection`):** Mengambil screenshot otomatis secara acak sesuai pengaturan HRD, resize & blur bila diaktifkan, lalu diunggah ke Google Drive Apps Script yang sama dengan versi desktop.
   - *Catatan sistem Android:* Setiap kali timer tracking dimulai di sesi baru, Android memunculkan dialog konfirmasi *"Mulai merekam layar?"* yang harus disetujui karyawan.
4. **Deteksi Aplikasi Aktif (`UsageStatsManager`):** Mencatat aplikasi yang dibuka karyawan beserta durasinya ke `appActivity` Firebase.
   - Karyawan cukup mengaktifkan **Akses Penggunaan (Usage Access)** satu kali melalui tombol **"Buka Pengaturan"** di menu Hubstaff.
5. **Pelacakan Link / Alamat Situs (`WfaUrlBrowserActivity.kt`):** Browser Kerja bawaan di dalam APK yang otomatis mencatat URL, judul halaman, dan durasi kunjungan ke node Firebase `urlActivity` (pengganti ekstensi Chrome desktop).

---

## Cara 1 (Paling Praktis): Build Otomatis via GitHub Actions (Tanpa Android Studio)

File workflow sudah tersedia di `.github/workflows/build-android-apk.yml`.

1. **Push** seluruh kode proyek ini ke repositori GitHub Anda (branch `main` atau `master`).
2. Buka repositori Anda di GitHub → klik tab **Actions**.
3. Pilih workflow **Build Android APK** (berjalan otomatis setiap kali ada `push`, atau klik **Run workflow** untuk menjalankan manual).
4. Setelah statusnya hijau (selesai, sekitar 3–5 menit), klik hasil run tersebut, lalu gulir ke bagian **Artifacts** di bagian bawah.
5. Klik **WFA-Numeta-APK** untuk mengunduh file zip berisi **`WFA-Numeta.apk`**. Ekstrak zip-nya dan kirim/instal file `.apk` di HP Android.

---

## Cara 2: Build Manual di Komputer dengan Android Studio

### Prasyarat
- **Node.js 20 atau 22**
- **Android Studio** (dengan Android SDK 35 & JDK 21 bawaan Android Studio)

### Langkah-langkah
1. Jalankan sinkronisasi build web ke folder `android/`:
   ```bash
   npm install
   npm run android:sync
   ```
2. Buka **Android Studio** → pilih **Open** → arahkan ke folder `android/` di dalam proyek ini.
3. Tunggu proses **Gradle Sync** selesai.
4. Pilih menu **Build → Build Bundle(s) / APK(s) → Build APK(s)**, lalu ambil file `.apk` di `android/app/build/outputs/apk/debug/app-debug.apk`.
