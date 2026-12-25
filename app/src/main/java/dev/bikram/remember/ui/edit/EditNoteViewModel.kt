package dev.bikram.remember.ui.edit

import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.bikram.remember.data.AppMediaStorage
import dev.bikram.remember.data.DefaultNotePrefs
import dev.bikram.remember.data.NoteOptions
import dev.bikram.remember.data.NoteRepository
import dev.bikram.remember.data.getActiveReminders
import dev.bikram.remember.di.PendingTagDeletion
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Owns the free-text body for the Edit Note screen on top of every persisted field shared with
 * lists in [BaseEditorViewModel]. Only the body payload and the create/update/diff calls that
 * depend on it live here; setters, tag handling, and the note-lifecycle actions are inherited.
 */
@HiltViewModel(assistedFactory = EditNoteViewModel.Factory::class)
class EditNoteViewModel
    @AssistedInject
    constructor(
        repository: NoteRepository,
        appMediaStorage: AppMediaStorage? = null,
        @Assisted initialNoteId: Long? = null,
        @Assisted prefillBody: String = "",
        defaultNotePrefs: DefaultNotePrefs? = null,
        pendingTagDeletion: PendingTagDeletion? = null,
    ) : BaseEditorViewModel(repository, appMediaStorage, initialNoteId, prefillBody, defaultNotePrefs, pendingTagDeletion) {
        @AssistedFactory
        interface Factory {
            fun create(
                initialNoteId: Long? = null,
                prefillBody: String = "",
            ): EditNoteViewModel
        }

        private val _body = MutableStateFlow(if (noteId == null) prefillBody else "")
        val body: StateFlow<String> = _body.asStateFlow()

        init {
            if (noteId != null) {
                check(persistence.tryLock()) { "persistence lock must be unlocked at construction" }
                viewModelScope.launch {
                    var noteFound = false
                    try {
                        val existing = repository.get(noteId)
                        if (existing != null) {
                            noteFound = true
                            applyLoadedCommon(existing)
                            _body.value = existing.note.body
                        }
                    } finally {
                        // Leave loading when the load finishes: missing row, success, or thrown from get().
                        finishInitialLoad(noteFound)
                        persistence.unlock()
                    }
                }
                startExternalFieldMirror(noteId)
            }
        }

        fun setBody(value: String) {
            if (_body.value == value) return
            _body.value = value
            markDirty()
        }

        override suspend fun persistNewDraftForAttachment(): Long {
            val newId =
                repository.createNote(
                    title = title.value,
                    body = _body.value,
                    colorIndex = 0,
                    options = currentOptions(),
                )
            loadedId = newId
            syncHasPersistedRow()
            startExternalFieldMirror(newId)
            if (starred.value) repository.setStarred(newId, true)
            return newId
        }

        private fun hasNetChanges(): Boolean {
            val id = loadedId
            val t = title.value
            val b = _body.value
            val opts = currentOptions()
            val starred = starred.value
            if (id == null) {
                return t.isNotBlank() || b.isNotBlank() || attachments.value.isNotEmpty() || opts.pictureUri != null || opts.tags.isNotEmpty() || opts.reminderAt != null || opts.actions.isNotEmpty() || opts.iconKey != null
            } else {
                val old = originalNote ?: return true
                if (t != old.title) return true
                if (b != old.body) return true
                if (starred != old.starred) return true
                if (opts.reminderAt != old.reminderAt) return true
                if (opts.importance != old.importance) return true
                if (opts.visibility != old.visibility) return true
                if (opts.pictureUri != old.pictureUri) return true
                if (opts.pictureHeroFraming != old.pictureHeroFraming) return true
                if (opts.locked != old.locked) return true
                if (opts.iconKey != old.iconKey) return true
                if (opts.actions != old.actions) return true
                if (opts.tags != old.tags) return true
                if (opts.recurrence != old.recurrence) return true
                if (opts.reminders != old.getActiveReminders()) return true
                return false
            }
        }

        override suspend fun saveIfNeeded(untitledName: String): (suspend () -> Unit)? {
            return persistence.withLock {
                if (missingNote.value) {
                    persistence.clearDirty()
                    return@withLock null
                }
                if (!hasNetChanges()) {
                    acceptPersistedSnapshot(originalNote)
                    persistence.clearDirty()
                    return@withLock null
                }
                val titleValue = title.value
                val bodyValue = _body.value
                val id = loadedId
                val finalTitle = titleValue.ifBlank { untitledName }
                if (id == null) {
                    if (!persistence.isDirty) return@withLock null
                    val epochAtWrite = persistence.currentEpoch()
                    val newId = repository.createNote(finalTitle, bodyValue, 0, currentOptions())
                    loadedId = newId
                    syncHasPersistedRow()
                    startExternalFieldMirror(newId)
                    if (titleValue.isBlank()) setTitle(finalTitle)
                    if (starred.value) repository.setStarred(newId, true)
                    persistence.clearDirtyIfUnchanged(epochAtWrite)

                    val savedNote = repository.get(newId)?.note
                    acceptPersistedSnapshot(savedNote)
                    if (savedNote != null) {
                        updateTimestamps(savedNote.createdAt, savedNote.updatedAt)
                    }

                    return@withLock {
                        repository.moveToTrash(newId)
                    }
                } else {
                    if (!persistence.isDirty) return@withLock null
                    val old = originalNote
                    val epochAtWrite = persistence.currentEpoch()
                    repository.updateNote(id, finalTitle, bodyValue, 0, currentOptions())
                    if (titleValue.isBlank()) setTitle(finalTitle)
                    val cur = repository.get(id)?.note
                    if (cur != null && cur.starred != starred.value) {
                        repository.setStarred(id, starred.value)
                    }
                    persistence.clearDirtyIfUnchanged(epochAtWrite)

                    val savedNote = repository.get(id)?.note
                    acceptPersistedSnapshot(savedNote)
                    if (savedNote != null) {
                        updateTimestamps(savedNote.createdAt, savedNote.updatedAt)
                    }

                    if (old != null) {
                        return@withLock {
                            repository.updateNote(
                                id = id,
                                title = old.title,
                                body = old.body,
                                colorIndex = old.colorIndex,
                                options =
                                    NoteOptions(
                                        reminderAt = old.reminderAt,
                                        importance = old.importance,
                                        visibility = old.visibility,
                                        pictureUri = old.pictureUri,
                                        pictureHeroFraming = old.pictureHeroFraming,
                                        locked = old.locked,
                                        iconKey = old.iconKey,
                                        actions = old.actions,
                                        tags = old.tags,
                                        recurrence = old.recurrence,
                                        reminders = old.getActiveReminders(),
                                    ),
                            )
                            repository.setStarred(id, old.starred)
                        }
                    } else {
                        return@withLock null
                    }
                }
            }
        }

        suspend fun convertToChecklist(untitledName: String): Long? =
            persistence.withLock {
                if (missingNote.value) return@withLock null
                val items = markdownToPersistableChecklistItems(_body.value)
                val finalTitle = title.value.ifBlank { untitledName }
                val existingId = loadedId
                if (existingId == null) {
                    val newId = repository.createListWithItems(finalTitle, 0, items, currentOptions())
                    loadedId = newId
                    syncHasPersistedRow()
                    if (starred.value) repository.setStarred(newId, true)
                    persistence.clearDirty()
                    newId
                } else {
                    val converted =
                        repository.convertNoteToList(
                            id = existingId,
                            title = finalTitle,
                            items = items,
                            options = currentOptions(),
                        )
                    if (converted) {
                        // Like a normal save: the draft's star wins both ways, so an un-star sticks.
                        val saved = repository.get(existingId)?.note
                        if (saved != null && saved.starred != starred.value) repository.setStarred(existingId, starred.value)
                        persistence.clearDirty()
                        existingId
                    } else {
                        null
                    }
                }
            }
    }
