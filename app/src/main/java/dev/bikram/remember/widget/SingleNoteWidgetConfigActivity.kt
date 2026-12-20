package dev.bikram.remember.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import dev.bikram.remember.R
import dev.bikram.remember.data.NoteKind
import dev.bikram.remember.data.NoteRepository
import dev.bikram.remember.data.NoteWithItems
import dev.bikram.remember.data.ThemePrefs
import dev.bikram.remember.data.ThemeState
import dev.bikram.remember.data.ViewOptions
import dev.bikram.remember.data.ViewOptionsPrefs
import dev.bikram.remember.data.Visibility
import dev.bikram.remember.ui.common.RememberMaterialRoundedSymbol
import dev.bikram.remember.ui.home.sortNotes
import dev.bikram.remember.ui.theme.RememberTheme
import kotlinx.coroutines.launch
import javax.inject.Inject

private enum class SingleNotePickerFilter {
    ALL,
    LISTS,
    NOTES,
}

@AndroidEntryPoint
class SingleNoteWidgetConfigActivity : ComponentActivity() {
    @Inject
    lateinit var themePrefs: ThemePrefs

    @Inject
    lateinit var noteRepository: NoteRepository

    @Inject
    lateinit var viewOptionsPrefs: ViewOptionsPrefs

    @Inject
    lateinit var notesWidgetUpdater: NotesWidgetUpdater

    private var targetAppWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID
    private var selectedNoteId by mutableLongStateOf(INVALID_WIDGET_NOTE_ID)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setResult(Activity.RESULT_CANCELED)

        extractWidgetId(intent)
        if (targetAppWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }

        selectedNoteId = SingleNoteWidgetConfigStore.loadConfig(this, targetAppWidgetId).noteId

        setContent {
            val themeState by themePrefs.state.collectAsStateWithLifecycle(initialValue = ThemeState())
            val activeNotes by noteRepository
                .observeActive()
                .collectAsStateWithLifecycle(initialValue = emptyList())
            val viewOptions by viewOptionsPrefs.state.collectAsStateWithLifecycle(initialValue = ViewOptions())

            val eligibleNotes =
                remember(activeNotes, viewOptions) {
                    sortNotes(
                        activeNotes.filter { noteWithItems ->
                            val note = noteWithItems.note
                            note.completedAt == null &&
                                note.visibility == Visibility.DEFAULT &&
                                !note.locked
                        },
                        viewOptions,
                    )
                }

            RememberTheme(themeState = themeState) {
                SingleNoteWidgetConfigContent(
                    notes = eligibleNotes,
                    selectedNoteId = selectedNoteId,
                    onSelectNote = { noteId ->
                        selectedNoteId = noteId
                        handleNoteSelected(noteId)
                    },
                    onCancel = { finish() },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractWidgetId(intent)
        if (targetAppWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            selectedNoteId = SingleNoteWidgetConfigStore.loadConfig(this, targetAppWidgetId).noteId
        }
    }

    private fun extractWidgetId(intent: Intent?) {
        val widgetId =
            intent?.extras?.getInt(
                AppWidgetManager.EXTRA_APPWIDGET_ID,
                AppWidgetManager.INVALID_APPWIDGET_ID,
            ) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            targetAppWidgetId = widgetId
        }
    }

    private fun handleNoteSelected(noteId: Long) {
        val config = SingleNoteWidgetConfig(noteId = noteId)
        SingleNoteWidgetConfigStore.saveConfig(this, targetAppWidgetId, config)

        lifecycleScope.launch {
            val _ =
                runCatching {
                    SingleNoteWidget.updateWidget(
                        context = this@SingleNoteWidgetConfigActivity,
                        appWidgetId = targetAppWidgetId,
                        fullRebuild = true,
                    )
                }
            notesWidgetUpdater.refreshAll()

            val resultValue =
                Intent().apply {
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, targetAppWidgetId)
                }
            setResult(Activity.RESULT_OK, resultValue)
            finish()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SingleNoteWidgetConfigContent(
    notes: List<NoteWithItems>,
    selectedNoteId: Long,
    onSelectNote: (Long) -> Unit,
    onCancel: () -> Unit,
) {
    val context = LocalContext.current
    val searchState = rememberTextFieldState()
    val searchQuery = searchState.text.toString()
    var activeFilter by remember { mutableStateOf(SingleNotePickerFilter.ALL) }

    val filteredNotes =
        remember(notes, searchQuery, activeFilter) {
            val trimmedQuery = searchQuery.trim()
            notes.filter { noteWithItems ->
                val matchesKind =
                    when (activeFilter) {
                        SingleNotePickerFilter.ALL -> true
                        SingleNotePickerFilter.LISTS -> noteWithItems.note.kind == NoteKind.LIST
                        SingleNotePickerFilter.NOTES -> noteWithItems.note.kind == NoteKind.NOTE
                    }
                if (!matchesKind) return@filter false
                if (trimmedQuery.isEmpty()) return@filter true
                noteWithItems.note.title.contains(trimmedQuery, ignoreCase = true) ||
                    noteWithItems.note.body.contains(trimmedQuery, ignoreCase = true) ||
                    noteWithItems.items.any { item -> item.text.contains(trimmedQuery, ignoreCase = true) }
            }
        }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.widget_single_note_config_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onCancel) {
                        RememberMaterialRoundedSymbol(
                            name = "close",
                            contentDescription = stringResource(R.string.common_cancel),
                        )
                    }
                },
                colors =
                    TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                    ),
            )
        },
        containerColor = MaterialTheme.colorScheme.surface,
    ) { contentPadding ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(contentPadding)
                    .padding(horizontal = 16.dp),
        ) {
            OutlinedTextField(
                state = searchState,
                placeholder = {
                    Text(text = stringResource(R.string.widget_single_note_search_hint))
                },
                leadingIcon = {
                    RememberMaterialRoundedSymbol(
                        name = "search",
                        contentDescription = null,
                        size = 20.dp,
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchState.clearText() }) {
                            RememberMaterialRoundedSymbol(
                                name = "close",
                                contentDescription = stringResource(R.string.common_cancel),
                                size = 18.dp,
                            )
                        }
                    }
                },
                lineLimits = TextFieldLineLimits.SingleLine,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                FilterChip(
                    selected = activeFilter == SingleNotePickerFilter.ALL,
                    onClick = { activeFilter = SingleNotePickerFilter.ALL },
                    label = { Text(text = stringResource(R.string.widget_single_note_filter_all)) },
                )
                FilterChip(
                    selected = activeFilter == SingleNotePickerFilter.LISTS,
                    onClick = { activeFilter = SingleNotePickerFilter.LISTS },
                    label = { Text(text = stringResource(R.string.widget_single_note_filter_lists)) },
                )
                FilterChip(
                    selected = activeFilter == SingleNotePickerFilter.NOTES,
                    onClick = { activeFilter = SingleNotePickerFilter.NOTES },
                    label = { Text(text = stringResource(R.string.widget_single_note_filter_notes)) },
                )
            }
            Spacer(Modifier.height(8.dp))

            if (filteredNotes.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.widget_single_note_picker_empty),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(filteredNotes, key = { item -> item.note.id }) { noteWithItems ->
                        val noteId = noteWithItems.note.id
                        val title = noteWidgetTitle(context, noteWithItems)
                        val subline = noteWidgetSubline(noteWithItems)
                        val iconName =
                            if (noteWithItems.note.kind == NoteKind.LIST) {
                                "checklist"
                            } else {
                                "description"
                            }
                        SingleNoteSelectionRow(
                            title = title,
                            subtitle = subline,
                            iconName = iconName,
                            selected = noteId == selectedNoteId,
                            onClick = { onSelectNote(noteId) },
                        )
                    }
                    item {
                        Spacer(Modifier.height(24.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun SingleNoteSelectionRow(
    title: String,
    subtitle: String,
    iconName: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color =
            if (selected) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            },
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier =
                    Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(
                            if (selected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHighest
                            },
                        ),
                contentAlignment = Alignment.Center,
            ) {
                RememberMaterialRoundedSymbol(
                    name = iconName,
                    size = 20.dp,
                    tint =
                        if (selected) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                )
            }
            Spacer(Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    color =
                        if (selected) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            RadioButton(
                selected = selected,
                onClick = null,
            )
        }
    }
}
