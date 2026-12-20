package dev.bikram.remember.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

class ViewOptionsPrefs internal constructor(
    private val dataStore: DataStore<Preferences>,
) {
    constructor(context: Context) : this(context.viewOptionsDataStore)

    companion object {
        internal const val DONE_SECTION_KEY = "DONE"
        val DEFAULT_COLLAPSED_SECTION_KEYS: Set<String> = setOf(DONE_SECTION_KEY)
    }

    private object Keys {
        val SORT_KEY = stringPreferencesKey("sort_key")
        val SORT_DIR = stringPreferencesKey("sort_dir")
        val GROUP_BY = stringPreferencesKey("group_by")
        val NOTE_LAYOUT_MODE = stringPreferencesKey("note_layout_mode")
        val COLLAPSED_SECTION_KEYS = stringSetPreferencesKey("collapsed_section_keys")
    }

    val state: Flow<ViewOptions> =
        dataStore.data.map { prefs ->
            val defaultViewOptions = ViewOptions()
            ViewOptions(
                sortKey =
                    runCatching { SortKey.valueOf(prefs[Keys.SORT_KEY] ?: "") }
                        .getOrDefault(defaultViewOptions.sortKey),
                sortDir =
                    runCatching { SortDir.valueOf(prefs[Keys.SORT_DIR] ?: "") }
                        .getOrDefault(defaultViewOptions.sortDir),
                groupBy =
                    runCatching { GroupBy.valueOf(prefs[Keys.GROUP_BY] ?: "") }
                        .getOrDefault(defaultViewOptions.groupBy),
                noteLayoutMode =
                    runCatching { NoteLayoutMode.valueOf(prefs[Keys.NOTE_LAYOUT_MODE] ?: "") }
                        .getOrDefault(defaultViewOptions.noteLayoutMode),
            )
        }

    val collapsedSectionKeys: Flow<Set<String>> =
        dataStore.data.map { prefs ->
            prefs[Keys.COLLAPSED_SECTION_KEYS] ?: DEFAULT_COLLAPSED_SECTION_KEYS
        }

    suspend fun setViewOptions(value: ViewOptions) {
        dataStore.edit {
            it[Keys.SORT_KEY] = value.sortKey.name
            it[Keys.SORT_DIR] = value.sortDir.name
            it[Keys.GROUP_BY] = value.groupBy.name
            it[Keys.NOTE_LAYOUT_MODE] = value.noteLayoutMode.name
        }
    }

    suspend fun setCollapsedSectionKeys(keys: Set<String>) {
        dataStore.edit {
            it[Keys.COLLAPSED_SECTION_KEYS] = keys
        }
    }

    suspend fun exportForBackup(): JSONObject {
        val prefs = dataStore.data.first()
        val defaultViewOptions = ViewOptions()
        val collapsedKeys = prefs[Keys.COLLAPSED_SECTION_KEYS] ?: DEFAULT_COLLAPSED_SECTION_KEYS
        return JSONObject().apply {
            put(Keys.SORT_KEY.name, prefs[Keys.SORT_KEY] ?: defaultViewOptions.sortKey.name)
            put(Keys.SORT_DIR.name, prefs[Keys.SORT_DIR] ?: defaultViewOptions.sortDir.name)
            put(Keys.GROUP_BY.name, prefs[Keys.GROUP_BY] ?: defaultViewOptions.groupBy.name)
            put(Keys.NOTE_LAYOUT_MODE.name, prefs[Keys.NOTE_LAYOUT_MODE] ?: defaultViewOptions.noteLayoutMode.name)
            put(Keys.COLLAPSED_SECTION_KEYS.name, JSONArray(collapsedKeys.sorted()))
        }
    }

    suspend fun importFromBackup(json: JSONObject?) {
        if (json == null || json.length() == 0) return
        dataStore.edit { mutable ->
            fun stringOrNull(key: String): String? = if (json.has(key) && !json.isNull(key)) json.getString(key) else null
            stringOrNull(Keys.SORT_KEY.name)?.let { mutable[Keys.SORT_KEY] = it }
            stringOrNull(Keys.SORT_DIR.name)?.let { mutable[Keys.SORT_DIR] = it }
            stringOrNull(Keys.GROUP_BY.name)?.let { mutable[Keys.GROUP_BY] = it }
            stringOrNull(Keys.NOTE_LAYOUT_MODE.name)?.let { mutable[Keys.NOTE_LAYOUT_MODE] = it }
            if (json.has(Keys.COLLAPSED_SECTION_KEYS.name) && !json.isNull(Keys.COLLAPSED_SECTION_KEYS.name)) {
                json.optJSONArray(Keys.COLLAPSED_SECTION_KEYS.name)?.let { array ->
                    val importedKeys = LinkedHashSet<String>(array.length())
                    for (index in 0 until array.length()) {
                        val key = array.optString(index, "")
                        if (key.isNotEmpty()) importedKeys.add(key)
                    }
                    mutable[Keys.COLLAPSED_SECTION_KEYS] = importedKeys
                }
            }
        }
    }

    suspend fun reset() {
        dataStore.edit { it.clear() }
    }
}
