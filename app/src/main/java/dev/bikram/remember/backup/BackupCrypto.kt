package dev.bikram.remember.backup

import com.google.crypto.tink.subtle.AesGcmHkdfStreaming
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

class InvalidBackupPasswordException(
    message: String = "Incorrect password or corrupted backup file",
    cause: Throwable? = null,
) : IOException(message, cause)

data class EncryptedBackupHeader(
    val version: Byte,
    val kdfId: Byte,
    val iterations: Int,
    val salt: ByteArray,
    val rawHeaderBytes: ByteArray,
)

/**
 * Zero-knowledge streaming backup encryption using Google Tink's [AesGcmHkdfStreaming]
 * (AES-256-GCM with HKDF-SHA256) paired with Android's built-in PBKDF2-HMAC-SHA256 KDF.
 *
 * File format (v1):
 * - Bytes 0..7   : ASCII magic "RMBKENC1"
 * - Byte  8      : Format version (0x01)
 * - Byte  9      : KDF ID (0x01 = PBKDF2WithHmacSHA256, 0x02 reserved for Argon2id)
 * - Bytes 10..13 : Big-endian Int iteration count
 * - Bytes 14..21 : Reserved 8 bytes (zeroed)
 * - Bytes 22..53 : 32-byte random salt
 * - Bytes 54..   : Tink AesGcmHkdfStreaming ciphertext (with bytes 0..53 bound as AAD)
 */
object BackupCrypto {
    private val MAGIC = "RMBKENC1".toByteArray(Charsets.US_ASCII)
    const val FORMAT_VERSION_V1: Byte = 0x01
    const val KDF_ID_PBKDF2_HMAC_SHA256: Byte = 0x01
    const val DEFAULT_PBKDF2_ITERATIONS = 600_000
    const val MIN_PBKDF2_ITERATIONS = 10_000
    const val MAX_PBKDF2_ITERATIONS = 5_000_000
    const val SALT_BYTES = 32
    const val KEY_BYTES = 32
    const val HEADER_BYTES = 54
    const val DECRYPTED_TEMP_PREFIX = "remember_decrypted_"
    private const val STREAM_SEGMENT_SIZE_BYTES = 64 * 1024
    private const val COPY_BUFFER_SIZE_BYTES = 32 * 1024
    private const val HKDF_ALG = "HmacSha256"
    private const val PBKDF2_ALG = "PBKDF2WithHmacSHA256"

    private val secureRandom = SecureRandom()

    fun isEncryptedHeader(prefix: ByteArray): Boolean {
        if (prefix.size < MAGIC.size) return false
        for (index in MAGIC.indices) {
            if (prefix[index] != MAGIC[index]) return false
        }
        return true
    }

    fun generateSalt(): ByteArray = ByteArray(SALT_BYTES).also { secureRandom.nextBytes(it) }

    fun deriveKey(
        password: CharArray,
        salt: ByteArray,
        iterations: Int = DEFAULT_PBKDF2_ITERATIONS,
    ): ByteArray {
        require(salt.size == SALT_BYTES) { "Salt must be $SALT_BYTES bytes" }
        require(iterations in MIN_PBKDF2_ITERATIONS..MAX_PBKDF2_ITERATIONS) {
            "PBKDF2 iterations out of allowed bounds: $iterations"
        }
        val spec = PBEKeySpec(password, salt, iterations, KEY_BYTES * 8)
        return try {
            SecretKeyFactory.getInstance(PBKDF2_ALG).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    fun encodeHeader(
        salt: ByteArray,
        iterations: Int = DEFAULT_PBKDF2_ITERATIONS,
    ): ByteArray {
        require(salt.size == SALT_BYTES) { "Salt must be $SALT_BYTES bytes" }
        val buffer = ByteBuffer.allocate(HEADER_BYTES).order(ByteOrder.BIG_ENDIAN)
        buffer.put(MAGIC)
        buffer.put(FORMAT_VERSION_V1)
        buffer.put(KDF_ID_PBKDF2_HMAC_SHA256)
        buffer.putInt(iterations)
        buffer.putLong(0L)
        buffer.put(salt)
        return buffer.array()
    }

    fun decodeHeader(headerBytes: ByteArray): EncryptedBackupHeader {
        val exactHeader =
            headerBytes.takeIf { it.size >= HEADER_BYTES && isEncryptedHeader(it) }?.copyOf(HEADER_BYTES)
                ?: failInvalid("Not a valid encrypted Remember backup header")
        val buffer = ByteBuffer.wrap(exactHeader).order(ByteOrder.BIG_ENDIAN)
        buffer.position(MAGIC.size)
        val version = buffer.get()
        val kdfId = buffer.get()
        val iterations = buffer.int
        buffer.long // reserved
        val salt = ByteArray(SALT_BYTES)
        buffer.get(salt)
        val invalidReason =
            when {
                version != FORMAT_VERSION_V1 -> "Unsupported encrypted backup version: $version"
                kdfId != KDF_ID_PBKDF2_HMAC_SHA256 -> "Unsupported backup KDF: $kdfId"
                iterations !in MIN_PBKDF2_ITERATIONS..MAX_PBKDF2_ITERATIONS ->
                    "Invalid backup KDF iterations: $iterations"
                else -> null
            }
        if (invalidReason != null) failInvalid(invalidReason)
        return EncryptedBackupHeader(
            version = version,
            kdfId = kdfId,
            iterations = iterations,
            salt = salt,
            rawHeaderBytes = exactHeader,
        )
    }

    fun encryptStream(
        input: InputStream,
        output: OutputStream,
        key: ByteArray,
        salt: ByteArray,
        iterations: Int = DEFAULT_PBKDF2_ITERATIONS,
    ) {
        require(key.size == KEY_BYTES) { "Encryption key must be $KEY_BYTES bytes" }
        val header = encodeHeader(salt = salt, iterations = iterations)
        output.write(header)
        val streaming = newStreamingAead(key)
        streaming.newEncryptingStream(output, header).use { encryptingOut ->
            val buffer = ByteArray(COPY_BUFFER_SIZE_BYTES)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                encryptingOut.write(buffer, 0, read)
            }
            encryptingOut.flush()
        }
    }

    fun decryptStream(
        input: InputStream,
        output: OutputStream,
        password: CharArray,
    ) {
        val headerBytes =
            readExactBytes(input, HEADER_BYTES)
                ?: failInvalid("Encrypted backup file is truncated")
        val header = decodeHeader(headerBytes)
        val key = deriveKey(password = password, salt = header.salt, iterations = header.iterations)
        try {
            val streaming = newStreamingAead(key)
            streaming.newDecryptingStream(input, header.rawHeaderBytes).use { decryptingIn ->
                val buffer = ByteArray(COPY_BUFFER_SIZE_BYTES)
                while (true) {
                    val read = decryptingIn.read(buffer)
                    if (read < 0) break
                    output.write(buffer, 0, read)
                }
                output.flush()
            }
        } catch (error: GeneralSecurityException) {
            failInvalid(cause = error)
        } catch (error: IOException) {
            if (error is InvalidBackupPasswordException) throw error
            failInvalid(cause = error)
        } finally {
            key.fill(0)
        }
    }

    private fun failInvalid(
        message: String = "Incorrect password or corrupted backup file",
        cause: Throwable? = null,
    ): Nothing = throw InvalidBackupPasswordException(message = message, cause = cause)

    fun constantTimeEquals(
        left: ByteArray,
        right: ByteArray,
    ): Boolean = MessageDigest.isEqual(left, right)

    fun cleanupStaleDecryptedTempFiles(cacheDir: File) {
        val _ =
            runCatching {
                cacheDir
                    .listFiles { file ->
                        file.isFile &&
                            file.name.startsWith(DECRYPTED_TEMP_PREFIX) &&
                            file.name.endsWith(".zip")
                    }?.forEach { file -> file.delete() }
            }
    }

    private fun newStreamingAead(key: ByteArray): AesGcmHkdfStreaming =
        AesGcmHkdfStreaming(
            key,
            HKDF_ALG,
            KEY_BYTES,
            STREAM_SEGMENT_SIZE_BYTES,
            0,
        )

    private fun readExactBytes(
        input: InputStream,
        count: Int,
    ): ByteArray? {
        val result = ByteArray(count)
        var offset = 0
        while (offset < count) {
            val read = input.read(result, offset, count - offset)
            if (read < 0) return null
            offset += read
        }
        return result
    }
}
