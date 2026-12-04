require('dotenv').config();
const express = require('express');
const cors = require('cors');
const bcrypt = require('bcryptjs');
const jwt = require('jsonwebtoken');
const multer = require('multer');
const { pool, initDatabase, getWibDateParts } = require('./db');

const app = express();
app.set('trust proxy', 1);
app.use(cors());
app.use(express.json());

const PORT = process.env.PORT || 8000;
const JWT_SECRET = process.env.JWT_SECRET || 'simonika-karsa-uas-secret-2026';

const upload = multer({
  storage: multer.memoryStorage(),
  limits: { fileSize: 5 * 1024 * 1024 }, // 5 MB
});

// ==================== HELPER FUNCTIONS ====================

function jarakMeter(lat1, lon1, lat2, lon2) {
  const R = 6371000;
  const toRad = (deg) => (deg * Math.PI) / 180;
  const dLat = toRad(lat2 - lat1);
  const dLon = toRad(lon2 - lon1);
  const a =
    Math.sin(dLat / 2) ** 2 +
    Math.cos(toRad(lat1)) * Math.cos(toRad(lat2)) * Math.sin(dLon / 2) ** 2;
  return Math.round(R * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a)));
}

function getWorkingDaysInMonth(bulan) {
  const [y, m] = bulan.split('-').map(Number);
  if (!y || !m) return 22;
  const daysInMonth = new Date(y, m, 0).getDate();
  let count = 0;
  for (let d = 1; d <= daysInMonth; d++) {
    const dow = new Date(Date.UTC(y, m - 1, d)).getUTCDay();
    if (dow !== 0 && dow !== 6) count++;
  }
  return count;
}

function toMinutes(timeStr) {
  const [h = 0, m = 0] = String(timeStr || '07:30:00').split(':').map(Number);
  return h * 60 + m;
}

function parseBool(val) {
  return val === true || val === 1 || val === '1' || val === 'true';
}

function baseUrl(req) {
  return `${req.protocol}://${req.get('host')}`;
}

async function getPengaturan() {
  const res = await pool.query('SELECT * FROM pengaturan_sistem WHERE id = 1');
  return res.rows[0];
}

// ==================== AUTH MIDDLEWARE ====================

async function authMiddleware(req, res, next) {
  const header = req.headers.authorization || '';
  const token = header.startsWith('Bearer ') ? header.slice(7).trim() : null;
  if (!token) {
    return res.status(401).json({ message: 'Unauthenticated' });
  }

  try {
    const payload = jwt.verify(token, JWT_SECRET);
    const userRes = await pool.query(
      `SELECT u.*, j.kode_standar, j.nama_lokal, j.beban_kerja_minimal_bulanan
       FROM users u
       LEFT JOIN jabatan j ON j.id = u.jabatan_id
       WHERE u.id = $1`,
      [payload.sub]
    );
    const user = userRes.rows[0];
    if (!user || user.token_version !== payload.tv) {
      return res.status(401).json({ message: 'Sesi login berakhir, silakan masuk kembali.' });
    }
    req.user = user;
    next();
  } catch {
    return res.status(401).json({ message: 'Token tidak valid atau kedaluwarsa.' });
  }
}

// ==================== HEALTH CHECK ====================

app.get('/health', (_req, res) => {
  res.json({ status: 'ok', service: 'SIMONIKA Karsa API (Node.js)' });
});

// ==================== 1. AUTH (LOGIN, LOGOUT, LUPA PASSWORD) & PROFIL ====================

app.post('/api/auth/login', async (req, res) => {
  try {
    const { username, password } = req.body || {};
    if (!username || !password) {
      return res.status(422).json({ message: 'Username dan password wajib diisi.' });
    }

    const result = await pool.query('SELECT * FROM users WHERE username = $1', [
      String(username).trim(),
    ]);
    const user = result.rows[0];
    if (!user || !(await bcrypt.compare(String(password), user.password_hash))) {
      return res.status(401).json({ message: 'Username atau password salah.' });
    }

    const token = jwt.sign(
      { sub: user.id, role: user.role, tv: user.token_version },
      JWT_SECRET,
      { expiresIn: '30d' }
    );

    res.json({
      message: 'Login berhasil',
      token,
      user: {
        id: user.id,
        name: user.name,
        role: user.role,
        jabatan_id: user.jabatan_id,
      },
    });
  } catch (err) {
    console.error(err);
    res.status(500).json({ message: 'Terjadi kesalahan server saat login.' });
  }
});

app.post('/api/auth/forgot-password', async (req, res) => {
  try {
    const { username, nip, new_password } = req.body || {};
    if (!username || !nip || !new_password) {
      return res.status(422).json({
        message: 'Username, NIP, dan password baru wajib diisi.',
      });
    }
    if (String(new_password).length < 6) {
      return res.status(422).json({
        message: 'Password baru minimal 6 karakter.',
      });
    }

    const userRes = await pool.query(
      'SELECT id FROM users WHERE username = $1 AND nip = $2',
      [String(username).trim(), String(nip).trim()]
    );
    const user = userRes.rows[0];
    if (!user) {
      return res.status(404).json({
        message: 'Username dan NIP tidak cocok dengan data pegawai.',
      });
    }

    const newHash = await bcrypt.hash(String(new_password), 10);
    await pool.query(
      'UPDATE users SET password_hash = $1, token_version = token_version + 1 WHERE id = $2',
      [newHash, user.id]
    );

    res.json({
      message: 'Password berhasil direset. Silakan masuk dengan password baru.',
    });
  } catch (err) {
    console.error(err);
    res.status(500).json({ message: 'Gagal mereset password.' });
  }
});

app.post('/api/auth/logout', authMiddleware, async (req, res) => {
  await pool.query('UPDATE users SET token_version = token_version + 1 WHERE id = $1', [
    req.user.id,
  ]);
  res.json({ message: 'Berhasil logout' });
});

app.get('/api/me', authMiddleware, (req, res) => {
  const u = req.user;
  res.json({
    id: u.id,
    username: u.username,
    name: u.name,
    nip: u.nip,
    role: u.role,
    jabatan_id: u.jabatan_id,
    padukuhan: u.padukuhan,
    pagu_tukin: Number(u.pagu_tukin),
    target_kegiatan: Number(u.target_kegiatan),
    jabatan: u.jabatan_id
      ? {
          id: u.jabatan_id,
          kode_standar: u.kode_standar,
          nama_lokal: u.nama_lokal,
          beban_kerja_minimal_bulanan: u.beban_kerja_minimal_bulanan,
        }
      : null,
  });
});

app.get('/api/pengaturan-sistem', authMiddleware, async (_req, res) => {
  const cfg = await getPengaturan();
  res.json({
    jam_masuk_senin_kamis: cfg.jam_masuk_senin_kamis,
    jam_pulang_senin_kamis: cfg.jam_pulang_senin_kamis,
    jam_masuk_jumat: cfg.jam_masuk_jumat,
    jam_pulang_jumat: cfg.jam_pulang_jumat,
    toleransi_terlambat_menit: cfg.toleransi_terlambat_menit,
    radius_meter: cfg.radius_meter,
    latitude_kantor: cfg.latitude_kantor,
    longitude_kantor: cfg.longitude_kantor,
    batas_izin_sakit_per_bulan: cfg.batas_izin_sakit_per_bulan,
    max_ukuran_file_mb: cfg.max_ukuran_file_mb,
  });
});

// Opsional untuk memudahkan ubah koordinat/radius saat demo UAS di kampus via Postman/curl
app.put('/api/pengaturan-sistem', authMiddleware, async (req, res) => {
  const cfg = await getPengaturan();
  const b = req.body || {};
  await pool.query(
    `UPDATE pengaturan_sistem SET
      latitude_kantor = $1,
      longitude_kantor = $2,
      radius_meter = $3,
      jam_masuk_senin_kamis = $4,
      jam_pulang_senin_kamis = $5
     WHERE id = 1`,
    [
      b.latitude_kantor ?? cfg.latitude_kantor,
      b.longitude_kantor ?? cfg.longitude_kantor,
      b.radius_meter ?? cfg.radius_meter,
      b.jam_masuk_senin_kamis ?? cfg.jam_masuk_senin_kamis,
      b.jam_pulang_senin_kamis ?? cfg.jam_pulang_senin_kamis,
    ]
  );
  res.json({ message: 'Pengaturan sistem berhasil diperbarui.' });
});

// ==================== 2. PRESENSI ====================

app.post('/api/presensi/datang', authMiddleware, upload.single('bukti'), async (req, res) => {
  try {
    const { type = 'datang', latitude, longitude, bukti_type, keterangan } = req.body || {};
    if (!['datang', 'tugas_luar'].includes(type)) {
      return res.status(422).json({ message: 'Tipe presensi tidak valid.' });
    }
    const lat = Number(latitude);
    const lng = Number(longitude);
    if (Number.isNaN(lat) || Number.isNaN(lng)) {
      return res.status(422).json({ message: 'Koordinat GPS tidak valid.' });
    }
    if (!req.file) {
      return res.status(422).json({ message: 'Foto selfie atau berkas bukti wajib dilampirkan.' });
    }

    const { date, time } = getWibDateParts();
    const existing = await pool.query(
      `SELECT id FROM presensi WHERE user_id = $1 AND date = $2 AND type IN ('datang', 'tugas_luar', 'izin')`,
      [req.user.id, date]
    );
    if (existing.rows.length > 0) {
      return res.status(409).json({ message: 'Presensi masuk / izin hari ini sudah tercatat.' });
    }

    const cfg = await getPengaturan();
    const jarak = jarakMeter(lat, lng, Number(cfg.latitude_kantor), Number(cfg.longitude_kantor));
    const isInRadius = jarak <= cfg.radius_meter;

    if (type === 'datang' && !isInRadius) {
      return res.status(422).json({
        message: 'Lokasi presensi diluar radius kantor yang diizinkan',
        jarak_meter: jarak,
        radius_meter: cfg.radius_meter,
      });
    }

    const dow = new Date(`${date}T12:00:00Z`).getUTCDay();
    const jamMasuk = dow === 5 ? cfg.jam_masuk_jumat : cfg.jam_masuk_senin_kamis;
    const isTerlambat =
      type === 'datang' && toMinutes(time) > toMinutes(jamMasuk) + cfg.toleransi_terlambat_menit;

    const inserted = await pool.query(
      `INSERT INTO presensi
        (user_id, date, time, type, latitude, longitude, jarak_meter, is_in_radius, is_terlambat, bukti_type, bukti_mime, bukti_data, keterangan, is_auto_generated)
       VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,$11,$12,$13,false)
       RETURNING id, date, time, type, jarak_meter, is_in_radius, is_terlambat`,
      [
        req.user.id,
        date,
        time,
        type,
        lat,
        lng,
        jarak,
        isInRadius,
        isTerlambat,
        type === 'tugas_luar' ? bukti_type || 'selfie' : 'selfie',
        req.file.mimetype,
        req.file.buffer,
        keterangan || null,
      ]
    );

    const row = inserted.rows[0];
    res.status(201).json({
      message: type === 'tugas_luar' ? 'Presensi tugas luar berhasil disimpan' : 'Presensi datang berhasil disimpan',
      data: { ...row, bukti_url: `${baseUrl(req)}/api/presensi/${row.id}/bukti` },
    });
  } catch (err) {
    console.error(err);
    res.status(500).json({ message: 'Gagal menyimpan presensi datang.' });
  }
});

app.post('/api/presensi/pulang', authMiddleware, upload.single('bukti'), async (req, res) => {
  try {
    const { latitude, longitude, keterangan } = req.body || {};
    const lat = Number(latitude);
    const lng = Number(longitude);
    if (Number.isNaN(lat) || Number.isNaN(lng)) {
      return res.status(422).json({ message: 'Koordinat GPS tidak valid.' });
    }
    if (!req.file) {
      return res.status(422).json({ message: 'Foto selfie pulang wajib dilampirkan.' });
    }

    const { date, time } = getWibDateParts();
    const hadirRes = await pool.query(
      `SELECT type FROM presensi WHERE user_id = $1 AND date = $2 AND type IN ('datang', 'tugas_luar') LIMIT 1`,
      [req.user.id, date]
    );
    if (hadirRes.rows.length === 0) {
      return res.status(422).json({ message: 'Anda belum melakukan presensi datang hari ini.' });
    }

    const sudahPulang = await pool.query(
      `SELECT id FROM presensi WHERE user_id = $1 AND date = $2 AND type = 'pulang'`,
      [req.user.id, date]
    );
    if (sudahPulang.rows.length > 0) {
      return res.status(409).json({ message: 'Presensi pulang hari ini sudah tercatat.' });
    }

    const cfg = await getPengaturan();
    const jarak = jarakMeter(lat, lng, Number(cfg.latitude_kantor), Number(cfg.longitude_kantor));
    const isInRadius = jarak <= cfg.radius_meter;

    if (hadirRes.rows[0].type === 'datang' && !isInRadius) {
      return res.status(422).json({
        message: 'Lokasi presensi pulang diluar radius kantor yang diizinkan',
        jarak_meter: jarak,
        radius_meter: cfg.radius_meter,
      });
    }

    const inserted = await pool.query(
      `INSERT INTO presensi
        (user_id, date, time, type, latitude, longitude, jarak_meter, is_in_radius, is_terlambat, bukti_type, bukti_mime, bukti_data, keterangan, is_auto_generated)
       VALUES ($1,$2,$3,'pulang',$4,$5,$6,$7,false,'selfie',$8,$9,$10,false)
       RETURNING id, date, time, type, jarak_meter, is_in_radius`,
      [req.user.id, date, time, lat, lng, jarak, isInRadius, req.file.mimetype, req.file.buffer, keterangan || null]
    );

    const row = inserted.rows[0];
    res.status(201).json({
      message: 'Presensi pulang berhasil disimpan',
      data: { ...row, bukti_url: `${baseUrl(req)}/api/presensi/${row.id}/bukti` },
    });
  } catch (err) {
    console.error(err);
    res.status(500).json({ message: 'Gagal menyimpan presensi pulang.' });
  }
});

app.post('/api/presensi/izin', authMiddleware, async (req, res) => {
  try {
    const { date, keterangan } = req.body || {};
    if (!date || !keterangan) {
      return res.status(422).json({ message: 'Tanggal (YYYY-MM-DD) dan alasan izin wajib diisi.' });
    }
    const existing = await pool.query(
      `SELECT id FROM presensi WHERE user_id = $1 AND date = $2 AND type IN ('datang', 'tugas_luar', 'izin')`,
      [req.user.id, String(date).trim()]
    );
    if (existing.rows.length > 0) {
      return res.status(409).json({ message: 'Presensi atau izin pada tanggal tersebut sudah tercatat.' });
    }

    const { time } = getWibDateParts();
    await pool.query(
      `INSERT INTO presensi (user_id, date, time, type, is_terlambat, keterangan, is_auto_generated)
       VALUES ($1, $2, $3, 'izin', false, $4, false)`,
      [req.user.id, String(date).trim(), time, String(keterangan).trim()]
    );

    res.status(201).json({ message: 'Pengajuan izin berhasil dicatat' });
  } catch (err) {
    console.error(err);
    res.status(500).json({ message: 'Gagal mengajukan izin.' });
  }
});

app.post('/api/presensi/pulang-awal', authMiddleware, async (req, res) => {
  try {
    const { keterangan } = req.body || {};
    if (!keterangan) {
      return res.status(422).json({ message: 'Alasan pulang awal wajib diisi.' });
    }

    const { date, time } = getWibDateParts();
    const hadir = await pool.query(
      `SELECT id FROM presensi WHERE user_id = $1 AND date = $2 AND type IN ('datang', 'tugas_luar')`,
      [req.user.id, date]
    );
    if (hadir.rows.length === 0) {
      return res.status(422).json({ message: 'Anda belum melakukan presensi datang hari ini.' });
    }

    const sudahPulang = await pool.query(
      `SELECT id FROM presensi WHERE user_id = $1 AND date = $2 AND type = 'pulang'`,
      [req.user.id, date]
    );
    if (sudahPulang.rows.length > 0) {
      return res.status(409).json({ message: 'Presensi pulang hari ini sudah tercatat.' });
    }

    await pool.query(
      `INSERT INTO presensi (user_id, date, time, type, is_terlambat, bukti_type, keterangan, is_auto_generated)
       VALUES ($1, $2, $3, 'pulang', false, NULL, $4, false)`,
      [req.user.id, date, time, String(keterangan).trim()]
    );

    res.status(201).json({ message: 'Pulang awal berhasil dicatat' });
  } catch (err) {
    console.error(err);
    res.status(500).json({ message: 'Gagal mencatat pulang awal.' });
  }
});

app.get('/api/presensi/hari-ini', authMiddleware, async (_req, res) => {
  const { date } = getWibDateParts();
  const usersRes = await pool.query(
    `SELECT u.id, u.name, u.padukuhan, j.nama_lokal AS jabatan
     FROM users u
     LEFT JOIN jabatan j ON j.id = u.jabatan_id
     ORDER BY u.id ASC`
  );
  const presRes = await pool.query(
    `SELECT user_id, type, time, keterangan
     FROM presensi
     WHERE date = $1 AND type IN ('datang', 'tugas_luar', 'izin')`,
    [date]
  );
  const map = Object.fromEntries(presRes.rows.map((p) => [p.user_id, p]));

  const data = usersRes.rows.map((u) => {
    const p = map[u.id];
    let status = 'Belum Presensi';
    if (p?.type === 'datang') status = 'Hadir Kantor';
    else if (p?.type === 'tugas_luar') status = 'Tugas Luar';
    else if (p?.type === 'izin') status = 'Izin';

    return {
      user_id: u.id,
      nama: u.name,
      jabatan: u.jabatan,
      padukuhan: u.padukuhan,
      status,
      jam_presensi: p?.time || null,
      agenda: p?.keterangan || null,
      lokasi_kegiatan: p?.type === 'tugas_luar' ? p.keterangan : null,
    };
  });

  res.json({ tanggal: date, data });
});

app.get('/api/presensi', authMiddleware, async (req, res) => {
  const bulan = req.query.bulan || getWibDateParts().bulan;
  const rows = (
    await pool.query(
      `SELECT id, date, time, type, jarak_meter, is_in_radius, is_terlambat, keterangan, is_auto_generated, (bukti_data IS NOT NULL) AS has_bukti
       FROM presensi
       WHERE user_id = $1 AND date LIKE $2
       ORDER BY date DESC, time DESC`,
      [req.user.id, `${bulan}%`]
    )
  ).rows;

  const data = rows.map((r) => ({
    id: r.id,
    date: r.date,
    time: r.time,
    type: r.type,
    jarak_meter: r.jarak_meter,
    is_in_radius: r.is_in_radius,
    is_terlambat: r.is_terlambat,
    keterangan: r.keterangan,
    is_auto_generated: r.is_auto_generated,
    bukti_url: r.has_bukti ? `${baseUrl(req)}/api/presensi/${r.id}/bukti` : null,
  }));

  res.json({ data });
});

app.get('/api/presensi/:id/bukti', authMiddleware, async (req, res) => {
  const r = (
    await pool.query('SELECT bukti_mime, bukti_data FROM presensi WHERE id = $1', [req.params.id])
  ).rows[0];
  if (!r || !r.bukti_data) return res.status(404).json({ message: 'Bukti tidak ditemukan.' });
  res.setHeader('Content-Type', r.bukti_mime || 'image/jpeg');
  res.send(r.bukti_data);
});

app.get('/api/presensi/rekap', authMiddleware, async (req, res) => {
  const bulan = req.query.bulan || getWibDateParts().bulan;
  const hariKerja = getWorkingDaysInMonth(bulan);

  const presRows = (
    await pool.query(
      `SELECT type, is_terlambat, is_auto_generated, bukti_type
       FROM presensi
       WHERE user_id = $1 AND date LIKE $2`,
      [req.user.id, `${bulan}%`]
    )
  ).rows;

  const hadirKantor = presRows.filter((p) => p.type === 'datang').length;
  const tugasLuar = presRows.filter((p) => p.type === 'tugas_luar').length;
  const izin = presRows.filter((p) => p.type === 'izin').length;
  const terlambat = presRows.filter((p) => p.is_terlambat).length;
  const pulangAwal = presRows.filter(
    (p) => p.type === 'pulang' && !p.is_auto_generated && !p.bukti_type
  ).length;
  const jumlahHadir = hadirKantor + tugasLuar;
  const persentaseKehadiran = Math.min(100, Math.round((jumlahHadir / hariKerja) * 100));

  res.json({
    bulan,
    hari_kerja: hariKerja,
    data: [
      {
        user_id: req.user.id,
        nama: req.user.name,
        jabatan: req.user.nama_lokal || null,
        hari_kerja_efektif: hariKerja,
        jumlah_hadir: jumlahHadir,
        izin,
        terlambat,
        persentase_kehadiran: persentaseKehadiran,
        hadir_kantor: hadirKantor,
        tugas_luar: tugasLuar,
        pulang_awal: pulangAwal,
      },
    ],
  });
});

// ==================== 3. KEGIATAN (RENCANA BULANAN & LAPORAN HARIAN) ====================

app.get('/api/rencana-bulanan', authMiddleware, async (req, res) => {
  const bulan = req.query.bulan || getWibDateParts().bulan;
  const row = (
    await pool.query(
      'SELECT rencana_kegiatan FROM rencana_bulanan WHERE user_id = $1 AND bulan = $2',
      [req.user.id, bulan]
    )
  ).rows[0];

  res.json({
    user_id: req.user.id,
    bulan,
    rencana_kegiatan: row?.rencana_kegiatan || null,
  });
});

async function upsertRencana(req, res) {
  const { bulan, rencana_kegiatan } = req.body || {};
  if (!bulan || !rencana_kegiatan) {
    return res.status(422).json({ message: 'Bulan dan rencana kegiatan wajib diisi.' });
  }
  await pool.query(
    `INSERT INTO rencana_bulanan (user_id, bulan, rencana_kegiatan)
     VALUES ($1, $2, $3)
     ON CONFLICT (user_id, bulan)
     DO UPDATE SET rencana_kegiatan = EXCLUDED.rencana_kegiatan`,
    [req.user.id, String(bulan).trim(), String(rencana_kegiatan).trim()]
  );
  res.json({ message: 'Rencana bulanan berhasil disimpan' });
}

app.post('/api/rencana-bulanan', authMiddleware, upsertRencana);
app.put('/api/rencana-bulanan', authMiddleware, upsertRencana);

app.get('/api/laporan-harian', authMiddleware, async (req, res) => {
  const bulan = req.query.bulan || getWibDateParts().bulan;
  const rows = (
    await pool.query(
      `SELECT l.id, l.user_id, u.name AS nama, l.date, l.realisasi_kegiatan, l.is_luar_jam_kerja,
              l.status, l.verifikasi, l.catatan_verifikasi, l.created_at, (l.bukti_data IS NOT NULL) AS has_bukti
       FROM laporan_harian l
       JOIN users u ON u.id = l.user_id
       WHERE l.user_id = $1 AND l.date LIKE $2
       ORDER BY l.date DESC, l.id DESC`,
      [req.user.id, `${bulan}%`]
    )
  ).rows;

  const data = rows.map((r) => ({
    id: r.id,
    user_id: r.user_id,
    nama: r.nama,
    date: r.date,
    realisasi_kegiatan: r.realisasi_kegiatan,
    is_luar_jam_kerja: r.is_luar_jam_kerja,
    status: r.status,
    verifikasi: r.verifikasi,
    catatan_verifikasi: r.catatan_verifikasi,
    bukti_url: r.has_bukti ? `${baseUrl(req)}/api/laporan-harian/${r.id}/bukti` : null,
    created_at: r.created_at,
  }));

  res.json({ data });
});

app.post('/api/laporan-harian', authMiddleware, upload.single('bukti'), async (req, res) => {
  try {
    const { date, realisasi_kegiatan, is_luar_jam_kerja, status = 'terkirim' } = req.body || {};
    if (!date || !realisasi_kegiatan) {
      return res.status(422).json({ message: 'Tanggal dan realisasi kegiatan wajib diisi.' });
    }
    if (!['draft', 'terkirim'].includes(status)) {
      return res.status(422).json({ message: 'Status laporan harus draft atau terkirim.' });
    }
    if (status === 'terkirim' && !req.file) {
      return res.status(422).json({ message: 'Bukti kegiatan wajib dilampirkan untuk mengirim laporan.' });
    }

    await pool.query(
      `INSERT INTO laporan_harian
        (user_id, date, realisasi_kegiatan, is_luar_jam_kerja, status, verifikasi, bukti_mime, bukti_data)
       VALUES ($1, $2, $3, $4, $5, 'menunggu', $6, $7)`,
      [
        req.user.id,
        String(date).trim(),
        String(realisasi_kegiatan).trim(),
        parseBool(is_luar_jam_kerja),
        status,
        req.file?.mimetype || null,
        req.file?.buffer || null,
      ]
    );

    res.status(201).json({
      message: status === 'draft' ? 'Draf laporan berhasil disimpan' : 'Laporan kegiatan berhasil dikirim',
    });
  } catch (err) {
    console.error(err);
    res.status(500).json({ message: 'Gagal menyimpan laporan harian.' });
  }
});

app.put('/api/laporan-harian/:id', authMiddleware, async (req, res) => {
  const { realisasi_kegiatan, is_luar_jam_kerja } = req.body || {};
  if (!realisasi_kegiatan) {
    return res.status(422).json({ message: 'Realisasi kegiatan wajib diisi.' });
  }
  const updated = await pool.query(
    `UPDATE laporan_harian
     SET realisasi_kegiatan = $1, is_luar_jam_kerja = $2
     WHERE id = $3 AND user_id = $4
     RETURNING id`,
    [String(realisasi_kegiatan).trim(), parseBool(is_luar_jam_kerja), req.params.id, req.user.id]
  );
  if (updated.rows.length === 0) {
    return res.status(404).json({ message: 'Laporan tidak ditemukan.' });
  }
  res.json({ message: 'Laporan berhasil diperbarui' });
});

app.post('/api/laporan-harian/:id/kirim', authMiddleware, upload.single('bukti'), async (req, res) => {
  const existing = (
    await pool.query(
      'SELECT id, (bukti_data IS NOT NULL) AS has_bukti FROM laporan_harian WHERE id = $1 AND user_id = $2',
      [req.params.id, req.user.id]
    )
  ).rows[0];

  if (!existing) return res.status(404).json({ message: 'Draft laporan tidak ditemukan.' });
  if (!existing.has_bukti && !req.file) {
    return res.status(422).json({ message: 'Lampirkan bukti terlebih dahulu sebelum mengirim draft.' });
  }

  if (req.file) {
    await pool.query(
      `UPDATE laporan_harian SET status = 'terkirim', bukti_mime = $1, bukti_data = $2 WHERE id = $3`,
      [req.file.mimetype, req.file.buffer, existing.id]
    );
  } else {
    await pool.query(`UPDATE laporan_harian SET status = 'terkirim' WHERE id = $1`, [existing.id]);
  }

  res.json({ message: 'Draft laporan berhasil dikirim' });
});

app.delete('/api/laporan-harian/:id', authMiddleware, async (req, res) => {
  const del = await pool.query(
    'DELETE FROM laporan_harian WHERE id = $1 AND user_id = $2 RETURNING id',
    [req.params.id, req.user.id]
  );
  if (del.rows.length === 0) {
    return res.status(404).json({ message: 'Laporan tidak ditemukan.' });
  }
  res.json({ message: 'Laporan berhasil dihapus' });
});

app.get('/api/laporan-harian/:id/bukti', authMiddleware, async (req, res) => {
  const r = (
    await pool.query('SELECT bukti_mime, bukti_data FROM laporan_harian WHERE id = $1', [
      req.params.id,
    ])
  ).rows[0];
  if (!r || !r.bukti_data) return res.status(404).json({ message: 'Bukti tidak ditemukan.' });
  res.setHeader('Content-Type', r.bukti_mime || 'image/jpeg');
  res.send(r.bukti_data);
});

// ==================== 4. KINERJA (TUKIN) & FEEDBACK ====================

app.get('/api/tukin', authMiddleware, async (req, res) => {
  const bulan = req.query.bulan || getWibDateParts().bulan;
  const hariKerja = getWorkingDaysInMonth(bulan);
  const cfg = await getPengaturan();

  const presRows = (
    await pool.query(
      `SELECT type FROM presensi WHERE user_id = $1 AND date LIKE $2`,
      [req.user.id, `${bulan}%`]
    )
  ).rows;

  const lapCount = (
    await pool.query(
      `SELECT COUNT(*)::int AS cnt FROM laporan_harian
       WHERE user_id = $1 AND date LIKE $2 AND status = 'terkirim'`,
      [req.user.id, `${bulan}%`]
    )
  ).rows[0].cnt;

  const jumlahHadir = presRows.filter((p) => p.type === 'datang' || p.type === 'tugas_luar').length;
  const jumlahIzin = presRows.filter((p) => p.type === 'izin').length;
  const jumlahIzinDiakui = Math.min(jumlahIzin, cfg.batas_izin_sakit_per_bulan);

  const persentasePresensi = Number(
    Math.min(100, ((jumlahHadir + jumlahIzinDiakui) / hariKerja) * 100).toFixed(2)
  );
  const targetKegiatan = Number(req.user.target_kegiatan || 20);
  const persentaseKinerja = Number(
    Math.min(100, (lapCount / Math.max(1, targetKegiatan)) * 100).toFixed(2)
  );
  const skorAkhir = Number((persentasePresensi * 0.4 + persentaseKinerja * 0.6).toFixed(2));

  let persentaseTukin = 50;
  if (skorAkhir >= 85) persentaseTukin = 100;
  else if (skorAkhir >= 70) persentaseTukin = 80;
  else if (skorAkhir >= 55) persentaseTukin = 65;

  const paguTukin = Number(req.user.pagu_tukin || 2500000);
  const nominalTukin = Math.round((paguTukin * persentaseTukin) / 100);

  res.json({
    bulan,
    status: 'estimasi',
    data: [
      {
        user_id: req.user.id,
        nama: req.user.name,
        role: req.user.role,
        jabatan: req.user.nama_lokal || null,
        padukuhan: req.user.padukuhan,
        hari_kerja: hariKerja,
        jumlah_hadir: jumlahHadir,
        jumlah_izin_diakui: jumlahIzinDiakui,
        persentase_presensi: persentasePresensi,
        target_kegiatan: targetKegiatan,
        realisasi_kegiatan: lapCount,
        persentase_kinerja: persentaseKinerja,
        skor_akhir: skorAkhir,
        persentase_tukin: persentaseTukin,
        pagu_tukin: paguTukin,
        nominal_tukin: nominalTukin,
      },
    ],
  });
});

app.get('/api/feedback', authMiddleware, async (req, res) => {
  const bulan = req.query.bulan || getWibDateParts().bulan;
  const rows = (
    await pool.query(
      `SELECT f.id, f.pamong_id, l.name AS nama_lurah, f.bulan, f.catatan,
              f.laporan_harian_id, lh.realisasi_kegiatan AS ringkasan_laporan, f.created_at
       FROM feedback f
       LEFT JOIN users l ON l.id = f.lurah_id
       LEFT JOIN laporan_harian lh ON lh.id = f.laporan_harian_id
       WHERE f.pamong_id = $1 AND f.bulan = $2
       ORDER BY f.created_at DESC`,
      [req.user.id, bulan]
    )
  ).rows;

  res.json({
    bulan,
    jumlah_bulan_ini: rows.length,
    data: rows,
  });
});

// ==================== MULTER ERROR HANDLER ====================

app.use((err, _req, res, _next) => {
  if (err && err.code === 'LIMIT_FILE_SIZE') {
    return res.status(422).json({ message: 'Ukuran berkas melebihi batas maksimal 5 MB.' });
  }
  console.error(err);
  res.status(500).json({ message: 'Terjadi kesalahan pada server.' });
});

// ==================== START SERVER ====================

initDatabase()
  .then(() => {
    app.listen(PORT, '0.0.0.0', () => {
      console.log(`SIMONIKA Karsa API running on port ${PORT}`);
    });
  })
  .catch((err) => {
    console.error('Gagal menginisialisasi database:', err);
    process.exit(1);
  });