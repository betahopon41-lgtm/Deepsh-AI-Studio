package com.wangzan101.mika.studio

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest

/** Preferences for Deepsh Studio Hub, PIN app lock, and quick generator links. */
object DeepshStudioPrefs {
    private const val PREFS = "deepsh_studio_prefs"
    private const val KEY_PIN_HASH = "pin_sha256"
    private const val KEY_LAST_INIT_VER = "init_version"
    private const val PIN_SALT = "deepsh-studio-lock-v1:"
    const val GOOGLE_FLOW_URL = "https://labs.google/fx/tools/flow"

    private val _pinEnabled = MutableStateFlow(false)
    val pinEnabled: StateFlow<Boolean> = _pinEnabled.asStateFlow()

    fun refresh(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _pinEnabled.value = !prefs.getString(KEY_PIN_HASH, null).isNullOrBlank()
    }

    fun hasPin(context: Context): Boolean {
        val enabled = !context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_PIN_HASH, null).isNullOrBlank()
        _pinEnabled.value = enabled
        return enabled
    }

    fun setPin(context: Context, pin: String?) {
        val clean = pin?.trim().orEmpty()
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (clean.isEmpty()) {
            prefs.edit().remove(KEY_PIN_HASH).apply()
            _pinEnabled.value = false
        } else {
            prefs.edit().putString(KEY_PIN_HASH, hashPin(clean)).apply()
            _pinEnabled.value = true
        }
    }

    fun verifyPin(context: Context, pin: String): Boolean {
        val stored = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_PIN_HASH, null).orEmpty()
        if (stored.isEmpty()) return true
        return stored == hashPin(pin.trim())
    }

    internal fun getInitVersion(context: Context): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_LAST_INIT_VER, 0)

    internal fun setInitVersion(context: Context, version: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putInt(KEY_LAST_INIT_VER, version).apply()
    }

    private fun hashPin(pin: String): String {
        val bytes = MessageDigest.getInstance("SHA-256")
            .digest((PIN_SALT + pin).toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { String.format(java.util.Locale.US, "%02x", it) }
    }
}
