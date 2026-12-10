package dev.bikram.remember.data

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.Locale

data class TagEditResult(
    val oldName: String,
    val newName: String,
)

class TagRepository(
    private val tagDao: TagDao,
    private val noteDao: NoteDao,
    private val database: RememberDatabase? = null,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    fun observeActiveTags(): Flow<List<TagEntity>> = tagDao.observeActiveTags()

    fun observeActiveTagSuggestions(): Flow<List<String>> =
        observeActiveTags().map { tags ->
            tags
                .map { tag -> tag.name }
                .filterNot { RememberReservedTags.isSuggestionReserved(it) }
                .sortedBy { tagName -> tagName.lowercase(Locale.ROOT) }
        }

    fun observeStoredTagNames(): Flow<List<String>> =
        tagDao.observeAllTags().map { tags ->
            tags
                .map { tag -> tag.name }
                .filterNot { RememberReservedTags.isSuggestionReserved(it) }
                .sortedBy { tagName -> tagName.lowercase(Locale.ROOT) }
        }

    /**
     * Rewrites note tag caches so every note uses the spelling stored on the tag row.
     * The first saved spelling stays in place. This only fills in a spelling when a note
     * still has a tag that has never been stored.
     */
    suspend fun alignStoredTagSpellings() {
        val alignNotes =
            suspend {
                val storedNamesByKey = LinkedHashMap<String, String>()
                tagDao.allTags().forEach { tag ->
                    storedNamesByKey.putIfAbsent(tag.normalizedName, tag.name)
                }
                val linksByNoteId =
                    noteDao.noteTagLinks().groupBy(
                        keySelector = { link -> link.noteId },
                        valueTransform = { link -> link.name },
                    )
                noteDao.noteTagCaches().forEach { cache ->
                    val requestedNames = cleanUserVisibleTagNames(cache.tags)
                    val canonicalNames =
                        requestedNames.map { requestedName ->
                            val normalizedName = normalizeTagName(requestedName)
                            storedNamesByKey[normalizedName] ?: requestedName.also {
                                storedNamesByKey[normalizedName] = requestedName
                            }
                        }
                    val reservedTags = cache.tags.filter { tagName -> tagName == RememberReservedTags.STARRED }
                    val linkedNames = linksByNoteId[cache.id].orEmpty()
                    if (linkedNames == canonicalNames && cache.tags == canonicalNames + reservedTags) {
                        return@forEach
                    }
                    replaceTagsForNoteInTransaction(cache.id, canonicalNames)
                }
            }
        if (database != null) {
            database.withTransaction { alignNotes() }
        } else {
            alignNotes()
        }
    }

    fun observeTagColorMap(): Flow<Map<String, String>> =
        tagDao.observeAllTags().map { tags ->
            tags
                .mapNotNull { tag ->
                    val colorHex = tag.colorHex ?: return@mapNotNull null
                    tag.normalizedName to colorHex
                }.toMap()
        }

    fun observeTagNoteCounts(): Flow<Map<String, Int>> =
        tagDao.observeTagNoteCounts().map { rows ->
            rows.associate { row -> row.normalizedName to row.noteCount }
        }

    suspend fun replaceTagsForNote(
        noteId: Long,
        tagNames: List<String>,
    ) {
        val cleanedNames = cleanUserVisibleTagNames(tagNames)
        if (database != null) {
            database.withTransaction {
                replaceTagsForNoteInTransaction(noteId, cleanedNames)
            }
        } else {
            replaceTagsForNoteInTransaction(noteId, cleanedNames)
        }
    }

    suspend fun setTagColor(
        tagName: String,
        colorHex: String?,
    ) {
        val cleanedName = tagName.trim()
        if (cleanedName.isBlank() || RememberReservedTags.isSuggestionReserved(cleanedName)) return
        val normalizedColor = colorHex?.let { normalizeHex(it) }
        if (colorHex != null && normalizedColor == null) return
        if (database != null) {
            database.withTransaction {
                val tag = createOrGetTagInTransaction(cleanedName, normalizedColor)
                tagDao.updateTag(tag.copy(colorHex = normalizedColor, updatedAt = clock()))
            }
        } else {
            val tag = createOrGetTagInTransaction(cleanedName, normalizedColor)
            tagDao.updateTag(tag.copy(colorHex = normalizedColor, updatedAt = clock()))
        }
    }

    suspend fun editTag(
        oldName: String,
        newName: String,
        colorHex: String?,
        resetColor: Boolean = false,
    ): TagEditResult? {
        val oldNormalizedName = normalizeTagName(oldName)
        val cleanedNewName = newName.trim()
        val newNormalizedName = normalizeTagName(cleanedNewName)
        if (oldNormalizedName.isBlank() || newNormalizedName.isBlank()) return null
        if (RememberReservedTags.isSuggestionReserved(oldName.trim()) || RememberReservedTags.isSuggestionReserved(cleanedNewName)) {
            return null
        }
        val normalizedColor = if (resetColor) null else colorHex?.let { normalizeHex(it) }
        if (!resetColor && colorHex != null && normalizedColor == null) return null

        var result: TagEditResult? = null
        if (database != null) {
            database.withTransaction {
                result =
                    editTagInTransaction(
                        oldNormalizedName = oldNormalizedName,
                        newName = cleanedNewName,
                        newNormalizedName = newNormalizedName,
                        colorHex = normalizedColor,
                        resetColor = resetColor,
                    )
            }
        } else {
            result =
                editTagInTransaction(
                    oldNormalizedName = oldNormalizedName,
                    newName = cleanedNewName,
                    newNormalizedName = newNormalizedName,
                    colorHex = normalizedColor,
                    resetColor = resetColor,
                )
        }
        return result
    }

    private suspend fun editTagInTransaction(
        oldNormalizedName: String,
        newName: String,
        newNormalizedName: String,
        colorHex: String?,
        resetColor: Boolean,
    ): TagEditResult? {
        val existingTag = tagDao.getByNormalizedName(oldNormalizedName) ?: return null
        val collision = tagDao.getByNormalizedName(newNormalizedName)
        if (collision != null && collision.id != existingTag.id) return null

        val nextColor = if (resetColor) null else colorHex ?: existingTag.colorHex
        val updatedTag =
            existingTag.copy(
                name = newName,
                normalizedName = newNormalizedName,
                colorHex = nextColor,
                updatedAt = clock(),
            )
        tagDao.updateTag(updatedTag)
        if (oldNormalizedName != newNormalizedName || existingTag.name != newName) {
            tagDao.noteIdsForTag(existingTag.id).forEach { noteId ->
                syncNoteTagCache(noteId)
            }
        }
        return TagEditResult(oldName = existingTag.name, newName = newName)
    }

    suspend fun deleteTag(tagName: String): String? {
        val cleanedName = tagName.trim()
        val normalizedName = normalizeTagName(cleanedName)
        if (normalizedName.isBlank() || RememberReservedTags.isSuggestionReserved(cleanedName)) {
            return null
        }

        var deletedName: String? = null
        if (database != null) {
            database.withTransaction {
                deletedName = deleteTagInTransaction(normalizedName)
            }
        } else {
            deletedName = deleteTagInTransaction(normalizedName)
        }
        return deletedName
    }

    private suspend fun deleteTagInTransaction(normalizedName: String): String? {
        val existingTag = tagDao.getByNormalizedName(normalizedName) ?: return null
        val affectedNoteIds = tagDao.noteIdsForTag(existingTag.id)
        tagDao.deleteAssignmentsForTag(existingTag.id)
        tagDao.deleteTagById(existingTag.id)
        affectedNoteIds.forEach { noteId ->
            syncNoteTagCache(noteId)
        }
        return existingTag.name
    }

    private suspend fun replaceTagsForNoteInTransaction(
        noteId: Long,
        tagNames: List<String>,
    ) {
        tagDao.deleteAssignmentsForNote(noteId)
        val assignments =
            tagNames.mapIndexed { tagIndex, tagName ->
                val tag = createOrGetTagInTransaction(tagName, colorHex = null)
                NoteTagCrossRef(noteId = noteId, tagId = tag.id, sortOrder = tagIndex)
            }
        if (assignments.isNotEmpty()) tagDao.insertAssignments(assignments)
        syncNoteTagCache(noteId)
    }

    private suspend fun createOrGetTagInTransaction(
        tagName: String,
        colorHex: String?,
    ): TagEntity {
        val cleanedName = tagName.trim()
        val normalizedName = normalizeTagName(cleanedName)
        tagDao.getByNormalizedName(normalizedName)?.let { existingTag ->
            val shouldAdoptColor = colorHex != null && existingTag.colorHex == null
            if (shouldAdoptColor) {
                val updatedTag =
                    existingTag.copy(
                        colorHex = colorHex,
                        updatedAt = clock(),
                    )
                tagDao.updateTag(updatedTag)
                return updatedTag
            }
            return existingTag
        }
        val now = clock()
        val insertedId =
            tagDao.insertTag(
                TagEntity(
                    name = cleanedName,
                    normalizedName = normalizedName,
                    colorHex = colorHex,
                    createdAt = now,
                    updatedAt = now,
                ),
            )
        if (insertedId > 0L) {
            return tagDao.getByNormalizedName(normalizedName)
                ?: error("Inserted tag row was not readable")
        }
        return tagDao.getByNormalizedName(normalizedName)
            ?: error("Existing tag row was not readable")
    }

    private suspend fun syncNoteTagCache(noteId: Long) {
        val note = noteDao.get(noteId)?.note ?: return
        val visibleTags = tagDao.tagsForNote(noteId).map { tag -> tag.name }
        val reservedTags = note.tags.filter { tagName -> tagName == RememberReservedTags.STARRED }
        noteDao.updateTagCache(noteId, visibleTags + reservedTags)
    }
}

fun normalizeTagName(tagName: String): String = tagName.trim().lowercase(Locale.ROOT)

/**
 * Keeps the spelling already stored for a tag. A name that does not match any stored tag
 * is returned unchanged so the first save of that tag can become its spelling.
 */
fun tagNamesUsingStoredSpellings(
    requestedNames: List<String>,
    storedNames: Collection<String>,
): List<String> {
    val storedNamesByKey = LinkedHashMap<String, String>()
    storedNames.forEach { storedName ->
        val trimmedName = storedName.trim()
        if (trimmedName.isBlank()) return@forEach
        storedNamesByKey.putIfAbsent(normalizeTagName(trimmedName), trimmedName)
    }
    return cleanUserVisibleTagNames(requestedNames).map { requestedName ->
        storedNamesByKey[normalizeTagName(requestedName)] ?: requestedName
    }
}

internal fun cleanUserVisibleTagNames(tagNames: List<String>): List<String> {
    val seenNames = LinkedHashSet<String>()
    return buildList {
        tagNames.forEach { rawName ->
            val cleanedName = rawName.trim()
            if (cleanedName.isBlank() || cleanedName == RememberReservedTags.STARRED) {
                return@forEach
            }
            val normalizedName = normalizeTagName(cleanedName)
            if (seenNames.add(normalizedName)) add(cleanedName)
        }
    }
}
