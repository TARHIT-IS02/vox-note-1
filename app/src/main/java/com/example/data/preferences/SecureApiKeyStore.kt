package com.example.data.preferences

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

class SecureApiKeyStore(context: Context) {

    private val appContext = context.applicationContext

    private val prefs: SharedPreferences by lazy {
        try {
            val masterKey = MasterKey.Builder(appContext)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                appContext,
                PREFS_FILE_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (e: Exception) {
            Log.e(TAG, "EncryptedSharedPreferences unavailable, falling back to private prefs", e)
            appContext.getSharedPreferences(FALLBACK_PREFS_NAME, Context.MODE_PRIVATE)
        }
    }

    private val _hasSavedUserKey = MutableStateFlow(false)
    val hasSavedUserKey: StateFlow<Boolean> = _hasSavedUserKey.asStateFlow()

    private val _maskedKeyPreview = MutableStateFlow("")
    val maskedKeyPreview: StateFlow<String> = _maskedKeyPreview.asStateFlow()

    init {
        refreshStatus()
    }

    fun getActiveApiKey(): String {
        val userKey = prefs.getString(KEY_GEMINI_API, "").orEmpty().trim()
        if (userKey.isNotEmpty()) {
            return userKey
        }
        val buildConfigKey = BuildConfig.GEMINI_API_KEY.trim()
        return if (buildConfigKey.isNotEmpty() && buildConfigKey != PLACEHOLDER_KEY) {
            buildConfigKey
        } else {
            ""
        }
    }

    fun getUserEnteredKey(): String {
        return prefs.getString(KEY_GEMINI_API, "").orEmpty().trim()
    }

    suspend fun saveApiKey(apiKey: String) = withContext(Dispatchers.IO) {
        val cleaned = apiKey.trim()
        prefs.edit().putString(KEY_GEMINI_API, cleaned).commit()
        refreshStatus()
    }

    suspend fun clearUserApiKey() = withContext(Dispatchers.IO) {
        prefs.edit().remove(KEY_GEMINI_API).commit()
        refreshStatus()
    }

    fun refreshStatus() {
        val userKey = prefs.getString(KEY_GEMINI_API, "").orEmpty().trim()
        _hasSavedUserKey.value = userKey.isNotEmpty()
        val effective = getActiveApiKey()
        _maskedKeyPreview.value = maskKey(effective)
    }

    private fun maskKey(key: String): String {
        if (key.isEmpty()) return "Not configured"
        if (key.length <= 10) return "Configured (${key.length} chars)"
        return "${key.take(6)}••••••${key.takeLast(4)}"
    }

    companion object {
        private const val TAG = "SecureApiKeyStore"
        private const val PREFS_FILE_NAME = "voxnote_secure_keys"
        private const val FALLBACK_PREFS_NAME = "voxnote_keys_fallback"
        private const val KEY_GEMINI_API = "gemini_api_key"
        private const val PLACEHOLDER_KEY = "MY_GEMINI_API_KEY"
    }
}
