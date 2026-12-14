package com.mangaflow.app.data.extension

import android.content.Context
import android.content.SharedPreferences
import java.util.Locale

/**
 * Persists explicit user SHA-256 certificate trust decisions for installed extension APKs,
 * along with per-extension enable flags, global Safe Mode, and NSFW visibility (default OFF).
 *
 * Backed by `SharedPreferences("extension_trust")`, which is excluded from Android cloud backup
 * and device-to-device transfer in `backup_rules.xml` and `data_extraction_rules.xml`.
 */
class ExtensionTrustStore(
    private val prefs: SharedPreferences
) {
    constructor(context: Context) : this(
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    )

    fun getTrustedSignature(pkgName: String): String? =
        prefs.getString(trustKey(pkgName), null)?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }

    /**
     * Returns `true` only when [pkgName] has an explicitly approved SHA-256 fingerprint matching
     * [currentSignatureHash]. If a previously trusted package's fingerprint changed (e.g. after an
     * update signed by a different key), trust is automatically revoked and `false` is returned.
     */
    fun isTrusted(pkgName: String, currentSignatureHash: String): Boolean {
        val normalizedCurrent = currentSignatureHash.trim().lowercase(Locale.ROOT)
        if (normalizedCurrent.isEmpty()) return false
        val stored = getTrustedSignature(pkgName) ?: return false
        if (stored != normalizedCurrent) {
            revoke(pkgName)
            return false
        }
        return true
    }

    fun trust(pkgName: String, signatureHash: String) {
        val normalized = signatureHash.trim().lowercase(Locale.ROOT)
        require(normalized.isNotEmpty()) { "Signature hash must not be blank" }
        prefs.edit()
            .putString(trustKey(pkgName), normalized)
            .remove(disabledKey(pkgName))
            .apply()
    }

    fun revoke(pkgName: String) {
        prefs.edit().remove(trustKey(pkgName)).apply()
    }

    fun isExtensionEnabled(pkgName: String): Boolean = !prefs.getBoolean(disabledKey(pkgName), false)

    fun setExtensionEnabled(pkgName: String, enabled: Boolean) {
        prefs.edit().putBoolean(disabledKey(pkgName), !enabled).apply()
    }

    fun isSafeModeEnabled(): Boolean = prefs.getBoolean(KEY_SAFE_MODE, false)

    fun setSafeModeEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SAFE_MODE, enabled).apply()
    }

    fun isShowNsfwEnabled(): Boolean = prefs.getBoolean(KEY_SHOW_NSFW, false)

    fun setShowNsfwEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SHOW_NSFW, enabled).apply()
    }

    fun clearAllTrust() {
        prefs.edit().clear().apply()
    }

    private fun trustKey(pkgName: String): String = "$PREFIX_TRUST${pkgName.trim()}"

    private fun disabledKey(pkgName: String): String = "$PREFIX_DISABLED${pkgName.trim()}"

    companion object {
        const val PREFS_NAME: String = "extension_trust"
        private const val PREFIX_TRUST = "sig_"
        private const val PREFIX_DISABLED = "disabled_"
        private const val KEY_SAFE_MODE = "global_safe_mode"
        private const val KEY_SHOW_NSFW = "global_show_nsfw"
    }
}
