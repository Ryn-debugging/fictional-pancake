package com.mangaflow.app.data.extension

import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.common.DispatcherProvider
import com.mangaflow.app.core.security.UrlSecurityPolicy
import com.mangaflow.app.domain.extension.AvailableExtension
import com.mangaflow.app.domain.extension.AvailableExtensionSource
import com.mangaflow.app.domain.extension.ExtensionRepo
import com.mangaflow.app.domain.extension.InstalledExtension
import java.io.File
import java.net.URL
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Manages user-configured external extension repositories (`index.min.json` + optional `repo.json`).
 *
 * Neutral by design: the default repository list is always empty; zero third-party repository URLs
 * are bundled inside MangaFlow.
 */
class ExtensionRepoRepository(
    private val storageFile: File,
    private val httpClient: OkHttpClient,
    private val dispatchers: DispatcherProvider
) {

    private val mutex = Mutex()
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        prettyPrint = true
    }

    private val _repos = MutableStateFlow<List<ExtensionRepo>>(emptyList())
    val repos: StateFlow<List<ExtensionRepo>> = _repos.asStateFlow()

    @Serializable
    private data class RepoStoragePayload(
        val repos: List<ExtensionRepo> = emptyList()
    )

    suspend fun loadRepos(): List<ExtensionRepo> = withContext(dispatchers.io) {
        mutex.withLock {
            val loaded = readFromDisk()
            _repos.value = loaded
            loaded
        }
    }

    /**
     * Validates an HTTPS repository URL (accepting either the base URL or a full `.../index.min.json`
     * URL), optionally fetches `repo.json` for advisory metadata, and persists the repository.
     */
    suspend fun addRepo(rawUrl: String): AppResult<ExtensionRepo> = withContext(dispatchers.io) {
        val normalizedBase = normalizeRepoBaseUrl(rawUrl)
            ?: return@withContext AppResult.Error("URL repositori tidak valid. Gunakan URL HTTPS yang valid.")

        val securityCheck = UrlSecurityPolicy.validateRemoteEndpointUrl(
            rawUrl = normalizedBase,
            allowLocalCleartextHttp = false
        )
        if (securityCheck is AppResult.Error) {
            return@withContext AppResult.Error(
                "Hanya URL HTTPS publik yang diizinkan untuk repositori ekstensi: ${securityCheck.message}"
            )
        }

        // Probe repo.json (optional metadata; advisory only — user trust is still required)
        val repoMeta = runCatching { fetchRepoMetadata(normalizedBase) }.getOrNull()
        val hostFallback = runCatching { URL(normalizedBase).host }.getOrDefault(normalizedBase)
        val newRepo = ExtensionRepo(
            baseUrl = normalizedBase,
            name = repoMeta?.name?.takeIf { it.isNotBlank() } ?: hostFallback,
            website = repoMeta?.website?.takeIf { it.isNotBlank() },
            signingKeyFingerprint = repoMeta?.signingKeyFingerprint?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() },
            addedAtMillis = System.currentTimeMillis()
        )

        mutex.withLock {
            val existing = readFromDisk()
            if (existing.any { it.baseUrl.equals(normalizedBase, ignoreCase = true) }) {
                return@withContext AppResult.Error("Repositori ini sudah terdaftar.")
            }
            val updated = existing + newRepo
            writeToDisk(updated)
            _repos.value = updated
        }
        AppResult.Success(newRepo)
    }

    suspend fun removeRepo(baseUrl: String): Boolean = withContext(dispatchers.io) {
        val target = normalizeRepoBaseUrl(baseUrl) ?: baseUrl.trim().trimEnd('/')
        mutex.withLock {
            val existing = readFromDisk()
            val updated = existing.filterNot { it.baseUrl.equals(target, ignoreCase = true) }
            if (updated.size == existing.size) return@withContext false
            writeToDisk(updated)
            _repos.value = updated
            true
        }
    }

    /**
     * Fetches and parses `index.min.json` across all configured user repositories.
     */
    suspend fun fetchAllAvailableExtensions(): AppResult<List<AvailableExtension>> = withContext(dispatchers.io) {
        val currentRepos = mutex.withLock {
            val disk = readFromDisk()
            _repos.value = disk
            disk
        }
        if (currentRepos.isEmpty()) {
            return@withContext AppResult.Success(emptyList())
        }

        val combined = mutableListOf<AvailableExtension>()
        val errors = mutableListOf<String>()
        for (repo in currentRepos) {
            when (val res = fetchRepoIndex(repo.baseUrl)) {
                is AppResult.Success -> combined.addAll(res.data)
                is AppResult.Error -> errors.add("${repo.name}: ${res.message}")
            }
        }
        if (combined.isEmpty() && errors.isNotEmpty()) {
            AppResult.Error(errors.joinToString("; "))
        } else {
            AppResult.Success(
                combined.distinctBy { "${it.pkgName}@${it.versionCode}@${it.repoBaseUrl}" }
                    .sortedBy { it.name.lowercase(Locale.ROOT) }
            )
        }
    }

    suspend fun fetchRepoIndex(repoBaseUrl: String): AppResult<List<AvailableExtension>> = withContext(dispatchers.io) {
        val base = normalizeRepoBaseUrl(repoBaseUrl)
            ?: return@withContext AppResult.Error("URL repositori tidak valid")
        val indexUrl = "$base/index.min.json"
        val securityCheck = UrlSecurityPolicy.validateRemoteEndpointUrl(
            rawUrl = indexUrl,
            allowLocalCleartextHttp = false
        )
        if (securityCheck is AppResult.Error) {
            return@withContext AppResult.Error(securityCheck.message)
        }

        return@withContext try {
            val request = Request.Builder().url(indexUrl).get().build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@use AppResult.Error("HTTP ${response.code} saat memuat index.min.json")
                }
                val body = response.body?.string().orEmpty()
                AppResult.Success(parseIndexJson(body, base))
            }
        } catch (t: Throwable) {
            AppResult.Error("Gagal memuat repositori: ${t.message ?: t::class.java.simpleName}", t)
        }
    }

    internal data class RepoMetaDto(
        val name: String? = null,
        val website: String? = null,
        val signingKeyFingerprint: String? = null
    )

    private fun fetchRepoMetadata(normalizedBaseUrl: String): RepoMetaDto? {
        val repoJsonUrl = "$normalizedBaseUrl/repo.json"
        val request = Request.Builder().url(repoJsonUrl).get().build()
        return httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@use null
            val raw = response.body?.string().orEmpty()
            if (raw.isBlank()) return@use null
            parseRepoMetadataJson(raw)
        }
    }

    private fun readFromDisk(): List<ExtensionRepo> {
        if (!storageFile.exists()) return emptyList()
        return runCatching {
            val text = storageFile.readText()
            if (text.isBlank()) emptyList()
            else json.decodeFromString<RepoStoragePayload>(text).repos
        }.getOrElse { emptyList() }
    }

    private fun writeToDisk(repos: List<ExtensionRepo>) {
        storageFile.parentFile?.mkdirs()
        val tmp = File(storageFile.parentFile, "${storageFile.name}.tmp")
        tmp.writeText(json.encodeToString(RepoStoragePayload(repos)))
        if (!tmp.renameTo(storageFile)) {
            storageFile.writeText(json.encodeToString(RepoStoragePayload(repos)))
            tmp.delete()
        }
    }

    companion object {
        const val DEFAULT_FILE_NAME: String = "extension_repos.json"

        /**
         * Normalizes a repository URL by trimming whitespace, stripping `/index.min.json`,
         * `/index.json`, or `/repo.json` suffixes, and removing trailing slashes.
         */
        fun normalizeRepoBaseUrl(rawUrl: String): String? {
            val trimmed = rawUrl.trim()
            if (trimmed.isEmpty()) return null
            val parsed = runCatching { URL(trimmed) }.getOrNull() ?: return null
            if (!parsed.protocol.equals("https", ignoreCase = true)) return null
            if (parsed.host.isNullOrBlank()) return null

            var cleaned = trimmed.substringBefore('?').substringBefore('#').trimEnd('/')
            for (suffix in listOf("/index.min.json", "/index.json", "/repo.json")) {
                if (cleaned.endsWith(suffix, ignoreCase = true)) {
                    cleaned = cleaned.dropLast(suffix.length).trimEnd('/')
                }
            }
            return cleaned.takeIf { it.isNotBlank() }
        }

        fun resolveApkUrl(repoBaseUrl: String, apkName: String): String =
            "${repoBaseUrl.trimEnd('/')}/apk/${apkName.trimStart('/')}"

        fun resolveIconUrl(repoBaseUrl: String, pkgName: String): String =
            "${repoBaseUrl.trimEnd('/')}/icon/${pkgName.trim()}.png"

        /**
         * Tolerant `index.min.json` parser accepting `id` as string or number, and `nsfw` as
         * integer (`0`/`1`), string (`"0"`/`"1"`), or boolean.
         */
        fun parseIndexJson(rawJson: String, repoBaseUrl: String): List<AvailableExtension> {
            if (rawJson.isBlank()) return emptyList()
            val parser = Json {
                ignoreUnknownKeys = true
                isLenient = true
            }
            val root = parser.parseToJsonElement(rawJson)
            if (root !is JsonArray) return emptyList()
            val normalizedBase = repoBaseUrl.trimEnd('/')

            return root.mapNotNull { element ->
                val obj = element as? JsonObject ?: return@mapNotNull null
                val pkgName = obj.stringOrNull("pkg") ?: return@mapNotNull null
                val apkName = obj.stringOrNull("apk") ?: return@mapNotNull null
                val name = (obj.stringOrNull("name") ?: pkgName)
                    .removePrefix(ExtensionLoader.EXTENSION_NAME_PREFIX)
                    .trim()
                    .ifEmpty { pkgName }
                val lang = obj.stringOrNull("lang")?.lowercase(Locale.ROOT) ?: "all"
                val versionName = obj.stringOrNull("version") ?: "0.0.0"
                val versionCode = obj.longOrNull("code") ?: 0L
                val isNsfw = obj.nsfwFlag("nsfw")
                val sources = (obj["sources"] as? JsonArray)?.mapNotNull { srcEl ->
                    val srcObj = srcEl as? JsonObject ?: return@mapNotNull null
                    val srcId = srcObj.primitiveContentOrNull("id") ?: return@mapNotNull null
                    val srcName = srcObj.stringOrNull("name") ?: name
                    val srcLang = srcObj.stringOrNull("lang")?.lowercase(Locale.ROOT) ?: lang
                    val srcBaseUrl = srcObj.stringOrNull("baseUrl").orEmpty()
                    AvailableExtensionSource(
                        id = srcId,
                        name = srcName,
                        lang = srcLang,
                        baseUrl = srcBaseUrl
                    )
                }.orEmpty()

                AvailableExtension(
                    pkgName = pkgName,
                    name = name,
                    apkName = apkName,
                    lang = lang,
                    versionName = versionName,
                    versionCode = versionCode,
                    isNsfw = isNsfw,
                    repoBaseUrl = normalizedBase,
                    apkUrl = resolveApkUrl(normalizedBase, apkName),
                    iconUrl = resolveIconUrl(normalizedBase, pkgName),
                    sources = sources
                )
            }
        }

        internal fun parseRepoMetadataJson(rawJson: String): RepoMetaDto? {
            val parser = Json {
                ignoreUnknownKeys = true
                isLenient = true
            }
            val root = runCatching { parser.parseToJsonElement(rawJson).jsonObject }.getOrNull() ?: return null
            val meta = (root["meta"] as? JsonObject) ?: root
            return RepoMetaDto(
                name = meta.stringOrNull("name"),
                website = meta.stringOrNull("website"),
                signingKeyFingerprint = meta.stringOrNull("signingKeyFingerprint")
            )
        }

        /**
         * Matches installed extensions against available repository entries to flag updates
         * whenever `available.versionCode > installed.versionCode`.
         */
        fun attachUpdateMetadata(
            installed: List<InstalledExtension>,
            available: List<AvailableExtension>
        ): List<InstalledExtension> {
            if (available.isEmpty()) return installed
            val bestByPkg = available
                .groupBy { it.pkgName }
                .mapValues { (_, list) -> list.maxBy { it.versionCode } }
            return installed.map { ext ->
                val candidate = bestByPkg[ext.pkgName]
                if (candidate != null && candidate.versionCode > ext.versionCode) {
                    ext.copy(hasUpdate = true, availableUpdate = candidate)
                } else {
                    ext.copy(hasUpdate = false, availableUpdate = null)
                }
            }
        }

        private fun JsonObject.primitiveContentOrNull(key: String): String? {
            val el: JsonElement = this[key] ?: return null
            val prim = el as? JsonPrimitive ?: return null
            return prim.content.trim().takeIf { it.isNotEmpty() && it != "null" }
        }

        private fun JsonObject.stringOrNull(key: String): String? = primitiveContentOrNull(key)

        private fun JsonObject.longOrNull(key: String): Long? =
            primitiveContentOrNull(key)?.toLongOrNull()

        private fun JsonObject.nsfwFlag(key: String): Boolean {
            val raw = primitiveContentOrNull(key)?.lowercase(Locale.ROOT) ?: return false
            return raw == "1" || raw == "true"
        }
    }
}
