package dev.bikram.remember.webcompanion

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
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
    /** The pairing PIN. It works once: a successful pairing replaces it, so a PIN that was overheard is already dead. */
    val pin: String = "",
    /** Paired browsers, most recently used first. Only hashes of their tokens are stored. */
    val sessions: List<WebSession> = emptyList(),
    val includeSecretNotes: Boolean = false,
    /**
     * Serve over HTTPS with a certificate the phone makes itself (see [WebCompanionTls]) instead of plain HTTP. On unless
     * the user turned it off: plain HTTP lets anyone on the same Wi-Fi read the PIN and the notes.
     */
    val useHttps: Boolean = true,
    /** True from the moment the user turns the server on until they turn it off; drives auto-start at launch. */
    val shouldRun: Boolean = false,
    /**
     * Counts every change to these preferences. The server keeps whichever snapshot has the highest number, so an
     * older one that arrives late can never undo a pairing, a sign-out or a setting that was changed after it.
     */
    val revision: Long = 0,
)

/** A freshly paired browser: [token] is the only copy of its secret, the [state] already includes its session. */
data class PairedBrowser(
    val token: String,
    val state: WebCompanionPrefsState,
)

private val Context.webCompanionDataStore by preferencesDataStore(name = "web_companion_prefs")

class WebCompanionPrefs(
    private val context: Context,
) {
    private object Keys {
        val PORT = intPreferencesKey("web_companion_port")
        val PIN = stringPreferencesKey("web_companion_pin")
        val SESSIONS = stringPreferencesKey("web_companion_sessions")
        val REVISION = longPreferencesKey("web_companion_revision")

        // The stored name predates the "secret notes" wording; kept so the saved choice carries over.
        val INCLUDE_SECRET = booleanPreferencesKey("web_companion_include_locked")
        val SHOULD_RUN = booleanPreferencesKey("web_companion_should_run")
        val USE_HTTPS = booleanPreferencesKey("web_companion_https")
    }

    val state: Flow<WebCompanionPrefsState> = context.webCompanionDataStore.data.map { prefs -> prefs.toState() }

    private fun Preferences.toState() =
        WebCompanionPrefsState(
            port = (this[Keys.PORT] ?: DEFAULT_WEB_COMPANION_PORT).coerceIn(MIN_WEB_COMPANION_PORT, MAX_WEB_COMPANION_PORT),
            pin = this[Keys.PIN].orEmpty(),
            sessions = WebSessions.decode(this[Keys.SESSIONS]),
            includeSecretNotes = this[Keys.INCLUDE_SECRET] ?: false,
            useHttps = this[Keys.USE_HTTPS] ?: true,
            shouldRun = this[Keys.SHOULD_RUN] ?: false,
            revision = this[Keys.REVISION] ?: 0L,
        )

    private fun MutablePreferences.bumpRevision() {
        this[Keys.REVISION] = (this[Keys.REVISION] ?: 0L) + 1
    }

    suspend fun snapshot(): WebCompanionPrefsState = state.first()

    /** Makes sure a 6-digit pairing PIN exists before the server starts. Returns the resulting state. */
    suspend fun ensureCredentials(): WebCompanionPrefsState {
        val current = snapshot()
        if (current.pin.length == PIN_LENGTH) return current
        return context.webCompanionDataStore
            .edit { mutable ->
                mutable[Keys.PIN] = generatePin()
                mutable.bumpRevision()
            }.toState()
    }

    /**
     * Records a browser that just proved it knows the PIN, and replaces the PIN. The new session's token is returned
     * once and never stored; a PIN that has been used is a PIN that is gone.
     */
    suspend fun pairBrowser(
        label: String,
        now: Long,
    ): PairedBrowser {
        val token = WebSessions.newToken()
        val updated =
            context.webCompanionDataStore.edit { mutable ->
                val sessions = WebSessions.decode(mutable[Keys.SESSIONS])
                val added = WebSessions.create(token, label, now)
                mutable[Keys.SESSIONS] = WebSessions.encode(WebSessions.paired(sessions, added, now))
                mutable[Keys.PIN] = generatePin()
                mutable.bumpRevision()
            }
        return PairedBrowser(token, updated.toState())
    }

    suspend fun touchSession(
        id: String,
        now: Long,
    ): WebCompanionPrefsState =
        context.webCompanionDataStore
            .edit { mutable ->
                mutable[Keys.SESSIONS] = WebSessions.encode(WebSessions.touched(WebSessions.decode(mutable[Keys.SESSIONS]), id, now))
                mutable.bumpRevision()
            }.toState()

    suspend fun revokeSession(id: String): WebCompanionPrefsState =
        context.webCompanionDataStore
            .edit { mutable ->
                mutable[Keys.SESSIONS] = WebSessions.encode(WebSessions.revoked(WebSessions.decode(mutable[Keys.SESSIONS]), id))
                mutable.bumpRevision()
            }.toState()

    /** A new PIN, for when the shown one may have been seen. Browsers that are already paired stay paired. */
    suspend fun newPin(): WebCompanionPrefsState =
        context.webCompanionDataStore
            .edit { mutable ->
                mutable[Keys.PIN] = generatePin()
                mutable.bumpRevision()
            }.toState()

    /** Signs every browser out and replaces the PIN. */
    suspend fun signOutAllBrowsers(): WebCompanionPrefsState =
        context.webCompanionDataStore
            .edit { mutable ->
                mutable[Keys.SESSIONS] = WebSessions.encode(emptyList())
                mutable[Keys.PIN] = generatePin()
                mutable.bumpRevision()
            }.toState()

    suspend fun setPort(port: Int) {
        val clamped = port.coerceIn(MIN_WEB_COMPANION_PORT, MAX_WEB_COMPANION_PORT)
        context.webCompanionDataStore.edit { mutable ->
            mutable[Keys.PORT] = clamped
            mutable.bumpRevision()
        }
    }

    suspend fun setShouldRun(shouldRun: Boolean) {
        context.webCompanionDataStore.edit { mutable ->
            mutable[Keys.SHOULD_RUN] = shouldRun
            mutable.bumpRevision()
        }
    }

    suspend fun setUseHttps(enabled: Boolean) {
        context.webCompanionDataStore.edit { mutable ->
            mutable[Keys.USE_HTTPS] = enabled
            mutable.bumpRevision()
        }
    }

    suspend fun setIncludeSecretNotes(include: Boolean) {
        context.webCompanionDataStore.edit { mutable ->
            mutable[Keys.INCLUDE_SECRET] = include
            mutable.bumpRevision()
        }
    }

    companion object {
        private const val PIN_LENGTH = 6
        private val secureRandom = SecureRandom()

        fun generatePin(): String {
            val number = secureRandom.nextInt(1_000_000)
            return number.toString().padStart(PIN_LENGTH, '0')
        }
    }
}
