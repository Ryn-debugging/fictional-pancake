package com.mangaflow.app.core.security

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets

/**
 * Thrown when a stream or payload exceeds the configured safety limit in bytes.
 */
class PayloadTooLargeException(
    message: String,
    val maxBytes: Long
) : IOException(message)

/**
 * Memory-safe bounded stream readers preventing OutOfMemoryError (DoS) on oversized
 * network payloads, binary pages, local archives, or backup documents.
 */
object BoundedIo {

    private const val CHUNK_SIZE_BYTES = 8 * 1024

    fun checkDeclaredContentLength(
        contentLength: Long,
        maxBytes: Int,
        resourceLabel: String = "payload"
    ) {
        if (contentLength > maxBytes.toLong()) {
            throw PayloadTooLargeException(
                message = "$resourceLabel exceeds maximum allowed size (${formatMegabytes(maxBytes)})",
                maxBytes = maxBytes.toLong()
            )
        }
    }

    fun readBoundedBytes(
        input: InputStream,
        maxBytes: Int,
        resourceLabel: String = "payload"
    ): ByteArray {
        require(maxBytes > 0) { "maxBytes must be positive" }
        val out = ByteArrayOutputStream(minOf(maxBytes, 64 * 1024))
        copyBounded(
            input = input,
            output = out,
            maxBytes = maxBytes,
            resourceLabel = resourceLabel
        )
        return out.toByteArray()
    }

    fun copyBounded(
        input: InputStream,
        output: OutputStream,
        maxBytes: Int,
        resourceLabel: String = "payload"
    ): Long {
        require(maxBytes > 0) { "maxBytes must be positive" }
        val buffer = ByteArray(CHUNK_SIZE_BYTES)
        var total = 0L

        while (true) {
            val remaining = maxBytes.toLong() - total
            val toRead = if (remaining > 0L) {
                minOf(buffer.size.toLong(), remaining).toInt()
            } else {
                // Probe 1 more byte to detect overflow without allocating unbounded buffers
                1
            }
            val read = input.read(buffer, 0, toRead)
            if (read == -1) break
            if (read == 0) continue

            total += read.toLong()
            if (total > maxBytes.toLong()) {
                throw PayloadTooLargeException(
                    message = "$resourceLabel exceeds maximum allowed size (${formatMegabytes(maxBytes)})",
                    maxBytes = maxBytes.toLong()
                )
            }
            output.write(buffer, 0, read)
        }

        return total
    }

    fun readBoundedUtf8(
        input: InputStream,
        maxBytes: Int,
        resourceLabel: String = "text payload"
    ): String {
        val bytes = readBoundedBytes(
            input = input,
            maxBytes = maxBytes,
            resourceLabel = resourceLabel
        )
        return String(bytes, StandardCharsets.UTF_8)
    }

    private fun formatMegabytes(bytes: Int): String {
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1.0) {
            "${mb.toInt()} MiB"
        } else {
            "${bytes / 1024} KiB"
        }
    }
}
