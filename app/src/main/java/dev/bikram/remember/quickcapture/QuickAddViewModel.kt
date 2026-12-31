package dev.bikram.remember.quickcapture

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.bikram.remember.R
import dev.bikram.remember.data.ContentLimits
import dev.bikram.remember.data.DefaultNotePrefs
import dev.bikram.remember.data.Importance
import dev.bikram.remember.data.NoteKind
import dev.bikram.remember.data.NoteOptions
import dev.bikram.remember.data.NoteReminder
import dev.bikram.remember.data.NoteRepository
import dev.bikram.remember.data.PersistableChecklistItem
import dev.bikram.remember.data.Visibility
import dev.bikram.remember.data.limitedToReminderSlots
import dev.bikram.remember.data.normalizeTagName
import dev.bikram.remember.data.tagNamesUsingStoredSpellings
import dev.bikram.remember.data.truncateToCharLimit
import dev.bikram.remember.di.ApplicationScope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject

internal data class QuickAddChecklistItem(
    val id: Long,
    val text: String,
)

internal sealed interface QuickAddUiEvent {
    data class SavedAndClose(
        val kind: NoteKind,
    ) : QuickAddUiEvent

    data class SavedForEditor(
        val noteId: Long,
    ) : QuickAddUiEvent

    data class OpenBlankEditor(
        val kind: NoteKind,
    ) : QuickAddUiEvent
}

@HiltViewModel
class QuickAddViewModel internal constructor(
    private val noteRepository: NoteRepository,
    private val defaultNotePrefs: DefaultNotePrefs,
    private val applicationScope: CoroutineScope,
    private val savedStateHandle: SavedStateHandle,
    private val untitledNoteTitle: String,
    private val untitledListTitle: String,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    @Inject
    constructor(
        noteRepository: NoteRepository,
        defaultNotePrefs: DefaultNotePrefs,
        @ApplicationScope applicationScope: CoroutineScope,
        @ApplicationContext appContext: Context,
        savedStateHandle: SavedStateHandle,
    ) : this(
        noteRepository = noteRepository,
        defaultNotePrefs = defaultNotePrefs,
        applicationScope = applicationScope,
        savedStateHandle = savedStateHandle,
        untitledNoteTitle = appContext.getString(R.string.edit_note_title_new),
        untitledListTitle = appContext.getString(R.string.edit_list_title_new),
    )

    private val nextChecklistItemId = AtomicLong(1L)

    private val _noteKind =
        MutableStateFlow(
            savedStateHandle
                .get<String>(KEY_NOTE_KIND)
                ?.let { raw -> runCatching { NoteKind.valueOf(raw) }.getOrNull() }
                ?: NoteKind.NOTE,
        )
    val noteKind: StateFlow<NoteKind> = _noteKind.asStateFlow()

    private val _title = MutableStateFlow(savedStateHandle.get<String>(KEY_TITLE).orEmpty())
    val title: StateFlow<String> = _title.asStateFlow()

    private val _body = MutableStateFlow(savedStateHandle.get<String>(KEY_BODY).orEmpty())
    val body: StateFlow<String> = _body.asStateFlow()

    private val _checklistItems =
        MutableStateFlow(
            restoreChecklistItems(savedStateHandle.get<ArrayList<String>>(KEY_CHECKLIST_ITEMS)),
        )
    internal val checklistItems: StateFlow<List<QuickAddChecklistItem>> = _checklistItems.asStateFlow()

    private val _reminders = MutableStateFlow<List<NoteReminder>>(emptyList())
    val reminders: StateFlow<List<NoteReminder>> = _reminders.asStateFlow()

    private val _tags =
        MutableStateFlow<List<String>>(
            savedStateHandle.get<ArrayList<String>>(KEY_TAGS)?.toList().orEmpty(),
        )
    val tags: StateFlow<List<String>> = _tags.asStateFlow()

    private val _importance =
        MutableStateFlow(
            savedStateHandle
                .get<String>(KEY_IMPORTANCE)
                ?.let { raw -> runCatching { Importance.valueOf(raw) }.getOrNull() }
                ?: Importance.DEFAULT,
        )
    val importance: StateFlow<Importance> = _importance.asStateFlow()

    private val _isSaving = MutableStateFlow(false)
    val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

    val activeTagSuggestions: StateFlow<List<String>> =
        noteRepository
            .observeActiveTagSuggestions()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val tagNoteCounts: StateFlow<Map<String, Int>> =
        noteRepository
            .observeTagNoteCounts()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    private val eventChannel = Channel<QuickAddUiEvent>(Channel.BUFFERED)
    internal val events: Flow<QuickAddUiEvent> = eventChannel.receiveAsFlow()

    private var defaultVisibility: Visibility = Visibility.DEFAULT
    private var importanceEditedByUser: Boolean = savedStateHandle.contains(KEY_IMPORTANCE)
    private var kindEditedByUser: Boolean = savedStateHandle.get<Boolean>(KEY_KIND_EDITED) == true
    private val commitStarted = AtomicBoolean(false)

    fun initialize(requestedKind: NoteKind) {
        if (savedStateHandle.get<Boolean>(KEY_INITIALIZED) != true) {
            savedStateHandle[KEY_INITIALIZED] = true
            setNoteKindInternal(requestedKind)
        } else if (!kindEditedByUser && !hasAnyDraftState()) {
            setNoteKindInternal(requestedKind)
        }

        viewModelScope.launch {
            val defaults = runCatching { defaultNotePrefs.snapshot() }.getOrNull() ?: return@launch
            defaultVisibility = defaults.defaultVisibility
            if (!importanceEditedByUser) {
                _importance.value = defaults.defaultImportance
            }
        }
    }

    fun toggleNoteKind() {
        kindEditedByUser = true
        savedStateHandle[KEY_KIND_EDITED] = true
        val currentKind = _noteKind.value
        val nextKind = if (currentKind == NoteKind.NOTE) NoteKind.LIST else NoteKind.NOTE
        if (nextKind == NoteKind.LIST) {
            val hasNonBlankItems = _checklistItems.value.any { item -> item.text.isNotBlank() }
            if (!hasNonBlankItems && _body.value.isNotBlank()) {
                val parsedItems =
                    _body.value
                        .lineSequence()
                        .map { line -> line.trim() }
                        .filter { line -> line.isNotBlank() }
                        .take(ContentLimits.MAX_CHECKLIST_ITEMS)
                        .map { line ->
                            QuickAddChecklistItem(
                                id = nextChecklistItemId.getAndIncrement(),
                                text = truncateToCharLimit(line, ContentLimits.MAX_CHECKLIST_ITEM_TEXT_CHARS),
                            )
                        }.toList()
                if (parsedItems.isNotEmpty()) {
                    setChecklistItemsInternal(parsedItems)
                }
            }
        } else {
            if (_body.value.isBlank()) {
                val joinedItems =
                    _checklistItems.value
                        .map { item -> item.text.trim() }
                        .filter { text -> text.isNotBlank() }
                        .joinToString("\n")
                if (joinedItems.isNotBlank()) {
                    setBody(joinedItems)
                }
            }
        }
        setNoteKindInternal(nextKind)
    }

    private fun setNoteKindInternal(kind: NoteKind) {
        _noteKind.value = kind
        savedStateHandle[KEY_NOTE_KIND] = kind.name
    }

    fun setTitle(value: String) {
        _title.value = value
        savedStateHandle[KEY_TITLE] = value
    }

    fun setBody(value: String) {
        _body.value = value
        savedStateHandle[KEY_BODY] = value
    }

    fun updateChecklistItem(
        itemId: Long,
        text: String,
    ) {
        val updated =
            _checklistItems.value.map { item ->
                if (item.id == itemId) {
                    item.copy(text = truncateToCharLimit(text, ContentLimits.MAX_CHECKLIST_ITEM_TEXT_CHARS))
                } else {
                    item
                }
            }
        setChecklistItemsInternal(updated)
    }

    fun addChecklistItem(): Long {
        val newItem = QuickAddChecklistItem(id = nextChecklistItemId.getAndIncrement(), text = "")
        setChecklistItemsInternal(_checklistItems.value + newItem)
        return newItem.id
    }

    fun removeChecklistItem(itemId: Long) {
        val remaining = _checklistItems.value.filterNot { item -> item.id == itemId }
        val normalized =
            if (remaining.isEmpty()) {
                listOf(QuickAddChecklistItem(id = nextChecklistItemId.getAndIncrement(), text = ""))
            } else {
                remaining
            }
        setChecklistItemsInternal(normalized)
    }

    private fun setChecklistItemsInternal(items: List<QuickAddChecklistItem>) {
        _checklistItems.value = items
        savedStateHandle[KEY_CHECKLIST_ITEMS] = ArrayList(items.map { item -> item.text })
    }

    fun setReminders(updatedReminders: List<NoteReminder>) {
        _reminders.value = updatedReminders.limitedToReminderSlots()
    }

    fun clearReminders() {
        _reminders.value = emptyList()
    }

    fun setImportance(value: Importance) {
        importanceEditedByUser = true
        _importance.value = value
        savedStateHandle[KEY_IMPORTANCE] = value.name
    }

    fun saveTagsWithColors(
        requestedTags: List<String>,
        newColors: Map<String, String>,
    ) {
        val cleaned = tagNamesUsingStoredSpellings(requestedTags, activeTagSuggestions.value)
        _tags.value = cleaned
        savedStateHandle[KEY_TAGS] = ArrayList(cleaned)
        if (newColors.isNotEmpty()) {
            applicationScope.launch {
                newColors.forEach { (name, hex) ->
                    noteRepository.tagRepository?.setTagColor(name, hex)
                }
            }
        }
    }

    fun editExistingTag(
        oldName: String,
        newName: String,
        colorHex: String?,
        resetColor: Boolean,
    ) {
        viewModelScope.launch {
            val result =
                noteRepository.tagRepository?.editTag(
                    oldName = oldName,
                    newName = newName,
                    colorHex = colorHex,
                    resetColor = resetColor,
                ) ?: return@launch
            val updated =
                _tags.value
                    .map { tagName ->
                        if (tagName.equals(result.oldName, ignoreCase = true)) result.newName else tagName
                    }.distinctBy(::normalizeTagName)
            _tags.value = updated
            savedStateHandle[KEY_TAGS] = ArrayList(updated)
        }
    }

    fun deleteExistingTag(tagName: String) {
        val trimmedName = tagName.trim()
        if (trimmedName.isBlank()) return
        viewModelScope.launch {
            val deletedName = noteRepository.tagRepository?.deleteTag(trimmedName)
            val nameToRemove = deletedName ?: trimmedName
            val updated =
                _tags.value.filterNot { existingTag ->
                    existingTag.equals(nameToRemove, ignoreCase = true)
                }
            _tags.value = updated
            savedStateHandle[KEY_TAGS] = ArrayList(updated)
        }
    }

    fun canSaveCurrentDraft(): Boolean =
        when (_noteKind.value) {
            NoteKind.NOTE -> _title.value.isNotBlank() || _body.value.isNotBlank()
            NoteKind.LIST -> _title.value.isNotBlank() || _checklistItems.value.any { item -> item.text.isNotBlank() }
        }

    private fun hasAnyDraftState(): Boolean =
        canSaveCurrentDraft() ||
            _reminders.value.isNotEmpty() ||
            _tags.value.isNotEmpty() ||
            importanceEditedByUser

    fun saveAndClose(): Boolean {
        if (!canSaveCurrentDraft()) return false
        return commitDraft(openInEditor = false)
    }

    fun openInEditor() {
        if (!hasAnyDraftState()) {
            eventChannel.trySend(QuickAddUiEvent.OpenBlankEditor(_noteKind.value))
            return
        }
        commitDraft(openInEditor = true)
    }

    private fun commitDraft(openInEditor: Boolean): Boolean {
        if (!commitStarted.compareAndSet(false, true)) return false
        _isSaving.value = true

        val snapshotKind = _noteKind.value
        val snapshotTitle = _title.value.trim()
        val snapshotBody = _body.value
        val snapshotItems = _checklistItems.value
        val snapshotReminders = _reminders.value
        val snapshotTags = _tags.value
        val snapshotImportance = _importance.value
        val snapshotVisibility = defaultVisibility

        applicationScope.launch {
            val createdId =
                withContext(ioDispatcher) {
                    persistDraft(
                        kind = snapshotKind,
                        rawTitle = snapshotTitle,
                        rawBody = snapshotBody,
                        rawItems = snapshotItems,
                        reminders = snapshotReminders,
                        tags = snapshotTags,
                        importance = snapshotImportance,
                        visibility = snapshotVisibility,
                    )
                }
            if (openInEditor) {
                eventChannel.trySend(QuickAddUiEvent.SavedForEditor(createdId))
            } else {
                eventChannel.trySend(QuickAddUiEvent.SavedAndClose(snapshotKind))
            }
        }
        return true
    }

    private suspend fun persistDraft(
        kind: NoteKind,
        rawTitle: String,
        rawBody: String,
        rawItems: List<QuickAddChecklistItem>,
        reminders: List<NoteReminder>,
        tags: List<String>,
        importance: Importance,
        visibility: Visibility,
    ): Long {
        val soonestReminder = reminders.minByOrNull { reminder -> reminder.reminderAt }
        val options =
            NoteOptions(
                reminderAt = soonestReminder?.reminderAt,
                importance = importance,
                visibility = visibility,
                tags = tags,
                recurrence = soonestReminder?.recurrence?.sanitized(),
                reminders = reminders,
            )
        val fallbackTitle = if (kind == NoteKind.LIST) untitledListTitle else untitledNoteTitle
        val finalTitle = truncateToCharLimit(rawTitle.ifBlank { fallbackTitle }, ContentLimits.MAX_TITLE_CHARS)
        return if (kind == NoteKind.LIST) {
            val persistableItems =
                rawItems
                    .map { item -> item.text.trim() }
                    .filter { text -> text.isNotBlank() }
                    .mapIndexed { index, text ->
                        PersistableChecklistItem(
                            localKey = -(index + 1L),
                            text = truncateToCharLimit(text, ContentLimits.MAX_CHECKLIST_ITEM_TEXT_CHARS),
                            checked = false,
                            sortOrder = index.toDouble(),
                            parentLocalKey = null,
                            depth = 0,
                        )
                    }
            noteRepository.createListWithItems(
                title = finalTitle,
                colorIndex = 0,
                items = persistableItems,
                options = options,
            )
        } else {
            noteRepository.createNote(
                title = finalTitle,
                body = truncateToCharLimit(rawBody, ContentLimits.MAX_NOTE_BODY_CHARS),
                colorIndex = 0,
                options = options,
            )
        }
    }

    private fun restoreChecklistItems(savedTexts: ArrayList<String>?): List<QuickAddChecklistItem> {
        if (savedTexts.isNullOrEmpty()) {
            return listOf(QuickAddChecklistItem(id = nextChecklistItemId.getAndIncrement(), text = ""))
        }
        return savedTexts.map { savedText ->
            QuickAddChecklistItem(id = nextChecklistItemId.getAndIncrement(), text = savedText)
        }
    }

    companion object {
        private const val KEY_INITIALIZED = "quick_add_initialized"
        private const val KEY_NOTE_KIND = "quick_add_note_kind"
        private const val KEY_KIND_EDITED = "quick_add_kind_edited"
        private const val KEY_TITLE = "quick_add_title"
        private const val KEY_BODY = "quick_add_body"
        private const val KEY_CHECKLIST_ITEMS = "quick_add_checklist_items"
        private const val KEY_TAGS = "quick_add_tags"
        private const val KEY_IMPORTANCE = "quick_add_importance"
    }
}
