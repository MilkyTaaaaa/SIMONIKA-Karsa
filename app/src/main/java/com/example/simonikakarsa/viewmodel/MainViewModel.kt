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
import com.example.simonikakarsa.network.ApiClient
import com.example.simonikakarsa.network.IzinRequest
import com.example.simonikakarsa.network.LoginRequest
import com.example.simonikakarsa.network.PresensiItem
import com.example.simonikakarsa.network.PulangAwalRequest
import com.example.simonikakarsa.network.RekapItem
import com.example.simonikakarsa.network.RekanStatusItem
import com.example.simonikakarsa.utils.FileUtils
import com.example.simonikakarsa.utils.toTextBody
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import retrofit2.Response
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class MainUiState(
    val isLoggedIn: Boolean = false,
    val userName: String = "",
    val userRole: String = "",
    val isLoading: Boolean = false,
    val feedbackMessage: String? = null,
    val isError: Boolean = false,

    // Draft agenda tersimpan di SharedPreferences
    val draftAgenda: String = "",

    // Tab Rekan Hari Ini
    val tanggalHariIni: String = "",
    val rekanList: List<RekanStatusItem> = emptyList(),

    // Tab Riwayat & Rekap + Cache Offline SQLite
    val selectedBulan: String = SimpleDateFormat("yyyy-MM", Locale.US).format(Date()),
    val riwayatList: List<PresensiItem> = emptyList(),
    val rekapItem: RekapItem? = null,
    val isOfflineCache: Boolean = false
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

    private fun setStatus(message: String, isError: Boolean = false) {
        uiState = uiState.copy(isLoading = false, feedbackMessage = message, isError = isError)
    }

    private fun parseError(response: Response<*>): String {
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
                if (msg.isNotBlank()) return msg
            } catch (_: Exception) {
            }
        }
        return "Request gagal (HTTP ${response.code()})"
    }

    // ==================== 1. AUTH (LOGIN & LOGOUT) ====================

    fun login(username: String, password: String) {
        if (username.isBlank() || password.isBlank()) {
            setStatus("Username dan password wajib diisi", isError = true)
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
                    setStatus(parseError(response), isError = true)
                }
            } catch (e: Exception) {
                setStatus("Gagal terhubung ke server: ${e.localizedMessage}", isError = true)
            }
        }
    }

    fun logout() {
        viewModelScope.launch {
            uiState = uiState.copy(isLoading = true)
            try {
                api.logout()
            } catch (_: Exception) {
                // Tetap bersihkan sesi lokal walau server sedang offline
            }
            sessionManager.clearSession()
            uiState = MainUiState(
                isLoggedIn = false,
                feedbackMessage = "Berhasil logout",
                isError = false
            )
        }
    }

    // ==================== 2. PRESENSI (DATANG, TUGAS LUAR, IZIN, PULANG AWAL) ====================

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
                setStatus(err.message ?: "Gagal memproses file bukti", isError = true)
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
                    setStatus(parseError(response), isError = true)
                }
            } catch (e: Exception) {
                setStatus("Gagal mengirim presensi: ${e.localizedMessage}", isError = true)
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
                    setStatus(parseError(response), isError = true)
                }
            } catch (e: Exception) {
                setStatus("Gagal mengajukan izin: ${e.localizedMessage}", isError = true)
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
                    setStatus(parseError(response), isError = true)
                }
            } catch (e: Exception) {
                setStatus("Gagal mencatat pulang awal: ${e.localizedMessage}", isError = true)
            }
        }
    }

    // ==================== 3. REKAN HARI INI & 4. RIWAYAT + REKAP (SQLITE FALLBACK) ====================

    fun refreshAllData() {
        loadRekanHariIni()
        loadRiwayatDanRekap(uiState.selectedBulan)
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
                } else if (response.code() == 403) {
                    setStatus("Role '${uiState.userRole}' tidak memiliki akses /presensi/hari-ini (khusus Pamong & Lurah)", isError = true)
                }
            } catch (_: Exception) {
                // Ditangani oleh indikator offline di tab Riwayat
            }
        }
    }

    fun loadRiwayatDanRekap(bulan: String = uiState.selectedBulan) {
        viewModelScope.launch {
            uiState = uiState.copy(isLoading = true, selectedBulan = bulan)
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

                    uiState = uiState.copy(
                        riwayatList = items,
                        rekapItem = rekapData,
                        isOfflineCache = false,
                        isLoading = false
                    )
                } else {
                    setStatus(parseError(riwayatRes), isError = true)
                }
            } catch (_: Exception) {
                // Fallback otomatis ke SQLite lokal saat offline / server mati
                val cached = withContext(Dispatchers.IO) {
                    localDb.getCachePresensi()
                }
                uiState = uiState.copy(
                    riwayatList = cached,
                    isOfflineCache = true,
                    isLoading = false,
                    feedbackMessage = "Server tidak terjangkau. Menampilkan ${cached.size} data cache SQLite.",
                    isError = false
                )
            }
        }
    }
}