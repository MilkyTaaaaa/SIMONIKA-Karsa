package com.example.simonikakarsa.network

import android.content.Context
import coil.ImageLoader
import com.example.simonikakarsa.data.SessionManager
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

object ApiClient {
    // Sementara untuk testing lokal emulator; nanti tinggal ganti ke URL Railway setelah deploy
    private const val BASE_URL = "http://10.0.2.2:8000/api/"

    private fun buildHttpClient(context: Context): OkHttpClient {
        val sessionManager = SessionManager(context)

        val authInterceptor = Interceptor { chain ->
            val requestBuilder = chain.request().newBuilder()
                .addHeader("Accept", "application/json")

            sessionManager.getToken()?.let { token ->
                requestBuilder.addHeader("Authorization", "Bearer $token")
            }

            chain.proceed(requestBuilder.build())
        }

        val loggingInterceptor = HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BODY
        }

        return OkHttpClient.Builder()
            .addInterceptor(authInterceptor)
            .addInterceptor(loggingInterceptor)
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    fun getService(context: Context): ApiService {
        return Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(buildHttpClient(context))
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(ApiService::class.java)
    }

    // Helper untuk FE jika ingin menampilkan preview foto bukti_url (endpoint butuh Bearer token)
    fun getImageLoader(context: Context): ImageLoader {
        return ImageLoader.Builder(context)
            .okHttpClient { buildHttpClient(context) }
            .build()
    }
}