package com.mangaflow.app.core.security

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.domain.source.SourceError
import com.mangaflow.app.domain.source.toAppError
import java.io.File
import java.io.IOException
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.MalformedURLException
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.util.Locale

/**
 * Centralized URL, URI, IP, and sandbox path validation policy for MangaFlow.
 * Prevents arbitrary local `file://` reads via remote inputs, SSRF to private/loopback
 * networks on public endpoints, HTTP cleartext credential leakage, and unsafe redirects.
 */
object UrlSecurityPolicy {

    const val MAX_JSON_RESPONSE_BYTES: Int = 5 * 1024 * 1024 // 5 MiB
    const val MAX_IMAGE_OR_PAGE_BYTES: Int = 32 * 1024 * 1024 // 32 MiB
    const val MAX_BACKUP_JSON_BYTES: Int = 25 * 1024 * 1024 // 25 MiB
    const val MAX_CBZ_ARCHIVE_ENTRIES: Int = 3_000
    const val MAX_REDIRECT_HOPS: Int = 3

    private val BlockedSystemPathPrefixes = listOf(
        "/proc",
        "/sys",
        "/etc",
        "/dev",
        "/system",
        "/vendor",
        "/data/system",
        "/data/misc"
    )

    private val SensitiveAppRelativeEntries = setOf(
        "databases",
        "shared_prefs",
        "security",
        "cache",
        "code_cache",
        "no_backup",
        "user_preferences.json",
        "search_history.json",
        "source_credentials.enc"
    )

    fun validateRemoteEndpointUrl(
        rawUrl: String,
        allowLocalCleartextHttp: Boolean = false
    ): AppResult<URL> = validateRemoteHttpUrlInternal(
        rawUrl = rawUrl,
        allowLocalCleartextHttp = allowLocalCleartextHttp,
        label = "source endpoint URL"
    )

    fun validateRemoteAssetUrl(
        rawUrl: String,
        allowLocalCleartextHttp: Boolean = false
    ): AppResult<URL> = validateRemoteHttpUrlInternal(
        rawUrl = rawUrl,
        allowLocalCleartextHttp = allowLocalCleartextHttp,
        label = "remote media URL"
    )

    fun validateRedirectTarget(
        currentUrl: URL,
        locationHeader: String,
        allowLocalCleartextHttp: Boolean
    ): AppResult<URL> {
        val trimmedLocation = locationHeader.trim()
        if (trimmedLocation.isEmpty()) {
            return SourceError.InvalidPayload("Empty HTTP redirect Location header").toAppError()
        }
        val resolved = try {
            URL(currentUrl, trimmedLocation)
        } catch (malformed: MalformedURLException) {
            return SourceError.InvalidPayload("Invalid redirect URL").toAppError(cause = malformed)
        }

        val currentProtocol = currentUrl.protocol.lowercase(Locale.ROOT)
        val nextProtocol = resolved.protocol.lowercase(Locale.ROOT)
        if (currentProtocol == "https" && nextProtocol == "http") {
            return SourceError.InvalidPayload(
                "Blocked insecure HTTPS-to-HTTP redirect"
            ).toAppError()
        }

        return validateRemoteHttpUrlInternal(
            rawUrl = resolved.toExternalForm(),
            allowLocalCleartextHttp = allowLocalCleartextHttp,
            label = "redirect URL"
        )
    }

    fun isSameOrigin(first: URL, second: URL): Boolean {
        val p1 = first.protocol.lowercase(Locale.ROOT)
        val p2 = second.protocol.lowercase(Locale.ROOT)
        val h1 = normalizeHost(first.host)
        val h2 = normalizeHost(second.host)
        val port1 = if (first.port != -1) first.port else first.defaultPort
        val port2 = if (second.port != -1) second.port else second.defaultPort
        return p1 == p2 && h1 == h2 && port1 == port2
    }

    fun shouldAttachAuthorizationHeader(
        targetUrl: URL,
        originalUrl: URL? = null,
        allowLocalCleartextHttp: Boolean = false
    ): Boolean {
        val protocol = targetUrl.protocol.lowercase(Locale.ROOT)
        val protocolAllowed = when (protocol) {
            "https" -> true
            "http" -> allowLocalCleartextHttp && isLocalOrPrivateHost(targetUrl.host)
            else -> false
        }
        if (!protocolAllowed) {
            return false
        }
        return originalUrl == null || isSameOrigin(originalUrl, targetUrl)
    }

    /**
     * Checks whether [targetUrl] is the exact same origin as [baseUrl], the same host on another port,
     * or a subdomain / sibling subdomain sharing the same non-public-suffix registrable site root
     * (e.g. `cdn1.site.example` for base `https://www.site.example`).
     *
     * Used ONLY for matching source media configuration (`allowLocalCleartextHttp`, timeouts, and
     * anti-hotlink `Referer`); sensitive credentials (`Authorization` and WebView `Cookie`s) remain
     * strictly gated by [shouldAttachAuthorizationHeader].
     */
    fun isSameSiteOrRelatedHost(
        targetUrl: URL,
        baseUrl: URL,
        allowLocalCleartextHttp: Boolean = false
    ): Boolean {
        if (isSameOrigin(targetUrl, baseUrl)) {
            return true
        }
        val targetProtocol = targetUrl.protocol.lowercase(Locale.ROOT)
        val baseProtocol = baseUrl.protocol.lowercase(Locale.ROOT)
        val protocolAllowed = when (targetProtocol) {
            "https" -> baseProtocol == "https" || baseProtocol == "http"
            "http" -> allowLocalCleartextHttp &&
                baseProtocol == "http" &&
                isLocalOrPrivateHost(targetUrl.host)
            else -> false
        }
        if (!protocolAllowed) {
            return false
        }

        val h1 = normalizeHost(targetUrl.host)
        val h2 = normalizeHost(baseUrl.host)
        if (h1.isEmpty() || h2.isEmpty()) return false
        if (h1 == h2) {
            return true
        }

        if (isIpAddressLiteral(h1) || isIpAddressLiteral(h2)) return false
        if (!h1.contains('.') || !h2.contains('.')) return false

        if ((h1.endsWith(".$h2") && !isPublicSuffixHost(h2)) ||
            (h2.endsWith(".$h1") && !isPublicSuffixHost(h1))
        ) {
            return true
        }

        val root1 = extractRegistrableSiteRoot(h1) ?: return false
        val root2 = extractRegistrableSiteRoot(h2) ?: return false
        return root1 == root2
    }

    private fun isIpAddressLiteral(normalizedHost: String): Boolean =
        parseIpv4OctetsOrNull(normalizedHost) != null || normalizedHost.contains(':')

    private fun isPublicSuffixHost(normalizedHost: String): Boolean {
        val labels = normalizedHost.split('.').filter { it.isNotEmpty() }
        if (labels.size <= 1) return true
        val twoLabelSuffix = "${labels[labels.size - 2]}.${labels[labels.size - 1]}"
        return twoLabelSuffix in MULTI_LABEL_PUBLIC_SUFFIXES && labels.size == 2
    }

    private fun extractRegistrableSiteRoot(normalizedHost: String): String? {
        val labels = normalizedHost.split('.').filter { it.isNotEmpty() }
        if (labels.size < 2) return null
        val twoLabelSuffix = "${labels[labels.size - 2]}.${labels[labels.size - 1]}"
        return if (twoLabelSuffix in MULTI_LABEL_PUBLIC_SUFFIXES) {
            if (labels.size < 3) null else labels.takeLast(3).joinToString(".")
        } else {
            twoLabelSuffix
        }
    }

    private val MULTI_LABEL_PUBLIC_SUFFIXES = setOf(
        "co.uk", "org.uk", "ac.uk", "gov.uk",
        "com.au", "net.au", "org.au",
        "co.jp", "or.jp", "ne.jp", "ac.jp",
        "co.kr", "or.kr", "ne.kr",
        "co.id", "or.id", "web.id", "ac.id", "go.id",
        "com.br", "org.br", "net.br",
        "com.cn", "net.cn", "org.cn",
        "com.tw", "com.hk", "com.sg", "com.my",
        "github.io", "gitlab.io", "pages.dev", "netlify.app",
        "vercel.app", "herokuapp.com", "cloudfront.net",
        "blogspot.com", "wordpress.com", "workers.dev", "r2.dev",
        "firebaseapp.com", "web.app", "appspot.com"
    )

    fun isLocalOrPrivateHost(rawHost: String): Boolean {
        val host = normalizeHost(rawHost)
        if (host.isEmpty()) return false

        if (host == "localhost" ||
            host.endsWith(".localhost") ||
            host.endsWith(".local") ||
            host.endsWith(".internal")
        ) {
            return true
        }

        parseIpv4OctetsOrNull(host)?.let { octets ->
            return isBlockedIpv4Octets(octets)
        }

        if (isObfuscatedNumericHost(host)) {
            return true
        }

        if (host.contains(':')) {
            return isBlockedIpv6Literal(host)
        }

        return false
    }

    fun isBlockedResolvedAddress(address: InetAddress): Boolean {
        if (address.isAnyLocalAddress ||
            address.isLoopbackAddress ||
            address.isLinkLocalAddress ||
            address.isSiteLocalAddress ||
            address.isMulticastAddress
        ) {
            return true
        }

        return when (address) {
            is Inet4Address -> {
                val bytes = address.address
                isBlockedIpv4Octets(
                    intArrayOf(
                        bytes[0].toInt() and 0xFF,
                        bytes[1].toInt() and 0xFF,
                        bytes[2].toInt() and 0xFF,
                        bytes[3].toInt() and 0xFF
                    )
                )
            }
            is Inet6Address -> {
                val bytes = address.address
                val firstByte = bytes[0].toInt() and 0xFF
                val isUla = (firstByte and 0xFE) == 0xFC // fc00::/7
                val isLinkLocal = firstByte == 0xFE && ((bytes[1].toInt() and 0xC0) == 0x80)
                val isV4Mapped = (0..9).all { bytes[it].toInt() == 0 } &&
                    bytes[10] == 0xFF.toByte() &&
                    bytes[11] == 0xFF.toByte()
                val v4Blocked = if (isV4Mapped) {
                    isBlockedIpv4Octets(
                        intArrayOf(
                            bytes[12].toInt() and 0xFF,
                            bytes[13].toInt() and 0xFF,
                            bytes[14].toInt() and 0xFF,
                            bytes[15].toInt() and 0xFF
                        )
                    )
                } else {
                    false
                }
                isUla || isLinkLocal || v4Blocked
            }
            else -> false
        }
    }

    fun isFileInsideDirectory(target: File, rootDir: File): Boolean = runCatching {
        val canonicalTarget = target.canonicalPath
        val canonicalRoot = rootDir.canonicalPath
        canonicalTarget == canonicalRoot ||
            canonicalTarget.startsWith(canonicalRoot + File.separator)
    }.getOrDefault(false)

    @SuppressLint("SdCardPath")
    fun isLocalFileUriAllowed(
        uri: Uri,
        context: Context,
        downloadsRootDir: File? = null,
        thumbnailsRootDir: File? = null,
        allowExternalLocalFiles: Boolean = true
    ): Boolean {
        if (!uri.scheme.equals("file", ignoreCase = true)) return false
        val rawPath = uri.path?.takeIf { it.isNotBlank() } ?: return false
        if (rawPath.contains('\u0000')) return false

        val candidate = runCatching { File(rawPath).canonicalFile }.getOrNull() ?: return false
        val canonicalPath = candidate.path

        if (BlockedSystemPathPrefixes.any { prefix ->
                canonicalPath == prefix || canonicalPath.startsWith("$prefix/")
            }
        ) {
            return false
        }

        val resolvedDownloads = downloadsRootDir ?: File(context.filesDir, "downloads")
        val resolvedThumbnails = thumbnailsRootDir ?: File(context.filesDir, "thumbnails")
        if (isFileInsideDirectory(candidate, resolvedDownloads) ||
            isFileInsideDirectory(candidate, resolvedThumbnails)
        ) {
            return true
        }

        val filesDir = context.filesDir
        val appDataDir = filesDir.parentFile
        if (isFileInsideDirectory(candidate, filesDir)) {
            return false
        }
        if (appDataDir != null && isFileInsideDirectory(candidate, appDataDir)) {
            val relative = runCatching {
                candidate.canonicalPath.removePrefix(appDataDir.canonicalPath).trimStart(File.separatorChar)
            }.getOrNull().orEmpty()
            val topSegment = relative.substringBefore(File.separatorChar).lowercase(Locale.ROOT)
            if (topSegment in SensitiveAppRelativeEntries ||
                topSegment == "files" ||
                topSegment.isEmpty()
            ) {
                return false
            }
        }

        if (canonicalPath.startsWith("/data/data/") || canonicalPath.startsWith("/data/user/")) {
            return false
        }

        return allowExternalLocalFiles
    }

    fun sanitizeBackupRemoteBaseUrl(rawUrl: String?): String? {
        val trimmed = rawUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val isHttps = trimmed.lowercase(Locale.ROOT).startsWith("https://")
        val result = validateRemoteEndpointUrl(
            rawUrl = trimmed,
            allowLocalCleartextHttp = !isHttps
        )
        return (result as? AppResult.Success)?.data?.toExternalForm()?.trimEnd('/')
    }

    fun sanitizeBackupAssetUri(
        rawUri: String?,
        isRemoteSource: Boolean,
        isRemoteChapter: Boolean,
        context: Context,
        downloadsRootDir: File? = null,
        thumbnailsRootDir: File? = null
    ): String? {
        val trimmed = rawUri?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (trimmed.contains('\u0000')) return null

        val parsed = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return null
        val scheme = parsed.scheme?.lowercase(Locale.ROOT) ?: return null

        return when (scheme) {
            "https" -> {
                val validated = validateRemoteAssetUrl(trimmed, allowLocalCleartextHttp = false)
                (validated as? AppResult.Success)?.data?.toExternalForm()
            }
            "http" -> {
                val validated = validateRemoteAssetUrl(trimmed, allowLocalCleartextHttp = true)
                (validated as? AppResult.Success)?.data?.toExternalForm()
            }
            "content" -> {
                if (isRemoteSource || isRemoteChapter) null else trimmed
            }
            "file" -> {
                if (isRemoteChapter) {
                    null
                } else if (isRemoteSource && !isThumbnailOrDownloadFile(parsed, context, downloadsRootDir, thumbnailsRootDir)) {
                    // For remote manga records restored from backup, only permit app thumbnail/download cache files
                    if (isLocalFileUriAllowed(parsed, context, downloadsRootDir, thumbnailsRootDir, allowExternalLocalFiles = false)) {
                        trimmed
                    } else if (isNonSystemExternalPath(parsed)) {
                        // Allow external archive paths for hybrid/test CBZ chapters when explicitly marked non-REMOTE
                        if (isLocalFileUriAllowed(parsed, context, downloadsRootDir, thumbnailsRootDir, allowExternalLocalFiles = true)) {
                            trimmed
                        } else {
                            null
                        }
                    } else {
                        null
                    }
                } else {
                    if (isLocalFileUriAllowed(
                            uri = parsed,
                            context = context,
                            downloadsRootDir = downloadsRootDir,
                            thumbnailsRootDir = thumbnailsRootDir,
                            allowExternalLocalFiles = true
                        )
                    ) {
                        trimmed
                    } else {
                        null
                    }
                }
            }
            else -> {
                // Allow legacy internal synthetic chapter key scheme "<SOURCE_ID>://chapter/<key>"
                if (isRemoteChapter && parsed.host.equals("chapter", ignoreCase = true)) {
                    trimmed
                } else {
                    null
                }
            }
        }
    }

    fun friendlyNetworkErrorMessage(throwable: Throwable): String = when (throwable) {
        is PayloadTooLargeException -> throwable.message ?: "Response exceeds safe size limit"
        is SocketTimeoutException -> "Connection timed out while contacting source"
        is UnknownHostException -> "Unable to reach source host. Check your connection or URL"
        is SecurityException -> throwable.message ?: "Request blocked by security policy"
        is IOException -> throwable.message?.takeIf { it.isNotBlank() } ?: "Network I/O error"
        else -> throwable.message?.takeIf { it.isNotBlank() } ?: "Unexpected network failure"
    }

    private fun isThumbnailOrDownloadFile(
        uri: Uri,
        context: Context,
        downloadsRootDir: File?,
        thumbnailsRootDir: File?
    ): Boolean {
        val rawPath = uri.path?.takeIf { it.isNotBlank() } ?: return false
        val file = runCatching { File(rawPath).canonicalFile }.getOrNull() ?: return false
        val dl = downloadsRootDir ?: File(context.filesDir, "downloads")
        val th = thumbnailsRootDir ?: File(context.filesDir, "thumbnails")
        return isFileInsideDirectory(file, dl) || isFileInsideDirectory(file, th)
    }

    private fun isNonSystemExternalPath(uri: Uri): Boolean {
        val path = uri.path ?: return false
        return BlockedSystemPathPrefixes.none { path == it || path.startsWith("$it/") }
    }

    private fun validateRemoteHttpUrlInternal(
        rawUrl: String,
        allowLocalCleartextHttp: Boolean,
        label: String
    ): AppResult<URL> {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) {
            return SourceError.InvalidPayload("Missing $label").toAppError()
        }
        if (trimmed.length > 2048 || trimmed.any { it.isISOControl() }) {
            return SourceError.InvalidPayload("Invalid characters or length in $label").toAppError()
        }

        val parsed = try {
            URL(trimmed)
        } catch (malformed: MalformedURLException) {
            return SourceError.InvalidPayload("Malformed $label").toAppError(cause = malformed)
        }

        val protocol = parsed.protocol.lowercase(Locale.ROOT)
        if (protocol != "https" && protocol != "http") {
            return SourceError.InvalidPayload(
                "Unsupported protocol '$protocol' for $label"
            ).toAppError()
        }

        if (!parsed.userInfo.isNullOrEmpty()) {
            return SourceError.InvalidPayload(
                "Embedded credentials in URL are not allowed"
            ).toAppError()
        }

        val host = normalizeHost(parsed.host)
        if (host.isEmpty()) {
            return SourceError.InvalidPayload("Missing host in $label").toAppError()
        }

        val isLocal = isLocalOrPrivateHost(host)
        if (protocol == "http") {
            if (!allowLocalCleartextHttp) {
                return SourceError.InvalidPayload(
                    "HTTPS is required unless local HTTP opt-in is enabled"
                ).toAppError()
            }
            if (!isLocal) {
                return SourceError.InvalidPayload(
                    "Cleartext HTTP is only permitted for local or LAN hosts; use HTTPS for public endpoints"
                ).toAppError()
            }
        } else {
            // HTTPS endpoints must not target loopback/private/link-local hosts unless explicitly opted in
            if (isLocal && !allowLocalCleartextHttp) {
                return SourceError.InvalidPayload(
                    "Private or local network host '$host' is blocked by default"
                ).toAppError()
            }
        }

        return AppResult.Success(parsed)
    }

    private fun normalizeHost(rawHost: String?): String =
        rawHost.orEmpty()
            .trim()
            .removePrefix("[")
            .removeSuffix("]")
            .substringBefore('%')
            .trimEnd('.')
            .lowercase(Locale.ROOT)

    private fun parseIpv4OctetsOrNull(host: String): IntArray? {
        val parts = host.split('.')
        if (parts.size != 4) return null
        val octets = IntArray(4)
        for (i in 0 until 4) {
            val part = parts[i]
            if (part.isEmpty() || part.length > 3 || !part.all { it.isDigit() }) {
                return null
            }
            val value = part.toIntOrNull() ?: return null
            if (value !in 0..255) return null
            octets[i] = value
        }
        return octets
    }

    private fun isObfuscatedNumericHost(host: String): Boolean {
        // Reject decimal integer IPs (e.g. 2130706433) or hex/octal-dotted forms (0x7f.0.0.1, 0177.0.0.1)
        if (host.all { it.isDigit() }) return true
        if (host.startsWith("0x") && host.substring(2).all { it in '0'..'9' || it in 'a'..'f' }) {
            return true
        }
        val parts = host.split('.')
        if (parts.size in 2..4 && parts.all { segment ->
                segment.isNotEmpty() && (
                    segment.all { it.isDigit() } ||
                        (segment.startsWith("0x") && segment.length > 2 &&
                            segment.substring(2).all { it in '0'..'9' || it in 'a'..'f' })
                    )
            }
        ) {
            // Standard decimal dotted IPv4 handled above; anything with 0x or leading zero octal or <4 parts is obfuscated
            return parts.size != 4 || parts.any { it.startsWith("0x") || (it.length > 1 && it.startsWith("0")) }
        }
        return false
    }

    private fun isBlockedIpv4Octets(octets: IntArray): Boolean {
        val a = octets[0]
        val b = octets[1]
        return when {
            a == 0 -> true // 0.0.0.0/8 ("this network")
            a == 10 -> true // 10.0.0.0/8 (RFC1918)
            a == 100 && b in 64..127 -> true // 100.64.0.0/10 (CGNAT / shared address space)
            a == 127 -> true // 127.0.0.0/8 (loopback)
            a == 169 && b == 254 -> true // 169.254.0.0/16 (link-local / cloud metadata)
            a == 172 && b in 16..31 -> true // 172.16.0.0/12 (RFC1918)
            a == 192 && b == 168 -> true // 192.168.0.0/16 (RFC1918)
            a >= 224 -> true // multicast & reserved
            else -> false
        }
    }

    private fun isBlockedIpv6Literal(host: String): Boolean {
        val normalized = host.lowercase(Locale.ROOT)
        if (normalized == "::1" || normalized == "::" || normalized == "0:0:0:0:0:0:0:1" || normalized == "0:0:0:0:0:0:0:0") {
            return true
        }
        // IPv4-mapped IPv6 e.g. ::ffff:127.0.0.1 or ::ffff:7f00:1
        if (normalized.startsWith("::ffff:")) {
            val tail = normalized.removePrefix("::ffff:")
            parseIpv4OctetsOrNull(tail)?.let { return isBlockedIpv4Octets(it) }
            return true
        }
        val firstSegment = normalized.substringBefore(':').padStart(4, '0')
        val firstWord = firstSegment.toIntOrNull(16) ?: return true
        val isUla = (firstWord and 0xFE00) == 0xFC00 // fc00::/7
        val isLinkLocal = (firstWord and 0xFFC0) == 0xFE80 // fe80::/10
        val isMulticast = (firstWord and 0xFF00) == 0xFF00 // ff00::/8
        return isUla || isLinkLocal || isMulticast
    }

    /**
     * Validates and normalizes an optional API key / Authorization token entered by the user:
     * - Rejects CR/LF/NUL/control characters to prevent HTTP header injection.
     * - Returns `null` when blank.
     * - Preserves values that already include an auth scheme (e.g. `Bearer ...`, `Basic ...`).
     * - Automatically prefixes plain single tokens with `Bearer `.
     */
    fun validateAuthorizationHeaderInput(rawInput: String?): AppResult<String?> {
        val raw = rawInput ?: return AppResult.Success(null)
        if (raw.any { it == '\r' || it == '\n' || it == '\u0000' || it.code < 0x20 }) {
            return AppResult.Error("API key contains invalid control or newline characters")
        }
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return AppResult.Success(null)
        val hasSchemePrefix = trimmed.any { it.isWhitespace() }
        val normalized = if (hasSchemePrefix) {
            trimmed.replace(Regex("\\s+"), " ")
        } else {
            "Bearer $trimmed"
        }
        return AppResult.Success(normalized)
    }

    fun normalizeAuthorizationHeader(rawInput: String?): String? =
        (validateAuthorizationHeaderInput(rawInput) as? AppResult.Success)?.data
}
