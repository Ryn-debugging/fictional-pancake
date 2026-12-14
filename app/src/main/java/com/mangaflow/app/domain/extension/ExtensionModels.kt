package com.mangaflow.app.domain.extension

import kotlinx.serialization.Serializable

/**
 * User-configured external extension repository (no third-party repos are ever bundled by default).
 */
@Serializable
data class ExtensionRepo(
    val baseUrl: String,
    val name: String,
    val website: String? = null,
    val signingKeyFingerprint: String? = null,
    val addedAtMillis: Long = 0L
)

/**
 * Lightweight descriptor of a single source advertised inside an external repository's `index.min.json`.
 */
@Serializable
data class AvailableExtensionSource(
    val id: String,
    val name: String,
    val lang: String,
    val baseUrl: String = ""
)

/**
 * Extension package advertised by a user-configured external repository (`index.min.json`).
 */
data class AvailableExtension(
    val pkgName: String,
    val name: String,
    val apkName: String,
    val lang: String,
    val versionName: String,
    val versionCode: Long,
    val isNsfw: Boolean,
    val repoBaseUrl: String,
    val apkUrl: String,
    val iconUrl: String,
    val sources: List<AvailableExtensionSource> = emptyList()
)

/**
 * Explicit trust and health lifecycle state for an installed extension APK.
 */
enum class ExtensionTrustState {
    /** User explicitly approved this package's SHA-256 signing certificate and classes loaded cleanly. */
    TRUSTED,
    /** Installed on device, awaiting explicit user approval (or signature changed after update). */
    UNTRUSTED,
    /** API version out of range, missing dependency, ambiguous multi-signer, or linkage/load error. */
    INCOMPATIBLE,
    /** Disabled manually by user, via global Safe Mode, or auto-disabled after repeated runtime crashes. */
    DISABLED
}

/**
 * Summary of an active `CatalogueSource` loaded from a trusted installed extension.
 */
data class ExtensionSourceSummary(
    val id: Long,
    val sourceId: String,
    val name: String,
    val lang: String,
    val baseUrl: String?,
    val supportsLatest: Boolean
)

/**
 * Installed Mihon/Tachiyomi-compatible extension APK discovered on the device.
 */
data class InstalledExtension(
    val pkgName: String,
    val name: String,
    val lang: String,
    val versionName: String,
    val versionCode: Long,
    val libVersion: Double,
    val isNsfw: Boolean,
    val signatureHash: String,
    val trustState: ExtensionTrustState,
    val incompatibilityReason: String? = null,
    val isEnabled: Boolean = true,
    val sources: List<ExtensionSourceSummary> = emptyList(),
    val hasUpdate: Boolean = false,
    val availableUpdate: AvailableExtension? = null
)

/**
 * Download / verification / installation progress state for an extension APK.
 */
enum class ExtensionInstallState {
    IDLE,
    DOWNLOADING,
    VERIFYING,
    INSTALLING,
    INSTALLED,
    ERROR
}
