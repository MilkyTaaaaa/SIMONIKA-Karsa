package com.example.simonikakarsa.network

import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.Response
import retrofit2.http.*

interface ApiService {
    @POST("auth/login")
    suspend fun login(@Body body: LoginRequest): Response<LoginResponse>

    @POST("auth/logout")
    suspend fun logout(): Response<MessageResponse>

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
}