package com.example.simonikakarsa.data
import android.content.Context
import android.content.SharedPreferences

class SessionManager(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("simonika_prefs", Context.MODE_PRIVATE)
    fun saveSession(token: String, userId: Int, name: String, role: String, jabatanId: Int?) {
        prefs.edit().apply {
            putString("TOKEN", token)
            putInt("USER_ID", userId)
            putString("NAME", name)
            putString("ROLE", role)
            putInt("JABATAN_ID", jabatanId ?: -1)
            apply()
        }
    }
    fun getToken(): String? = prefs.getString("TOKEN", null)
    fun getUserId(): Int = prefs.getInt("USER_ID", -1)
    fun getUserName(): String = prefs.getString("NAME", "Pamong") ?: "Pamong"
    fun getUserRole(): String = prefs.getString("ROLE", "") ?: ""
    fun isLoggedIn(): Boolean = !getToken().isNullOrEmpty()
    fun saveDraftAgenda(agenda: String) {
        prefs.edit().putString("DRAFT_AGENDA", agenda).apply()
    }
    fun getDraftAgenda(): String = prefs.getString("DRAFT_AGENDA", "") ?: ""
    fun clearSession() {
        prefs.edit().clear().apply()
    }
}