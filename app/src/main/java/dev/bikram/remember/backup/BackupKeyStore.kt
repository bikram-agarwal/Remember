package dev.bikram.remember.backup

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Context.backupEncryptionStateStore by preferencesDataStore(name = "backup_encryption_state")

data class ActiveBackupKeyMaterial(
    val key: ByteArray,
    val salt: ByteArray,
    val iterations: Int,
) {
    fun clear() {
        key.fill(0)
    }
}

/**
 * Manages the locally wrapped zero-knowledge backup key so background exports (app exit and daily
 * scheduled WorkManager jobs) can encrypt backups without prompting for a password, while never
 * storing the plaintext password and excluding all key state from settings.json and OS backup.
 */
class BackupKeyStore(
    private val dataStore: DataStore<Preferences>,
) {
    constructor(context: Context) : this(context.backupEncryptionStateStore)

    private object Keys {
        val SALT_B64 = stringPreferencesKey("salt_b64")
        val KDF_ITERATIONS = intPreferencesKey("kdf_iterations")
        val WRAPPED_KEY_IV_B64 = stringPreferencesKey("wrapped_key_iv_b64")
        val WRAPPED_KEY_CT_B64 = stringPreferencesKey("wrapped_key_ct_b64")
    }

    /**
     * Derives a fresh backup key from [password], wraps it in Android Keystore, runs an immediate
     * unwrap self-check, and atomically persists the wrapped state. The caller's [password] array
     * is zeroed in a finally block.
     */
    suspend fun setupAndVerify(
        password: CharArray,
        iterations: Int = BackupCrypto.DEFAULT_PBKDF2_ITERATIONS,
    ): Result<Unit> =
        withContext(Dispatchers.Default) {
            runCatching {
                val salt = BackupCrypto.generateSalt()
                val derivedKey = BackupCrypto.deriveKey(password = password, salt = salt, iterations = iterations)
                try {
                    val (iv, ciphertext) = wrapWithRecovery(derivedKey)
                    dataStore.edit { prefs ->
                        prefs[Keys.SALT_B64] = Base64.encodeToString(salt, Base64.NO_WRAP)
                        prefs[Keys.KDF_ITERATIONS] = iterations
                        prefs[Keys.WRAPPED_KEY_IV_B64] = Base64.encodeToString(iv, Base64.NO_WRAP)
                        prefs[Keys.WRAPPED_KEY_CT_B64] = Base64.encodeToString(ciphertext, Base64.NO_WRAP)
                    }
                    Unit
                } finally {
                    derivedKey.fill(0)
                }
            }.also {
                password.fill('\u0000')
            }
        }

    suspend fun verifyCurrentPassword(password: CharArray): Boolean =
        withContext(Dispatchers.Default) {
            try {
                val active = loadActiveKeyMaterial() ?: return@withContext false
                try {
                    val candidate =
                        BackupCrypto.deriveKey(
                            password = password,
                            salt = active.salt,
                            iterations = active.iterations,
                        )
                    try {
                        BackupCrypto.constantTimeEquals(candidate, active.key)
                    } finally {
                        candidate.fill(0)
                    }
                } finally {
                    active.clear()
                }
            } catch (_: Exception) {
                false
            } finally {
                password.fill('\u0000')
            }
        }

    suspend fun loadActiveKeyMaterial(): ActiveBackupKeyMaterial? =
        withContext(Dispatchers.IO) {
            runCatching {
                val prefs = dataStore.data.first()
                val saltB64 = prefs[Keys.SALT_B64] ?: return@runCatching null
                val ivB64 = prefs[Keys.WRAPPED_KEY_IV_B64] ?: return@runCatching null
                val ctB64 = prefs[Keys.WRAPPED_KEY_CT_B64] ?: return@runCatching null
                val iterations = prefs[Keys.KDF_ITERATIONS] ?: BackupCrypto.DEFAULT_PBKDF2_ITERATIONS
                val wrapperKey = getExistingWrapperKey() ?: return@runCatching null
                val salt = Base64.decode(saltB64, Base64.NO_WRAP)
                val iv = Base64.decode(ivB64, Base64.NO_WRAP)
                val ciphertext = Base64.decode(ctB64, Base64.NO_WRAP)
                val key = unwrapKey(wrapperKey, iv, ciphertext)
                ActiveBackupKeyMaterial(key = key, salt = salt, iterations = iterations)
            }.getOrNull()
        }

    suspend fun hasStoredKey(): Boolean =
        withContext(Dispatchers.IO) {
            val material = loadActiveKeyMaterial() ?: return@withContext false
            material.clear()
            true
        }

    suspend fun clear() {
        withContext(Dispatchers.IO) {
            dataStore.edit { it.clear() }
            deleteWrapperKeyEntry()
        }
    }

    private fun openKeyStore(): KeyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

    private fun getExistingWrapperKey(): SecretKey? {
        val keyStore = openKeyStore()
        return (keyStore.getEntry(KEYSTORE_ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey
    }

    private fun wrapWithRecovery(derivedKey: ByteArray): Pair<ByteArray, ByteArray> {
        val existingWrapperKey = getExistingWrapperKey()
        if (existingWrapperKey != null) {
            val wrapped = runCatching { wrapAndVerify(existingWrapperKey, derivedKey) }.getOrNull()
            if (wrapped != null) return wrapped
            // An existing alias can become permanently invalidated/corrupted in Android Keystore;
            // replace it so setting or resetting a backup password still succeeds.
            deleteWrapperKeyEntry()
        }
        return wrapAndVerify(createWrapperKey(), derivedKey)
    }

    private fun wrapAndVerify(
        wrapperKey: SecretKey,
        derivedKey: ByteArray,
    ): Pair<ByteArray, ByteArray> {
        val (iv, ciphertext) = wrapKey(wrapperKey, derivedKey)
        // Self-check unwrap before persisting so we never commit an unusable key.
        val unwrappedCheck = unwrapKey(wrapperKey, iv, ciphertext)
        try {
            check(BackupCrypto.constantTimeEquals(derivedKey, unwrappedCheck)) {
                "Keystore unwrap verification failed"
            }
        } finally {
            unwrappedCheck.fill(0)
        }
        return iv to ciphertext
    }

    private fun deleteWrapperKeyEntry() {
        val _ =
            runCatching {
                val keyStore = openKeyStore()
                if (keyStore.containsAlias(KEYSTORE_ALIAS)) {
                    keyStore.deleteEntry(KEYSTORE_ALIAS)
                }
            }
    }

    private fun createWrapperKey(): SecretKey {
        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec =
            KeyGenParameterSpec
                .Builder(
                    KEYSTORE_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    private fun wrapKey(
        wrapperKey: SecretKey,
        plaintextKey: ByteArray,
    ): Pair<ByteArray, ByteArray> {
        val cipher = Cipher.getInstance(AES_GCM_NO_PADDING)
        cipher.init(Cipher.ENCRYPT_MODE, wrapperKey)
        val ciphertext = cipher.doFinal(plaintextKey)
        return cipher.iv to ciphertext
    }

    private fun unwrapKey(
        wrapperKey: SecretKey,
        iv: ByteArray,
        ciphertext: ByteArray,
    ): ByteArray {
        val cipher = Cipher.getInstance(AES_GCM_NO_PADDING)
        cipher.init(Cipher.DECRYPT_MODE, wrapperKey, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
        return cipher.doFinal(ciphertext)
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEYSTORE_ALIAS = "remember_backup_key_wrapper"
        const val AES_GCM_NO_PADDING = "AES/GCM/NoPadding"
        const val GCM_TAG_LENGTH_BITS = 128
    }
}
