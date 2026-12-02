package com.genoma.shiftrecorder.service.shift

import android.content.Context
import com.genoma.shiftrecorder.data.vault.RecordingPolicy

/**
 * Preferenze del turno che riguardano "chi registrare".
 * La policy vive qui (non nella UI) cosi' il servizio la legge anche a schermo spento.
 */
class ShiftSettings(context: Context) {

    companion object {
        private const val PREFS = "shift-settings"
        private const val KEY_POLICY = "recording_policy"
        private const val KEY_AUTO_IMPORT = "auto_import_whatsapp"
        private const val KEY_LAST_IMPORT = "last_auto_import_at"
        private const val KEY_GUIDE_SEEN = "guide_seen"
        private const val KEY_THEME = "app_theme"
    }

    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun policy(): RecordingPolicy =
        RecordingPolicy.fromKey(prefs.getString(KEY_POLICY, null))

    fun setPolicy(policy: RecordingPolicy) {
        prefs.edit().putString(KEY_POLICY, policy.name).apply()
    }

    fun autoImportWhatsApp(): Boolean = prefs.getBoolean(KEY_AUTO_IMPORT, true)

    fun setAutoImportWhatsApp(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_IMPORT, enabled).apply()
    }

    fun lastAutoImportAt(): Long = prefs.getLong(KEY_LAST_IMPORT, 0L)

    fun markAutoImportAt(nowMs: Long = System.currentTimeMillis()) {
        prefs.edit().putLong(KEY_LAST_IMPORT, nowMs).apply()
    }

    fun guideSeen(): Boolean = prefs.getBoolean(KEY_GUIDE_SEEN, false)

    fun markGuideSeen() {
        prefs.edit().putBoolean(KEY_GUIDE_SEEN, true).apply()
    }

    fun themeMode(): String = prefs.getString(KEY_THEME, "AUTO") ?: "AUTO"

    fun setThemeMode(mode: String) {
        prefs.edit().putString(KEY_THEME, mode).apply()
    }
}
