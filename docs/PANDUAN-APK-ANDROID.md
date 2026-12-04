# Panduan Build APK Android (Capacitor + Native Kotlin)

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

## Cara Build File `.apk` di Komputer Anda

### Prasyarat
- **Node.js 20 atau 22**
- **Android Studio** (dengan Android SDK 35 & JDK 21 bawaan Android Studio)

### Langkah-langkah
1. Jalankan sinkronisasi build web ke folder `android/`:
   ```bash
   npm install
   npm run android:sync
   ```
2. Buka folder `android/` di Android Studio (atau jalankan):
   ```bash
   npm run android:open
   ```
3. Tunggu proses **Gradle Sync** di Android Studio selesai.
4. Untuk membuat `.apk` siap pasang di HP:
   - Pilih menu **Build → Build Bundle(s) / APK(s) → Build APK(s)**.
   - Setelah selesai, klik **locate** untuk mengambil file `app-debug.apk` (berada di `android/app/build/outputs/apk/debug/app-debug.apk`).
   - Untuk versi produksi yang ditandatangani (*signed release*), gunakan **Build → Generate Signed Bundle / APK → APK**.

> **Tips:** Setiap kali Anda mengubah kode React/Vite di `src/`, jalankan `npm run android:sync` sebelum build ulang `.apk` di Android Studio.
