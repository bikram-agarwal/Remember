package dev.bikram.remember.quickcapture

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.biometric.BiometricManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.drawable.toDrawable
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import androidx.fragment.app.FragmentActivity
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import dev.bikram.remember.MainActivity
import dev.bikram.remember.R
import dev.bikram.remember.data.ColorSource
import dev.bikram.remember.data.DefaultNotePreferencesState
import dev.bikram.remember.data.DefaultNotePrefs
import dev.bikram.remember.data.InteractionPrefs
import dev.bikram.remember.data.InteractionState
import dev.bikram.remember.data.LockPrefs
import dev.bikram.remember.data.NoteKind
import dev.bikram.remember.data.NotesUiPrefs
import dev.bikram.remember.data.NotesUiState
import dev.bikram.remember.data.PaletteStyleOpt
import dev.bikram.remember.data.ReminderPreferencesState
import dev.bikram.remember.data.ReminderPrefs
import dev.bikram.remember.data.TagRepository
import dev.bikram.remember.data.ThemeMode
import dev.bikram.remember.data.ThemeState
import dev.bikram.remember.di.LaunchAction
import dev.bikram.remember.ui.lock.AppLockSession
import dev.bikram.remember.ui.tags.LocalTagColors
import dev.bikram.remember.ui.theme.RememberTheme
import kotlinx.coroutines.flow.MutableStateFlow
import javax.inject.Inject
import android.graphics.Color as AndroidColor

@AndroidEntryPoint
class QuickAddActivity : FragmentActivity() {
    @Inject lateinit var tagRepository: TagRepository

    @Inject lateinit var notesUiPrefs: NotesUiPrefs

    @Inject lateinit var interactionPrefs: InteractionPrefs

    @Inject lateinit var defaultNotePrefs: DefaultNotePrefs

    @Inject lateinit var reminderPrefs: ReminderPrefs

    @Inject lateinit var lockPrefs: LockPrefs

    @Inject lateinit var appLockSession: AppLockSession

    @Inject lateinit var pendingLaunch: MutableStateFlow<LaunchAction?>

    private var requestedKind by mutableStateOf(NoteKind.NOTE)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        disableActivityTransitions()

        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.setBackgroundDrawable(AndroidColor.TRANSPARENT.toDrawable())

        requestedKind = resolveRequestedKind(intent)

        setContent {
            // Follow the system light/dark mode and Material You palette (matching the widgets)
            // rather than the in-app theme so the home-screen overlay blends with the launcher.
            val systemThemeState =
                remember {
                    ThemeState(
                        themeMode = ThemeMode.SYSTEM,
                        useBlackTheme = false,
                        colorSource = ColorSource.MATERIAL_YOU,
                        paletteStyle = PaletteStyleOpt.TONAL_SPOT,
                        useGradient = false,
                        shadingIntensity = 0.0f,
                        liquidGlass = false,
                    )
                }
            val notesUiState by notesUiPrefs.state.collectAsStateWithLifecycle(initialValue = NotesUiState())
            val interactionState by interactionPrefs.state.collectAsStateWithLifecycle(initialValue = InteractionState())
            val defaultNoteState by defaultNotePrefs.state.collectAsStateWithLifecycle(
                initialValue = DefaultNotePreferencesState(),
            )
            val reminderState by reminderPrefs.state.collectAsStateWithLifecycle(
                initialValue = ReminderPreferencesState(),
            )
            val lockState by lockPrefs.state.collectAsStateWithLifecycle(initialValue = null)
            val unlocked by appLockSession.unlocked.collectAsStateWithLifecycle()
            val context = LocalContext.current
            val deviceUnlockAvailable =
                remember(context) {
                    BiometricManager
                        .from(context)
                        .canAuthenticate(BiometricManager.Authenticators.DEVICE_CREDENTIAL) ==
                        BiometricManager.BIOMETRIC_SUCCESS
                }
            val currentLockState = lockState
            val hideExistingTags =
                currentLockState != null &&
                    currentLockState.enabled &&
                    !unlocked &&
                    (currentLockState.hasPin || deviceUnlockAvailable)

            val tagColorFlow = remember(tagRepository) { tagRepository.observeTagColorMap() }
            val tagColors by tagColorFlow.collectAsStateWithLifecycle(initialValue = emptyMap())

            CompositionLocalProvider(
                LocalTagColors provides if (hideExistingTags) emptyMap() else tagColors,
            ) {
                RememberTheme(
                    themeState = systemThemeState,
                    notesUiState = notesUiState,
                    paintBackground = false,
                    hapticFeedbackEnabled = interactionState.hapticFeedbackEnabled,
                ) {
                    QuickAddHost(
                        requestedKind = requestedKind,
                        defaultNoteState = defaultNoteState,
                        reminderState = reminderState,
                        hideExistingTags = hideExistingTags,
                        onSavedAndClose = { savedKind ->
                            Toast
                                .makeText(
                                    applicationContext,
                                    getString(
                                        if (savedKind == NoteKind.LIST) {
                                            R.string.quick_add_list_saved
                                        } else {
                                            R.string.quick_add_note_saved
                                        },
                                    ),
                                    Toast.LENGTH_SHORT,
                                ).show()
                            finish()
                        },
                        onOpenSavedInEditor = { savedNoteId ->
                            pendingLaunch.value = LaunchAction.OpenNote(id = savedNoteId, externalLaunch = true)
                            launchMainActivity(action = null)
                            finish()
                        },
                        onOpenBlankInEditor = { kind ->
                            val shortcutAction =
                                if (kind == NoteKind.LIST) {
                                    MainActivity.ACTION_SHORTCUT_NEW_LIST
                                } else {
                                    MainActivity.ACTION_SHORTCUT_NEW_NOTE
                                }
                            launchMainActivity(action = shortcutAction)
                            finish()
                        },
                        onDimAmountChange = ::updateWindowDimAmount,
                        onDismiss = { finish() },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        requestedKind = resolveRequestedKind(intent)
    }

    override fun finish() {
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        super.finish()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    private fun updateWindowDimAmount(dimAmount: Float) {
        val clamped = dimAmount.coerceIn(0f, 1f)
        val updatedAttributes =
            WindowManager.LayoutParams().apply {
                copyFrom(window.attributes)
                this.dimAmount = clamped
            }
        window.attributes = updatedAttributes
    }

    private fun disableActivityTransitions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    private fun launchMainActivity(action: String?) {
        val mainIntent =
            Intent(this, MainActivity::class.java).apply {
                if (action != null) {
                    this.action = action
                }
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP,
                )
            }
        startActivity(mainIntent)
    }

    companion object {
        const val ACTION_QUICK_ADD_NOTE = "dev.bikram.remember.action.QUICK_ADD_NOTE"
        const val ACTION_QUICK_ADD_LIST = "dev.bikram.remember.action.QUICK_ADD_LIST"
        private const val EXTRA_NOTE_KIND = "quick_add_note_kind"

        fun newNoteIntent(context: Context): Intent =
            Intent(context, QuickAddActivity::class.java).apply {
                action = ACTION_QUICK_ADD_NOTE
                data = "remember://quick-add/note".toUri()
                putExtra(EXTRA_NOTE_KIND, NoteKind.NOTE.name)
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_NO_ANIMATION,
                )
            }

        fun newListIntent(context: Context): Intent =
            Intent(context, QuickAddActivity::class.java).apply {
                action = ACTION_QUICK_ADD_LIST
                data = "remember://quick-add/list".toUri()
                putExtra(EXTRA_NOTE_KIND, NoteKind.LIST.name)
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_NO_ANIMATION,
                )
            }

        /**
         * Passed to `PendingIntent.getActivity` so Pixel Launcher / SystemUI skips the
         * widget-to-app scale-up zoom animation and lets the bottom sheet slide cleanly
         * straight up from the bottom edge.
         */
        fun noAnimationActivityOptions(context: Context): Bundle = ActivityOptions.makeCustomAnimation(context, 0, 0).toBundle()

        internal fun resolveRequestedKind(intent: Intent?): NoteKind {
            if (intent == null) return NoteKind.NOTE
            if (intent.action == ACTION_QUICK_ADD_LIST) return NoteKind.LIST
            if (intent.action == ACTION_QUICK_ADD_NOTE) return NoteKind.NOTE
            val extra = intent.getStringExtra(EXTRA_NOTE_KIND)
            return extra?.let { raw -> runCatching { NoteKind.valueOf(raw) }.getOrNull() } ?: NoteKind.NOTE
        }
    }
}

@Composable
private fun QuickAddHost(
    requestedKind: NoteKind,
    defaultNoteState: DefaultNotePreferencesState,
    reminderState: ReminderPreferencesState,
    hideExistingTags: Boolean,
    onSavedAndClose: (NoteKind) -> Unit,
    onOpenSavedInEditor: (Long) -> Unit,
    onOpenBlankInEditor: (NoteKind) -> Unit,
    onDimAmountChange: (Float) -> Unit,
    onDismiss: () -> Unit,
    viewModel: QuickAddViewModel = hiltViewModel(),
) {
    val noteKind by viewModel.noteKind.collectAsStateWithLifecycle()
    val title by viewModel.title.collectAsStateWithLifecycle()
    val body by viewModel.body.collectAsStateWithLifecycle()
    val checklistItems by viewModel.checklistItems.collectAsStateWithLifecycle()
    val reminders by viewModel.reminders.collectAsStateWithLifecycle()
    val tags by viewModel.tags.collectAsStateWithLifecycle()
    val availableTags by viewModel.activeTagSuggestions.collectAsStateWithLifecycle()
    val tagNoteCounts by viewModel.tagNoteCounts.collectAsStateWithLifecycle()
    val importance by viewModel.importance.collectAsStateWithLifecycle()
    val isSaving by viewModel.isSaving.collectAsStateWithLifecycle()

    LaunchedEffect(viewModel, requestedKind) {
        viewModel.initialize(requestedKind)
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is QuickAddUiEvent.SavedAndClose -> onSavedAndClose(event.kind)
                is QuickAddUiEvent.SavedForEditor -> onOpenSavedInEditor(event.noteId)
                is QuickAddUiEvent.OpenBlankEditor -> onOpenBlankInEditor(event.kind)
            }
        }
    }

    QuickAddBottomSheet(
        noteKind = noteKind,
        title = title,
        body = body,
        checklistItems = checklistItems,
        reminders = reminders,
        tags = tags,
        availableTags = if (hideExistingTags) emptyList() else availableTags,
        tagNoteCounts = if (hideExistingTags) emptyMap() else tagNoteCounts,
        importance = importance,
        defaultNoteState = defaultNoteState,
        reminderState = reminderState,
        isSaving = isSaving,
        onToggleNoteKind = viewModel::toggleNoteKind,
        onTitleChange = viewModel::setTitle,
        onBodyChange = viewModel::setBody,
        onChecklistItemChange = viewModel::updateChecklistItem,
        onAddChecklistItem = viewModel::addChecklistItem,
        onRemoveChecklistItem = viewModel::removeChecklistItem,
        onRemindersChange = viewModel::setReminders,
        onClearReminders = viewModel::clearReminders,
        onTagsWithColorsChange = viewModel::saveTagsWithColors,
        onEditExistingTag = viewModel::editExistingTag,
        onDeleteExistingTag = viewModel::deleteExistingTag,
        onImportanceChange = viewModel::setImportance,
        onSave = { viewModel.saveAndClose() },
        onOpenInEditor = viewModel::openInEditor,
        onDimAmountChange = onDimAmountChange,
        onDismiss = onDismiss,
    )
}
