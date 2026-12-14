package com.mangaflow.app.data.extension

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import com.mangaflow.app.core.common.DispatcherProvider
import com.mangaflow.app.domain.extension.ExtensionSourceSummary
import com.mangaflow.app.domain.extension.ExtensionTrustState
import com.mangaflow.app.domain.extension.InstalledExtension
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.SourceFactory
import eu.kanade.tachiyomi.source.online.HttpSource
import java.security.MessageDigest
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext

/**
 * Result of scanning and (if trusted & enabled) instantiating an installed extension package.
 */
data class LoadedExtensionResult(
    val extension: InstalledExtension,
    val loadedSources: List<CatalogueSource> = emptyList()
)

/**
 * Discovers installed Mihon/Tachiyomi-compatible extension APKs, validates API version range and
 * SHA-256 signing certificate, enforces [ExtensionTrustStore], and loads trusted classes via
 * [ChildFirstPathClassLoader] inside `catch (Throwable)`.
 */
class ExtensionLoader(
    private val context: Context,
    private val trustStore: ExtensionTrustStore,
    private val dispatchers: DispatcherProvider,
    private val classLoaderFactory: (dexPath: String, nativeLibDir: String?, parent: ClassLoader) -> ClassLoader =
        { dexPath, nativeLibDir, parent -> ChildFirstPathClassLoader(dexPath, nativeLibDir, parent) }
) {

    suspend fun scanInstalledExtensions(
        safeMode: Boolean = trustStore.isSafeModeEnabled()
    ): List<LoadedExtensionResult> = withContext(dispatchers.io) {
        val pm = context.packageManager
        val packages = getInstalledPackagesCompat(pm)
        packages.mapNotNull { pkgInfo ->
            if (!isExtensionPackage(pkgInfo)) return@mapNotNull null
            loadExtensionPackage(pkgInfo, safeMode = safeMode)
        }.sortedBy { it.extension.name.lowercase(Locale.ROOT) }
    }

    suspend fun loadSinglePackage(
        pkgName: String,
        safeMode: Boolean = trustStore.isSafeModeEnabled()
    ): LoadedExtensionResult? = withContext(dispatchers.io) {
        val pkgInfo = getPackageInfoCompat(context.packageManager, pkgName) ?: return@withContext null
        if (!isExtensionPackage(pkgInfo)) return@withContext null
        loadExtensionPackage(pkgInfo, safeMode = safeMode)
    }

    internal fun loadExtensionPackage(
        pkgInfo: PackageInfo,
        safeMode: Boolean
    ): LoadedExtensionResult {
        val pkgName = pkgInfo.packageName
        val appInfo = pkgInfo.applicationInfo
        val metaData = appInfo?.metaData
        val rawName = metaData?.getString(METADATA_TACHIYOMIX_NAME)?.trim()?.takeIf { it.isNotEmpty() }
            ?: runCatching {
                appInfo?.loadLabel(context.packageManager)?.toString()
            }.getOrNull()?.trim()?.takeIf { it.isNotEmpty() }
            ?: pkgName
        val cleanName = rawName.removePrefix(EXTENSION_NAME_PREFIX).trim().ifEmpty { rawName }
        val versionName = pkgInfo.versionName.orEmpty().ifBlank { "0.0.0" }
        val versionCode = extractVersionCode(pkgInfo)
        // Android may parse numeric <meta-data android:value="1.6" /> as Float or String; convert safely
        @Suppress("DEPRECATION")
        val metaLibRaw = metaData?.get(METADATA_TACHIYOMIX_EXTENSION_LIB)?.toString()
        val libVersion = metaLibRaw?.let(::parseLibVersion) ?: parseLibVersion(versionName)
        val lang = extractLanguageFromPackage(pkgName)
        val contentWarning = if (metaData != null && metaData.containsKey(METADATA_TACHIYOMIX_CONTENT_WARNING)) {
            metaData.getInt(METADATA_TACHIYOMIX_CONTENT_WARNING, 0)
        } else {
            -1
        }
        val isNsfw = if (contentWarning >= 0) {
            contentWarning >= 2
        } else {
            (metaData?.getInt(METADATA_NSFW, 0) ?: 0) == 1
        }
        val rawClasses = metaData?.getString(METADATA_SOURCE_CLASS).orEmpty()
        val isEnabled = trustStore.isExtensionEnabled(pkgName)

        // 1. Validate signing certificate (reject ambiguous multi-signers)
        val sigResult = extractSignatureHash(pkgInfo)
        if (sigResult is SignatureExtractionResult.Error) {
            return LoadedExtensionResult(
                extension = InstalledExtension(
                    pkgName = pkgName,
                    name = cleanName,
                    lang = lang,
                    versionName = versionName,
                    versionCode = versionCode,
                    libVersion = libVersion ?: 0.0,
                    isNsfw = isNsfw,
                    signatureHash = "",
                    trustState = ExtensionTrustState.INCOMPATIBLE,
                    incompatibilityReason = sigResult.reason,
                    isEnabled = false
                )
            )
        }
        val signatureHash = (sigResult as SignatureExtractionResult.Success).sha256Hex

        // 2. Validate API version range (Mihon/Tachiyomi extensions-lib 1.3 .. 1.5)
        if (libVersion == null || !isSupportedLibVersion(libVersion)) {
            return LoadedExtensionResult(
                extension = InstalledExtension(
                    pkgName = pkgName,
                    name = cleanName,
                    lang = lang,
                    versionName = versionName,
                    versionCode = versionCode,
                    libVersion = libVersion ?: 0.0,
                    isNsfw = isNsfw,
                    signatureHash = signatureHash,
                    trustState = ExtensionTrustState.INCOMPATIBLE,
                    incompatibilityReason = "Versi API ekstensi ($versionName) di luar rentang dukungan ($LIB_VERSION_MIN–$LIB_VERSION_MAX).",
                    isEnabled = false
                )
            )
        }

        // 3. Enforce explicit user trust BEFORE touching any APK bytecode!
        val trusted = trustStore.isTrusted(pkgName, signatureHash)
        if (!trusted) {
            return LoadedExtensionResult(
                extension = InstalledExtension(
                    pkgName = pkgName,
                    name = cleanName,
                    lang = lang,
                    versionName = versionName,
                    versionCode = versionCode,
                    libVersion = libVersion,
                    isNsfw = isNsfw,
                    signatureHash = signatureHash,
                    trustState = ExtensionTrustState.UNTRUSTED,
                    isEnabled = isEnabled
                )
            )
        }

        // 4. Respect global Safe Mode and per-extension disable toggle without loading bytecode
        if (safeMode || !isEnabled) {
            return LoadedExtensionResult(
                extension = InstalledExtension(
                    pkgName = pkgName,
                    name = cleanName,
                    lang = lang,
                    versionName = versionName,
                    versionCode = versionCode,
                    libVersion = libVersion,
                    isNsfw = isNsfw,
                    signatureHash = signatureHash,
                    trustState = ExtensionTrustState.DISABLED,
                    incompatibilityReason = if (safeMode) "Safe Mode aktif" else null,
                    isEnabled = isEnabled
                )
            )
        }

        // 5. Resolve extension class names (supporting relative `.Foo` and `;`-delimited lists)
        val classNames = resolveClassNames(pkgName, rawClasses)
        if (classNames.isEmpty()) {
            return LoadedExtensionResult(
                extension = InstalledExtension(
                    pkgName = pkgName,
                    name = cleanName,
                    lang = lang,
                    versionName = versionName,
                    versionCode = versionCode,
                    libVersion = libVersion,
                    isNsfw = isNsfw,
                    signatureHash = signatureHash,
                    trustState = ExtensionTrustState.INCOMPATIBLE,
                    incompatibilityReason = "Metadata $METADATA_SOURCE_CLASS tidak ditemukan atau kosong.",
                    isEnabled = false
                )
            )
        }

        val apkPath = appInfo?.sourceDir
        if (apkPath.isNullOrBlank()) {
            return LoadedExtensionResult(
                extension = InstalledExtension(
                    pkgName = pkgName,
                    name = cleanName,
                    lang = lang,
                    versionName = versionName,
                    versionCode = versionCode,
                    libVersion = libVersion,
                    isNsfw = isNsfw,
                    signatureHash = signatureHash,
                    trustState = ExtensionTrustState.INCOMPATIBLE,
                    incompatibilityReason = "Path APK ekstensi tidak tersedia.",
                    isEnabled = false
                )
            )
        }

        // 6. Load classes with ChildFirstPathClassLoader inside catch (Throwable)
        return try {
            val classLoader = classLoaderFactory(
                apkPath,
                appInfo.nativeLibraryDir,
                context.classLoader
            )
            val sources = instantiateSources(classLoader, classNames)
            if (sources.isEmpty()) {
                LoadedExtensionResult(
                    extension = InstalledExtension(
                        pkgName = pkgName,
                        name = cleanName,
                        lang = lang,
                        versionName = versionName,
                        versionCode = versionCode,
                        libVersion = libVersion,
                        isNsfw = isNsfw,
                        signatureHash = signatureHash,
                        trustState = ExtensionTrustState.INCOMPATIBLE,
                        incompatibilityReason = "Ekstensi tidak menghasilkan CatalogueSource yang valid.",
                        isEnabled = false
                    )
                )
            } else {
                val summaries = sources.map { src ->
                    ExtensionSourceSummary(
                        id = src.id,
                        sourceId = ExtensionConnectorAdapter.sourceIdFor(src.id),
                        name = src.name,
                        lang = src.lang,
                        baseUrl = (src as? HttpSource)?.baseUrl,
                        supportsLatest = src.supportsLatest
                    )
                }
                LoadedExtensionResult(
                    extension = InstalledExtension(
                        pkgName = pkgName,
                        name = cleanName,
                        lang = lang,
                        versionName = versionName,
                        versionCode = versionCode,
                        libVersion = libVersion,
                        isNsfw = isNsfw,
                        signatureHash = signatureHash,
                        trustState = ExtensionTrustState.TRUSTED,
                        isEnabled = true,
                        sources = summaries
                    ),
                    loadedSources = sources
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (oom: OutOfMemoryError) {
            throw oom
        } catch (t: Throwable) {
            val reason = when (t) {
                is ClassNotFoundException -> "Kelas tidak ditemukan: ${t.message.orEmpty()}"
                is NoClassDefFoundError -> "Dependensi kelas tidak tersedia: ${t.message.orEmpty()}"
                is NoSuchMethodError -> "API tidak cocok (NoSuchMethodError): ${t.message.orEmpty()}"
                is LinkageError -> "Kesalahan kompatibilitas biner (${t::class.java.simpleName}): ${t.message.orEmpty()}"
                else -> "Gagal memuat ekstensi (${t::class.java.simpleName}): ${t.message.orEmpty()}"
            }
            LoadedExtensionResult(
                extension = InstalledExtension(
                    pkgName = pkgName,
                    name = cleanName,
                    lang = lang,
                    versionName = versionName,
                    versionCode = versionCode,
                    libVersion = libVersion,
                    isNsfw = isNsfw,
                    signatureHash = signatureHash,
                    trustState = ExtensionTrustState.INCOMPATIBLE,
                    incompatibilityReason = reason,
                    isEnabled = false
                )
            )
        }
    }

    internal fun instantiateSources(
        classLoader: ClassLoader,
        classNames: List<String>
    ): List<CatalogueSource> {
        val result = mutableListOf<CatalogueSource>()
        for (className in classNames) {
            val clazz = Class.forName(className, false, classLoader)
            val instance = clazz.getDeclaredConstructor().newInstance()
            when (instance) {
                is CatalogueSource -> result.add(instance)
                is SourceFactory -> {
                    instance.createSources()
                        .filterIsInstance<CatalogueSource>()
                        .forEach(result::add)
                }
                is Source -> {
                    // Non-catalogue Source is skipped in v1 browse/search integration
                }
                else -> throw IllegalArgumentException(
                    "Kelas $className bukan turunan Source atau SourceFactory"
                )
            }
        }
        return result
    }

    @SuppressLint("QueryPermissionsNeeded")
    @Suppress("DEPRECATION")
    private fun getInstalledPackagesCompat(pm: PackageManager): List<PackageInfo> {
        val flags = PACKAGE_FLAGS
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                pm.getInstalledPackages(flags)
            }
        }.getOrElse { emptyList() }
    }

    @Suppress("DEPRECATION")
    private fun getPackageInfoCompat(pm: PackageManager, pkgName: String): PackageInfo? {
        val flags = PACKAGE_FLAGS
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(pkgName, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                pm.getPackageInfo(pkgName, flags)
            }
        }.getOrNull()
    }

    sealed class SignatureExtractionResult {
        data class Success(val sha256Hex: String) : SignatureExtractionResult()
        data class Error(val reason: String) : SignatureExtractionResult()
    }

    companion object {
        const val EXTENSION_FEATURE = "tachiyomi.extension"
        const val METADATA_SOURCE_CLASS = "tachiyomi.extension.class"
        const val METADATA_SOURCE_FACTORY = "tachiyomi.extension.factory"
        const val METADATA_NSFW = "tachiyomi.extension.nsfw"
        const val METADATA_TACHIYOMIX_NAME = "tachiyomix.name"
        const val METADATA_TACHIYOMIX_CONTENT_WARNING = "tachiyomix.contentWarning"
        const val METADATA_TACHIYOMIX_EXTENSION_LIB = "tachiyomix.extensionLib"
        const val EXTENSION_NAME_PREFIX = "Tachiyomi: "

        /** Supported Mihon/Tachiyomi `extensions-lib` (1.3–1.5) & `tachiyomix` (1.6) API range. */
        const val LIB_VERSION_MIN = 1.3
        const val LIB_VERSION_MAX = 1.6

        @Suppress("DEPRECATION")
        val PACKAGE_FLAGS: Int =
            PackageManager.GET_CONFIGURATIONS or
                PackageManager.GET_META_DATA or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    PackageManager.GET_SIGNING_CERTIFICATES
                } else {
                    PackageManager.GET_SIGNATURES
                }

        fun isExtensionPackage(pkgInfo: PackageInfo): Boolean {
            val hasFeature = pkgInfo.reqFeatures.orEmpty().any { it.name == EXTENSION_FEATURE }
            if (hasFeature) return true
            val hasMetaClass = !pkgInfo.applicationInfo?.metaData?.getString(METADATA_SOURCE_CLASS).isNullOrBlank()
            return hasMetaClass
        }

        /**
         * Resolves `;`-separated class entries from `tachiyomi.extension.class`.
         * Entries starting with `.` are resolved relative to [pkgName].
         */
        fun resolveClassNames(pkgName: String, rawClasses: String): List<String> {
            return rawClasses.split(';')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .map { entry ->
                    if (entry.startsWith(".")) "$pkgName$entry" else entry
                }
        }

        fun parseLibVersion(versionName: String): Double? {
            val trimmed = versionName.trim()
            if (trimmed.isEmpty()) return null
            val parts = trimmed.split('.')
            if (parts.size < 2) return trimmed.toDoubleOrNull()
            val major = parts[0].takeWhile { it.isDigit() }
            val minor = parts[1].takeWhile { it.isDigit() }
            if (major.isEmpty() || minor.isEmpty()) return null
            return "$major.$minor".toDoubleOrNull()
        }

        fun isSupportedLibVersion(libVersion: Double): Boolean =
            libVersion >= LIB_VERSION_MIN && libVersion <= LIB_VERSION_MAX

        fun extractLanguageFromPackage(pkgName: String): String {
            // Standard Mihon extension package format: eu.kanade.tachiyomi.extension.<lang>.<name>
            val segments = pkgName.split('.')
            val extIndex = segments.indexOf("extension")
            return if (extIndex >= 0 && extIndex + 1 < segments.size) {
                segments[extIndex + 1].lowercase(Locale.ROOT)
            } else {
                "all"
            }
        }

        @Suppress("DEPRECATION")
        fun extractVersionCode(pkgInfo: PackageInfo): Long {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pkgInfo.longVersionCode
            } else {
                pkgInfo.versionCode.toLong()
            }
        }

        @Suppress("DEPRECATION")
        fun extractSignatureHash(pkgInfo: PackageInfo): SignatureExtractionResult {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val signingInfo = pkgInfo.signingInfo
                if (signingInfo != null) {
                    if (signingInfo.hasMultipleSigners()) {
                        return SignatureExtractionResult.Error("APK memiliki lebih dari satu penandatangan (ditolak demi keamanan).")
                    }
                    val certBytes = signingInfo.apkContentsSigners?.firstOrNull()?.toByteArray()
                        ?: signingInfo.signingCertificateHistory?.lastOrNull()?.toByteArray()
                        ?: return SignatureExtractionResult.Error("Sertifikat tanda tangan APK kosong.")
                    return SignatureExtractionResult.Success(sha256Hex(certBytes))
                }
            }
            val sigs = pkgInfo.signatures.orEmpty()
            if (sigs.isEmpty()) {
                return SignatureExtractionResult.Error("Sertifikat tanda tangan APK kosong.")
            }
            if (sigs.size > 1) {
                return SignatureExtractionResult.Error("APK memiliki lebih dari satu penandatangan (ditolak demi keamanan).")
            }
            return SignatureExtractionResult.Success(sha256Hex(sigs.first().toByteArray()))
        }

        fun sha256Hex(bytes: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            return digest.joinToString("") { "%02x".format(it) }
        }
    }
}
