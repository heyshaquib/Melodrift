package dev.heyshaquib.melodrift.auth

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/**
 * Encrypted-at-rest storage for scrobbler tokens and keys.
 *
 * Kept separate from `melodrift_settings` so SAF backup exports never leak
 * session keys or API tokens, and excluded from Android Auto Backup in
 * `backup_rules.xml` and `data_extraction_rules.xml`.
 */
class AuthStore(context: Context) {

    private val prefs: SharedPreferences =
        EncryptedPrefs.open(context, PREFS_NAME, PLAIN_PREFS_NAME)

    fun settingSecret(key: String): String? = prefs.getString(SETTING_PREFIX + key, null)

    fun setSettingSecret(key: String, value: String?) {
        prefs.edit {
            if (value.isNullOrEmpty()) remove(SETTING_PREFIX + key) else putString(SETTING_PREFIX + key, value)
        }
    }

    fun hasSettingSecret(key: String): Boolean = prefs.contains(SETTING_PREFIX + key)

    companion object {
        const val PREFS_NAME = "melodrift_auth"
        const val PLAIN_PREFS_NAME = "melodrift_auth_plain"
        private const val SETTING_PREFIX = "setting."

        fun open(context: Context): AuthStore = AuthStore(context)
    }
}
