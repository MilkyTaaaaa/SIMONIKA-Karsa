# SIMONIKA Karsa (Mobile & REST API)

Sistem Informasi Monitoring Kehadiran dan Kinerja Pamong Kalurahan (**SIMONIKA Karsa**) berbasis Android (Kotlin & Jetpack Compose) yang terintegrasi dengan REST API Node.js (Express) dan PostgreSQL.

## 🌐 Production API (Railway)

- **Base URL API:** `https://simonika-karsa-production.up.railway.app/api/`
- **Health Check:** `https://simonika-karsa-production.up.railway.app/health`

## ✨ Fitur Utama

1. **Autentikasi & Pemulihan Akun**
   - Login berbasis JWT (`username` & `password`) dengan penyimpanan sesi lokal.
   - Lupa Password melalui verifikasi `username` dan `NIP`.
2. **Dashboard Utama**
   - Status presensi harian (Datang, Pulang, Izin/Tugas Luar).
   - Ringkasan daftar laporan kegiatan dan capaian kinerja bulanan.
3. **Presensi Kehadiran**
   - Presensi Datang & Pulang berbasis GPS (*geofencing* radius kantor) dan swafoto kamera.
   - Pengajuan Tugas Luar (swafoto/berkas bukti), Izin/Sakit, serta Pulang Awal.
   - Transparansi kehadiran rekan pamong hari ini & riwayat presensi bulanan (*offline cache* SQLite).
4. **Agenda & Laporan Kegiatan**
   - Pengelolaan rencana kegiatan bulanan.
   - Pembuatan laporan harian (simpan sebagai **Draft** atau langsung **Kirim** dengan lampiran bukti), kirim draft susulan, dan hapus laporan.
5. **Kinerja & TUKIN**
   - Rekap presensi bulanan (hadir kantor, tugas luar, izin, terlambat, pulang awal).
   - Rekap capaian kegiatan, estimasi skor akhir, perhitungan TUKIN, serta catatan evaluasi/feedback Lurah.
6. **Profil Pegawai**
   - Informasi akun pegawai (Nama, NIP, Jabatan, Padukuhan, Target Kegiatan, Pagu TUKIN) dan pengaturan geofence kantor.

## 🔑 Akun Demo (Testing & Presentasi)

| Role | Username | Password | NIP (untuk Lupa Password) |
| :--- | :--- | :--- | :--- |
| Pamong | `pamong1` | `pamong123` | `199001012020011001` |
| Pamong | `pamong2` | `pamong123` | `199205122021012002` |
| Lurah | `lurah` | `lurah123` | `198003152010011001` |

## 📂 Struktur Repositori

```text
SIMONIKA-Karsa/
├── app/                     # Proyek Android (Kotlin, Jetpack Compose, Retrofit, SQLite)
│   └── src/main/java/com/example/simonikakarsa/
│       ├── data/            # SessionManager & LocalDatabaseHelper (SQLite)
│       ├── network/         # ApiClient, ApiService, ApiModels
│       ├── ui/              # Tampilan layar (Compose) & tema aplikasi
│       ├── utils/           # Helper GPS, kamera, dan konversi berkas
│       └── viewmodel/       # MainViewModel (state & integrasi API)
└── backend/                 # REST API Server (Node.js, Express, PostgreSQL)
    ├── package.json
    └── src/
        ├── db.js            # Skema tabel PostgreSQL & seeder otomatis
        └── server.js        # Endpoint REST API & autentikasi JWT
