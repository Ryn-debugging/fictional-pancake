package com.mangaflow.app.data.importer

import android.content.Context
import android.net.Uri
import android.util.LruCache
import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.security.BoundedIo
import com.mangaflow.app.core.security.PayloadTooLargeException
import com.mangaflow.app.core.security.UrlSecurityPolicy
import com.mangaflow.app.core.util.FileFormatValidator
import com.mangaflow.app.core.util.NaturalOrderComparator
import com.mangaflow.app.data.image.CbzPageFetcher
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.nio.charset.StandardCharsets
import java.nio.file.StandardOpenOption
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream
import java.util.zip.ZipInputStream

internal data class IndexedZipEntry(
    val name: String,
    val compressionMethod: Int,
    val compressedSize: Long,
    val uncompressedSize: Long,
    val localHeaderOffset: Long
)

internal data class CachedArchiveIndex(
    val byteSize: Long,
    val lastModifiedMillis: Long,
    val entriesByPath: Map<String, IndexedZipEntry>,
    val sortedImagePaths: List<String>
)

/**
 * O(1) random-access CBZ/ZIP reader backed by `FileChannel` and an in-memory LRU Central Directory
 * index cache. Works directly over `file://` paths and seekable SAF `content://` FileDescriptors,
 * and falls back safely to bounded sequential `ZipInputStream` on non-seekable providers.
 */
object CbzRandomAccess {

    private const val EOCD_SIGNATURE = 0x06054B50
    private const val CENTRAL_DIR_SIGNATURE = 0x02014B50
    private const val LOCAL_HEADER_SIGNATURE = 0x04034B50
    private const val EOCD_MIN_SIZE = 22
    private const val EOCD_MAX_COMMENT = 65_535
    private const val LOCAL_HEADER_FIXED_SIZE = 30
    private const val METHOD_STORED = 0
    private const val METHOD_DEFLATED = 8
    private const val FLAG_ENCRYPTED = 0x0001
    private const val MAX_CENTRAL_DIRECTORY_BYTES = 16 * 1024 * 1024
    private const val MAX_CACHED_ARCHIVES = 16

    private val indexCache = object : LruCache<String, CachedArchiveIndex>(MAX_CACHED_ARCHIVES) {}

    internal fun clearIndexCacheForTests() {
        synchronized(indexCache) {
            indexCache.evictAll()
        }
    }

    internal fun getCachedIndexOrNull(archiveUri: String): CachedArchiveIndex? =
        synchronized(indexCache) { indexCache.get(archiveUri) }

    /**
     * Quickly lists natural-sorted image entries in a CBZ/ZIP archive using Central Directory random
     * access when seekable, verifying at least the first image entry's binary header in O(1).
     */
    fun inspectImagePagesFast(
        context: Context,
        archiveUri: Uri
    ): AppResult<List<String>> {
        val rawUri = archiveUri.toString()
        if (archiveUri.scheme.equals("file", ignoreCase = true) &&
            !UrlSecurityPolicy.isLocalFileUriAllowed(
                uri = archiveUri,
                context = context,
                allowExternalLocalFiles = true
            )
        ) {
            return AppResult.Error("Access to restricted local archive path was blocked")
        }

        val seekableOutcome = tryWithSeekableChannel(context, archiveUri) { channel, byteSize, lastModified ->
            val index = loadOrBuildIndex(rawUri, channel, byteSize, lastModified) ?: return@tryWithSeekableChannel null
            if (index.sortedImagePaths.isEmpty()) {
                return@tryWithSeekableChannel AppResult.Error(
                    "Archive contains no valid JPG, JPEG, PNG, or WEBP image pages"
                )
            }
            val firstEntry = index.entriesByPath[index.sortedImagePaths.first()]
                ?: return@tryWithSeekableChannel AppResult.Error("First archive page is missing")
            val headerProbe = readEntryHeaderBytes(
                channel = channel,
                entry = firstEntry,
                maxProbeBytes = 12
            )
            val sniffed = FileFormatValidator.sniffBinaryHeader(headerProbe, headerProbe.size)
            if (!FileFormatValidator.isImageHeader(sniffed)) {
                // Fall back to full inspector in case entry #1 wasn't the image header expected
                return@tryWithSeekableChannel null
            }
            AppResult.Success(index.sortedImagePaths)
        }

        if (seekableOutcome != null) {
            return seekableOutcome
        }

        return when (val inspected = CbzArchiveInspector.inspect { CbzPageFetcher.openUriStream(context, archiveUri) }) {
            is AppResult.Error -> inspected
            is AppResult.Success -> AppResult.Success(inspected.data.pageEntryPaths)
        }
    }

    /**
     * Reads [entryPath] bytes directly via O(1) seek when supported, falling back to bounded
     * `ZipInputStream` streaming if the source URI is non-seekable or uses ZIP64/unsupported features.
     */
    fun readEntryBytes(
        context: Context,
        archiveUri: Uri,
        entryPath: String,
        maxBytes: Int = UrlSecurityPolicy.MAX_IMAGE_OR_PAGE_BYTES,
        openFallbackStream: (() -> InputStream?)? = null
    ): ByteArray {
        if (FileFormatValidator.isSystemJunkEntry(entryPath)) {
            throw SecurityException("Blocked invalid archive entry '$entryPath'")
        }
        val rawUri = archiveUri.toString()
        if (archiveUri.scheme.equals("file", ignoreCase = true) &&
            !UrlSecurityPolicy.isLocalFileUriAllowed(
                uri = archiveUri,
                context = context,
                allowExternalLocalFiles = true
            )
        ) {
            throw SecurityException("Access to restricted local archive path was blocked")
        }

        val seekableBytes = tryWithSeekableChannel(context, archiveUri) { channel, byteSize, lastModified ->
            val index = loadOrBuildIndex(rawUri, channel, byteSize, lastModified) ?: return@tryWithSeekableChannel null
            val entry = index.entriesByPath[entryPath]
                ?: throw IOException("Page entry '$entryPath' not found in CBZ archive")
            readIndexedEntryBytes(channel, entry, maxBytes)
        }
        if (seekableBytes != null) {
            return seekableBytes
        }

        val stream = (openFallbackStream?.invoke() ?: CbzPageFetcher.openUriStream(context, archiveUri))
            ?: throw IOException("Unable to open CBZ archive URI: $rawUri")
        return readEntrySequential(stream, entryPath, maxBytes)
    }

    private fun readEntrySequential(
        inputStream: InputStream,
        entryPath: String,
        maxBytes: Int
    ): ByteArray {
        val pageBytes = inputStream.use { raw ->
            ZipInputStream(raw).use { zip ->
                var entry = zip.nextEntry
                var scannedEntries = 0
                var extracted: ByteArray? = null
                while (entry != null) {
                    scannedEntries++
                    if (scannedEntries > UrlSecurityPolicy.MAX_CBZ_ARCHIVE_ENTRIES) {
                        throw IOException("Archive exceeds maximum entry limit")
                    }
                    if (!entry.isDirectory && entry.name == entryPath) {
                        extracted = BoundedIo.readBoundedBytes(
                            input = zip,
                            maxBytes = maxBytes,
                            resourceLabel = "CBZ page '$entryPath'"
                        )
                        break
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
                extracted
            }
        }
        if (pageBytes == null || pageBytes.isEmpty()) {
            throw IOException("Page entry '$entryPath' not found in CBZ archive")
        }
        return pageBytes
    }

    private fun <T> tryWithSeekableChannel(
        context: Context,
        uri: Uri,
        block: (channel: FileChannel, byteSize: Long, lastModified: Long) -> T?
    ): T? {
        return when (uri.scheme?.lowercase()) {
            "file" -> {
                val file = uri.path?.let(::File) ?: return null
                if (!file.isFile || !file.canRead()) return null
                val lastModified = file.lastModified()
                FileChannel.open(file.toPath(), StandardOpenOption.READ).use { channel ->
                    val size = runCatching { channel.size() }.getOrDefault(-1L)
                    if (size <= EOCD_MIN_SIZE) return null
                    block(channel, size, lastModified)
                }
            }
            "content" -> {
                val pfd = runCatching {
                    context.contentResolver.openFileDescriptor(uri, "r")
                }.getOrNull() ?: return null
                try {
                    FileInputStream(pfd.fileDescriptor).use { fis ->
                        val channel = fis.channel
                        val isSeekable = runCatching {
                            val size = channel.size()
                            if (size <= EOCD_MIN_SIZE) return@runCatching -1L
                            channel.position(0L)
                            size
                        }.getOrDefault(-1L)
                        if (isSeekable <= 0L) {
                            null
                        } else {
                            block(channel, isSeekable, 0L)
                        }
                    }
                } finally {
                    try {
                        pfd.close()
                    } catch (_: Exception) {
                        // Ignore close exceptions (including Robolectric JDK 21 FileDescriptorInterceptor)
                    }
                }
            }
            else -> null
        }
    }

    private fun loadOrBuildIndex(
        cacheKey: String,
        channel: FileChannel,
        byteSize: Long,
        lastModifiedMillis: Long
    ): CachedArchiveIndex? {
        synchronized(indexCache) {
            val cached = indexCache.get(cacheKey)
            if (cached != null &&
                cached.byteSize == byteSize &&
                (lastModifiedMillis == 0L || cached.lastModifiedMillis == lastModifiedMillis)
            ) {
                return cached
            }
        }

        val built = buildCentralDirectoryIndex(channel, byteSize, lastModifiedMillis) ?: return null
        synchronized(indexCache) {
            indexCache.put(cacheKey, built)
        }
        return built
    }

    private fun buildCentralDirectoryIndex(
        channel: FileChannel,
        byteSize: Long,
        lastModifiedMillis: Long
    ): CachedArchiveIndex? {
        val tailLen = minOf(byteSize, (EOCD_MIN_SIZE + EOCD_MAX_COMMENT).toLong()).toInt()
        if (tailLen < EOCD_MIN_SIZE) return null

        val tailBuf = readRange(channel, byteSize - tailLen, tailLen) ?: return null
        var eocdOffsetInTail = -1
        for (pos in (tailLen - EOCD_MIN_SIZE) downTo 0) {
            if (tailBuf.getInt(pos) == EOCD_SIGNATURE) {
                val commentLen = tailBuf.getShort(pos + 20).toInt() and 0xFFFF
                if (pos + EOCD_MIN_SIZE + commentLen == tailLen) {
                    eocdOffsetInTail = pos
                    break
                }
            }
        }
        if (eocdOffsetInTail < 0) return null

        val diskNumber = tailBuf.getShort(eocdOffsetInTail + 4).toInt() and 0xFFFF
        val cdDiskNumber = tailBuf.getShort(eocdOffsetInTail + 6).toInt() and 0xFFFF
        val entriesOnDisk = tailBuf.getShort(eocdOffsetInTail + 8).toInt() and 0xFFFF
        val totalEntries = tailBuf.getShort(eocdOffsetInTail + 10).toInt() and 0xFFFF
        val cdSize = tailBuf.getInt(eocdOffsetInTail + 12).toLong() and 0xFFFFFFFFL
        val cdOffset = tailBuf.getInt(eocdOffsetInTail + 16).toLong() and 0xFFFFFFFFL

        // Multi-disk or ZIP64 archives fall back cleanly to stream inspection.
        if (diskNumber != 0 ||
            cdDiskNumber != 0 ||
            entriesOnDisk != totalEntries ||
            totalEntries == 0xFFFF ||
            cdSize == 0xFFFFFFFFL ||
            cdOffset == 0xFFFFFFFFL
        ) {
            return null
        }

        if (totalEntries > UrlSecurityPolicy.MAX_CBZ_ARCHIVE_ENTRIES) {
            throw IOException("Archive exceeds maximum supported entry limit (${UrlSecurityPolicy.MAX_CBZ_ARCHIVE_ENTRIES} entries)")
        }
        if (cdSize <= 0L || cdSize > MAX_CENTRAL_DIRECTORY_BYTES || cdOffset + cdSize > byteSize) {
            return null
        }

        val cdBuf = readRange(channel, cdOffset, cdSize.toInt()) ?: return null
        val entries = LinkedHashMap<String, IndexedZipEntry>(totalEntries)
        val imagePaths = ArrayList<String>(totalEntries)

        var cursor = 0
        for (i in 0 until totalEntries) {
            if (cursor + 46 > cdBuf.limit()) return null
            if (cdBuf.getInt(cursor) != CENTRAL_DIR_SIGNATURE) return null

            val flags = cdBuf.getShort(cursor + 8).toInt() and 0xFFFF
            if ((flags and FLAG_ENCRYPTED) != 0) return null

            val method = cdBuf.getShort(cursor + 10).toInt() and 0xFFFF
            val compressedSize = cdBuf.getInt(cursor + 20).toLong() and 0xFFFFFFFFL
            val uncompressedSize = cdBuf.getInt(cursor + 24).toLong() and 0xFFFFFFFFL
            val nameLen = cdBuf.getShort(cursor + 28).toInt() and 0xFFFF
            val extraLen = cdBuf.getShort(cursor + 30).toInt() and 0xFFFF
            val commentLen = cdBuf.getShort(cursor + 32).toInt() and 0xFFFF
            val localHeaderOffset = cdBuf.getInt(cursor + 42).toLong() and 0xFFFFFFFFL

            if (compressedSize == 0xFFFFFFFFL ||
                uncompressedSize == 0xFFFFFFFFL ||
                localHeaderOffset == 0xFFFFFFFFL
            ) {
                return null
            }

            val nameStart = cursor + 46
            val nextRecord = nameStart + nameLen + extraLen + commentLen
            if (nextRecord > cdBuf.limit()) return null

            val nameBytes = ByteArray(nameLen)
            cdBuf.position(nameStart)
            cdBuf.get(nameBytes)
            val entryName = String(nameBytes, StandardCharsets.UTF_8)

            if (!entryName.endsWith("/") &&
                !FileFormatValidator.isSystemJunkEntry(entryName) &&
                (method == METHOD_STORED || method == METHOD_DEFLATED)
            ) {
                entries[entryName] = IndexedZipEntry(
                    name = entryName,
                    compressionMethod = method,
                    compressedSize = compressedSize,
                    uncompressedSize = uncompressedSize,
                    localHeaderOffset = localHeaderOffset
                )
                if (FileFormatValidator.isSupportedImageName(entryName)) {
                    imagePaths += entryName
                }
            }
            cursor = nextRecord
        }

        imagePaths.sortWith(NaturalOrderComparator)
        return CachedArchiveIndex(
            byteSize = byteSize,
            lastModifiedMillis = lastModifiedMillis,
            entriesByPath = entries,
            sortedImagePaths = imagePaths
        )
    }

    private fun readIndexedEntryBytes(
        channel: FileChannel,
        entry: IndexedZipEntry,
        maxBytes: Int
    ): ByteArray {
        BoundedIo.checkDeclaredContentLength(
            contentLength = entry.uncompressedSize,
            maxBytes = maxBytes,
            resourceLabel = "CBZ page '${entry.name}'"
        )
        val dataOffset = resolveEntryDataOffset(channel, entry)
        val rawSlice = ChannelSliceInputStream(
            channel = channel,
            startOffset = dataOffset,
            length = entry.compressedSize
        )
        val extracted = when (entry.compressionMethod) {
            METHOD_STORED -> BoundedIo.readBoundedBytes(
                input = rawSlice,
                maxBytes = maxBytes,
                resourceLabel = "CBZ page '${entry.name}'"
            )
            METHOD_DEFLATED -> {
                val inflater = Inflater(true)
                try {
                    InflaterInputStream(rawSlice, inflater, 8 * 1024).use { inflated ->
                        BoundedIo.readBoundedBytes(
                            input = inflated,
                            maxBytes = maxBytes,
                            resourceLabel = "CBZ page '${entry.name}'"
                        )
                    }
                } finally {
                    inflater.end()
                }
            }
            else -> throw IOException("Unsupported compression method ${entry.compressionMethod} for '${entry.name}'")
        }
        if (extracted.isEmpty()) {
            throw IOException("Page entry '${entry.name}' is empty in CBZ archive")
        }
        return extracted
    }

    private fun readEntryHeaderBytes(
        channel: FileChannel,
        entry: IndexedZipEntry,
        maxProbeBytes: Int
    ): ByteArray {
        val dataOffset = resolveEntryDataOffset(channel, entry)
        val rawSlice = ChannelSliceInputStream(
            channel = channel,
            startOffset = dataOffset,
            length = entry.compressedSize
        )
        return when (entry.compressionMethod) {
            METHOD_STORED -> readUpTo(rawSlice, maxProbeBytes)
            METHOD_DEFLATED -> {
                val inflater = Inflater(true)
                try {
                    InflaterInputStream(rawSlice, inflater, 1024).use { inflated ->
                        readUpTo(inflated, maxProbeBytes)
                    }
                } finally {
                    inflater.end()
                }
            }
            else -> ByteArray(0)
        }
    }

    private fun resolveEntryDataOffset(channel: FileChannel, entry: IndexedZipEntry): Long {
        val header = readRange(channel, entry.localHeaderOffset, LOCAL_HEADER_FIXED_SIZE)
            ?: throw IOException("Corrupted local ZIP header for '${entry.name}'")
        if (header.getInt(0) != LOCAL_HEADER_SIGNATURE) {
            throw IOException("Invalid local ZIP header signature for '${entry.name}'")
        }
        val nameLen = header.getShort(26).toInt() and 0xFFFF
        val extraLen = header.getShort(28).toInt() and 0xFFFF
        val dataOffset = entry.localHeaderOffset + LOCAL_HEADER_FIXED_SIZE + nameLen + extraLen
        val fileSize = channel.size()
        if (dataOffset < 0 || dataOffset + entry.compressedSize > fileSize) {
            throw IOException("Truncated ZIP entry data for '${entry.name}'")
        }
        return dataOffset
    }

    private fun readRange(channel: FileChannel, offset: Long, length: Int): ByteBuffer? {
        if (offset < 0L || length <= 0) return null
        val buffer = ByteBuffer.allocate(length).order(ByteOrder.LITTLE_ENDIAN)
        var pos = offset
        while (buffer.hasRemaining()) {
            val read = channel.read(buffer, pos)
            if (read <= 0) break
            pos += read
        }
        if (buffer.hasRemaining()) return null
        buffer.flip()
        return buffer
    }

    private fun readUpTo(stream: InputStream, limit: Int): ByteArray {
        val buf = ByteArray(limit)
        var offset = 0
        while (offset < limit) {
            val count = stream.read(buf, offset, limit - offset)
            if (count <= 0) break
            offset += count
        }
        return if (offset == buf.size) buf else buf.copyOf(offset)
    }

    private class ChannelSliceInputStream(
        private val channel: FileChannel,
        startOffset: Long,
        length: Long
    ) : InputStream() {
        private var currentOffset = startOffset
        private val endOffset = startOffset + length
        private val singleByte = ByteBuffer.allocate(1)

        override fun read(): Int {
            if (currentOffset >= endOffset) return -1
            singleByte.clear()
            val n = channel.read(singleByte, currentOffset)
            if (n <= 0) return -1
            currentOffset += n
            return singleByte.get(0).toInt() and 0xFF
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            val remaining = endOffset - currentOffset
            if (remaining <= 0L) return -1
            val toRead = minOf(len.toLong(), remaining).toInt()
            val wrapper = ByteBuffer.wrap(b, off, toRead)
            val n = channel.read(wrapper, currentOffset)
            if (n <= 0) return -1
            currentOffset += n
            return n
        }
    }
}
