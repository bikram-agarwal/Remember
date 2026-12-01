package dev.bikram.remember.webcompanion

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.security.SecureRandom

const val DEFAULT_WEB_COMPANION_PORT = 8765
const val MIN_WEB_COMPANION_PORT = 1024
const val MAX_WEB_COMPANION_PORT = 65535

data class WebCompanionPrefsState(
    val port: Int = DEFAULT_WEB_COMPANION_PORT,
    val pin: String = "",
    val sessionToken: String = "",
    val includeSecretNotes: Boolean = false,
    /** True from the moment the user turns the server on until they turn it off; drives auto-start at launch. */
    val shouldRun: Boolean = false,
)

private val Context.webCompanionDataStore by preferencesDataStore(name = "web_companion_prefs")

class WebCompanionPrefs(
    private val context: Context,
) {
    private object Keys {
        val PORT = intPreferencesKey("web_companion_port")
        val PIN = stringPreferencesKey("web_companion_pin")
        val SESSION_TOKEN = stringPreferencesKey("web_companion_session_token")
        // The stored name predates the "secret notes" wording; kept so the saved choice carries over.
        val INCLUDE_SECRET = booleanPreferencesKey("web_companion_include_locked")
        val SHOULD_RUN = booleanPreferencesKey("web_companion_should_run")
    }

    val state: Flow<WebCompanionPrefsState> =
        context.webCompanionDataStore.data.map { prefs ->
            WebCompanionPrefsState(
                port = (prefs[Keys.PORT] ?: DEFAULT_WEB_COMPANION_PORT).coerceIn(MIN_WEB_COMPANION_PORT, MAX_WEB_COMPANION_PORT),
                pin = prefs[Keys.PIN].orEmpty(),
                sessionToken = prefs[Keys.SESSION_TOKEN].orEmpty(),
                includeSecretNotes = prefs[Keys.INCLUDE_SECRET] ?: false,
                shouldRun = prefs[Keys.SHOULD_RUN] ?: false,
            )
        }

    suspend fun snapshot(): WebCompanionPrefsState = state.first()

    /**
     * Ensures a 6-digit pairing PIN and random session token exist before the server starts.
     * Returns the resulting state.
     */
    suspend fun ensureCredentials(): WebCompanionPrefsState {
        val current = snapshot()
        if (current.pin.length == PIN_LENGTH && current.sessionToken.isNotBlank()) {
            return current
        }
        val nextPin = if (current.pin.length == PIN_LENGTH) current.pin else generatePin()
        val nextToken = current.sessionToken.ifBlank { generateSessionToken() }
        context.webCompanionDataStore.edit { mutable ->
            mutable[Keys.PIN] = nextPin
            mutable[Keys.SESSION_TOKEN] = nextToken
        }
        return current.copy(pin = nextPin, sessionToken = nextToken)
    }

    /**
     * Rotates both the pairing PIN and session token, invalidating all previously paired browsers.
     */
    suspend fun regenerateCredentials(): WebCompanionPrefsState {
        val nextPin = generatePin()
        val nextToken = generateSessionToken()
        context.webCompanionDataStore.edit { mutable ->
            mutable[Keys.PIN] = nextPin
            mutable[Keys.SESSION_TOKEN] = nextToken
        }
        return snapshot()
    }

    suspend fun setPort(port: Int) {
        val clamped = port.coerceIn(MIN_WEB_COMPANION_PORT, MAX_WEB_COMPANION_PORT)
        context.webCompanionDataStore.edit { mutable ->
            mutable[Keys.PORT] = clamped
        }
    }

    suspend fun setShouldRun(shouldRun: Boolean) {
        context.webCompanionDataStore.edit { mutable ->
            mutable[Keys.SHOULD_RUN] = shouldRun
        }
    }

    suspend fun setIncludeSecretNotes(include: Boolean) {
        context.webCompanionDataStore.edit { mutable ->
            mutable[Keys.INCLUDE_SECRET] = include
        }
    }

    companion object {
        private const val PIN_LENGTH = 6
        private const val TOKEN_BYTES = 24
        private val secureRandom = SecureRandom()

        fun generatePin(): String {
            val number = secureRandom.nextInt(1_000_000)
            return number.toString().padStart(PIN_LENGTH, '0')
        }

        fun generateSessionToken(): String {
            val bytes = ByteArray(TOKEN_BYTES)
            secureRandom.nextBytes(bytes)
            return bytes.joinToString(separator = "") { byteVal ->
                "%02x".format(byteVal.toInt() and 0xFF)
            }
        }
    }
}
