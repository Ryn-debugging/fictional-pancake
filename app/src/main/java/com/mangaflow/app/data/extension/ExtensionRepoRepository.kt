package com.mangaflow.app.data.extension

import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.common.DispatcherProvider
import com.mangaflow.app.core.security.UrlSecurityPolicy
import com.mangaflow.app.domain.extension.AvailableExtension
import com.mangaflow.app.domain.extension.AvailableExtensionSource
import com.mangaflow.app.domain.extension.ExtensionRepo
import com.mangaflow.app.domain.extension.InstalledExtension
import java.io.ByteArrayInputStream
import java.io.File
import java.net.URL
import java.util.Locale
import java.util.zip.GZIPInputStream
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
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Manages user-configured external extension repositories supporting both:
 * - Legacy Mihon/Tachiyomi `index.min.json` (JSON array) + optional `repo.json`
 * - TachiyomiX 1.6+ index format (JSON object or Protobuf `index.pb`, optionally gzipped, with
 *   inline `extensionList` or external `extensionListUrl`)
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
     * Validates an HTTPS repository URL (accepting either the base URL or a full `.../index.min.json`,
     * `.../index.json`, `.../index.pb`, or `.../repo.json` URL), optionally fetches `repo.json` for
     * advisory metadata, and persists the repository.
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
     * Fetches and parses extensions across all configured user repositories.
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

        val candidates = listOf(
            "$base/index.min.json",
            "$base/index.pb",
            "$base/index.json"
        )
        var lastError: AppResult.Error? = null

        for (indexUrl in candidates) {
            val res = fetchSingleIndexUrl(indexUrl, base, allowExternalListRedirect = true)
            when (res) {
                is AppResult.Success -> {
                    if (res.data.isNotEmpty() || indexUrl == candidates.last()) {
                        return@withContext res
                    }
                    // Empty result on first candidate: try next fallback format
                }
                is AppResult.Error -> {
                    lastError = res
                }
            }
        }
        lastError ?: AppResult.Success(emptyList())
    }

    private fun fetchSingleIndexUrl(
        indexUrl: String,
        repoBaseUrl: String,
        allowExternalListRedirect: Boolean
    ): AppResult<List<AvailableExtension>> {
        val securityCheck = UrlSecurityPolicy.validateRemoteEndpointUrl(
            rawUrl = indexUrl,
            allowLocalCleartextHttp = false
        )
        if (securityCheck is AppResult.Error) {
            return AppResult.Error(securityCheck.message)
        }

        return try {
            val request = Request.Builder().url(indexUrl).get().build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@use AppResult.Error("HTTP ${response.code} saat memuat ${indexUrl.substringAfterLast('/')}")
                }
                val rawBytes = response.body?.bytes() ?: ByteArray(0)
                if (rawBytes.isEmpty()) {
                    return@use AppResult.Success(emptyList())
                }
                val bytes = maybeGunzip(rawBytes)
                val parsed = parseIndexBytes(bytes, repoBaseUrl)
                if (parsed.extensions.isNotEmpty()) {
                    return@use AppResult.Success(parsed.extensions)
                }
                val externalListUrl = parsed.extensionListUrl
                if (allowExternalListRedirect && !externalListUrl.isNullOrBlank()) {
                    return@use fetchSingleIndexUrl(
                        indexUrl = externalListUrl,
                        repoBaseUrl = repoBaseUrl,
                        allowExternalListRedirect = false
                    )
                }
                AppResult.Success(emptyList())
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

    internal data class ParsedIndexResult(
        val extensions: List<AvailableExtension>,
        val extensionListUrl: String? = null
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

        private val INDEX_SUFFIXES = listOf(
            "/index.min.json.gz",
            "/index.min.json",
            "/index.json.gz",
            "/index.json",
            "/index.pb.gz",
            "/index.pb",
            "/repo.json"
        )

        /**
         * Normalizes a repository URL by trimming whitespace, stripping known index/repo file
         * suffixes (`/index.min.json`, `/index.json`, `/index.pb`, `/repo.json`, `.gz`), and
         * removing trailing slashes.
         */
        fun normalizeRepoBaseUrl(rawUrl: String): String? {
            val trimmed = rawUrl.trim()
            if (trimmed.isEmpty()) return null
            val parsed = runCatching { URL(trimmed) }.getOrNull() ?: return null
            if (!parsed.protocol.equals("https", ignoreCase = true)) return null
            if (parsed.host.isNullOrBlank()) return null

            var cleaned = trimmed.substringBefore('?').substringBefore('#').trimEnd('/')
            for (suffix in INDEX_SUFFIXES) {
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

        internal fun maybeGunzip(rawBytes: ByteArray): ByteArray {
            if (rawBytes.size >= 2 &&
                rawBytes[0] == 0x1f.toByte() &&
                rawBytes[1] == 0x8b.toByte()
            ) {
                return runCatching {
                    GZIPInputStream(ByteArrayInputStream(rawBytes)).use { it.readBytes() }
                }.getOrDefault(rawBytes)
            }
            return rawBytes
        }

        /**
         * Parses raw index bytes in either JSON (legacy array or TachiyomiX JSON object) or
         * TachiyomiX Protobuf (`index.pb`) format.
         */
        internal fun parseIndexBytes(bytes: ByteArray, repoBaseUrl: String): ParsedIndexResult {
            if (bytes.isEmpty()) return ParsedIndexResult(emptyList())
            val firstNonWs = bytes.firstOrNull { b ->
                val c = b.toInt() and 0xFF
                c != ' '.code && c != '\n'.code && c != '\r'.code && c != '\t'.code
            }?.toInt()?.and(0xFF)

            if (firstNonWs == '['.code || firstNonWs == '{'.code) {
                val rawJson = bytes.toString(Charsets.UTF_8)
                return parseIndexJsonInternal(rawJson, repoBaseUrl)
            }
            return parseTachiyomiXProtobuf(bytes, repoBaseUrl)
        }

        /**
         * Tolerant JSON index parser supporting both:
         * 1. Legacy Mihon/Tachiyomi `index.min.json` (root `JsonArray`)
         * 2. TachiyomiX 1.6+ JSON `Index` (root `JsonObject` with `extensionList.extensions` or `extensions`)
         */
        fun parseIndexJson(rawJson: String, repoBaseUrl: String): List<AvailableExtension> {
            return parseIndexJsonInternal(rawJson, repoBaseUrl).extensions
        }

        internal fun parseIndexJsonInternal(rawJson: String, repoBaseUrl: String): ParsedIndexResult {
            if (rawJson.isBlank()) return ParsedIndexResult(emptyList())
            val parser = Json {
                ignoreUnknownKeys = true
                isLenient = true
            }
            val root = runCatching { parser.parseToJsonElement(rawJson) }.getOrNull()
                ?: return ParsedIndexResult(emptyList())
            val normalizedBase = repoBaseUrl.trimEnd('/')

            return when (root) {
                is JsonArray -> ParsedIndexResult(parseLegacyExtensionArray(root, normalizedBase))
                is JsonObject -> parseTachiyomiXJsonObject(root, normalizedBase)
                else -> ParsedIndexResult(emptyList())
            }
        }

        private fun parseLegacyExtensionArray(
            array: JsonArray,
            normalizedBase: String
        ): List<AvailableExtension> {
            return array.mapNotNull { element ->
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

        private fun parseTachiyomiXJsonObject(
            root: JsonObject,
            normalizedBase: String
        ): ParsedIndexResult {
            val extensionListObj = root["extensionList"] as? JsonObject
            val extensionsArray = (extensionListObj?.get("extensions") as? JsonArray)
                ?: (root["extensions"] as? JsonArray)
            val extensionListUrl = root.stringOrNull("extensionListUrl")

            if (extensionsArray == null) {
                return ParsedIndexResult(emptyList(), extensionListUrl = extensionListUrl)
            }

            val parsed = extensionsArray.mapNotNull { element ->
                val obj = element as? JsonObject ?: return@mapNotNull null
                val pkgName = obj.stringOrNull("packageName")
                    ?: obj.stringOrNull("pkg")
                    ?: return@mapNotNull null
                val resourcesObj = obj["resources"] as? JsonObject
                val directApkUrl = resourcesObj?.stringOrNull("apkUrl")
                val fallbackApkName = obj.stringOrNull("apk")
                val apkUrl = directApkUrl
                    ?: fallbackApkName?.let { resolveApkUrl(normalizedBase, it) }
                    ?: return@mapNotNull null
                val apkName = fallbackApkName
                    ?: apkUrl.substringAfterLast('/').substringBefore('?').ifBlank { "$pkgName.apk" }
                val iconUrl = resourcesObj?.stringOrNull("iconUrl")
                    ?: resolveIconUrl(normalizedBase, pkgName)
                val name = (obj.stringOrNull("name") ?: pkgName)
                    .removePrefix(ExtensionLoader.EXTENSION_NAME_PREFIX)
                    .trim()
                    .ifEmpty { pkgName }
                val versionName = obj.stringOrNull("versionName")
                    ?: obj.stringOrNull("version")
                    ?: "0.0.0"
                val versionCode = obj.longOrNull("versionCode")
                    ?: obj.longOrNull("code")
                    ?: 0L
                val isNsfw = obj.contentWarningIsNsfw()
                val sources = (obj["sources"] as? JsonArray)?.mapNotNull { srcEl ->
                    val srcObj = srcEl as? JsonObject ?: return@mapNotNull null
                    val srcId = srcObj.primitiveContentOrNull("id") ?: return@mapNotNull null
                    val srcName = srcObj.stringOrNull("name") ?: name
                    val srcLang = (srcObj.stringOrNull("language") ?: srcObj.stringOrNull("lang"))
                        ?.lowercase(Locale.ROOT)
                        ?: "all"
                    val srcBaseUrl = srcObj.stringOrNull("homeUrl")
                        ?: srcObj.stringOrNull("baseUrl")
                        ?: ""
                    AvailableExtensionSource(
                        id = srcId,
                        name = srcName,
                        lang = srcLang,
                        baseUrl = srcBaseUrl
                    )
                }.orEmpty()
                val lang = obj.stringOrNull("lang")?.lowercase(Locale.ROOT)
                    ?: inferExtensionLanguage(pkgName, sources)

                AvailableExtension(
                    pkgName = pkgName,
                    name = name,
                    apkName = apkName,
                    lang = lang,
                    versionName = versionName,
                    versionCode = versionCode,
                    isNsfw = isNsfw,
                    repoBaseUrl = normalizedBase,
                    apkUrl = apkUrl,
                    iconUrl = iconUrl,
                    sources = sources
                )
            }
            return ParsedIndexResult(parsed, extensionListUrl = extensionListUrl)
        }

        private fun inferExtensionLanguage(
            pkgName: String,
            sources: List<AvailableExtensionSource>
        ): String {
            val distinctLangs = sources.map { it.lang.lowercase(Locale.ROOT) }.filter { it.isNotBlank() }.distinct()
            return when {
                distinctLangs.size == 1 -> distinctLangs.first()
                distinctLangs.size > 1 -> "all"
                else -> ExtensionLoader.extractLanguageFromPackage(pkgName)
            }
        }

        // ---- Minimal zero-dependency Proto3 decoder for TachiyomiX `index.proto` ----

        internal fun parseTachiyomiXProtobuf(bytes: ByteArray, repoBaseUrl: String): ParsedIndexResult {
            val normalizedBase = repoBaseUrl.trimEnd('/')
            return runCatching {
                val reader = ProtoWireReader(bytes)
                val extensions = mutableListOf<AvailableExtension>()
                var extensionListUrl: String? = null

                // Supports either root `Index` (field 101 = ExtensionList, field 102 = extensionListUrl)
                // or standalone `ExtensionList` (field 1 = repeated Extension)
                var sawIndexWrapper = false
                val standaloneListCandidates = mutableListOf<ByteArray>()

                while (!reader.isAtEnd()) {
                    val tag = reader.readVarint()
                    val fieldNumber = (tag ushr 3).toInt()
                    val wireType = (tag and 0x7L).toInt()
                    when {
                        fieldNumber == 101 && wireType == 2 -> {
                            sawIndexWrapper = true
                            val listBytes = reader.readBytes()
                            extensions.addAll(parseProtoExtensionList(listBytes, normalizedBase))
                        }
                        fieldNumber == 102 && wireType == 2 -> {
                            sawIndexWrapper = true
                            extensionListUrl = reader.readString()
                        }
                        fieldNumber == 1 && wireType == 2 -> {
                            standaloneListCandidates.add(reader.readBytes())
                        }
                        else -> reader.skipField(wireType)
                    }
                }

                if (!sawIndexWrapper && standaloneListCandidates.isNotEmpty()) {
                    for (extBytes in standaloneListCandidates) {
                        parseProtoExtension(extBytes, normalizedBase)?.let(extensions::add)
                    }
                }
                ParsedIndexResult(extensions, extensionListUrl = extensionListUrl)
            }.getOrElse { ParsedIndexResult(emptyList()) }
        }

        private fun parseProtoExtensionList(bytes: ByteArray, normalizedBase: String): List<AvailableExtension> {
            val reader = ProtoWireReader(bytes)
            val result = mutableListOf<AvailableExtension>()
            while (!reader.isAtEnd()) {
                val tag = reader.readVarint()
                val fieldNumber = (tag ushr 3).toInt()
                val wireType = (tag and 0x7L).toInt()
                if (fieldNumber == 1 && wireType == 2) {
                    parseProtoExtension(reader.readBytes(), normalizedBase)?.let(result::add)
                } else {
                    reader.skipField(wireType)
                }
            }
            return result
        }

        private fun parseProtoExtension(bytes: ByteArray, normalizedBase: String): AvailableExtension? {
            val reader = ProtoWireReader(bytes)
            var name = ""
            var pkgName = ""
            var apkUrl = ""
            var iconUrl = ""
            var versionCode = 0L
            var versionName = "0.0.0"
            var contentWarning = 0
            val sources = mutableListOf<AvailableExtensionSource>()

            while (!reader.isAtEnd()) {
                val tag = reader.readVarint()
                val fieldNumber = (tag ushr 3).toInt()
                val wireType = (tag and 0x7L).toInt()
                when {
                    fieldNumber == 1 && wireType == 2 -> name = reader.readString()
                    fieldNumber == 2 && wireType == 2 -> pkgName = reader.readString()
                    fieldNumber == 3 && wireType == 2 -> {
                        val resReader = ProtoWireReader(reader.readBytes())
                        while (!resReader.isAtEnd()) {
                            val rTag = resReader.readVarint()
                            val rField = (rTag ushr 3).toInt()
                            val rWire = (rTag and 0x7L).toInt()
                            when {
                                rField == 1 && rWire == 2 -> apkUrl = resReader.readString()
                                rField == 2 && rWire == 2 -> iconUrl = resReader.readString()
                                else -> resReader.skipField(rWire)
                            }
                        }
                    }
                    fieldNumber == 5 && wireType == 0 -> versionCode = reader.readVarint()
                    fieldNumber == 6 && wireType == 2 -> versionName = reader.readString()
                    fieldNumber == 7 && wireType == 0 -> contentWarning = reader.readVarint().toInt()
                    fieldNumber == 8 && wireType == 2 -> {
                        parseProtoSource(reader.readBytes())?.let(sources::add)
                    }
                    else -> reader.skipField(wireType)
                }
            }

            if (pkgName.isBlank() || apkUrl.isBlank()) return null
            val cleanName = name.removePrefix(ExtensionLoader.EXTENSION_NAME_PREFIX).trim().ifEmpty { pkgName }
            val apkName = apkUrl.substringAfterLast('/').substringBefore('?').ifBlank { "$pkgName.apk" }
            val resolvedIcon = iconUrl.ifBlank { resolveIconUrl(normalizedBase, pkgName) }
            val lang = inferExtensionLanguage(pkgName, sources)

            return AvailableExtension(
                pkgName = pkgName,
                name = cleanName,
                apkName = apkName,
                lang = lang,
                versionName = versionName,
                versionCode = versionCode,
                isNsfw = contentWarning >= 3,
                repoBaseUrl = normalizedBase,
                apkUrl = apkUrl,
                iconUrl = resolvedIcon,
                sources = sources
            )
        }

        private fun parseProtoSource(bytes: ByteArray): AvailableExtensionSource? {
            val reader = ProtoWireReader(bytes)
            var id: Long? = null
            var name = ""
            var language = "all"
            var homeUrl = ""

            while (!reader.isAtEnd()) {
                val tag = reader.readVarint()
                val fieldNumber = (tag ushr 3).toInt()
                val wireType = (tag and 0x7L).toInt()
                when {
                    fieldNumber == 1 && wireType == 0 -> id = reader.readVarint()
                    fieldNumber == 2 && wireType == 2 -> name = reader.readString()
                    fieldNumber == 3 && wireType == 2 -> language = reader.readString().lowercase(Locale.ROOT)
                    fieldNumber == 4 && wireType == 2 -> homeUrl = reader.readString()
                    else -> reader.skipField(wireType)
                }
            }
            val resolvedId = id ?: return null
            return AvailableExtensionSource(
                id = resolvedId.toString(),
                name = name.ifBlank { resolvedId.toString() },
                lang = language.ifBlank { "all" },
                baseUrl = homeUrl
            )
        }

        private class ProtoWireReader(private val data: ByteArray) {
            private var pos = 0

            fun isAtEnd(): Boolean = pos >= data.size

            fun readVarint(): Long {
                var result = 0L
                var shift = 0
                while (pos < data.size && shift < 64) {
                    val b = data[pos++].toInt() and 0xFF
                    result = result or ((b and 0x7F).toLong() shl shift)
                    if ((b and 0x80) == 0) return result
                    shift += 7
                }
                throw IllegalArgumentException("Truncated protobuf varint")
            }

            fun readBytes(): ByteArray {
                val length = readVarint().toInt()
                if (length < 0 || pos + length > data.size) {
                    throw IllegalArgumentException("Invalid protobuf length: $length")
                }
                val slice = data.copyOfRange(pos, pos + length)
                pos += length
                return slice
            }

            fun readString(): String = readBytes().toString(Charsets.UTF_8)

            fun skipField(wireType: Int) {
                when (wireType) {
                    0 -> readVarint()
                    1 -> {
                        if (pos + 8 > data.size) throw IllegalArgumentException("Truncated fixed64")
                        pos += 8
                    }
                    2 -> {
                        val length = readVarint().toInt()
                        if (length < 0 || pos + length > data.size) {
                            throw IllegalArgumentException("Truncated length-delimited field")
                        }
                        pos += length
                    }
                    5 -> {
                        if (pos + 4 > data.size) throw IllegalArgumentException("Truncated fixed32")
                        pos += 4
                    }
                    else -> throw IllegalArgumentException("Unsupported protobuf wire type: $wireType")
                }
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
                    ?: meta.stringOrNull("signingKey")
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

        private fun JsonObject.contentWarningIsNsfw(): Boolean {
            val cw = primitiveContentOrNull("contentWarning")?.uppercase(Locale.ROOT)
            if (cw != null) {
                return cw == "CONTENT_WARNING_NSFW" || cw == "NSFW" || cw == "3"
            }
            return nsfwFlag("nsfw")
        }
    }
}
