package com.example.simonikakarsa.network

import com.google.gson.annotations.SerializedName

// --- AUTH (DP-01) ---
data class LoginRequest(
    val username: String,
    val password: String
)

data class LoginResponse(
    val message: String,
    val token: String,
    val user: UserDto
)

data class UserDto(
    val id: Int,
    val name: String,
    val role: String,
    @SerializedName("jabatan_id") val jabatanId: Int?
)

data class MessageResponse(
    val message: String
)

// --- PRESENSI (DP-04) ---
data class IzinRequest(
    val date: String,
    val keterangan: String
)

data class PulangAwalRequest(
    val keterangan: String
)

data class PresensiListResponse(
    val data: List<PresensiItem>
)

data class PresensiItem(
    val id: Int,
    val date: String,
    val time: String,
    val type: String,
    @SerializedName("jarak_meter") val jarakMeter: Int?,
    @SerializedName("is_in_radius") val isInRadius: Boolean?,
    @SerializedName("is_terlambat") val isTerlambat: Boolean,
    val keterangan: String?
)

// --- MONITORING REKAN HARI INI (DP-07) ---
data class HariIniResponse(
    val tanggal: String,
    val data: List<RekanStatusItem>
)

data class RekanStatusItem(
    @SerializedName("user_id") val userId: Int,
    val nama: String,
    val jabatan: String?,
    val padukuhan: String?,
    val status: String,
    @SerializedName("jam_presensi") val jamPresensi: String?,
    val agenda: String?,
    @SerializedName("lokasi_kegiatan") val lokasiKegiatan: String?
)

// --- REKAP BULANAN ---
data class RekapResponse(
    val bulan: String,
    @SerializedName("hari_kerja") val hariKerja: Int,
    val data: List<RekapItem>
)

data class RekapItem(
    @SerializedName("user_id") val userId: Int,
    val nama: String,
    val jabatan: String?,
    @SerializedName("hari_kerja_efektif") val hariKerjaEfektif: Int,
    @SerializedName("jumlah_hadir") val jumlahHadir: Int,
    val izin: Int,
    val terlambat: Int,
    @SerializedName("persentase_kehadiran") val persentaseKehadiran: Int
)