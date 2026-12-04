const { Pool } = require('pg');
const bcrypt = require('bcryptjs');

const connectionString = process.env.DATABASE_URL;
const needsSsl =
  connectionString &&
  !connectionString.includes('localhost') &&
  !connectionString.includes('127.0.0.1') &&
  !connectionString.includes('railway.internal');

const pool = new Pool({
  connectionString,
  ssl: needsSsl ? { rejectUnauthorized: false } : false,
});

function getWibDateParts(offsetDays = 0) {
  const now = new Date(Date.now() + offsetDays * 86400000);
  const date = new Intl.DateTimeFormat('en-CA', {
    timeZone: 'Asia/Jakarta',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
  }).format(now);
  const time = new Intl.DateTimeFormat('en-GB', {
    timeZone: 'Asia/Jakarta',
    hour12: false,
    hour: '2-digit',
    minute: '2-digit',
    second: '2-digit',
  }).format(now);
  return { date, time, bulan: date.slice(0, 7) };
}

async function initDatabase() {
  await pool.query(`
    CREATE TABLE IF NOT EXISTS jabatan (
      id SERIAL PRIMARY KEY,
      kode_standar VARCHAR(50) UNIQUE NOT NULL,
      nama_lokal VARCHAR(100) NOT NULL,
      beban_kerja_minimal_bulanan INT NOT NULL DEFAULT 20
    );

    CREATE TABLE IF NOT EXISTS pengaturan_sistem (
      id INT PRIMARY KEY DEFAULT 1,
      jam_masuk_senin_kamis VARCHAR(8) NOT NULL DEFAULT '07:30:00',
      jam_pulang_senin_kamis VARCHAR(8) NOT NULL DEFAULT '15:45:00',
      jam_masuk_jumat VARCHAR(8) NOT NULL DEFAULT '07:30:00',
      jam_pulang_jumat VARCHAR(8) NOT NULL DEFAULT '15:30:00',
      toleransi_terlambat_menit INT NOT NULL DEFAULT 15,
      radius_meter INT NOT NULL DEFAULT 100,
      latitude_kantor VARCHAR(30) NOT NULL DEFAULT '-7.8685125',
      longitude_kantor VARCHAR(30) NOT NULL DEFAULT '110.0612656',
      batas_izin_sakit_per_bulan INT NOT NULL DEFAULT 5,
      max_ukuran_file_mb INT NOT NULL DEFAULT 5
    );

    CREATE TABLE IF NOT EXISTS users (
      id SERIAL PRIMARY KEY,
      username VARCHAR(50) UNIQUE NOT NULL,
      password_hash TEXT NOT NULL,
      name VARCHAR(100) NOT NULL,
      nip VARCHAR(30) UNIQUE NOT NULL,
      role VARCHAR(20) NOT NULL DEFAULT 'pamong',
      jabatan_id INT REFERENCES jabatan(id),
      padukuhan VARCHAR(100),
      pagu_tukin BIGINT NOT NULL DEFAULT 2500000,
      target_kegiatan INT NOT NULL DEFAULT 20,
      token_version INT NOT NULL DEFAULT 0
    );

    CREATE TABLE IF NOT EXISTS presensi (
      id SERIAL PRIMARY KEY,
      user_id INT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
      date VARCHAR(10) NOT NULL,
      time VARCHAR(8) NOT NULL,
      type VARCHAR(20) NOT NULL,
      latitude DOUBLE PRECISION,
      longitude DOUBLE PRECISION,
      jarak_meter INT,
      is_in_radius BOOLEAN,
      is_terlambat BOOLEAN NOT NULL DEFAULT FALSE,
      bukti_type VARCHAR(30),
      bukti_mime VARCHAR(100),
      bukti_data BYTEA,
      keterangan TEXT,
      is_auto_generated BOOLEAN NOT NULL DEFAULT FALSE,
      created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
    );

    CREATE TABLE IF NOT EXISTS rencana_bulanan (
      id SERIAL PRIMARY KEY,
      user_id INT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
      bulan VARCHAR(7) NOT NULL,
      rencana_kegiatan TEXT NOT NULL,
      UNIQUE(user_id, bulan)
    );

    CREATE TABLE IF NOT EXISTS laporan_harian (
      id SERIAL PRIMARY KEY,
      user_id INT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
      date VARCHAR(10) NOT NULL,
      realisasi_kegiatan TEXT NOT NULL,
      is_luar_jam_kerja BOOLEAN NOT NULL DEFAULT FALSE,
      status VARCHAR(20) NOT NULL DEFAULT 'terkirim',
      verifikasi VARCHAR(20) NOT NULL DEFAULT 'menunggu',
      catatan_verifikasi TEXT,
      bukti_mime VARCHAR(100),
      bukti_data BYTEA,
      created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
    );

    CREATE TABLE IF NOT EXISTS feedback (
      id SERIAL PRIMARY KEY,
      pamong_id INT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
      lurah_id INT REFERENCES users(id),
      bulan VARCHAR(7) NOT NULL,
      catatan TEXT NOT NULL,
      laporan_harian_id INT REFERENCES laporan_harian(id) ON DELETE SET NULL,
      created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
    );
  `);

  // Seed pengaturan sistem default
  await pool.query(`
    INSERT INTO pengaturan_sistem (id)
    VALUES (1)
    ON CONFLICT (id) DO NOTHING;
  `);

  // Seed jabatan
  await pool.query(`
    INSERT INTO jabatan (kode_standar, nama_lokal, beban_kerja_minimal_bulanan)
    VALUES
      ('LURAH', 'Lurah Kalurahan', 15),
      ('KAUR_TU', 'Kaur Tata Laksana', 20),
      ('DUKUH', 'Dukuh Padukuhan', 18)
    ON CONFLICT (kode_standar) DO NOTHING;
  `);

  const jabRes = await pool.query('SELECT id, kode_standar FROM jabatan');
  const jabMap = Object.fromEntries(jabRes.rows.map((r) => [r.kode_standar, r.id]));

  const pamongHash = await bcrypt.hash('pamong123', 10);
  const lurahHash = await bcrypt.hash('lurah123', 10);

  // Seed user demo (dilengkapi NIP untuk testing fitur Lupa Password)
  await pool.query(
    `INSERT INTO users (username, password_hash, name, nip, role, jabatan_id, padukuhan, pagu_tukin, target_kegiatan)
     VALUES
       ('pamong1', $1, 'Budi Santoso', '199001012020011001', 'pamong', $3, 'Padukuhan Karsa I', 2500000, 20),
       ('pamong2', $1, 'Siti Rahayu', '199205122021012002', 'pamong', $4, 'Padukuhan Karsa II', 2300000, 18),
       ('lurah',   $2, 'H. Supriyanto', '198003152010011001', 'lurah',  $5, 'Balai Kalurahan', 3500000, 15)
     ON CONFLICT (username) DO NOTHING;`,
    [pamongHash, lurahHash, jabMap.KAUR_TU, jabMap.DUKUH, jabMap.LURAH]
  );

  // Seed data contoh agar Dashboard, Riwayat, Kegiatan, dan Kinerja langsung berisi saat pertama login
  // Sengaja memakai tanggal kemarin (-1 hari) agar presensi hari ini masih kosong & bisa dites langsung
  const { count } = (await pool.query('SELECT COUNT(*)::int AS count FROM presensi')).rows[0];
  if (count === 0) {
    const userRes = await pool.query('SELECT id, username FROM users');
    const userMap = Object.fromEntries(userRes.rows.map((u) => [u.username, u.id]));
    const yesterday = getWibDateParts(-1);
    const twoDaysAgo = getWibDateParts(-2);

    if (userMap.pamong1) {
      await pool.query(
        `INSERT INTO presensi (user_id, date, time, type, jarak_meter, is_in_radius, is_terlambat, bukti_type, keterangan)
         VALUES
           ($1, $2, '07:22:00', 'datang', 18, true, false, 'selfie', 'Pelayanan administrasi surat warga'),
           ($1, $2, '15:50:00', 'pulang', 20, true, false, 'selfie', 'Selesai rekap buku register'),
           ($1, $3, '07:35:00', 'datang', 25, true, false, 'selfie', 'Koordinasi penyaluran bantuan')`,
        [userMap.pamong1, yesterday.date, twoDaysAgo.date]
      );

      await pool.query(
        `INSERT INTO rencana_bulanan (user_id, bulan, rencana_kegiatan)
         VALUES ($1, $2, '1. Pelayanan surat kependudukan harian\n2. Verifikasi data penerima bantuan sosial\n3. Rapat koordinasi pamong mingguan')
         ON CONFLICT (user_id, bulan) DO NOTHING;`,
        [userMap.pamong1, yesterday.bulan]
      );

      const lapRes = await pool.query(
        `INSERT INTO laporan_harian (user_id, date, realisasi_kegiatan, is_luar_jam_kerja, status, verifikasi, catatan_verifikasi)
         VALUES
           ($1, $2, 'Menyelesaikan 14 berkas pengantar KTP dan KK di loket pelayanan.', false, 'terkirim', 'disetujui', 'Kinerja baik, dokumen rapi.'),
           ($1, $3, 'Pendataan ulang warga rentan di Padukuhan Karsa I.', false, 'draft', 'menunggu', NULL)
         RETURNING id`,
        [userMap.pamong1, yesterday.date, twoDaysAgo.date]
      );

      if (userMap.lurah && lapRes.rows[0]) {
        await pool.query(
          `INSERT INTO feedback (pamong_id, lurah_id, bulan, catatan, laporan_harian_id)
           VALUES ($1, $2, $3, 'Pertahankan ketepatan waktu pelayanan loket dan segera lengkapi laporan draf.', $4)`,
          [userMap.pamong1, userMap.lurah, yesterday.bulan, lapRes.rows[0].id]
        );
      }
    }
  }
}

module.exports = { pool, initDatabase, getWibDateParts };