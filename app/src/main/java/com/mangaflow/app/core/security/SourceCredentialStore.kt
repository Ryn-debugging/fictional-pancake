package com.mangaflow.app.core.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.mangaflow.app.core.common.DispatcherProvider
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Encrypted credential storage contract for per-source authorization tokens / API keys.
 * Kept isolated from `MangaFlowDatabase` and excluded from Android Cloud Backup & JSON exports.
 */
interface SourceCredentialStore {
    suspend fun saveApiKey(sourceId: String, apiKeyHeader: String?)
    suspend fun getApiKey(sourceId: String): String?
    suspend fun removeApiKey(sourceId: String)
    suspend fun listStoredSourceIds(): Set<String>
    suspend fun clearAll()
}

/**
 * AEAD symmetric encryption abstraction backed by `AndroidKeyStore` in production
 * and injectable for deterministic JVM unit tests.
 */
interface CredentialCipher {
    fun encrypt(plainBytes: ByteArray): ByteArray
    fun decrypt(cipherBytes: ByteArray): ByteArray
}

/**
 * Hardware/OS-backed AES-256-GCM cipher using `AndroidKeyStore`.
 * Never falls back to plaintext storage on failure.
 */
class AndroidKeyStoreCredentialCipher(
    private val keyAlias: String = DEFAULT_KEY_ALIAS
) : CredentialCipher {

    override fun encrypt(plainBytes: ByteArray): ByteArray {
        val secretKey = getOrCreateSecretKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey)
        val iv = cipher.iv
        require(iv.size == GCM_IV_LENGTH_BYTES) { "Unexpected GCM IV length: ${iv.size}" }
        val ciphertext = cipher.doFinal(plainBytes)
        return ByteArray(iv.size + ciphertext.size).apply {
            System.arraycopy(iv, 0, this, 0, iv.size)
            System.arraycopy(ciphertext, 0, this, iv.size, ciphertext.size)
        }
    }

    override fun decrypt(cipherBytes: ByteArray): ByteArray {
        require(cipherBytes.size > GCM_IV_LENGTH_BYTES) { "Corrupted encrypted credential payload" }
        val iv = cipherBytes.copyOfRange(0, GCM_IV_LENGTH_BYTES)
        val ciphertext = cipherBytes.copyOfRange(GCM_IV_LENGTH_BYTES, cipherBytes.size)
        val secretKey = getOrCreateSecretKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
        return cipher.doFinal(ciphertext)
    }

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE_PROVIDER).apply { load(null) }
        val existing = keyStore.getKey(keyAlias, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE_PROVIDER
        )
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    companion object {
        private const val ANDROID_KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val DEFAULT_KEY_ALIAS = "mangaflow_source_credentials_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_IV_LENGTH_BYTES = 12
        private const val GCM_TAG_LENGTH_BITS = 128
    }
}

/**
 * Standard JCA AES-GCM helper for unit tests or non-AndroidKeyStore environments where a caller
 * explicitly supplies a [SecretKey].
 */
class AesGcmSecretKeyCipher(
    private val secretKey: SecretKey,
    private val secureRandom: SecureRandom = SecureRandom()
) : CredentialCipher {

    override fun encrypt(plainBytes: ByteArray): ByteArray {
        val iv = ByteArray(12).also { secureRandom.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(128, iv))
        val ciphertext = cipher.doFinal(plainBytes)
        return ByteArray(iv.size + ciphertext.size).apply {
            System.arraycopy(iv, 0, this, 0, iv.size)
            System.arraycopy(ciphertext, 0, this, iv.size, ciphertext.size)
        }
    }

    override fun decrypt(cipherBytes: ByteArray): ByteArray {
        require(cipherBytes.size > 12) { "Corrupted encrypted credential payload" }
        val iv = cipherBytes.copyOfRange(0, 12)
        val ciphertext = cipherBytes.copyOfRange(12, cipherBytes.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(128, iv))
        return cipher.doFinal(ciphertext)
    }
}

/**
 * Atomic, encrypted file-backed [SourceCredentialStore] persisting source authorization tokens
 * under `context.filesDir/security/source_credentials.enc` (excluded from Android Cloud Backup).
 */
class EncryptedFileSourceCredentialStore(
    private val storageFile: File,
    private val cipher: CredentialCipher,
    private val dispatchers: DispatcherProvider
) : SourceCredentialStore {

    private val mutex = Mutex()
    private val json = Json {
        ignoreUnknownKeys = true
    }

    override suspend fun saveApiKey(sourceId: String, apiKeyHeader: String?) {
        val normalizedId = sourceId.trim()
        if (normalizedId.isEmpty()) return
        val normalizedToken = apiKeyHeader?.trim()?.takeIf { it.isNotEmpty() }

        withContext(dispatchers.io) {
            mutex.withLock {
                val map = readMapLocked().toMutableMap()
                if (normalizedToken == null) {
                    map.remove(normalizedId)
                } else {
                    map[normalizedId] = normalizedToken
                }
                writeMapLocked(map)
            }
        }
    }

    override suspend fun getApiKey(sourceId: String): String? {
        val normalizedId = sourceId.trim()
        if (normalizedId.isEmpty()) return null

        return withContext(dispatchers.io) {
            mutex.withLock {
                readMapLocked()[normalizedId]
            }
        }
    }

    override suspend fun removeApiKey(sourceId: String) {
        val normalizedId = sourceId.trim()
        if (normalizedId.isEmpty()) return

        withContext(dispatchers.io) {
            mutex.withLock {
                val map = readMapLocked().toMutableMap()
                if (map.remove(normalizedId) != null) {
                    writeMapLocked(map)
                }
            }
        }
    }

    override suspend fun listStoredSourceIds(): Set<String> = withContext(dispatchers.io) {
        mutex.withLock {
            readMapLocked().keys.toSet()
        }
    }

    override suspend fun clearAll() {
        withContext(dispatchers.io) {
            mutex.withLock {
                if (storageFile.exists()) {
                    storageFile.delete()
                }
            }
        }
    }

    private fun readMapLocked(): Map<String, String> {
        if (!storageFile.exists()) return emptyMap()
        return runCatching {
            val encrypted = storageFile.readBytes()
            if (encrypted.isEmpty()) {
                emptyMap()
            } else {
                val decrypted = cipher.decrypt(encrypted)
                val rawJson = String(decrypted, Charsets.UTF_8)
                json.decodeFromString<Map<String, String>>(rawJson)
            }
        }.getOrDefault(emptyMap())
    }

    private fun writeMapLocked(map: Map<String, String>) {
        if (map.isEmpty()) {
            if (storageFile.exists()) {
                storageFile.delete()
            }
            return
        }
        val parent = storageFile.parentFile
        if (parent != null && !parent.exists()) {
            parent.mkdirs()
        }
        val plainBytes = json.encodeToString(map).toByteArray(Charsets.UTF_8)
        val encrypted = cipher.encrypt(plainBytes)
        val tmpFile = File(parent ?: storageFile.absoluteFile.parentFile, "${storageFile.name}.tmp")
        tmpFile.writeBytes(encrypted)
        if (!tmpFile.renameTo(storageFile)) {
            storageFile.writeBytes(encrypted)
            tmpFile.delete()
        }
    }

    companion object {
        const val SECURITY_DIR_NAME: String = "security"
        const val DEFAULT_FILE_NAME: String = "source_credentials.enc"
    }
}
