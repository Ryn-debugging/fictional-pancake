package com.mangaflow.app.data.extension

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.common.DispatcherProvider
import com.mangaflow.app.core.security.UrlSecurityPolicy
import com.mangaflow.app.domain.extension.AvailableExtension
import com.mangaflow.app.domain.extension.ExtensionInstallState
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Downloads, verifies (package name, versionCode, `tachiyomi.extension` feature, signing
 * certificate consistency), and installs/uninstalls external extension APKs using Android's
 * [PackageInstaller] session API (with `FileProvider` `ACTION_VIEW` fallback).
 */
class ExtensionApkInstaller(
    private val context: Context,
    private val httpClient: OkHttpClient,
    private val dispatchers: DispatcherProvider,
    private val apkCacheDirOverride: File? = null
) {

    private val apkCacheDir: File
        get() = (apkCacheDirOverride ?: File(context.cacheDir, APK_CACHE_DIR_NAME)).apply { mkdirs() }

    suspend fun downloadAndInstall(
        extension: AvailableExtension,
        installedSignatureHash: String? = null,
        onStateChanged: (ExtensionInstallState) -> Unit = {}
    ): AppResult<Unit> = withContext(dispatchers.io) {
        val securityCheck = UrlSecurityPolicy.validateRemoteEndpointUrl(
            rawUrl = extension.apkUrl,
            allowLocalCleartextHttp = false
        )
        if (securityCheck is AppResult.Error) {
            onStateChanged(ExtensionInstallState.ERROR)
            return@withContext AppResult.Error("URL APK tidak valid: ${securityCheck.message}")
        }

        val safeFileName = "${extension.pkgName.replace(Regex("[^A-Za-z0-9._-]"), "_")}_${extension.versionCode}.apk"
        val apkFile = File(apkCacheDir, safeFileName)
        var keepFileForFallback = false

        try {
            onStateChanged(ExtensionInstallState.DOWNLOADING)
            val downloadResult = downloadApkBounded(extension.apkUrl, apkFile)
            if (downloadResult is AppResult.Error) {
                onStateChanged(ExtensionInstallState.ERROR)
                return@withContext downloadResult
            }

            onStateChanged(ExtensionInstallState.VERIFYING)
            val verifyResult = verifyDownloadedApk(
                apkFile = apkFile,
                expectedPkgName = extension.pkgName,
                expectedVersionCode = extension.versionCode,
                existingInstalledSignatureHash = installedSignatureHash
            )
            if (verifyResult is AppResult.Error) {
                onStateChanged(ExtensionInstallState.ERROR)
                return@withContext verifyResult
            }

            onStateChanged(ExtensionInstallState.INSTALLING)
            val sessionResult = commitPackageInstallerSession(apkFile, extension.pkgName)
            if (sessionResult is AppResult.Success) {
                return@withContext AppResult.Success(Unit)
            }

            // Fallback to ACTION_VIEW via scoped FileProvider if PackageInstaller session fails
            val fallbackResult = launchActionViewFallback(apkFile)
            if (fallbackResult is AppResult.Success) {
                keepFileForFallback = true
                return@withContext AppResult.Success(Unit)
            }

            onStateChanged(ExtensionInstallState.ERROR)
            fallbackResult
        } catch (t: Throwable) {
            onStateChanged(ExtensionInstallState.ERROR)
            AppResult.Error("Gagal memasang ekstensi: ${t.message ?: t::class.java.simpleName}", t)
        } finally {
            if (!keepFileForFallback) {
                runCatching { apkFile.delete() }
            }
        }
    }

    fun uninstall(pkgName: String): AppResult<Unit> {
        return try {
            val intent = Intent(Intent.ACTION_DELETE).apply {
                data = Uri.parse("package:$pkgName")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            AppResult.Success(Unit)
        } catch (t: Throwable) {
            AppResult.Error("Gagal membuka dialog uninstall: ${t.message ?: t::class.java.simpleName}", t)
        }
    }

    fun cleanupStaleCachedApks() {
        runCatching {
            apkCacheDir.listFiles()?.forEach { file ->
                if (file.isFile && file.name.endsWith(".apk")) {
                    file.delete()
                }
            }
        }
    }

    internal fun downloadApkBounded(apkUrl: String, targetFile: File): AppResult<File> {
        val request = Request.Builder().url(apkUrl).get().build()
        return try {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@use AppResult.Error("Gagal mengunduh APK (HTTP ${response.code})")
                }
                val contentLength = response.body?.contentLength() ?: -1L
                if (contentLength > MAX_APK_SIZE_BYTES) {
                    return@use AppResult.Error("Ukuran APK melebihi batas maksimum 32 MiB.")
                }
                val bodyStream = response.body?.byteStream()
                    ?: return@use AppResult.Error("Respons APK kosong.")

                var totalBytes = 0L
                val buffer = ByteArray(16 * 1024)
                FileOutputStream(targetFile).use { out ->
                    while (true) {
                        val read = bodyStream.read(buffer)
                        if (read == -1) break
                        totalBytes += read
                        if (totalBytes > MAX_APK_SIZE_BYTES) {
                            return@use AppResult.Error("Ukuran APK melebihi batas maksimum 32 MiB.")
                        }
                        out.write(buffer, 0, read)
                    }
                    out.flush()
                }
                if (totalBytes == 0L) {
                    return@use AppResult.Error("File APK yang diunduh kosong.")
                }
                AppResult.Success(targetFile)
            }
        } catch (t: Throwable) {
            AppResult.Error("Gagal mengunduh APK: ${t.message ?: t::class.java.simpleName}", t)
        }
    }

    /**
     * Verifies a downloaded APK via [PackageManager.getPackageArchiveInfo] before handing it to
     * the system installer.
     */
    @Suppress("DEPRECATION")
    internal fun verifyDownloadedApk(
        apkFile: File,
        expectedPkgName: String,
        expectedVersionCode: Long,
        existingInstalledSignatureHash: String? = null
    ): AppResult<String> {
        val pm = context.packageManager
        val flags = ExtensionLoader.PACKAGE_FLAGS
        val archiveInfo: PackageInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            pm.getPackageArchiveInfo(apkFile.absolutePath, flags)
        } ?: return AppResult.Error("File bukan APK Android yang valid.")

        if (archiveInfo.packageName != expectedPkgName) {
            return AppResult.Error(
                "Nama paket APK (${archiveInfo.packageName}) tidak cocok dengan indeks ($expectedPkgName)."
            )
        }

        val actualVersionCode = ExtensionLoader.extractVersionCode(archiveInfo)
        if (expectedVersionCode > 0L && actualVersionCode != expectedVersionCode) {
            return AppResult.Error(
                "VersionCode APK ($actualVersionCode) tidak cocok dengan indeks ($expectedVersionCode)."
            )
        }

        if (!ExtensionLoader.isExtensionPackage(archiveInfo)) {
            return AppResult.Error("APK tidak memiliki fitur/metadata ekstensi tachiyomi.extension.")
        }

        val sigResult = ExtensionLoader.extractSignatureHash(archiveInfo)
        if (sigResult is ExtensionLoader.SignatureExtractionResult.Error) {
            return AppResult.Error(sigResult.reason)
        }
        val downloadedSig = (sigResult as ExtensionLoader.SignatureExtractionResult.Success).sha256Hex

        if (!existingInstalledSignatureHash.isNullOrBlank() &&
            !downloadedSig.equals(existingInstalledSignatureHash, ignoreCase = true)
        ) {
            return AppResult.Error(
                "Tanda tangan APK pembaruan berbeda dari ekstensi yang terpasang (ditolak demi keamanan)."
            )
        }

        return AppResult.Success(downloadedSig)
    }

    private fun commitPackageInstallerSession(apkFile: File, pkgName: String): AppResult<Unit> {
        return try {
            val packageInstaller = context.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(pkgName)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
                }
            }
            val sessionId = packageInstaller.createSession(params)
            packageInstaller.openSession(sessionId).use { session ->
                apkFile.inputStream().use { input ->
                    session.openWrite("extension.apk", 0L, apkFile.length()).use { output ->
                        input.copyTo(output)
                        session.fsync(output)
                    }
                }
                val callbackIntent = Intent(ACTION_INSTALL_RESULT).apply {
                    setPackage(context.packageName)
                    putExtra(EXTRA_PACKAGE_NAME, pkgName)
                }
                val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                } else {
                    PendingIntent.FLAG_UPDATE_CURRENT
                }
                val pendingIntent = PendingIntent.getBroadcast(
                    context,
                    sessionId,
                    callbackIntent,
                    flags
                )
                session.commit(pendingIntent.intentSender)
            }
            AppResult.Success(Unit)
        } catch (t: Throwable) {
            AppResult.Error("PackageInstaller session gagal: ${t.message ?: t::class.java.simpleName}", t)
        }
    }

    private fun launchActionViewFallback(apkFile: File): AppResult<Unit> {
        return try {
            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, APK_MIME_TYPE)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            AppResult.Success(Unit)
        } catch (t: Throwable) {
            AppResult.Error("Fallback installer gagal: ${t.message ?: t::class.java.simpleName}", t)
        }
    }

    companion object {
        const val APK_CACHE_DIR_NAME: String = "extension_apks"
        const val MAX_APK_SIZE_BYTES: Long = 32L * 1024L * 1024L // 32 MiB
        const val APK_MIME_TYPE: String = "application/vnd.android.package-archive"
        const val ACTION_INSTALL_RESULT: String = "com.mangaflow.app.action.EXTENSION_INSTALL_RESULT"
        const val EXTRA_PACKAGE_NAME: String = "extra_pkg_name"
    }
}
