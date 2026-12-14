package dev.bikram.remember.backup

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import kotlin.random.Random

class BackupCryptoTest {
    private val testIterations = 10_000

    @Test
    fun headerDetectionDistinguishesEncryptedFromZip() {
        val salt = BackupCrypto.generateSalt()
        val header = BackupCrypto.encodeHeader(salt, testIterations)
        assertTrue(BackupCrypto.isEncryptedHeader(header))
        assertFalse(BackupCrypto.isEncryptedHeader(byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x00, 0x00, 0x00, 0x00)))
        assertFalse(BackupCrypto.isEncryptedHeader(byteArrayOf(0x01, 0x02)))
    }

    @Test
    fun roundTripSmallAndMultiChunkPayloads() {
        val password = "copper river lantern toast"
        val salt = BackupCrypto.generateSalt()
        val key = BackupCrypto.deriveKey(password.toCharArray(), salt, testIterations)

        val payloads =
            listOf(
                "small remember backup zip payload".toByteArray(),
                // > 256 KB crosses multiple 64 KB Tink streaming segments
                Random(42).nextBytes(260 * 1024 + 137),
            )

        payloads.forEach { original ->
            val encrypted = ByteArrayOutputStream()
            BackupCrypto.encryptStream(
                input = ByteArrayInputStream(original),
                output = encrypted,
                key = key,
                salt = salt,
                iterations = testIterations,
            )
            val encryptedBytes = encrypted.toByteArray()
            assertTrue(BackupCrypto.isEncryptedHeader(encryptedBytes))

            // Simulate clean-device restore: decrypt using ONLY encryptedBytes + password
            val decrypted = ByteArrayOutputStream()
            BackupCrypto.decryptStream(
                input = ByteArrayInputStream(encryptedBytes),
                output = decrypted,
                password = password.toCharArray(),
            )
            assertArrayEquals(original, decrypted.toByteArray())
        }
    }

    @Test
    fun encryptingSamePayloadTwiceProducesDifferentCiphertexts() {
        val password = "same-password-different-stream"
        val salt = BackupCrypto.generateSalt()
        val key = BackupCrypto.deriveKey(password.toCharArray(), salt, testIterations)
        val payload = "identical backup contents".toByteArray()

        val first = ByteArrayOutputStream()
        val second = ByteArrayOutputStream()
        BackupCrypto.encryptStream(ByteArrayInputStream(payload), first, key, salt, testIterations)
        BackupCrypto.encryptStream(ByteArrayInputStream(payload), second, key, salt, testIterations)

        assertFalse(first.toByteArray().contentEquals(second.toByteArray()))
    }

    @Test(expected = InvalidBackupPasswordException::class)
    fun wrongPasswordThrowsInvalidBackupPasswordException() {
        val salt = BackupCrypto.generateSalt()
        val key = BackupCrypto.deriveKey("correct-password".toCharArray(), salt, testIterations)
        val encrypted = ByteArrayOutputStream()
        BackupCrypto.encryptStream(
            input = ByteArrayInputStream("secret notes".toByteArray()),
            output = encrypted,
            key = key,
            salt = salt,
            iterations = testIterations,
        )

        BackupCrypto.decryptStream(
            input = ByteArrayInputStream(encrypted.toByteArray()),
            output = ByteArrayOutputStream(),
            password = "wrong-password".toCharArray(),
        )
    }

    @Test(expected = InvalidBackupPasswordException::class)
    fun tamperedHeaderFailsAadAuthentication() {
        val password = "header-aad-test-password"
        val salt = BackupCrypto.generateSalt()
        val key = BackupCrypto.deriveKey(password.toCharArray(), salt, testIterations)
        val encrypted = ByteArrayOutputStream()
        BackupCrypto.encryptStream(
            input = ByteArrayInputStream("protected content".toByteArray()),
            output = encrypted,
            key = key,
            salt = salt,
            iterations = testIterations,
        )

        val tampered = encrypted.toByteArray()
        // Flip a reserved byte inside the 54-byte header (bytes 14..21)
        tampered[15] = (tampered[15].toInt() xor 0xFF).toByte()

        BackupCrypto.decryptStream(
            input = ByteArrayInputStream(tampered),
            output = ByteArrayOutputStream(),
            password = password.toCharArray(),
        )
    }

    @Test(expected = InvalidBackupPasswordException::class)
    fun truncatedCiphertextFailsAuthentication() {
        val password = "truncation-test-password"
        val salt = BackupCrypto.generateSalt()
        val key = BackupCrypto.deriveKey(password.toCharArray(), salt, testIterations)
        val encrypted = ByteArrayOutputStream()
        BackupCrypto.encryptStream(
            input = ByteArrayInputStream(Random(7).nextBytes(120 * 1024)),
            output = encrypted,
            key = key,
            salt = salt,
            iterations = testIterations,
        )

        val truncated = encrypted.toByteArray().copyOf(encrypted.size() / 2)
        BackupCrypto.decryptStream(
            input = ByteArrayInputStream(truncated),
            output = ByteArrayOutputStream(),
            password = password.toCharArray(),
        )
    }

    @Test
    fun headerEncodeDecodeRoundTripPreservesMetadata() {
        val salt = BackupCrypto.generateSalt()
        val encoded = BackupCrypto.encodeHeader(salt, BackupCrypto.DEFAULT_PBKDF2_ITERATIONS)
        assertEquals(BackupCrypto.HEADER_BYTES, encoded.size)
        val decoded = BackupCrypto.decodeHeader(encoded)
        assertEquals(BackupCrypto.FORMAT_VERSION_V1, decoded.version)
        assertEquals(BackupCrypto.KDF_ID_PBKDF2_HMAC_SHA256, decoded.kdfId)
        assertEquals(BackupCrypto.DEFAULT_PBKDF2_ITERATIONS, decoded.iterations)
        assertArrayEquals(salt, decoded.salt)
    }

    @Test
    fun cleanupStaleDecryptedTempFilesDeletesOnlyDecryptedZips() {
        val tempDir = Files.createTempDirectory("backup_crypto_cleanup_test").toFile()
        try {
            val staleDecrypted = tempDir.resolve("${BackupCrypto.DECRYPTED_TEMP_PREFIX}12345.zip").apply { writeText("temp") }
            val unrelatedZip = tempDir.resolve("remember_backup_other.zip").apply { writeText("keep") }
            val unrelatedEnc = tempDir.resolve("${BackupCrypto.DECRYPTED_TEMP_PREFIX}12345.enc").apply { writeText("keep") }

            BackupCrypto.cleanupStaleDecryptedTempFiles(tempDir)

            assertFalse(staleDecrypted.exists())
            assertTrue(unrelatedZip.exists())
            assertTrue(unrelatedEnc.exists())
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
