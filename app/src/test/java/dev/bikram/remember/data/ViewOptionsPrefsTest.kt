package dev.bikram.remember.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class ViewOptionsPrefsTest {
    private class InMemoryPreferencesDataStore : DataStore<Preferences> {
        private val mutex = Mutex()
        private val state = MutableStateFlow(emptyPreferences())
        override val data: Flow<Preferences> = state

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
            mutex.withLock {
                val updated = transform(state.value)
                state.value = updated
                updated
            }
    }

    @Test
    fun collapsedSectionKeys_defaultsToDoneOnly() =
        runTest {
            val prefs = ViewOptionsPrefs(InMemoryPreferencesDataStore())

            assertEquals(ViewOptionsPrefs.DEFAULT_COLLAPSED_SECTION_KEYS, prefs.collapsedSectionKeys.first())
            assertEquals(setOf(ViewOptionsPrefs.DONE_SECTION_KEY), prefs.collapsedSectionKeys.first())
        }

    @Test
    fun collapsedSectionKeys_persistsCustomSetAndEmptySet() =
        runTest {
            val store = InMemoryPreferencesDataStore()
            val prefs = ViewOptionsPrefs(store)

            val collapsed = setOf("PINNED", "DONE", "Work")
            prefs.setCollapsedSectionKeys(collapsed)
            assertEquals(collapsed, prefs.collapsedSectionKeys.first())

            // Updating ViewOptions must not clobber collapsedSectionKeys.
            prefs.setViewOptions(ViewOptions(sortKey = SortKey.ALPHABETICAL, groupBy = GroupBy.TAG))
            assertEquals(collapsed, prefs.collapsedSectionKeys.first())

            // Expanding every section (empty set) must stay empty rather than reverting to DONE.
            prefs.setCollapsedSectionKeys(emptySet())
            assertEquals(emptySet<String>(), prefs.collapsedSectionKeys.first())

            // A fresh ViewOptionsPrefs instance reading the same store sees the persisted state.
            val reloadedPrefs = ViewOptionsPrefs(store)
            assertEquals(emptySet<String>(), reloadedPrefs.collapsedSectionKeys.first())
        }

    @Test
    fun reset_restoresDefaultCollapsedSectionKeys() =
        runTest {
            val prefs = ViewOptionsPrefs(InMemoryPreferencesDataStore())
            prefs.setCollapsedSectionKeys(emptySet())
            assertEquals(emptySet<String>(), prefs.collapsedSectionKeys.first())

            prefs.reset()

            assertEquals(ViewOptionsPrefs.DEFAULT_COLLAPSED_SECTION_KEYS, prefs.collapsedSectionKeys.first())
        }

    @Test
    fun backupRoundTrip_preservesCollapsedSectionKeysAndHandlesLegacyJson() =
        runTest {
            val source = ViewOptionsPrefs(InMemoryPreferencesDataStore())
            val expected = setOf("OVERDUE", "Work")
            source.setCollapsedSectionKeys(expected)
            val exported = source.exportForBackup()

            val restored = ViewOptionsPrefs(InMemoryPreferencesDataStore())
            restored.importFromBackup(exported)
            assertEquals(expected, restored.collapsedSectionKeys.first())

            // Legacy backups without collapsed_section_keys leave existing collapsed state untouched.
            val legacyJson =
                JSONObject().apply {
                    put("sort_key", SortKey.CREATED.name)
                    put("sort_dir", SortDir.DESC.name)
                    put("group_by", GroupBy.NONE.name)
                    put("note_layout_mode", NoteLayoutMode.MOSAIC.name)
                }
            restored.importFromBackup(legacyJson)
            assertEquals(expected, restored.collapsedSectionKeys.first())
            assertEquals(SortKey.CREATED, restored.state.first().sortKey)
        }
}
