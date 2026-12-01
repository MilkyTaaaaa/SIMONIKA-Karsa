package com.example.simonikakarsa.utils

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.FileOutputStream

fun String.toTextBody(): RequestBody =
    this.toRequestBody("text/plain".toMediaTypeOrNull())

object FileUtils {
    private const val MAX_FILE_BYTES = 5 * 1024 * 1024L // 5 MB

    fun createCameraImageUri(context: Context): Uri {
        val file = File(context.cacheDir, "selfie_${System.currentTimeMillis()}.jpg")
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
    }

    fun uriToMultipartPart(
        context: Context,
        uri: Uri,
        partName: String = "bukti"
    ): Result<MultipartBody.Part> {
        return try {
            val contentResolver = context.contentResolver
            val mimeType = contentResolver.getType(uri) ?: "image/jpeg"
            val ext = when {
                mimeType.contains("pdf", ignoreCase = true) -> ".pdf"
                mimeType.contains("wordprocessingml", ignoreCase = true) ||
                        mimeType.contains("msword", ignoreCase = true) -> ".docx"
                mimeType.contains("png", ignoreCase = true) -> ".png"
                else -> ".jpg"
            }

            val tempFile = File(context.cacheDir, "upload_${System.currentTimeMillis()}$ext")
            contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempFile).use { output ->
                    input.copyTo(output)
                }
            } ?: return Result.failure(Exception("Gagal membaca berkas yang dipilih"))

            if (tempFile.length() > MAX_FILE_BYTES) {
                tempFile.delete()
                return Result.failure(Exception("Ukuran berkas melebihi batas maksimal 5 MB"))
            }

            val requestFile = tempFile.asRequestBody(mimeType.toMediaTypeOrNull())
            val part = MultipartBody.Part.createFormData(partName, tempFile.name, requestFile)
            Result.success(part)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}