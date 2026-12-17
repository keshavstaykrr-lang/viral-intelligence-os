package com.viralintelligence.os.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

class SettingsStore(context: Context) {
    private val prefs: SharedPreferences? = try {
        val key = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            "secure_prefs",
            key,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    } catch (e: Exception) {
        null
    }

    val secureOk: Boolean get() = prefs != null

    private fun get(k: String, d: String = ""): String = prefs?.getString(k, d) ?: d
    private fun put(k: String, v: String) {
        prefs?.edit()?.putString(k, v)?.apply()
    }

    var backendUrl: String
        get() = get("backend_url")
        set(v) = put("backend_url", v)

    var authToken: String
        get() = get("auth_token")
        set(v) = put("auth_token", v)

    var model: String
        get() = get("model", "gemini-2.5-flash")
        set(v) = put("model", v)
}
