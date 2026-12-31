package dev.bikram.remember.quickcapture

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.lifecycle.SavedStateHandle
import dev.bikram.remember.data.AttachmentDao
import dev.bikram.remember.data.ChecklistItemDao
import dev.bikram.remember.data.ChecklistItemEntity
import dev.bikram.remember.data.DefaultNotePrefs
import dev.bikram.remember.data.Importance
import dev.bikram.remember.data.NoteAttachmentEntity
import dev.bikram.remember.data.NoteDao
import dev.bikram.remember.data.NoteEntity
import dev.bikram.remember.data.NoteKind
import dev.bikram.remember.data.NoteReminder
import dev.bikram.remember.data.NoteRepository
import dev.bikram.remember.data.NoteTagCacheRow
import dev.bikram.remember.data.NoteTagLink
import dev.bikram.remember.data.NoteWithItems
import dev.bikram.remember.data.Visibility
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class QuickAddViewModelTest {
    private val testDispatcher = StandardTestDispatcher()
    private lateinit var appScope: CoroutineScope

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        appScope = CoroutineScope(SupervisorJob() + testDispatcher)
    }

    @After
    fun tearDown() {
        appScope.cancel()
        Dispatchers.resetMain()
    }

    @Test
    fun quickAddNote_appliesDefaultsMetadataAndEmitsSavedAndClose() =
        runTest(testDispatcher) {
            val store = FakeQuickAddStore()
            val viewModel =
                createViewModel(
                    store = store,
                    defaultVisibility = Visibility.PRIVATE,
                    defaultImportance = Importance.HIGH,
                )

            viewModel.initialize(NoteKind.NOTE)
            advanceUntilIdle()

            assertEquals(NoteKind.NOTE, viewModel.noteKind.value)
            assertEquals(Importance.HIGH, viewModel.importance.value)

            viewModel.setTitle("Dentist")
            viewModel.setBody("Bring insurance card")
            viewModel.saveTagsWithColors(listOf("health"), emptyMap())
            viewModel.setReminders(listOf(NoteReminder(reminderAt = 90_000L)))

            assertTrue(viewModel.saveAndClose())
            val event = viewModel.events.first()
            advanceUntilIdle()

            assertEquals(QuickAddUiEvent.SavedAndClose(NoteKind.NOTE), event)
            val saved = store.notes.values.single()
            assertEquals(NoteKind.NOTE, saved.kind)
            assertEquals("Dentist", saved.title)
            assertEquals("Bring insurance card", saved.body)
            assertEquals(Visibility.PRIVATE, saved.visibility)
            assertEquals(Importance.HIGH, saved.importance)
            assertEquals(listOf("health"), saved.tags)
            assertEquals(90_000L, saved.reminderAt)
        }

    @Test
    fun quickAddList_savesNonBlankItemsInOrderWithUntitledFallback() =
        runTest(testDispatcher) {
            val store = FakeQuickAddStore()
            val viewModel = createViewModel(store = store)

            viewModel.initialize(NoteKind.LIST)
            advanceUntilIdle()

            val firstId =
                viewModel.checklistItems.value
                    .single()
                    .id
            viewModel.updateChecklistItem(firstId, "Milk")
            val secondId = viewModel.addChecklistItem()
            viewModel.updateChecklistItem(secondId, "   ")
            val thirdId = viewModel.addChecklistItem()
            viewModel.updateChecklistItem(thirdId, "Eggs")

            assertTrue(viewModel.saveAndClose())
            val event = viewModel.events.first()
            advanceUntilIdle()

            assertEquals(QuickAddUiEvent.SavedAndClose(NoteKind.LIST), event)
            val saved = store.notes.values.single()
            assertEquals(NoteKind.LIST, saved.kind)
            assertEquals("Untitled list", saved.title)
            val items = store.itemsByNote[saved.id].orEmpty()
            assertEquals(listOf("Milk", "Eggs"), items.map { item -> item.text })
            assertTrue(items.all { item -> !item.checked })
        }

    @Test
    fun toggleNoteKind_convertsBetweenNoteBodyLinesAndChecklistItems() =
        runTest(testDispatcher) {
            val store = FakeQuickAddStore()
            val viewModel = createViewModel(store = store)

            viewModel.initialize(NoteKind.NOTE)
            advanceUntilIdle()

            viewModel.setBody("Apples\n\nBananas")
            viewModel.toggleNoteKind()
            assertEquals(NoteKind.LIST, viewModel.noteKind.value)
            assertEquals(listOf("Apples", "Bananas"), viewModel.checklistItems.value.map { item -> item.text })

            viewModel.setBody("")
            viewModel.toggleNoteKind()
            assertEquals(NoteKind.NOTE, viewModel.noteKind.value)
            assertEquals("Apples\nBananas", viewModel.body.value)
        }

    @Test
    fun openInEditor_blankDraftDoesNotPersistAndEmitsOpenBlankEditor() =
        runTest(testDispatcher) {
            val store = FakeQuickAddStore()
            val viewModel = createViewModel(store = store)

            viewModel.initialize(NoteKind.LIST)
            advanceUntilIdle()

            assertFalse(viewModel.saveAndClose())
            viewModel.openInEditor()
            val event = viewModel.events.first()
            advanceUntilIdle()

            assertEquals(QuickAddUiEvent.OpenBlankEditor(NoteKind.LIST), event)
            assertTrue(store.notes.isEmpty())
        }

    @Test
    fun openInEditor_populatedDraftPersistsAndEmitsSavedForEditor() =
        runTest(testDispatcher) {
            val store = FakeQuickAddStore()
            val viewModel = createViewModel(store = store)

            viewModel.initialize(NoteKind.NOTE)
            advanceUntilIdle()

            viewModel.setTitle("Trip prep")
            viewModel.setReminders(listOf(NoteReminder(reminderAt = 123_456L)))
            viewModel.openInEditor()
            val event = viewModel.events.first()
            advanceUntilIdle()

            assertTrue(event is QuickAddUiEvent.SavedForEditor)
            val savedId = (event as QuickAddUiEvent.SavedForEditor).noteId
            val saved = store.notes.getValue(savedId)
            assertEquals("Trip prep", saved.title)
            assertEquals(123_456L, saved.reminderAt)
        }

    private fun createViewModel(
        store: FakeQuickAddStore,
        defaultVisibility: Visibility = Visibility.DEFAULT,
        defaultImportance: Importance = Importance.DEFAULT,
    ): QuickAddViewModel {
        val prefsDataStore =
            object : DataStore<Preferences> {
                override val data: Flow<Preferences> =
                    flowOf(
                        preferencesOf(
                            stringPreferencesKey("default_visibility") to defaultVisibility.name,
                            stringPreferencesKey("default_importance") to defaultImportance.name,
                        ),
                    )

                override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
                    error("Read-only test DataStore")
                }
            }

        return QuickAddViewModel(
            noteRepository = store.repository(testDispatcher),
            defaultNotePrefs = DefaultNotePrefs(prefsDataStore),
            applicationScope = appScope,
            savedStateHandle = SavedStateHandle(),
            untitledNoteTitle = "Untitled note",
            untitledListTitle = "Untitled list",
            ioDispatcher = testDispatcher,
        )
    }
}

private class FakeQuickAddStore {
    var nextNoteId = 1L
    var nextItemId = 1L
    val notes = linkedMapOf<Long, NoteEntity>()
    val itemsByNote = linkedMapOf<Long, MutableList<ChecklistItemEntity>>()

    fun repository(dispatcher: CoroutineDispatcher): NoteRepository =
        NoteRepository(
            noteDao = FakeQuickAddNoteDao(this),
            itemDao = FakeQuickAddItemDao(this),
            attachmentDao = FakeQuickAddAttachmentDao(),
            ioDispatcher = dispatcher,
            defaultDispatcher = dispatcher,
        )

    fun snapshot(id: Long): NoteWithItems? {
        val note = notes[id] ?: return null
        return NoteWithItems(
            note = note,
            items = itemsByNote[id]?.toList().orEmpty(),
            attachments = emptyList(),
        )
    }
}

private class FakeQuickAddNoteDao(
    private val store: FakeQuickAddStore,
) : NoteDao {
    override fun observeActive(): Flow<List<NoteWithItems>> = flowOf(emptyList())

    override fun observeTrashed(): Flow<List<NoteWithItems>> = flowOf(emptyList())

    override fun observeArchived(): Flow<List<NoteWithItems>> = flowOf(emptyList())

    override fun observe(id: Long): Flow<NoteWithItems?> = flowOf(store.snapshot(id))

    override fun searchNotes(ftsQuery: String): Flow<List<NoteWithItems>> = flowOf(emptyList())

    override fun searchArchived(ftsQuery: String): Flow<List<NoteWithItems>> = flowOf(emptyList())

    override fun searchTrashed(ftsQuery: String): Flow<List<NoteWithItems>> = flowOf(emptyList())

    override suspend fun get(id: Long): NoteWithItems? = store.snapshot(id)

    override suspend fun allNotes(): List<NoteWithItems> = store.notes.keys.mapNotNull(store::snapshot)

    override suspend fun activeRemindersUntil(untilMillis: Long): List<NoteWithItems> = emptyList()

    override suspend fun activeStarred(): List<NoteWithItems> = emptyList()

    override suspend fun insert(note: NoteEntity): Long {
        val id = if (note.id > 0L) note.id else store.nextNoteId++
        store.notes[id] = note.copy(id = id)
        return id
    }

    override suspend fun update(note: NoteEntity) {
        store.notes[note.id] = note
    }

    override suspend fun setStarred(
        id: Long,
        starred: Boolean,
        updatedAt: Long,
    ) = Unit

    override suspend fun updateTagCache(
        id: Long,
        tags: List<String>,
    ) {
        store.notes[id]?.let { existing ->
            store.notes[id] = existing.copy(tags = tags)
        }
    }

    override suspend fun setTrashed(
        id: Long,
        trashed: Boolean,
        updatedAt: Long,
    ) = Unit

    override suspend fun setArchived(
        id: Long,
        archived: Boolean,
        updatedAt: Long,
    ) = Unit

    override suspend fun deleteById(id: Long) {
        store.notes.remove(id)
    }

    override suspend fun allNoteIds(): List<Long> = store.notes.keys.toList()

    override suspend fun noteTagCaches(): List<NoteTagCacheRow> = emptyList()

    override suspend fun noteTagLinks(): List<NoteTagLink> = emptyList()

    override suspend fun countPictureUri(uri: String): Int = 0

    override suspend fun trashedNoteIds(): List<Long> = emptyList()

    override suspend fun archivedNoteIds(): List<Long> = emptyList()

    override suspend fun trashedNoteIdsOlderThan(cutoff: Long): List<Long> = emptyList()

    override suspend fun deleteAllNotes() = Unit

    override suspend fun emptyTrash() = Unit

    override suspend fun deleteTrashedOlderThan(cutoff: Long) = Unit
}

private class FakeQuickAddItemDao(
    private val store: FakeQuickAddStore,
) : ChecklistItemDao {
    override suspend fun itemsFor(noteId: Long): List<ChecklistItemEntity> = store.itemsByNote[noteId]?.toList().orEmpty()

    override suspend fun insert(item: ChecklistItemEntity): Long {
        val id = if (item.id > 0L) item.id else store.nextItemId++
        val persisted = item.copy(id = id)
        store.itemsByNote.getOrPut(item.noteId) { mutableListOf() }.add(persisted)
        return id
    }

    override suspend fun insertAll(items: List<ChecklistItemEntity>) {
        items.forEach { item -> insert(item) }
    }

    override suspend fun update(item: ChecklistItemEntity) = Unit

    override suspend fun deleteById(id: Long) = Unit

    override suspend fun deleteForNote(noteId: Long) {
        store.itemsByNote[noteId] = mutableListOf()
    }
}

private class FakeQuickAddAttachmentDao : AttachmentDao {
    override suspend fun attachmentsFor(noteId: Long): List<NoteAttachmentEntity> = emptyList()

    override suspend fun insert(attachment: NoteAttachmentEntity): Long = 0L

    override suspend fun insertAll(attachments: List<NoteAttachmentEntity>) = Unit

    override suspend fun getById(id: Long): NoteAttachmentEntity? = null

    override suspend fun countByUri(uri: String): Int = 0

    override suspend fun deleteById(id: Long) = Unit

    override suspend fun deleteForNote(noteId: Long) = Unit
}
