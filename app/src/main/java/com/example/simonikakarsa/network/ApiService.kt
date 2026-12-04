package com.example.simonikakarsa.network

import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.Response
import retrofit2.http.*

interface ApiService {
    // 1. Auth, Profil & Konfigurasi
    @POST("auth/login")
    suspend fun login(@Body body: LoginRequest): Response<LoginResponse>

    @POST("auth/forgot-password")
    suspend fun forgotPassword(@Body body: ForgotPasswordRequest): Response<MessageResponse>

    @POST("auth/logout")
    suspend fun logout(): Response<MessageResponse>

    @GET("me")
    suspend fun getProfile(): Response<UserProfileResponse>

    @GET("pengaturan-sistem")
    suspend fun getPengaturanSistem(): Response<PengaturanSistemResponse>

    // 2. Presensi (Datang, Tugas Luar, Pulang Manual, Izin, Pulang Awal, Rekan, Riwayat, Rekap)
    @Multipart
    @POST("presensi/datang")
    suspend fun presensiDatang(
        @Part("type") type: RequestBody,
        @Part("latitude") latitude: RequestBody,
        @Part("longitude") longitude: RequestBody,
        @Part("bukti_type") buktiType: RequestBody?,
        @Part("keterangan") keterangan: RequestBody?,
        @Part bukti: MultipartBody.Part
    ): Response<MessageResponse>

    @Multipart
    @POST("presensi/pulang")
    suspend fun presensiPulang(
        @Part("latitude") latitude: RequestBody,
        @Part("longitude") longitude: RequestBody,
        @Part("keterangan") keterangan: RequestBody?,
        @Part bukti: MultipartBody.Part
    ): Response<MessageResponse>

    @POST("presensi/izin")
    suspend fun ajukanIzin(@Body body: IzinRequest): Response<MessageResponse>

    @POST("presensi/pulang-awal")
    suspend fun pulangAwal(@Body body: PulangAwalRequest): Response<MessageResponse>

    @GET("presensi/hari-ini")
    suspend fun getPresensiHariIni(): Response<HariIniResponse>

    @GET("presensi")
    suspend fun getRiwayatPresensi(@Query("bulan") bulan: String? = null): Response<PresensiListResponse>

    @GET("presensi/rekap")
    suspend fun getRekapPresensi(@Query("bulan") bulan: String? = null): Response<RekapResponse>

    // 3. Kegiatan & Agenda (Rencana Bulanan + Laporan Harian)
    @GET("rencana-bulanan")
    suspend fun getRencanaBulanan(@Query("bulan") bulan: String? = null): Response<RencanaBulananResponse>

    @POST("rencana-bulanan")
    suspend fun simpanRencanaBulanan(@Body body: RencanaBulananRequest): Response<MessageResponse>

    @PUT("rencana-bulanan")
    suspend fun updateRencanaBulanan(@Body body: RencanaBulananRequest): Response<MessageResponse>

    @GET("laporan-harian")
    suspend fun getLaporanHarian(@Query("bulan") bulan: String? = null): Response<LaporanHarianListResponse>

    @Multipart
    @POST("laporan-harian")
    suspend fun kirimLaporanHarian(
        @Part("date") date: RequestBody,
        @Part("realisasi_kegiatan") realisasiKegiatan: RequestBody,
        @Part("is_luar_jam_kerja") isLuarJamKerja: RequestBody,
        @Part("status") status: RequestBody,
        @Part bukti: MultipartBody.Part?
    ): Response<MessageResponse>

    @PUT("laporan-harian/{id}")
    suspend fun updateLaporanHarian(
        @Path("id") id: Int,
        @Body body: LaporanHarianUpdateRequest
    ): Response<MessageResponse>

    @POST("laporan-harian/{id}/kirim")
    suspend fun kirimDraftLaporan(@Path("id") id: Int): Response<MessageResponse>

    @Multipart
    @POST("laporan-harian/{id}/kirim")
    suspend fun kirimDraftLaporanDenganBukti(
        @Path("id") id: Int,
        @Part bukti: MultipartBody.Part
    ): Response<MessageResponse>

    @DELETE("laporan-harian/{id}")
    suspend fun hapusLaporanHarian(@Path("id") id: Int): Response<MessageResponse>

    // 4. Kinerja / TUKIN & Feedback Lurah
    @GET("tukin")
    suspend fun getTukin(@Query("bulan") bulan: String? = null): Response<TukinResponse>

    @GET("feedback")
    suspend fun getFeedback(@Query("bulan") bulan: String? = null): Response<FeedbackListResponse>
}