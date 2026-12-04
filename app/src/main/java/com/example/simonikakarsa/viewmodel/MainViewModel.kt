package com.example.simonikakarsa.viewmodel

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.simonikakarsa.data.LocalDatabaseHelper
import com.example.simonikakarsa.data.SessionManager
import com.example.simonikakarsa.network.*
import com.example.simonikakarsa.utils.FileUtils
import com.example.simonikakarsa.utils.GeoUtils
import com.example.simonikakarsa.utils.GeoValidationResult
import com.example.simonikakarsa.utils.toTextBody
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import retrofit2.Response
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class MainUiState(
    val isLoggedIn: Boolean = false,
    val userName: String = "",
    val userRole: String = "",
    val profile: UserProfileResponse? = null,
    val pengaturanSistem: PengaturanSistemResponse? = null,
    val isLoading: Boolean = false,
    val feedbackMessage: String? = null,
    val isError: Boolean = false,

    // Draft agenda & validasi radius geofence
    val draftAgenda: String = "",
    val lastGeoCheck: GeoValidationResult? = null,

    // Status presensi hari ini (untuk Dashboard & tombol Datang/Pulang)
    val presensiDatangHariIni: PresensiItem? = null,
    val presensiPulangHariIni: PresensiItem? = null,
    val presensiIzinHariIni: PresensiItem? = null,

    // Rekan Hari Ini
    val tanggalHariIni: String = "",
    val rekanList: List<RekanStatusItem> = emptyList(),

    // Riwayat & Rekap Presensi (+ Cache Offline SQLite)
    val selectedBulan: String = SimpleDateFormat("yyyy-MM", Locale.US).format(Date()),
    val riwayatList: List<PresensiItem> = emptyList(),
    val rekapItem: RekapItem? = null,
    val isOfflineCache: Boolean = false,

    // Modul Kegiatan & Agenda
    val rencanaBulanan: String? = null,
    val laporanList: List<LaporanHarianItem> = emptyList(),

    // Modul Kinerja (3 Bulan) & Feedback Lurah
    val tukinBulanIni: TukinItem? = null,
    val statusTukin: String = "",
    val riwayatKinerja3Bulan: List<KinerjaBulananSummary> = emptyList(),
    val feedbackList: List<FeedbackItem> = emptyList()
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val sessionManager = SessionManager(appContext)
    private val localDb = LocalDatabaseHelper(appContext)
    private val api = ApiClient.getService(appContext)

    var uiState by mutableStateOf(
        MainUiState(
            isLoggedIn = sessionManager.isLoggedIn(),
            userName = sessionManager.getUserName(),
            userRole = sessionManager.getUserRole(),
            draftAgenda = sessionManager.getDraftAgenda()
        )
    )
        private set

    init {
        if (uiState.isLoggedIn) {
            refreshAllData()
        }
    }

    fun clearMessage() {
        uiState = uiState.copy(feedbackMessage = null)
    }

    fun updateDraftAgenda(text: String) {
        sessionManager.saveDraftAgenda(text)
        uiState = uiState.copy(draftAgenda = text)
    }

    fun updateSelectedBulan(bulan: String) {
        uiState = uiState.copy(selectedBulan = bulan)
    }

    fun cekRadiusKantor(lat: Double, lng: Double): GeoValidationResult {
        val cfg = uiState.pengaturanSistem
        val officeLat = cfg?.latitudeKantor?.toDoubleOrNull() ?: GeoUtils.OFFICE_LAT
        val officeLng = cfg?.longitudeKantor?.toDoubleOrNull() ?: GeoUtils.OFFICE_LNG
        val radius = cfg?.radiusMeter ?: GeoUtils.MAX_RADIUS_METER
        val hasil = GeoUtils.validasiRadiusKantor(lat, lng, officeLat, officeLng, radius)
        uiState = uiState.copy(lastGeoCheck = hasil)
        return hasil
    }

    // ==================== ERROR HANDLING TERPUSAT ====================

    private fun setStatus(message: String, isError: Boolean = false) {
        uiState = uiState.copy(isLoading = false, feedbackMessage = message, isError = isError)
    }

    private fun handleErrorResponse(response: Response<*>): String {
        if (response.code() == 401 && uiState.isLoggedIn) {
            viewModelScope.launch {
                withContext(Dispatchers.IO) { localDb.clearCache() }
                sessionManager.clearSession()
                uiState = MainUiState(
                    isLoggedIn = false,
                    feedbackMessage = "Sesi login berakhir, silakan masuk kembali.",
                    isError = true
                )
            }
            return "Sesi login berakhir, silakan masuk kembali."
        }

        val raw = try {
            response.errorBody()?.string()
        } catch (_: Exception) {
            null
        }

        if (!raw.isNullOrBlank()) {
            try {
                val json = JSONObject(raw)
                val msg = json.optString("message", "")

                if (json.has("jarak_meter") && json.has("radius_meter")) {
                    val jarak = json.optInt("jarak_meter")
                    val radius = json.optInt("radius_meter")
                    return "$msg (Jarak: $jarak m, Maks: $radius m)"
                }

                val errorsObj = json.optJSONObject("errors")
                if (errorsObj != null) {
                    val keys = errorsObj.keys()
                    if (keys.hasNext()) {
                        val firstArray = errorsObj.optJSONArray(keys.next())
                        val firstErr = firstArray?.optString(0)
                        if (!firstErr.isNullOrBlank()) return firstErr
                    }
                }

                if (msg.isNotBlank()) return msg
            } catch (_: Exception) {
            }
        }

        return when (response.code()) {
            401 -> "Username atau password salah."
            403 -> "Anda tidak memiliki akses untuk fitur ini."
            404 -> "Data atau endpoint tidak ditemukan."
            409 -> "Data sudah tercatat sebelumnya."
            422 -> "Data yang dikirim tidak valid."
            in 500..599 -> "Server sedang bermasalah (HTTP ${response.code()}). Coba lagi nanti."
            else -> "Permintaan gagal (HTTP ${response.code()})."
        }
    }

    private fun handleException(prefix: String, e: Exception): String {
        return when (e) {
            is SocketTimeoutException -> "$prefix: Koneksi timeout. Pastikan server menyala."
            is ConnectException, is UnknownHostException -> "$prefix: Tidak dapat terhubung ke server."
            is IOException -> "$prefix: Gangguan jaringan (${e.localizedMessage ?: "offline"})."
            else -> "$prefix: ${e.localizedMessage ?: "Terjadi kesalahan tidak terduga."}"
        }
    }

    // ==================== 1. AUTH, PROFIL & KONFIGURASI ====================

    fun login(username: String, password: String) {
        if (username.isBlank() || password.isBlank()) {
            setStatus("Username dan password wajib diisi.", isError = true)
            return
        }
        viewModelScope.launch {
            uiState = uiState.copy(isLoading = true, feedbackMessage = null)
            try {
                val response = api.login(LoginRequest(username.trim(), password))
                if (response.isSuccessful && response.body() != null) {
                    val body = response.body()!!
                    sessionManager.saveSession(
                        token = body.token,
                        userId = body.user.id,
                        name = body.user.name,
                        role = body.user.role,
                        jabatanId = body.user.jabatanId
                    )
                    uiState = uiState.copy(
                        isLoggedIn = true,
                        userName = body.user.name,
                        userRole = body.user.role,
                        isLoading = false,
                        feedbackMessage = body.message,
                        isError = false
                    )
                    refreshAllData()
                } else {
                    setStatus(handleErrorResponse(response), isError = true)
                }
            } catch (e: Exception) {
                setStatus(handleException("Gagal login", e), isError = true)
            }
        }
    }

    fun forgotPassword(
        username: String,
        nip: String,
        newPassword: String,
        onSuccess: () -> Unit = {}
    ) {
        if (username.isBlank() || nip.isBlank() || newPassword.isBlank()) {
            setStatus("Username, NIP, dan password baru wajib diisi.", isError = true)
            return
        }
        if (newPassword.length < 6) {
            setStatus("Password baru minimal 6 karakter.", isError = true)
            return
        }
        viewModelScope.launch {
            uiState = uiState.copy(isLoading = true, feedbackMessage = null)
            try {
                val response = api.forgotPassword(
                    ForgotPasswordRequest(username.trim(), nip.trim(), newPassword)
                )
                if (response.isSuccessful) {
                    setStatus(
                        response.body()?.message ?: "Password berhasil direset. Silakan login kembali.",
                        isError = false
                    )
                    onSuccess()
                } else {
                    setStatus(handleErrorResponse(response), isError = true)
                }
            } catch (e: Exception) {
                setStatus(handleException("Gagal mereset password", e), isError = true)
            }
        }
    }

    fun logout() {
        viewModelScope.launch {
            uiState = uiState.copy(isLoading = true)
            try {
                api.logout()
            } catch (_: Exception) {
            }
            withContext(Dispatchers.IO) { localDb.clearCache() }
            sessionManager.clearSession()
            uiState = MainUiState(
                isLoggedIn = false,
                feedbackMessage = "Berhasil logout",
                isError = false
            )
        }
    }

    fun loadProfile() {
        viewModelScope.launch {
            try {
                val res = api.getProfile()
                if (res.isSuccessful && res.body() != null) {
                    val prof = res.body()!!
                    uiState = uiState.copy(
                        profile = prof,
                        userName = prof.name,
                        userRole = prof.role
                    )
                } else if (res.code() == 401) {
                    handleErrorResponse(res)
                }
            } catch (_: Exception) {
            }
        }
    }

    fun loadPengaturanSistem() {
        viewModelScope.launch {
            try {
                val res = api.getPengaturanSistem()
                if (res.isSuccessful && res.body() != null) {
                    uiState = uiState.copy(pengaturanSistem = res.body())
                }
            } catch (_: Exception) {
            }
        }
    }

    // ==================== 2. PRESENSI ====================

    fun submitPresensiDatang(
        type: String,
        latitude: Double?,
        longitude: Double?,
        buktiType: String?,
        keterangan: String,
        buktiUri: Uri?
    ) {
        if (latitude == null || longitude == null) {
            setStatus("Koordinat GPS belum didapatkan. Tekan 'Ambil Lokasi GPS' dulu.", isError = true)
            return
        }
        if (type == "datang") {
            val geo = cekRadiusKantor(latitude, longitude)
            if (!geo.isInRadius) {
                setStatus(
                    "Posisi di luar radius kantor (Jarak: ${geo.jarakMeter} m, Maks: ${geo.radiusMeter} m).",
                    isError = true
                )
                return
            }
        }
        if (buktiUri == null) {
            setStatus("Foto selfie atau berkas bukti wajib dilampirkan.", isError = true)
            return
        }

        viewModelScope.launch {
            uiState = uiState.copy(isLoading = true, feedbackMessage = null)
            val partResult = withContext(Dispatchers.IO) {
                FileUtils.uriToMultipartPart(appContext, buktiUri, "bukti")
            }
            val buktiPart = partResult.getOrElse { err ->
                setStatus(err.message ?: "Gagal memproses berkas bukti.", isError = true)
                return@launch
            }

            try {
                val response = api.presensiDatang(
                    type = type.toTextBody(),
                    latitude = latitude.toString().toTextBody(),
                    longitude = longitude.toString().toTextBody(),
                    buktiType = if (type == "tugas_luar") (buktiType ?: "selfie").toTextBody() else null,
                    keterangan = keterangan.trim().takeIf { it.isNotEmpty() }?.toTextBody(),
                    bukti = buktiPart
                )

                if (response.isSuccessful) {
                    sessionManager.saveDraftAgenda("")
                    uiState = uiState.copy(draftAgenda = "")
                    setStatus(response.body()?.message ?: "Presensi berhasil disimpan", isError = false)
                    refreshAllData()
                } else {
                    setStatus(handleErrorResponse(response), isError = true)
                }
            } catch (e: Exception) {
                setStatus(handleException("Gagal mengirim presensi", e), isError = true)
            }
        }
    }

    fun submitPresensiPulang(
        latitude: Double?,
        longitude: Double?,
        keterangan: String = "",
        buktiUri: Uri?
    ) {
        if (latitude == null || longitude == null) {
            setStatus("Koordinat GPS belum didapatkan. Tekan 'Ambil Lokasi GPS' dulu.", isError = true)
            return
        }
        if (uiState.presensiDatangHariIni?.type != "tugas_luar") {
            val geo = cekRadiusKantor(latitude, longitude)
            if (!geo.isInRadius) {
                setStatus(
                    "Posisi presensi pulang di luar radius kantor (Jarak: ${geo.jarakMeter} m, Maks: ${geo.radiusMeter} m).",
                    isError = true
                )
                return
            }
        }
        if (buktiUri == null) {
            setStatus("Foto selfie pulang wajib dilampirkan.", isError = true)
            return
        }

        viewModelScope.launch {
            uiState = uiState.copy(isLoading = true, feedbackMessage = null)
            val partResult = withContext(Dispatchers.IO) {
                FileUtils.uriToMultipartPart(appContext, buktiUri, "bukti")
            }
            val buktiPart = partResult.getOrElse { err ->
                setStatus(err.message ?: "Gagal memproses foto selfie pulang.", isError = true)
                return@launch
            }

            try {
                val response = api.presensiPulang(
                    latitude = latitude.toString().toTextBody(),
                    longitude = longitude.toString().toTextBody(),
                    keterangan = keterangan.trim().takeIf { it.isNotEmpty() }?.toTextBody(),
                    bukti = buktiPart
                )

                if (response.isSuccessful) {
                    setStatus(response.body()?.message ?: "Presensi pulang berhasil disimpan", isError = false)
                    refreshAllData()
                } else {
                    setStatus(handleErrorResponse(response), isError = true)
                }
            } catch (e: Exception) {
                setStatus(handleException("Gagal mengirim presensi pulang", e), isError = true)
            }
        }
    }

    fun submitIzin(date: String, keterangan: String) {
        if (date.isBlank() || keterangan.isBlank()) {
            setStatus("Tanggal (YYYY-MM-DD) dan alasan izin wajib diisi.", isError = true)
            return
        }
        viewModelScope.launch {
            uiState = uiState.copy(isLoading = true, feedbackMessage = null)
            try {
                val response = api.ajukanIzin(IzinRequest(date.trim(), keterangan.trim()))
                if (response.isSuccessful) {
                    setStatus(response.body()?.message ?: "Izin berhasil diajukan", isError = false)
                    refreshAllData()
                } else {
                    setStatus(handleErrorResponse(response), isError = true)
                }
            } catch (e: Exception) {
                setStatus(handleException("Gagal mengajukan izin", e), isError = true)
            }
        }
    }

    fun submitPulangAwal(keterangan: String) {
        if (keterangan.isBlank()) {
            setStatus("Alasan pulang awal wajib diisi.", isError = true)
            return
        }
        viewModelScope.launch {
            uiState = uiState.copy(isLoading = true, feedbackMessage = null)
            try {
                val response = api.pulangAwal(PulangAwalRequest(keterangan.trim()))
                if (response.isSuccessful) {
                    setStatus(response.body()?.message ?: "Pulang awal berhasil dicatat", isError = false)
                    refreshAllData()
                } else {
                    setStatus(handleErrorResponse(response), isError = true)
                }
            } catch (e: Exception) {
                setStatus(handleException("Gagal mencatat pulang awal", e), isError = true)
            }
        }
    }

    // ==================== 3. REKAN & RIWAYAT (+ SQLITE FALLBACK) ====================

    fun refreshAllData() {
        val bulan = uiState.selectedBulan
        loadProfile()
        loadPengaturanSistem()
        loadRekanHariIni()
        loadRiwayatDanRekap(bulan)
        loadRencanaBulanan(bulan)
        loadLaporanHarian(bulan)
        loadKinerjaDanFeedback(bulan)
    }

    fun loadRekanHariIni() {
        viewModelScope.launch {
            try {
                val response = api.getPresensiHariIni()
                if (response.isSuccessful && response.body() != null) {
                    val body = response.body()!!
                    uiState = uiState.copy(
                        tanggalHariIni = body.tanggal,
                        rekanList = body.data
                    )
                } else if (response.code() == 401 || response.code() == 403) {
                    setStatus(handleErrorResponse(response), isError = true)
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun extractTodayStatus(items: List<PresensiItem>): Triple<PresensiItem?, PresensiItem?, PresensiItem?> {
        val todayStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val todayItems = items.filter { it.date == todayStr }
        val datang = todayItems.firstOrNull { it.type == "datang" || it.type == "tugas_luar" }
        val pulang = todayItems.firstOrNull { it.type == "pulang" }
        val izin = todayItems.firstOrNull { it.type == "izin" }
        return Triple(datang, pulang, izin)
    }

    fun loadRiwayatDanRekap(bulan: String = uiState.selectedBulan) {
        viewModelScope.launch {
            uiState = uiState.copy(isLoading = true, selectedBulan = bulan)
            val currentMonth = SimpleDateFormat("yyyy-MM", Locale.US).format(Date())
            val isCurrentMonth = bulan == currentMonth

            try {
                val riwayatRes = api.getRiwayatPresensi(bulan)
                val rekapRes = api.getRekapPresensi(bulan)

                if (riwayatRes.isSuccessful && riwayatRes.body() != null) {
                    val items = riwayatRes.body()!!.data
                    withContext(Dispatchers.IO) {
                        localDb.simpanCachePresensi(items)
                    }
                    val myId = sessionManager.getUserId()
                    val rekapData = if (rekapRes.isSuccessful) {
                        val list = rekapRes.body()?.data.orEmpty()
                        list.firstOrNull { it.userId == myId } ?: list.firstOrNull()
                    } else null

                    val (datangToday, pulangToday, izinToday) = if (isCurrentMonth) {
                        extractTodayStatus(items)
                    } else {
                        Triple(
                            uiState.presensiDatangHariIni,
                            uiState.presensiPulangHariIni,
                            uiState.presensiIzinHariIni
                        )
                    }

                    uiState = uiState.copy(
                        riwayatList = items,
                        rekapItem = rekapData,
                        presensiDatangHariIni = datangToday,
                        presensiPulangHariIni = pulangToday,
                        presensiIzinHariIni = izinToday,
                        isOfflineCache = false,
                        isLoading = false
                    )
                } else {
                    setStatus(handleErrorResponse(riwayatRes), isError = true)
                }
            } catch (_: Exception) {
                val cached = withContext(Dispatchers.IO) {
                    localDb.getCachePresensi()
                }
                val (datangToday, pulangToday, izinToday) = extractTodayStatus(cached)
                uiState = uiState.copy(
                    riwayatList = cached,
                    presensiDatangHariIni = datangToday,
                    presensiPulangHariIni = pulangToday,
                    presensiIzinHariIni = izinToday,
                    isOfflineCache = true,
                    isLoading = false,
                    feedbackMessage = "Mode offline: menampilkan ${cached.size} data cache SQLite.",
                    isError = false
                )
            }
        }
    }

    // ==================== 4. KEGIATAN & AGENDA ====================

    fun loadRencanaBulanan(bulan: String = uiState.selectedBulan) {
        viewModelScope.launch {
            try {
                val res = api.getRencanaBulanan(bulan)
                if (res.isSuccessful && res.body() != null) {
                    uiState = uiState.copy(rencanaBulanan = res.body()!!.rencanaKegiatan)
                } else if (res.code() == 401) {
                    handleErrorResponse(res)
                }
            } catch (_: Exception) {
            }
        }
    }

    fun simpanRencanaBulanan(bulan: String, rencanaKegiatan: String) {
        if (rencanaKegiatan.isBlank()) {
            setStatus("Rencana kegiatan bulanan wajib diisi.", isError = true)
            return
        }
        viewModelScope.launch {
            uiState = uiState.copy(isLoading = true, feedbackMessage = null)
            try {
                val body = RencanaBulananRequest(bulan.trim(), rencanaKegiatan.trim())
                val response = if (uiState.rencanaBulanan.isNullOrBlank()) {
                    api.simpanRencanaBulanan(body)
                } else {
                    api.updateRencanaBulanan(body)
                }

                if (response.isSuccessful) {
                    uiState = uiState.copy(rencanaBulanan = rencanaKegiatan.trim())
                    setStatus(response.body()?.message ?: "Rencana bulanan tersimpan", isError = false)
                } else {
                    setStatus(handleErrorResponse(response), isError = true)
                }
            } catch (e: Exception) {
                setStatus(handleException("Gagal menyimpan rencana bulanan", e), isError = true)
            }
        }
    }

    fun loadLaporanHarian(bulan: String = uiState.selectedBulan) {
        viewModelScope.launch {
            try {
                val res = api.getLaporanHarian(bulan)
                if (res.isSuccessful && res.body() != null) {
                    uiState = uiState.copy(laporanList = res.body()!!.data)
                } else if (res.code() == 401) {
                    handleErrorResponse(res)
                }
            } catch (_: Exception) {
            }
        }
    }

    fun submitLaporanHarian(
        date: String,
        realisasiKegiatan: String,
        isLuarJamKerja: Boolean,
        status: String = "terkirim",
        buktiUri: Uri?
    ) {
        if (date.isBlank() || realisasiKegiatan.isBlank()) {
            setStatus("Tanggal dan uraian realisasi kegiatan wajib diisi.", isError = true)
            return
        }
        if (status == "terkirim" && buktiUri == null) {
            setStatus("Bukti kegiatan wajib dilampirkan untuk mengirim laporan.", isError = true)
            return
        }

        viewModelScope.launch {
            uiState = uiState.copy(isLoading = true, feedbackMessage = null)
            val buktiPart = if (buktiUri != null) {
                val partRes = withContext(Dispatchers.IO) {
                    FileUtils.uriToMultipartPart(appContext, buktiUri, "bukti")
                }
                partRes.getOrElse { err ->
                    setStatus(err.message ?: "Gagal memproses lampiran kegiatan.", isError = true)
                    return@launch
                }
            } else null

            try {
                val response = api.kirimLaporanHarian(
                    date = date.trim().toTextBody(),
                    realisasiKegiatan = realisasiKegiatan.trim().toTextBody(),
                    isLuarJamKerja = (if (isLuarJamKerja) "1" else "0").toTextBody(),
                    status = status.toTextBody(),
                    bukti = buktiPart
                )

                if (response.isSuccessful) {
                    setStatus(response.body()?.message ?: "Laporan kegiatan tersimpan", isError = false)
                    loadLaporanHarian(uiState.selectedBulan)
                    loadKinerjaDanFeedback(uiState.selectedBulan)
                } else {
                    setStatus(handleErrorResponse(response), isError = true)
                }
            } catch (e: Exception) {
                setStatus(handleException("Gagal mengirim laporan kegiatan", e), isError = true)
            }
        }
    }

    fun updateLaporanHarian(laporanId: Int, realisasiKegiatan: String, isLuarJamKerja: Boolean) {
        if (realisasiKegiatan.isBlank()) {
            setStatus("Uraian realisasi kegiatan wajib diisi.", isError = true)
            return
        }
        viewModelScope.launch {
            uiState = uiState.copy(isLoading = true, feedbackMessage = null)
            try {
                val response = api.updateLaporanHarian(
                    laporanId,
                    LaporanHarianUpdateRequest(realisasiKegiatan.trim(), if (isLuarJamKerja) 1 else 0)
                )
                if (response.isSuccessful) {
                    setStatus(response.body()?.message ?: "Laporan berhasil diperbarui", isError = false)
                    loadLaporanHarian(uiState.selectedBulan)
                } else {
                    setStatus(handleErrorResponse(response), isError = true)
                }
            } catch (e: Exception) {
                setStatus(handleException("Gagal memperbarui laporan", e), isError = true)
            }
        }
    }

    fun kirimDraftLaporan(laporanId: Int, buktiUri: Uri? = null) {
        viewModelScope.launch {
            uiState = uiState.copy(isLoading = true, feedbackMessage = null)
            try {
                val response = if (buktiUri != null) {
                    val partRes = withContext(Dispatchers.IO) {
                        FileUtils.uriToMultipartPart(appContext, buktiUri, "bukti")
                    }
                    val part = partRes.getOrElse { err ->
                        setStatus(err.message ?: "Gagal memproses bukti draft.", isError = true)
                        return@launch
                    }
                    api.kirimDraftLaporanDenganBukti(laporanId, part)
                } else {
                    api.kirimDraftLaporan(laporanId)
                }

                if (response.isSuccessful) {
                    setStatus(response.body()?.message ?: "Draft laporan berhasil dikirim", isError = false)
                    loadLaporanHarian(uiState.selectedBulan)
                    loadKinerjaDanFeedback(uiState.selectedBulan)
                } else {
                    setStatus(handleErrorResponse(response), isError = true)
                }
            } catch (e: Exception) {
                setStatus(handleException("Gagal mengirim draft laporan", e), isError = true)
            }
        }
    }

    fun hapusLaporanHarian(laporanId: Int) {
        viewModelScope.launch {
            uiState = uiState.copy(isLoading = true, feedbackMessage = null)
            try {
                val response = api.hapusLaporanHarian(laporanId)
                if (response.isSuccessful) {
                    setStatus(response.body()?.message ?: "Laporan berhasil dihapus", isError = false)
                    loadLaporanHarian(uiState.selectedBulan)
                    loadKinerjaDanFeedback(uiState.selectedBulan)
                } else {
                    setStatus(handleErrorResponse(response), isError = true)
                }
            } catch (e: Exception) {
                setStatus(handleException("Gagal menghapus laporan", e), isError = true)
            }
        }
    }

    // ==================== 5. KINERJA (3 BULAN TERAKHIR) & FEEDBACK LURAH ====================

    fun loadKinerjaDanFeedback(bulan: String = uiState.selectedBulan) {
        viewModelScope.launch {
            val myId = sessionManager.getUserId()
            try {
                val tukinRes = api.getTukin(bulan)
                var currentMonthSummary: KinerjaBulananSummary? = null

                if (tukinRes.isSuccessful && tukinRes.body() != null) {
                    val body = tukinRes.body()!!
                    val myTukin = body.data.firstOrNull { it.userId == myId } ?: body.data.firstOrNull()
                    currentMonthSummary = KinerjaBulananSummary(bulan, body.status, myTukin)
                    uiState = uiState.copy(
                        tukinBulanIni = myTukin,
                        statusTukin = body.status
                    )
                } else if (tukinRes.code() == 401) {
                    handleErrorResponse(tukinRes)
                    return@launch
                }

                val fbRes = api.getFeedback(bulan)
                if (fbRes.isSuccessful && fbRes.body() != null) {
                    uiState = uiState.copy(feedbackList = fbRes.body()!!.data)
                }

                val fmt = SimpleDateFormat("yyyy-MM", Locale.US)
                val cal = Calendar.getInstance()
                val summaries = mutableListOf<KinerjaBulananSummary>()
                for (i in 0..2) {
                    val targetBulan = fmt.format(cal.time)
                    if (targetBulan == bulan && currentMonthSummary != null) {
                        summaries.add(currentMonthSummary)
                    } else {
                        val res = api.getTukin(targetBulan)
                        if (res.isSuccessful && res.body() != null) {
                            val b = res.body()!!
                            val item = b.data.firstOrNull { it.userId == myId } ?: b.data.firstOrNull()
                            summaries.add(KinerjaBulananSummary(targetBulan, b.status, item))
                        }
                    }
                    cal.add(Calendar.MONTH, -1)
                }
                uiState = uiState.copy(riwayatKinerja3Bulan = summaries)
            } catch (_: Exception) {
            }
        }
    }
}