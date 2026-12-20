package dev.bikram.remember.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TagRepositoryTest {
    @Test
    fun `normalizes tag names with locale-safe lowercase`() {
        assertEquals("work", normalizeTagName(" Work "))
        assertEquals("office", normalizeTagName("OFFICE"))
    }

    @Test
    fun `cleans tag list for normalized assignments`() {
        val cleanedTags =
            cleanUserVisibleTagNames(
                listOf(
                    " Work ",
                    "work",
                    "",
                    RememberReservedTags.STARRED,
                    "Personal",
                    " personal ",
                ),
            )

        assertEquals(listOf("Work", "Personal"), cleanedTags)
    }

    @Test
    fun `keeps the stored spelling when a tag already exists`() {
        assertEquals(
            listOf("Errands", "Travel"),
            tagNamesUsingStoredSpellings(
                requestedNames = listOf(" errands ", "errands", "Travel"),
                storedNames = listOf("Errands"),
            ),
        )
    }

    @Test
    fun `keeps a new tag spelling when nothing is stored`() {
        assertEquals(
            listOf("Errands"),
            tagNamesUsingStoredSpellings(
                requestedNames = listOf("Errands"),
                storedNames = emptyList(),
            ),
        )
    }

    @Test
    fun `deleteTag removes tag row, assignments, and note tag caches while preserving reserved tags`() =
        runBlocking {
            val tagDao = InMemoryTagDao()
            val noteDao =
                InMemoryNoteDao(
                    listOf(
                        sampleNote(id = 1L, tags = listOf(RememberReservedTags.STARRED)),
                        sampleNote(id = 2L, archived = true),
                        sampleNote(id = 3L, trashed = true),
                    ),
                )
            val repository = TagRepository(tagDao = tagDao, noteDao = noteDao, clock = { 100L })

            repository.replaceTagsForNote(1L, listOf("Work", "Personal"))
            repository.replaceTagsForNote(2L, listOf("Work"))
            repository.replaceTagsForNote(3L, listOf("Work", "Urgent"))

            assertEquals(
                mapOf("work" to 3, "personal" to 1, "urgent" to 1),
                repository.observeTagNoteCounts().first(),
            )

            val deletedName = repository.deleteTag(" work ")

            assertEquals("Work", deletedName)
            assertNull(tagDao.getByNormalizedName("work"))
            assertEquals(
                mapOf("personal" to 1, "urgent" to 1),
                repository.observeTagNoteCounts().first(),
            )
            assertEquals(listOf("Personal", "Urgent"), tagDao.allTags().map { tag -> tag.name }.sorted())
            assertEquals(listOf("Personal", RememberReservedTags.STARRED), noteDao.get(1L)?.note?.tags)
            assertEquals(emptyList<String>(), noteDao.get(2L)?.note?.tags)
            assertEquals(listOf("Urgent"), noteDao.get(3L)?.note?.tags)
        }

    @Test
    fun `deleteTag ignores blank, unknown, and reserved tag names`() =
        runBlocking {
            val tagDao = InMemoryTagDao()
            val noteDao = InMemoryNoteDao(listOf(sampleNote(id = 1L)))
            val repository = TagRepository(tagDao = tagDao, noteDao = noteDao, clock = { 100L })
            repository.replaceTagsForNote(1L, listOf("Work"))

            assertNull(repository.deleteTag("   "))
            assertNull(repository.deleteTag("Missing"))
            assertNull(repository.deleteTag(RememberReservedTags.STARRED))
            assertEquals(listOf("Work"), tagDao.allTags().map { tag -> tag.name })
            assertEquals(listOf("Work"), noteDao.get(1L)?.note?.tags)
        }

    private fun sampleNote(
        id: Long,
        archived: Boolean = false,
        trashed: Boolean = false,
        tags: List<String> = emptyList(),
    ): NoteEntity =
        NoteEntity(
            id = id,
            kind = NoteKind.NOTE,
            title = "Note $id",
            body = "",
            colorIndex = 0,
            starred = tags.contains(RememberReservedTags.STARRED),
            archived = archived,
            trashed = trashed,
            tags = tags,
            createdAt = 1L,
            updatedAt = 1L,
        )

    private class InMemoryTagDao : TagDao {
        private var nextId = 1L
        private val tags = LinkedHashMap<Long, TagEntity>()
        private val assignments = mutableListOf<NoteTagCrossRef>()

        override fun observeAllTags(): Flow<List<TagEntity>> = flowOf(tags.values.sortedBy { tag -> tag.normalizedName })

        override suspend fun allTags(): List<TagEntity> = tags.values.toList()

        override fun observeActiveTags(): Flow<List<TagEntity>> = observeAllTags()

        override suspend fun tagsForNote(noteId: Long): List<TagEntity> =
            assignments
                .filter { assignment -> assignment.noteId == noteId }
                .sortedWith(compareBy<NoteTagCrossRef> { it.sortOrder }.thenBy { tags[it.tagId]?.normalizedName.orEmpty() })
                .mapNotNull { assignment -> tags[assignment.tagId] }

        override suspend fun getByNormalizedName(normalizedName: String): TagEntity? = tags.values.firstOrNull { tag -> tag.normalizedName == normalizedName }

        override suspend fun noteIdsForTag(tagId: Long): List<Long> =
            assignments
                .filter { assignment -> assignment.tagId == tagId }
                .map { assignment -> assignment.noteId }
                .distinct()

        override fun observeTagNoteCounts(): Flow<List<TagNoteCountRow>> =
            flowOf(
                tags.values.map { tag ->
                    val count =
                        assignments
                            .filter { assignment -> assignment.tagId == tag.id }
                            .map { assignment -> assignment.noteId }
                            .distinct()
                            .size
                    TagNoteCountRow(normalizedName = tag.normalizedName, noteCount = count)
                },
            )

        override suspend fun insertTag(tag: TagEntity): Long {
            if (tags.values.any { existing -> existing.normalizedName == tag.normalizedName }) return -1L
            val assignedId = if (tag.id > 0L) tag.id else nextId++
            tags[assignedId] = tag.copy(id = assignedId)
            return assignedId
        }

        override suspend fun updateTag(tag: TagEntity) {
            tags[tag.id] = tag
        }

        override suspend fun deleteAssignmentsForNote(noteId: Long) {
            assignments.removeAll { assignment -> assignment.noteId == noteId }
        }

        override suspend fun deleteAssignmentsForTag(tagId: Long) {
            assignments.removeAll { assignment -> assignment.tagId == tagId }
        }

        override suspend fun deleteTagById(tagId: Long) {
            tags.remove(tagId)
        }

        override suspend fun insertAssignments(assignments: List<NoteTagCrossRef>) {
            assignments.forEach { incoming ->
                this.assignments.removeAll { existing ->
                    existing.noteId == incoming.noteId && existing.tagId == incoming.tagId
                }
                this.assignments.add(incoming)
            }
        }
    }

    private class InMemoryNoteDao(
        initialNotes: List<NoteEntity>,
    ) : NoteDao {
        private val notes = initialNotes.associateBy { note -> note.id }.toMutableMap()

        override fun observeActive(): Flow<List<NoteWithItems>> = flowOf(emptyList())

        override fun observeTrashed(): Flow<List<NoteWithItems>> = flowOf(emptyList())

        override fun observeArchived(): Flow<List<NoteWithItems>> = flowOf(emptyList())

        override fun observe(id: Long): Flow<NoteWithItems?> = flowOf(notes[id]?.let { NoteWithItems(it, emptyList()) })

        override suspend fun get(id: Long): NoteWithItems? = notes[id]?.let { NoteWithItems(it, emptyList()) }

        override suspend fun allNotes(): List<NoteWithItems> = notes.values.map { NoteWithItems(it, emptyList()) }

        override suspend fun activeRemindersUntil(untilMillis: Long): List<NoteWithItems> = emptyList()

        override suspend fun activeStarred(): List<NoteWithItems> = emptyList()

        override fun searchNotes(ftsQuery: String): Flow<List<NoteWithItems>> = flowOf(emptyList())

        override fun searchArchived(ftsQuery: String): Flow<List<NoteWithItems>> = flowOf(emptyList())

        override fun searchTrashed(ftsQuery: String): Flow<List<NoteWithItems>> = flowOf(emptyList())

        override suspend fun insert(note: NoteEntity): Long {
            notes[note.id] = note
            return note.id
        }

        override suspend fun update(note: NoteEntity) {
            notes[note.id] = note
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
            val current = notes[id] ?: return
            notes[id] = current.copy(tags = tags)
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
            notes.remove(id)
        }

        override suspend fun allNoteIds(): List<Long> = notes.keys.toList()

        override suspend fun noteTagCaches(): List<NoteTagCacheRow> = notes.values.map { note -> NoteTagCacheRow(note.id, note.tags) }

        override suspend fun noteTagLinks(): List<NoteTagLink> = emptyList()

        override suspend fun countPictureUri(uri: String): Int = 0

        override suspend fun trashedNoteIds(): List<Long> = emptyList()

        override suspend fun archivedNoteIds(): List<Long> = emptyList()

        override suspend fun trashedNoteIdsOlderThan(cutoff: Long): List<Long> = emptyList()

        override suspend fun deleteAllNotes() = notes.clear()

        override suspend fun emptyTrash() = Unit

        override suspend fun deleteTrashedOlderThan(cutoff: Long) = Unit
    }
}
