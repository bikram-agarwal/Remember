package dev.bikram.remember.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.bikram.remember.data.NoteOptions
import dev.bikram.remember.data.NoteRepository
import dev.bikram.remember.data.NoteSwipeAction
import dev.bikram.remember.data.NoteWithItems
import dev.bikram.remember.data.NotesFilter
import dev.bikram.remember.data.RememberReservedTags
import dev.bikram.remember.data.ViewOptions
import dev.bikram.remember.data.ViewOptionsPrefs
import dev.bikram.remember.data.normalizeTagName
import dev.bikram.remember.data.pinned
import dev.bikram.remember.di.PendingNoteSelection
import dev.bikram.remember.di.PendingTagDeletion
import dev.bikram.remember.ui.common.BulkUndoableAction
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toPersistentSet
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface HomeEvent {
    data class OpenNote(
        val note: NoteWithItems,
        val forceEdit: Boolean,
    ) : HomeEvent

    /**
     * Emitted after a bulk action (archive / trash / mark-done) completes. The screen
     * uses this to surface a snackbar with an Undo affordance. The repository layer
     * has already coalesced all row writes into a single Flow emission so the list
     * has reflowed by the time this event fires.
     */
    data class BulkActionPerformed(
        val action: BulkUndoableAction,
    ) : HomeEvent
}

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
class HomeViewModel
    @Inject
    constructor(
        private val repository: NoteRepository,
        private val viewOptionsPrefs: ViewOptionsPrefs,
        private val pendingNoteSelection: PendingNoteSelection,
        private val pendingTagDeletion: PendingTagDeletion,
    ) : ViewModel() {
        private val filter = MutableStateFlow(NotesFilter())
        private val selectedIds = MutableStateFlow(persistentSetOf<Long>())
        private val viewOptionsFlow = viewOptionsPrefs.state.distinctUntilChanged()
        private val _stickyDeleteTag = MutableStateFlow<String?>(null)
        val stickyDeleteTag: StateFlow<String?> = _stickyDeleteTag.asStateFlow()

        // One-shot UI events: a Channel (not a SharedFlow) so emission never suspends the
        // view model, each event is delivered exactly once, and nothing replays on rotation.
        private val _events = Channel<HomeEvent>(Channel.BUFFERED)
        val events: Flow<HomeEvent> = _events.receiveAsFlow()

        /**
         * Trimmed, deduplicated, debounced search text shared by the three search sources
         * below. Without the debounce each keystroke fans out to three FTS queries (active,
         * archived, trashed); with it, burst typing collapses into a single query. Clearing
         * the field (blank text) skips the wait so the list snaps back to active immediately.
         */
        private val queryText: Flow<String> =
            filter
                .map { it.text.trim() }
                .distinctUntilChanged()
                .debounce { text -> if (text.isBlank()) 0L else SEARCH_DEBOUNCE_MILLIS }

        private val notesSource: Flow<List<NoteWithItems>> =
            queryText.flatMapLatest { text ->
                if (text.isBlank()) {
                    repository.observeActive()
                } else {
                    repository.searchNotes(text)
                }
            }

        private val archivedSearchSource: Flow<List<NoteWithItems>> =
            combine(queryText, _stickyDeleteTag) { text, stickyTag -> text to (stickyTag != null) }
                .distinctUntilChanged()
                .flatMapLatest { (text, previewingTagDeletion) ->
                    when {
                        text.isNotBlank() -> repository.searchArchivedNotes(text)
                        previewingTagDeletion -> repository.observeArchived()
                        else -> flowOf(emptyList())
                    }
                }

        private val trashedSearchSource: Flow<List<NoteWithItems>> =
            combine(queryText, _stickyDeleteTag) { text, stickyTag -> text to (stickyTag != null) }
                .distinctUntilChanged()
                .flatMapLatest { (text, previewingTagDeletion) ->
                    when {
                        text.isNotBlank() -> repository.searchTrashedNotes(text)
                        previewingTagDeletion -> repository.observeTrashed()
                        else -> flowOf(emptyList())
                    }
                }

        private val allActiveNotes: Flow<List<NoteWithItems>> = repository.observeActive()

        val state: StateFlow<HomeState> =
            homeStateFlow(
                filter = filter,
                notesSource = notesSource,
                allActiveNotes = allActiveNotes,
                viewOptions = viewOptionsFlow,
                selectedIds = selectedIds,
                archivedSearchSource = archivedSearchSource,
                trashedSearchSource = trashedSearchSource,
                availableTagNames = repository.observeActiveTagSuggestions(),
                includeExtendedWithoutQuery = _stickyDeleteTag.map { it != null }.distinctUntilChanged(),
            ).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeState())

        /** Ids the list should scroll to once (the first of them in display order); cleared by [onScrollHandled]. */
        private val _scrollToNoteIds = MutableStateFlow<Set<Long>>(emptySet())
        val scrollToNoteIds: StateFlow<Set<Long>> = _scrollToNoteIds

        val tagNoteCounts: StateFlow<Map<String, Int>> =
            repository
                .observeTagNoteCounts()
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

        val collapsedSectionKeys: StateFlow<Set<String>> =
            viewOptionsPrefs.collapsedSectionKeys
                .distinctUntilChanged()
                .stateIn(
                    viewModelScope,
                    SharingStarted.WhileSubscribed(5_000),
                    ViewOptionsPrefs.DEFAULT_COLLAPSED_SECTION_KEYS,
                )

        private val _tagsChipScrollRequest = MutableStateFlow(0)
        val tagsChipScrollRequest: StateFlow<Int> = _tagsChipScrollRequest.asStateFlow()

        fun onScrollHandled() {
            _scrollToNoteIds.value = emptySet()
        }

        init {
            viewModelScope.launch {
                pendingNoteSelection.ids.collect { ids ->
                    if (ids.isNullOrEmpty()) return@collect
                    pendingNoteSelection.ids.value = null
                    selectedIds.value = ids.toPersistentSet()
                    _scrollToNoteIds.value = ids
                }
            }
            viewModelScope.launch {
                pendingTagDeletion.tagName.collect { tag ->
                    if (tag.isNullOrBlank()) return@collect
                    pendingTagDeletion.tagName.value = null
                    showNotesForTagDeletion(tag)
                }
            }
            viewModelScope.launch {
                repository.observeActiveTagSuggestions().collect { storedNames ->
                    val selectedTags = filter.value.tags
                    if (selectedTags.isEmpty()) return@collect
                    val storedNamesByKey = LinkedHashMap<String, String>()
                    storedNames.forEach { storedName ->
                        storedNamesByKey.putIfAbsent(normalizeTagName(storedName), storedName)
                    }
                    val rewrittenTags =
                        selectedTags
                            .map { selectedTag -> storedNamesByKey[normalizeTagName(selectedTag)] ?: selectedTag }
                            .toPersistentSet()
                    if (rewrittenTags != selectedTags) {
                        filter.value = filter.value.copy(tags = rewrittenTags)
                    }
                }
            }
        }

        fun setFilter(value: NotesFilter) {
            filter.value = value
        }

        fun showNotesForTagDeletion(tagName: String) {
            val trimmed = tagName.trim()
            if (trimmed.isBlank()) return
            filter.value = NotesFilter(tags = persistentSetOf(trimmed))
            _stickyDeleteTag.value = trimmed
            _tagsChipScrollRequest.value += 1
        }

        fun cancelStickyDeleteTag(tagName: String? = null) {
            val targetTag = tagName ?: _stickyDeleteTag.value
            if (tagName == null || _stickyDeleteTag.value.equals(tagName, ignoreCase = true)) {
                _stickyDeleteTag.value = null
            }
            if (targetTag != null) {
                val nextTags =
                    filter.value.tags
                        .filterNot { selectedTag -> selectedTag.equals(targetTag, ignoreCase = true) }
                        .toPersistentSet()
                if (nextTags != filter.value.tags) {
                    filter.value = filter.value.copy(tags = nextTags)
                }
            }
        }

        fun deleteTagPermanently(tagName: String) {
            val trimmed = tagName.trim()
            if (trimmed.isBlank()) return
            if (_stickyDeleteTag.value.equals(trimmed, ignoreCase = true)) {
                _stickyDeleteTag.value = null
            }
            viewModelScope.launch {
                val deletedName = repository.tagRepository?.deleteTag(trimmed) ?: trimmed
                val nextTags =
                    filter.value.tags
                        .filterNot { selectedTag -> selectedTag.equals(deletedName, ignoreCase = true) }
                        .toPersistentSet()
                if (nextTags != filter.value.tags) {
                    filter.value = filter.value.copy(tags = nextTags)
                }
            }
        }

        fun setQuery(value: String) {
            filter.value = filter.value.copy(text = value)
        }

        fun setViewOptions(value: ViewOptions) {
            viewModelScope.launch { viewOptionsPrefs.setViewOptions(value) }
        }

        fun setCollapsedSectionKeys(keys: Set<String>) {
            viewModelScope.launch { viewOptionsPrefs.setCollapsedSectionKeys(keys) }
        }

        fun toggleSelection(noteId: Long) {
            selectedIds.value =
                if (noteId in selectedIds.value) {
                    selectedIds.value.removing(noteId)
                } else {
                    selectedIds.value.adding(noteId)
                }
        }

        fun selectNotes(noteIds: Set<Long>) {
            selectedIds.value = noteIds.toPersistentSet()
        }

        fun pruneSelection(validIds: Set<Long>) {
            val pruned = selectedIds.value.intersect(validIds).toPersistentSet()
            if (pruned != selectedIds.value) {
                selectedIds.value = pruned
            }
        }

        private fun visibleSelectedIdsSnapshot(): Set<Long> {
            val pruned = state.value.selectedIds
            if (pruned != selectedIds.value) {
                selectedIds.value = pruned
            }
            return pruned
        }

        fun clearSelection() {
            selectedIds.value = persistentSetOf()
        }

        fun openNote(note: NoteWithItems) {
            _events.trySend(HomeEvent.OpenNote(note = note, forceEdit = false))
        }

        fun handleSwipeAction(
            note: NoteWithItems,
            action: NoteSwipeAction,
        ) {
            val id = note.note.id
            viewModelScope.launch {
                // Toggle actions read their current state from the row rather than from [note],
                // which is a snapshot taken when the card composed. Flipping a stale snapshot
                // re-applies the state it is already in, which the repository treats as a no-op -
                // that is what made "unpin"/"unstar" appear to do nothing on a second swipe.
                val liveNote = if (action.isToggle) repository.get(id)?.note else null
                when (action) {
                    NoteSwipeAction.EDIT -> _events.trySend(HomeEvent.OpenNote(note = note, forceEdit = true))
                    NoteSwipeAction.TRASH -> {
                        repository.moveToTrash(id)
                        emitSingleSwipeAction(BulkUndoableAction.Trashed(setOf(id)))
                    }
                    // Duplicate is additive: a new card appears in the list. The visible
                    // new row is its own confirmation; no snackbar to avoid noise.
                    NoteSwipeAction.DUPLICATE -> repository.duplicateNote(id)
                    // Star toggles the star icon in place. The state change is
                    // already visible on the card so an Undo snackbar would be redundant.
                    NoteSwipeAction.TOGGLE_STAR ->
                        repository.setStarred(id, !(liveNote ?: note.note).starred)
                    // Pin/unpin moves the card into (or out of) the top Pinned section. The
                    // row visibly relocates, which is its own confirmation - no snackbar,
                    // same reasoning as the star toggle above.
                    NoteSwipeAction.TOGGLE_PIN ->
                        repository.setPinned(id, !(liveNote ?: note.note).pinned)
                    NoteSwipeAction.ARCHIVE -> {
                        repository.archiveNote(id)
                        emitSingleSwipeAction(BulkUndoableAction.Archived(setOf(id)))
                    }
                    // The MARK_DONE swipe is a toggle: completed -> incomplete,
                    // incomplete -> completed. Recurrence-aware on the complete path
                    // (rolls reminder forward instead of going to Done). We surface a
                    // snackbar with Undo only on the FORWARD direction (incomplete ->
                    // complete); the reverse is the user's own undo so it stays silent.
                    NoteSwipeAction.MARK_DONE -> {
                        if ((liveNote ?: note.note).completedAt != null) {
                            repository.markIncomplete(id)
                        } else {
                            // markCompleted now returns the pre-completion snapshot
                            // straight from its single DB read, so the Undo path can
                            // restore recurring-rule state without an extra round-trip.
                            val snapshot = repository.markCompleted(id)
                            val snapshots =
                                if (snapshot != null) mapOf(id to snapshot) else emptyMap()
                            emitSingleSwipeAction(
                                BulkUndoableAction.MarkedDone(setOf(id), snapshots),
                            )
                        }
                    }
                }
            }
        }

        /**
         * Records [action] as the most-recent undoable action and notifies the screen
         * so it can show a snackbar with an Undo button. Used by the single-card
         * swipe-action path to share the same snackbar plumbing as bulk-selection
         * mode; both paths route through [HomeEvent.BulkActionPerformed] and rely on
         * [undoLastBulkAction] for reversal.
         */
        private fun emitSingleSwipeAction(action: BulkUndoableAction) {
            lastBulkAction = action
            _events.trySend(HomeEvent.BulkActionPerformed(action))
        }

        /**
         * Most recent bulk action performed from selection mode. Held as nullable state so
         * [undoLastBulkAction] can dispatch the inverse repository call. Cleared after
         * undo or after the next bulk action replaces it.
         */
        @Volatile
        private var lastBulkAction: BulkUndoableAction? = null

        fun markSelectedDone() {
            val noteIds = visibleSelectedIdsSnapshot()
            if (noteIds.isEmpty()) return
            // Filter out already-completed rows so undo only flips the rows we actually
            // touched. Done as a snapshot before the bulk call so we don't race with
            // the repository writes that follow.
            viewModelScope.launch {
                val toComplete =
                    noteIds.filter { id -> repository.get(id)?.note?.completedAt == null }.toSet()
                if (toComplete.isEmpty()) {
                    selectedIds.value = persistentSetOf()
                    return@launch
                }
                // markCompleted's bulk overload returns the per-id pre-completion
                // snapshots straight from its existing reads, so we don't pay an
                // extra DB round-trip per id just to enable Undo.
                val snapshots = repository.markCompleted(toComplete)
                selectedIds.value = persistentSetOf()
                val action = BulkUndoableAction.MarkedDone(toComplete, snapshots)
                lastBulkAction = action
                _events.trySend(HomeEvent.BulkActionPerformed(action))
            }
        }

        /**
         * Pins every selected note that is not already pinned. "Pin all" rather than a per-note
         * toggle: with a mixed selection a toggle would scatter the group in two directions, which
         * is not what one tap on one button should do. Already-pinned rows are left untouched and
         * excluded from the undo set.
         */
        fun pinSelected() {
            val noteIds = visibleSelectedIdsSnapshot()
            if (noteIds.isEmpty()) return
            val ids = noteIds.toSet()
            viewModelScope.launch {
                val pinnedIds = repository.setPinned(ids, true)
                selectedIds.value = persistentSetOf()
                if (pinnedIds.isEmpty()) return@launch
                val action = BulkUndoableAction.Pinned(pinnedIds)
                lastBulkAction = action
                _events.trySend(HomeEvent.BulkActionPerformed(action))
            }
        }

        /**
         * Stars every selected note that is not already starred. Same "star all" semantics as
         * [pinSelected]: mixed selections converge to starred rather than flipping each row.
         */
        fun starSelected() {
            val noteIds = visibleSelectedIdsSnapshot()
            if (noteIds.isEmpty()) return
            val ids = noteIds.toSet()
            viewModelScope.launch {
                val starredIds = repository.setStarred(ids, true)
                selectedIds.value = persistentSetOf()
                if (starredIds.isEmpty()) return@launch
                val action = BulkUndoableAction.Starred(starredIds)
                lastBulkAction = action
                _events.trySend(HomeEvent.BulkActionPerformed(action))
            }
        }

        fun archiveSelected() {
            val noteIds = visibleSelectedIdsSnapshot()
            if (noteIds.isEmpty()) return
            val ids = noteIds.toSet()
            viewModelScope.launch {
                repository.archiveNotes(ids)
                selectedIds.value = persistentSetOf()
                val action = BulkUndoableAction.Archived(ids)
                lastBulkAction = action
                _events.trySend(HomeEvent.BulkActionPerformed(action))
            }
        }

        fun trashSelected() {
            val noteIds = visibleSelectedIdsSnapshot()
            if (noteIds.isEmpty()) return
            val ids = noteIds.toSet()
            viewModelScope.launch {
                repository.moveToTrash(ids)
                selectedIds.value = persistentSetOf()
                val action = BulkUndoableAction.Trashed(ids)
                lastBulkAction = action
                _events.trySend(HomeEvent.BulkActionPerformed(action))
            }
        }

        /**
         * Reverses the most recent bulk action by issuing the inverse repository call.
         * No-op if there is nothing to undo (the snapshot was cleared, or the screen
         * has been recreated since the action). Only handles the actions originated
         * from this screen; permanent-delete is intentionally not undoable.
         */
        fun undoLastBulkAction() {
            val action = lastBulkAction ?: return
            lastBulkAction = null
            viewModelScope.launch {
                when (action) {
                    is BulkUndoableAction.Archived -> repository.unarchiveNotes(action.ids)
                    is BulkUndoableAction.Trashed -> repository.restoreFromTrash(action.ids)
                    is BulkUndoableAction.MarkedDone ->
                        repository.markIncomplete(action.ids, action.snapshots)
                    is BulkUndoableAction.Pinned -> repository.setPinned(action.ids, false)
                    is BulkUndoableAction.Starred -> repository.setStarred(action.ids, false)
                    // The rest aren't produced by HomeViewModel, but exhaustiveness keeps
                    // the inverse mapping correct if a new variant is ever added.
                    is BulkUndoableAction.Restored -> repository.moveToTrash(action.ids)
                    is BulkUndoableAction.Unarchived -> repository.archiveNotes(action.ids)
                    is BulkUndoableAction.ArchivedFromTrash -> repository.moveToTrash(action.ids)
                    is BulkUndoableAction.MovedArchiveToTrash -> repository.archiveNotes(action.ids)
                }
            }
        }

        fun applyTagsToSelection(
            addTags: Set<String>,
            removeTags: Set<String>,
            newTagColors: Map<String, String> = emptyMap(),
        ) {
            val noteIds = visibleSelectedIdsSnapshot().toList()
            if (noteIds.isEmpty()) return
            val additions = addTags - removeTags
            val removalKeys = removeTags.map { tagName -> normalizeTagName(tagName) }.toSet()
            viewModelScope.launch {
                newTagColors.forEach { (tagKey, hex) ->
                    repository.tagRepository?.setTagColor(tagKey, hex)
                }
                noteIds.forEach { noteId ->
                    val existing = repository.get(noteId) ?: return@forEach
                    val note = existing.note
                    val updatedTags = LinkedHashMap<String, String>()
                    note.tags.forEach { tagName ->
                        val trimmedName = tagName.trim()
                        if (trimmedName.isBlank()) return@forEach
                        val normalizedName = normalizeTagName(trimmedName)
                        if (normalizedName in removalKeys) return@forEach
                        updatedTags.putIfAbsent(normalizedName, trimmedName)
                    }
                    additions.forEach { tagName ->
                        val trimmedName = tagName.trim()
                        if (trimmedName.isBlank() || trimmedName == RememberReservedTags.STARRED) return@forEach
                        val normalizedName = normalizeTagName(trimmedName)
                        if (normalizedName in removalKeys) return@forEach
                        updatedTags[normalizedName] = trimmedName
                    }
                    val nextTags = updatedTags.values.toList()
                    if (nextTags == note.tags) return@forEach
                    repository.updateNote(
                        id = noteId,
                        title = note.title,
                        body = note.body,
                        colorIndex = note.colorIndex,
                        options =
                            NoteOptions(
                                reminderAt = note.reminderAt,
                                importance = note.importance,
                                visibility = note.visibility,
                                pictureUri = note.pictureUri,
                                pictureHeroFraming = note.pictureHeroFraming,
                                locked = note.locked,
                                iconKey = note.iconKey,
                                actions = note.actions,
                                tags = nextTags,
                                recurrence = note.recurrence,
                                uncheckAllOnDone = note.uncheckAllOnDone,
                            ),
                    )
                }
                selectedIds.value = persistentSetOf()
            }
        }

        private companion object {
            /** Wait this long after the last keystroke before re-running FTS. Tuned to feel instant
             *  to a human reader (under ~200 ms) while collapsing burst typing into a single query. */
            const val SEARCH_DEBOUNCE_MILLIS = 300L
        }
    }
