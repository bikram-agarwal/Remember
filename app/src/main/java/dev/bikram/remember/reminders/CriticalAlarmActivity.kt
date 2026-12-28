package dev.bikram.remember.reminders

import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.format.DateFormat
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import dagger.hilt.android.AndroidEntryPoint
import dev.bikram.remember.MainActivity
import dev.bikram.remember.R
import dev.bikram.remember.data.Importance
import dev.bikram.remember.data.InteractionPrefs
import dev.bikram.remember.data.InteractionState
import dev.bikram.remember.data.NoteEntity
import dev.bikram.remember.data.NoteKind
import dev.bikram.remember.data.NoteRepository
import dev.bikram.remember.data.NoteWithItems
import dev.bikram.remember.data.NotesUiPrefs
import dev.bikram.remember.data.NotesUiState
import dev.bikram.remember.data.ReminderPreferencesState
import dev.bikram.remember.data.ReminderPrefs
import dev.bikram.remember.data.SnoozeType
import dev.bikram.remember.data.TagRepository
import dev.bikram.remember.data.ThemePrefs
import dev.bikram.remember.data.ThemeState
import dev.bikram.remember.data.Visibility
import dev.bikram.remember.data.getActiveReminders
import dev.bikram.remember.di.ApplicationScope
import dev.bikram.remember.diagnostics.DiagnosticLog
import dev.bikram.remember.ui.common.HERO_MASK_ASPECT_RATIO
import dev.bikram.remember.ui.common.HeroFramedImage
import dev.bikram.remember.ui.common.HeroFraming
import dev.bikram.remember.ui.common.RememberMaterialRoundedSymbol
import dev.bikram.remember.ui.components.RememberActionLabel
import dev.bikram.remember.ui.components.RememberButton
import dev.bikram.remember.ui.components.RememberFilledTonalButton
import dev.bikram.remember.ui.components.RememberFilledTonalIconButton
import dev.bikram.remember.ui.components.RememberOutlinedButton
import dev.bikram.remember.ui.components.RememberSurface
import dev.bikram.remember.ui.components.TagChipFilled
import dev.bikram.remember.ui.edit.DEFAULT_LIST_HEADER_SYMBOL
import dev.bikram.remember.ui.edit.DEFAULT_NOTE_HEADER_SYMBOL
import dev.bikram.remember.ui.edit.NoteIcon
import dev.bikram.remember.ui.edit.resolveNoteIcon
import dev.bikram.remember.ui.tags.LocalTagColors
import dev.bikram.remember.ui.theme.LocalHeroOnCards
import dev.bikram.remember.ui.theme.LocalIsDark
import dev.bikram.remember.ui.theme.LocalLiquidGlass
import dev.bikram.remember.ui.theme.LocalLiquidGlassBackdrop
import dev.bikram.remember.ui.theme.LocalShowNoteContentOnCards
import dev.bikram.remember.ui.theme.LocalThemeState
import dev.bikram.remember.ui.theme.LocalUseGradient
import dev.bikram.remember.ui.theme.RememberTheme
import dev.bikram.remember.ui.theme.defaultLiquidGlassTint
import dev.bikram.remember.ui.theme.liquidGlassSheetTint
import dev.bikram.remember.ui.theme.rememberLiquidGlass
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject

/**
 * Coordinates in-process signals between the Critical reminder receivers and an open
 * [CriticalAlarmActivity]: newly fired alerts refresh the active screen in place, and the
 * ring-stop timer closes the screen when the ring duration ends without user interaction.
 */
internal object CriticalAlarmCoordinator {
    private const val FULL_SCREEN_BURST_COOLDOWN_MILLIS = 2_000L

    val dismissEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val alertFiredEvents = MutableSharedFlow<Long>(extraBufferCapacity = 8)

    private val burstLock = Any()
    private var lastFullScreenClaimMillis = Long.MIN_VALUE

    /**
     * Allows only the first Critical notification in a simultaneous burst to attach a
     * full-screen intent. When two Critical alarms fire at the exact same timestamp while
     * the screen is on, attaching competing full-screen intents to both causes Android
     * SystemUI to drop the heads-up banner altogether.
     */
    fun tryClaimFullScreenIntent(nowMillis: Long): Boolean =
        synchronized(burstLock) {
            val elapsed = nowMillis - lastFullScreenClaimMillis
            if (lastFullScreenClaimMillis != Long.MIN_VALUE && elapsed in 0L until FULL_SCREEN_BURST_COOLDOWN_MILLIS) {
                false
            } else {
                lastFullScreenClaimMillis = nowMillis
                true
            }
        }

    internal fun resetForTest() {
        synchronized(burstLock) {
            lastFullScreenClaimMillis = Long.MIN_VALUE
        }
    }

    fun notifyAlertFired(noteId: Long) {
        alertFiredEvents.tryEmit(noteId)
    }

    fun requestDismiss() {
        dismissEvents.tryEmit(Unit)
    }
}

/**
 * Redacted-safe presentation model for a Critical reminder shown over the lock screen.
 * Mirrors [ReminderReceiver]'s visibility and lock rules so Private, Secret, and locked
 * notes never leak body text, hero images, or tags above the keyguard.
 */
internal data class CriticalAlarmNoteDisplay(
    val noteId: Long,
    val title: String,
    val previewLines: List<String>,
    val tags: List<String>,
    val iconKey: String?,
    val noteKind: NoteKind,
    val pictureUri: String?,
    val pictureHeroFraming: String?,
    val pictureCacheRevision: Long,
    val isRedacted: Boolean,
    val dueAtMillis: Long?,
) {
    val isChecklist: Boolean
        get() = noteKind == NoteKind.LIST
}

/**
 * Selects every active Critical note that is due (within [EARLY_DELIVERY_TOLERANCE_MILLIS]
 * so exact alarms firing a few hundred milliseconds early still appear immediately) and
 * places the most recently triggered note first.
 */
internal fun selectActiveCriticalAlarmNotes(
    activeNotes: List<NoteWithItems>,
    nowMillis: Long,
    triggeredNoteId: Long? = null,
): List<NoteWithItems> {
    val effectiveNowMillis = nowMillis + EARLY_DELIVERY_TOLERANCE_MILLIS
    return activeNotes
        .filter { noteWithItems -> needsCriticalRepeat(noteWithItems.note, effectiveNowMillis) }
        .sortedWith(
            compareByDescending<NoteWithItems> { noteWithItems ->
                triggeredNoteId != null && noteWithItems.note.id == triggeredNoteId
            }.thenByDescending { noteWithItems ->
                latestDueReminderAt(noteWithItems.note, effectiveNowMillis) ?: Long.MIN_VALUE
            }.thenBy { noteWithItems -> noteWithItems.note.id },
        )
}

internal fun latestDueReminderAt(
    note: NoteEntity,
    nowMillis: Long,
): Long? =
    note
        .getActiveReminders()
        .filter { reminder -> reminder.reminderAt <= nowMillis }
        .maxOfOrNull { reminder -> reminder.reminderAt }

internal fun buildCriticalAlarmDisplay(
    noteWithItems: NoteWithItems,
    nowMillis: Long,
    hiddenTitlePlaceholder: String,
    untitledPlaceholder: String,
    allItemsCheckedText: String,
    maxPreviewLines: Int = CRITICAL_ALARM_SINGLE_PREVIEW_LINES,
): CriticalAlarmNoteDisplay {
    val note = noteWithItems.note
    val dueAtMillis = latestDueReminderAt(note, nowMillis + EARLY_DELIVERY_TOLERANCE_MILLIS)

    if (note.visibility == Visibility.SECRET) {
        return CriticalAlarmNoteDisplay(
            noteId = note.id,
            title = hiddenTitlePlaceholder,
            previewLines = emptyList(),
            tags = emptyList(),
            iconKey = null,
            noteKind = note.kind,
            pictureUri = null,
            pictureHeroFraming = null,
            pictureCacheRevision = 0L,
            isRedacted = true,
            dueAtMillis = dueAtMillis,
        )
    }

    val displayTitle = note.title.trim().ifBlank { untitledPlaceholder }

    if (note.visibility == Visibility.PRIVATE || note.locked) {
        return CriticalAlarmNoteDisplay(
            noteId = note.id,
            title = displayTitle,
            previewLines = emptyList(),
            tags = emptyList(),
            iconKey = null,
            noteKind = note.kind,
            pictureUri = null,
            pictureHeroFraming = null,
            pictureCacheRevision = 0L,
            isRedacted = true,
            dueAtMillis = dueAtMillis,
        )
    }

    val previewLines =
        if (note.kind == NoteKind.LIST) {
            val checklistRows = extractNotificationChecklistRows(noteWithItems.items)
            if (checklistRows.isEmpty()) {
                listOf(allItemsCheckedText)
            } else {
                checklistRows.take(maxPreviewLines).map { row ->
                    if (row.isNested) "    ${row.text}" else row.text
                }
            }
        } else {
            val richText = formatNotificationRichText(note.body)
            richText.text
                .lineSequence()
                .map { line -> line.trim() }
                .filter { line -> line.isNotEmpty() }
                .take(maxPreviewLines)
                .toList()
        }

    return CriticalAlarmNoteDisplay(
        noteId = note.id,
        title = displayTitle,
        previewLines = previewLines,
        tags = note.tags.filter { tag -> tag.isNotBlank() }.take(CRITICAL_ALARM_MAX_TAGS),
        iconKey = note.iconKey,
        noteKind = note.kind,
        pictureUri = note.pictureUri?.takeIf { uri -> uri.isNotBlank() },
        pictureHeroFraming = note.pictureHeroFraming,
        pictureCacheRevision = note.updatedAt,
        isRedacted = false,
        dueAtMillis = dueAtMillis,
    )
}

/**
 * Decides whether a reminder post should attach a full-screen intent.
 * Only Critical reminder fires and Critical repeat ticks qualify, and only when the
 * build flavor, user preference, and system permission all allow it.
 */
internal fun shouldUseFullScreenIntent(
    importance: Importance,
    fullScreenFeatureEnabled: Boolean,
    fullScreenPrefEnabled: Boolean,
    canUseFullScreenIntent: Boolean,
    triggerFullScreen: Boolean,
    silent: Boolean,
    onlyAlertOnce: Boolean,
): Boolean =
    importance == Importance.CRITICAL &&
        fullScreenFeatureEnabled &&
        fullScreenPrefEnabled &&
        canUseFullScreenIntent &&
        triggerFullScreen &&
        !silent &&
        !onlyAlertOnce

private const val CRITICAL_ALARM_SINGLE_PREVIEW_LINES = 4
private const val CRITICAL_ALARM_MULTI_PREVIEW_LINES = 2
private const val CRITICAL_ALARM_MAX_TAGS = 4
private const val CLOCK_TICK_INTERVAL_MILLIS = 1_000L

@AndroidEntryPoint
class CriticalAlarmActivity : ComponentActivity() {
    @Inject lateinit var noteRepository: NoteRepository

    @Inject lateinit var tagRepository: TagRepository

    @Inject lateinit var themePrefs: ThemePrefs

    @Inject lateinit var notesUiPrefs: NotesUiPrefs

    @Inject lateinit var interactionPrefs: InteractionPrefs

    @Inject lateinit var reminderPrefs: ReminderPrefs

    @ApplicationScope @Inject
    lateinit var applicationScope: CoroutineScope

    private val triggeredNoteIdFlow = MutableStateFlow<Long?>(null)
    private val alertSilencedState = mutableStateOf(false)
    private val snoozeTargetsState = mutableStateOf<List<Long>?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableEdgeToEdge()

        updateTriggeredNoteFromIntent(intent)

        setContent {
            val themeState by themePrefs.state.collectAsStateWithLifecycle(initialValue = ThemeState())
            val notesUiState by notesUiPrefs.state.collectAsStateWithLifecycle(initialValue = NotesUiState())
            val tagColorFlow = remember(tagRepository) { tagRepository.observeTagColorMap() }
            val tagColors by tagColorFlow.collectAsStateWithLifecycle(initialValue = emptyMap())
            val interactionState by interactionPrefs.state.collectAsStateWithLifecycle(initialValue = InteractionState())
            val reminderState by reminderPrefs.state.collectAsStateWithLifecycle(initialValue = ReminderPreferencesState())
            val activeNotesOrNull by noteRepository.observeActive().collectAsStateWithLifecycle(initialValue = null)
            val triggeredNoteId by triggeredNoteIdFlow.collectAsStateWithLifecycle()

            var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
            var refreshVersion by remember { mutableIntStateOf(0) }

            LaunchedEffect(Unit) {
                while (true) {
                    delay(CLOCK_TICK_INTERVAL_MILLIS)
                    nowMillis = System.currentTimeMillis()
                }
            }

            LaunchedEffect(Unit) {
                CriticalAlarmCoordinator.alertFiredEvents.collect { firedNoteId ->
                    triggeredNoteIdFlow.value = firedNoteId
                    alertSilencedState.value = false
                    nowMillis = System.currentTimeMillis()
                    refreshVersion += 1
                }
            }

            LaunchedEffect(Unit) {
                CriticalAlarmCoordinator.dismissEvents.collect {
                    if (snoozeTargetsState.value == null) {
                        finish()
                    }
                }
            }

            val overdueCriticalNotes =
                remember(activeNotesOrNull, nowMillis, triggeredNoteId, refreshVersion) {
                    activeNotesOrNull?.let { loadedNotes ->
                        selectActiveCriticalAlarmNotes(
                            activeNotes = loadedNotes,
                            nowMillis = nowMillis,
                            triggeredNoteId = triggeredNoteId,
                        )
                    }
                }

            LaunchedEffect(overdueCriticalNotes, snoozeTargetsState.value) {
                if (overdueCriticalNotes != null && overdueCriticalNotes.isEmpty() && snoozeTargetsState.value == null) {
                    finish()
                }
            }

            BackHandler {
                if (snoozeTargetsState.value != null) {
                    snoozeTargetsState.value = null
                } else {
                    silenceAndFinish()
                }
            }

            CompositionLocalProvider(LocalTagColors provides tagColors) {
                RememberTheme(
                    themeState = themeState,
                    notesUiState = notesUiState,
                    hapticFeedbackEnabled = interactionState.hapticFeedbackEnabled,
                ) {
                    CriticalAlarmScreen(
                        notes = overdueCriticalNotes.orEmpty(),
                        nowMillis = nowMillis,
                        ringsLikeAlarm = reminderState.criticalRingDuration.ringsLikeAlarm,
                        isSilenced = alertSilencedState.value,
                        snoozeTargets = snoozeTargetsState.value,
                        snoozeType = reminderState.snoozeType,
                        onMarkDone = { targetNoteId -> markDone(targetNoteId) },
                        onRequestSnooze = { targetNoteIds -> openSnoozeOverlay(targetNoteIds) },
                        onConfirmSnooze = { targetNoteIds, snoozeUntilMillis ->
                            snoozeNotes(targetNoteIds, snoozeUntilMillis)
                        },
                        onDismissSnooze = { snoozeTargetsState.value = null },
                        onSilenceOrDismiss = { silenceAndFinish() },
                        onOpenNote = { targetNoteId -> openNoteInApp(targetNoteId) },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        alertSilencedState.value = false
        updateTriggeredNoteFromIntent(intent)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_VOLUME_UP,
                KeyEvent.KEYCODE_VOLUME_DOWN,
                KeyEvent.KEYCODE_VOLUME_MUTE,
                -> {
                    if (!alertSilencedState.value) {
                        silenceRingingOnly()
                        return true
                    }
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun updateTriggeredNoteFromIntent(sourceIntent: Intent?) {
        val incomingNoteId = sourceIntent?.getLongExtra(EXTRA_NOTE_ID, -1L) ?: -1L
        if (incomingNoteId > 0L) {
            triggeredNoteIdFlow.value = incomingNoteId
        }
    }

    private fun silenceRingingOnly() {
        alertSilencedState.value = true
        applicationScope.launch {
            val keepUntilDone = reminderPrefs.snapshot().keepReminderNotificationsUntilDone
            quietRingingCriticalNotifications(
                context = applicationContext,
                noteRepository = noteRepository,
                keepUntilDone = keepUntilDone,
            )
        }
    }

    private fun silenceAndFinish() {
        silenceRingingOnly()
        finish()
    }

    private fun openSnoozeOverlay(targetNoteIds: List<Long>) {
        if (targetNoteIds.isEmpty()) return
        // Quiet the alarm immediately so it isn't blaring while the user picks a snooze time.
        silenceRingingOnly()
        snoozeTargetsState.value = targetNoteIds
    }

    private fun markDone(targetNoteId: Long) {
        // Acting on any alert means the user is awake and handling the list; quiet all
        // remaining ringing notifications immediately so the button morphs cleanly to Close.
        alertSilencedState.value = true
        applicationScope.launch {
            runCatching {
                noteRepository.clearReminderFromNotificationAction(targetNoteId)
            }.onFailure { error ->
                DiagnosticLog.record(applicationContext, "Critical alarm mark-done failed for noteId=$targetNoteId", error)
            }
            val keepUntilDone = reminderPrefs.snapshot().keepReminderNotificationsUntilDone
            quietRingingCriticalNotifications(
                context = applicationContext,
                noteRepository = noteRepository,
                keepUntilDone = keepUntilDone,
                excludeNoteIds = setOf(targetNoteId),
            )
        }
    }

    private fun snoozeNotes(
        targetNoteIds: List<Long>,
        snoozeUntilMillis: Long,
    ) {
        snoozeTargetsState.value = null
        applicationScope.launch {
            val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            var anySucceeded = false
            targetNoteIds.forEach { targetNoteId ->
                val succeeded =
                    runCatching {
                        noteRepository.snoozeSoonestReminder(targetNoteId, snoozeUntilMillis)
                    }.onFailure { error ->
                        DiagnosticLog.record(applicationContext, "Critical alarm snooze failed for noteId=$targetNoteId", error)
                    }.getOrDefault(false)
                if (succeeded) {
                    anySucceeded = true
                    notificationManager.cancel(ReminderScheduler.pendingRequestCodeForNote(targetNoteId))
                    ReminderScheduler.cancelReminderSlotNotifications(applicationContext, targetNoteId)
                }
            }
            Toast
                .makeText(
                    applicationContext,
                    if (anySucceeded) {
                        formatSnoozeConfirmation(applicationContext, snoozeUntilMillis)
                    } else {
                        getString(R.string.reminder_snooze_failed)
                    },
                    Toast.LENGTH_LONG,
                ).show()
        }
    }

    private fun openNoteInApp(targetNoteId: Long) {
        silenceRingingOnly()
        val keyguardManager = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        val launchNoteIntent =
            Intent(this, MainActivity::class.java).apply {
                action = Intent.ACTION_VIEW
                data = "remember://notification/open/$targetNoteId".toUri()
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP,
                )
                putExtra(MainActivity.EXTRA_OPEN_NOTE_ID, targetNoteId)
                putExtra(MainActivity.EXTRA_OPEN_NOTE_EXTERNAL_LAUNCH, true)
            }
        if (keyguardManager.isKeyguardLocked) {
            keyguardManager.requestDismissKeyguard(
                this,
                object : KeyguardManager.KeyguardDismissCallback() {
                    override fun onDismissSucceeded() {
                        startActivity(launchNoteIntent)
                        finish()
                    }
                },
            )
        } else {
            startActivity(launchNoteIntent)
            finish()
        }
    }

    companion object {
        const val EXTRA_NOTE_ID = "note_id"
        const val FULL_SCREEN_REQUEST_CODE = 0x43524653

        fun createIntent(
            context: Context,
            noteId: Long,
        ): Intent =
            Intent(context, CriticalAlarmActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_NO_USER_ACTION,
                )
                putExtra(EXTRA_NOTE_ID, noteId)
            }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CriticalAlarmScreen(
    notes: List<NoteWithItems>,
    nowMillis: Long,
    ringsLikeAlarm: Boolean,
    isSilenced: Boolean,
    snoozeTargets: List<Long>?,
    snoozeType: SnoozeType,
    onMarkDone: (Long) -> Unit,
    onRequestSnooze: (List<Long>) -> Unit,
    onConfirmSnooze: (List<Long>, Long) -> Unit,
    onDismissSnooze: () -> Unit,
    onSilenceOrDismiss: () -> Unit,
    onOpenNote: (Long) -> Unit,
) {
    val context = LocalContext.current
    val zoneId = remember { ZoneId.systemDefault() }
    val is24Hour = remember(context) { DateFormat.is24HourFormat(context) }
    val timeFormatter = remember(context) { timeFormatterFor(context) }
    val clockDigitsFormatter = remember(is24Hour) { DateTimeFormatter.ofPattern(if (is24Hour) "HH:mm" else "h:mm", Locale.getDefault()) }
    val meridiemFormatter = remember { DateTimeFormatter.ofPattern("a", Locale.getDefault()) }
    val dateFormatter = remember { DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault()) }
    val zonedNow = remember(nowMillis, zoneId) { ZonedDateTime.ofInstant(Instant.ofEpochMilli(nowMillis), zoneId) }
    val clockDigits = remember(zonedNow, clockDigitsFormatter) { zonedNow.format(clockDigitsFormatter) }
    val meridiem = remember(zonedNow, meridiemFormatter, is24Hour) { if (is24Hour) null else zonedNow.format(meridiemFormatter) }
    val dateText = remember(zonedNow, dateFormatter) { zonedNow.format(dateFormatter) }

    val hiddenTitlePlaceholder = stringResource(R.string.reminder_notification_hidden_title)
    val untitledPlaceholder = stringResource(R.string.options_reminder)
    val allItemsCheckedText = stringResource(R.string.reminder_notification_all_items_checked)
    val motionScheme = MaterialTheme.motionScheme
    val liquidGlassEnabled = LocalLiquidGlass.current
    val useGradient = LocalUseGradient.current
    val backdropBaseColor = if (useGradient) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.background
    val alarmBackdrop =
        rememberLayerBackdrop {
            drawRect(backdropBaseColor)
            drawContent()
        }

    val isMultiNote = notes.size > 1
    val displays =
        remember(notes, nowMillis, isMultiNote, hiddenTitlePlaceholder, untitledPlaceholder, allItemsCheckedText) {
            val maxLines = if (isMultiNote) CRITICAL_ALARM_MULTI_PREVIEW_LINES else CRITICAL_ALARM_SINGLE_PREVIEW_LINES
            notes.map { noteWithItems ->
                buildCriticalAlarmDisplay(
                    noteWithItems = noteWithItems,
                    nowMillis = nowMillis,
                    hiddenTitlePlaceholder = hiddenTitlePlaceholder,
                    untitledPlaceholder = untitledPlaceholder,
                    allItemsCheckedText = allItemsCheckedText,
                    maxPreviewLines = maxLines,
                )
            }
        }

    // Transparent host so RememberTheme's GradientBackground shines through; capture the
    // background atmosphere into alarmBackdrop when Liquid Glass is active.
    Box(modifier = Modifier.fillMaxSize()) {
        CriticalAlarmBackdropLayer(
            modifier =
                Modifier
                    .fillMaxSize()
                    .then(if (liquidGlassEnabled) Modifier.layerBackdrop(alarmBackdrop) else Modifier),
        )

        CompositionLocalProvider(LocalLiquidGlassBackdrop provides if (liquidGlassEnabled) alarmBackdrop else null) {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier =
                        Modifier
                            .widthIn(max = 520.dp)
                            .fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    CriticalAlarmHeader(
                        noteCount = displays.size.coerceAtLeast(1),
                        clockDigits = clockDigits,
                        meridiem = meridiem,
                        dateText = dateText,
                        isSilenced = isSilenced,
                        ringsLikeAlarm = ringsLikeAlarm,
                        compactTopSpacing = isMultiNote,
                    )

                    Spacer(Modifier.height(if (isMultiNote) 16.dp else 24.dp))

                    Box(
                        modifier =
                            Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        AnimatedContent(
                            targetState = isMultiNote,
                            transitionSpec = {
                                (fadeIn(motionScheme.defaultEffectsSpec()) + scaleIn(motionScheme.defaultSpatialSpec(), initialScale = 0.97f))
                                    .togetherWith(
                                        fadeOut(motionScheme.fastEffectsSpec()) + scaleOut(motionScheme.fastSpatialSpec(), targetScale = 0.97f),
                                    )
                            },
                            label = "critical_alarm_sheet_mode",
                        ) { multiNoteMode ->
                            if (multiNoteMode) {
                                CriticalAlarmMultiSheet(
                                    displays = displays,
                                    zoneId = zoneId,
                                    timeFormatter = timeFormatter,
                                    ringsLikeAlarm = ringsLikeAlarm,
                                    isSilenced = isSilenced,
                                    onOpenNote = onOpenNote,
                                    onRequestSnooze = onRequestSnooze,
                                    onMarkDone = onMarkDone,
                                    onSilenceOrDismiss = onSilenceOrDismiss,
                                )
                            } else {
                                val singleDisplay = displays.firstOrNull()
                                if (singleDisplay != null) {
                                    CriticalAlarmSingleSheetBlock(
                                        display = singleDisplay,
                                        zoneId = zoneId,
                                        timeFormatter = timeFormatter,
                                        ringsLikeAlarm = ringsLikeAlarm,
                                        isSilenced = isSilenced,
                                        onOpenNote = { onOpenNote(singleDisplay.noteId) },
                                        onRequestSnooze = { onRequestSnooze(listOf(singleDisplay.noteId)) },
                                        onMarkDone = { onMarkDone(singleDisplay.noteId) },
                                        onSilenceOrDismiss = onSilenceOrDismiss,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = snoozeTargets != null,
                enter = fadeIn(motionScheme.defaultEffectsSpec()),
                exit = fadeOut(motionScheme.fastEffectsSpec()),
            ) {
                val activeTargets = snoozeTargets ?: return@AnimatedVisibility
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.58f))
                            .clickable(onClick = onDismissSnooze),
                    contentAlignment = Alignment.Center,
                ) {
                    SnoozeDialogContent(
                        snoozeType = snoozeType,
                        onSnooze = { snoozeUntilMillis ->
                            onConfirmSnooze(activeTargets, snoozeUntilMillis)
                        },
                        onDismiss = onDismissSnooze,
                    )
                }
            }
        }
    }
}

/**
 * Subtle theme-tinted radial blooms painted behind the floating Liquid Glass sheet so the
 * AGSL refraction shader has luminous tonal variation to bend without fighting RememberTheme's
 * GradientBackground or OLED black mode.
 */
@Composable
private fun CriticalAlarmBackdropLayer(modifier: Modifier = Modifier) {
    val isDark = LocalIsDark.current
    val themeState = LocalThemeState.current
    val blackThemeActive = themeState.blackThemeActive(isDark)
    val useGradient = LocalUseGradient.current
    val liquidGlass = LocalLiquidGlass.current

    if (!useGradient && !liquidGlass) return

    val primaryGlow = MaterialTheme.colorScheme.primary
    val errorGlow = MaterialTheme.colorScheme.error
    val primaryAlpha =
        when {
            blackThemeActive -> if (liquidGlass) 0.14f else 0f
            isDark -> if (liquidGlass) 0.24f else 0.14f
            else -> if (liquidGlass) 0.20f else 0.12f
        }
    val errorAlpha =
        when {
            blackThemeActive -> if (liquidGlass) 0.11f else 0f
            isDark -> if (liquidGlass) 0.18f else 0.10f
            else -> if (liquidGlass) 0.13f else 0.08f
        }
    if (primaryAlpha <= 0f && errorAlpha <= 0f) return

    Canvas(modifier = modifier) {
        if (primaryAlpha > 0f) {
            val topCenter = Offset(size.width * 0.18f, size.height * 0.14f)
            drawCircle(
                brush =
                    Brush.radialGradient(
                        colors = listOf(primaryGlow.copy(alpha = primaryAlpha), Color.Transparent),
                        center = topCenter,
                        radius = size.width * 0.85f,
                    ),
                radius = size.width * 0.85f,
                center = topCenter,
            )
        }
        if (errorAlpha > 0f) {
            val bottomCenter = Offset(size.width * 0.86f, size.height * 0.78f)
            drawCircle(
                brush =
                    Brush.radialGradient(
                        colors = listOf(errorGlow.copy(alpha = errorAlpha), Color.Transparent),
                        center = bottomCenter,
                        radius = size.width * 0.78f,
                    ),
                radius = size.width * 0.78f,
                center = bottomCenter,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CriticalAlarmHeader(
    noteCount: Int,
    clockDigits: String,
    meridiem: String?,
    dateText: String,
    isSilenced: Boolean,
    ringsLikeAlarm: Boolean,
    compactTopSpacing: Boolean,
) {
    val badgeText =
        pluralStringResource(
            id = R.plurals.critical_alarm_badge_count,
            count = noteCount,
            noteCount,
        )
    val emblemShape = MaterialShapes.Cookie9Sided.toShape()
    val statusAccentColor = MaterialTheme.colorScheme.error

    Column(
        modifier = Modifier.padding(top = if (compactTopSpacing) 6.dp else 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.Center,
        ) {
            Text(
                text = clockDigits,
                style =
                    MaterialTheme.typography.displayLarge.copy(
                        fontSize = 64.sp,
                        lineHeight = 68.sp,
                        letterSpacing = (-2.0).sp,
                        fontFeatureSettings = "tnum",
                    ),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
            )
            if (!meridiem.isNullOrBlank()) {
                Spacer(Modifier.width(6.dp))
                Text(
                    text = meridiem.uppercase(Locale.getDefault()),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(bottom = 10.dp),
                    maxLines = 1,
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                shape = emblemShape,
                color = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(28.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    RememberMaterialRoundedSymbol(
                        name = if (isSilenced && ringsLikeAlarm) "notifications_off" else "alarm",
                        size = 15.dp,
                    )
                }
            }
            Text(
                text = dateText,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = "·",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier =
                        Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(statusAccentColor),
                )
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.titleSmall,
                    color = statusAccentColor,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun CriticalAlarmUnifiedSheet(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(32.dp),
    content: @Composable () -> Unit,
) {
    val liquidGlass = LocalLiquidGlass.current
    val isDark = LocalIsDark.current
    val themeState = LocalThemeState.current
    val blackThemeActive = themeState.blackThemeActive(isDark)

    if (liquidGlass) {
        val lightDaylightBorder =
            if (!isDark) {
                Modifier.border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f),
                    shape = shape,
                )
            } else {
                Modifier
            }
        Box(
            modifier =
                modifier
                    .shadow(
                        elevation = if (isDark) 16.dp else 14.dp,
                        shape = shape,
                        ambientColor = Color.Black.copy(alpha = if (isDark) 0.45f else 0.16f),
                        spotColor = Color.Black.copy(alpha = if (isDark) 0.50f else 0.18f),
                    ).rememberLiquidGlass(
                        shape = shape,
                        tintColor = liquidGlassSheetTint(),
                        blurRadius = 14.dp,
                        refractionHeight = 16.dp,
                        refractionAmount = 26.dp,
                    ).then(lightDaylightBorder),
        ) {
            content()
        }
    } else {
        val containerColor =
            when {
                blackThemeActive -> MaterialTheme.colorScheme.surfaceContainerLow
                isDark -> MaterialTheme.colorScheme.surfaceContainer
                else -> MaterialTheme.colorScheme.surfaceContainerLowest
            }
        val borderColor =
            if (isDark) {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (blackThemeActive) 0.42f else 0.30f)
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
            }
        Surface(
            modifier = modifier,
            shape = shape,
            color = containerColor,
            contentColor = MaterialTheme.colorScheme.onSurface,
            tonalElevation = if (isDark) 3.dp else 2.dp,
            shadowElevation = if (isDark) 10.dp else 8.dp,
            border = BorderStroke(1.dp, borderColor),
        ) {
            content()
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
private fun CriticalAlarmSingleSheetBlock(
    display: CriticalAlarmNoteDisplay,
    zoneId: ZoneId,
    timeFormatter: DateTimeFormatter,
    ringsLikeAlarm: Boolean,
    isSilenced: Boolean,
    onOpenNote: () -> Unit,
    onRequestSnooze: () -> Unit,
    onMarkDone: () -> Unit,
    onSilenceOrDismiss: () -> Unit,
) {
    val resources = LocalResources.current
    val heroEnabled = LocalHeroOnCards.current
    val showNoteContent = LocalShowNoteContentOnCards.current
    val heroPictureUri = display.pictureUri?.takeIf { heroEnabled && !display.isRedacted }
    val dueLabel =
        display.dueAtMillis?.let { dueMillis ->
            val formattedTime =
                ZonedDateTime
                    .ofInstant(Instant.ofEpochMilli(dueMillis), zoneId)
                    .format(timeFormatter)
            resources.getString(R.string.critical_alarm_due_at_format, formattedTime)
        }
    val openNoteLabel = stringResource(R.string.critical_alarm_open_note)
    val silenceLabel =
        if (ringsLikeAlarm && !isSilenced) {
            stringResource(R.string.critical_alarm_silence)
        } else {
            stringResource(R.string.critical_alarm_dismiss)
        }
    val silenceIcon = if (ringsLikeAlarm && !isSilenced) "notifications_off" else "close"

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        CriticalAlarmUnifiedSheet(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
            ) {
                CriticalAlarmSingleNoteContent(
                    display = display,
                    heroPictureUri = heroPictureUri,
                    dueLabel = dueLabel,
                    openNoteLabel = openNoteLabel,
                    showNoteContent = showNoteContent,
                    onOpenNote = onOpenNote,
                )

                Spacer(Modifier.height(16.dp))
                HorizontalDivider(
                    thickness = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                )
                Spacer(Modifier.height(14.dp))

                // 40/60 right-thumb action pair: Snooze (left) + Mark as done (right).
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    RememberFilledTonalButton(
                        onClick = onRequestSnooze,
                        modifier =
                            Modifier
                                .weight(0.84f)
                                .height(54.dp),
                    ) {
                        RememberMaterialRoundedSymbol(name = "snooze", size = 19.dp)
                        Spacer(Modifier.width(6.dp))
                        RememberActionLabel(text = stringResource(R.string.action_type_snooze))
                    }
                    RememberButton(
                        onClick = onMarkDone,
                        modifier =
                            Modifier
                                .weight(1.16f)
                                .height(54.dp),
                    ) {
                        RememberMaterialRoundedSymbol(name = "check", size = 20.dp)
                        Spacer(Modifier.width(6.dp))
                        RememberActionLabel(
                            text = stringResource(R.string.action_type_mark_as_done),
                            style = MaterialTheme.typography.titleSmall,
                        )
                    }
                }
            }
        }

        // Isolated lower-emphasis Silence capsule outside and below the main sheet.
        CriticalAlarmSilencePill(
            label = silenceLabel,
            iconName = silenceIcon,
            onClick = onSilenceOrDismiss,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CriticalAlarmSingleNoteContent(
    display: CriticalAlarmNoteDisplay,
    heroPictureUri: String?,
    dueLabel: String?,
    openNoteLabel: String,
    showNoteContent: Boolean,
    onOpenNote: () -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(max = 320.dp)
                .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (heroPictureUri != null) {
            CriticalAlarmHeroBanner(
                imageUri = heroPictureUri,
                framingJson = display.pictureHeroFraming,
                cacheRevision = display.pictureCacheRevision,
                dueLabel = dueLabel,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CriticalAlarmNoteBadge(
                display = display,
                size = 44.dp,
                iconSize = 20.dp,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (heroPictureUri == null && dueLabel != null) {
                    Text(
                        text = dueLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Text(
                    text = display.title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            RememberFilledTonalIconButton(
                onClick = onOpenNote,
                tooltipLabel = openNoteLabel,
                colors =
                    IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.72f),
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                modifier =
                    Modifier
                        .size(40.dp)
                        .semantics { contentDescription = openNoteLabel },
            ) {
                RememberMaterialRoundedSymbol(name = "open_in_new", size = 18.dp)
            }
        }

        if (display.isRedacted) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.55f),
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    RememberMaterialRoundedSymbol(name = "lock", size = 16.dp)
                    Text(
                        text = stringResource(R.string.critical_alarm_content_hidden),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        } else if (showNoteContent && display.previewLines.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                display.previewLines.forEach { previewLine ->
                    val renderedLine =
                        if (display.isChecklist) {
                            "$NOTIFICATION_CHECKBOX_UNCHECKED $previewLine"
                        } else {
                            previewLine
                        }
                    Text(
                        text = renderedLine,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        if (!display.isRedacted && display.tags.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                display.tags.forEach { tag ->
                    TagChipFilled(tag = tag, compact = true)
                }
            }
        }
    }
}

@Composable
private fun CriticalAlarmHeroBanner(
    imageUri: String,
    framingJson: String?,
    cacheRevision: Long,
    dueLabel: String?,
) {
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .aspectRatio(HERO_MASK_ASPECT_RATIO)
                .clip(RoundedCornerShape(20.dp)),
    ) {
        HeroFramedImage(
            imageUri = imageUri,
            framing = HeroFraming.fromJsonString(framingJson),
            cacheRevision = cacheRevision,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.52f)),
                        ),
                    ),
        )
        if (dueLabel != null) {
            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.52f),
                contentColor = Color.White,
                modifier =
                    Modifier
                        .align(Alignment.BottomStart)
                        .padding(10.dp),
            ) {
                Text(
                    text = dueLabel,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun CriticalAlarmSilencePill(
    label: String,
    iconName: String,
    onClick: () -> Unit,
) {
    val liquidGlass = LocalLiquidGlass.current
    val isDark = LocalIsDark.current
    val shape = CircleShape

    if (liquidGlass) {
        val lightBorder =
            if (!isDark) {
                Modifier.border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f),
                    shape = shape,
                )
            } else {
                Modifier
            }
        Box(
            modifier =
                Modifier
                    .shadow(
                        elevation = if (isDark) 8.dp else 6.dp,
                        shape = shape,
                        ambientColor = Color.Black.copy(alpha = if (isDark) 0.35f else 0.12f),
                        spotColor = Color.Black.copy(alpha = if (isDark) 0.40f else 0.14f),
                    ).rememberLiquidGlass(
                        shape = shape,
                        tintColor = defaultLiquidGlassTint(),
                        blurRadius = 10.dp,
                    ).then(lightBorder)
                    .clip(shape)
                    .clickable(onClick = onClick)
                    .padding(horizontal = 24.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                RememberMaterialRoundedSymbol(
                    name = iconName,
                    size = 17.dp,
                    tint = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    } else {
        RememberOutlinedButton(
            onClick = onClick,
            shape = shape,
            colors =
                ButtonDefaults.outlinedButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
        ) {
            RememberMaterialRoundedSymbol(name = iconName, size = 17.dp)
            Spacer(Modifier.width(8.dp))
            RememberActionLabel(text = label)
        }
    }
}

@Composable
private fun CriticalAlarmMultiSheet(
    displays: List<CriticalAlarmNoteDisplay>,
    zoneId: ZoneId,
    timeFormatter: DateTimeFormatter,
    ringsLikeAlarm: Boolean,
    isSilenced: Boolean,
    onOpenNote: (Long) -> Unit,
    onRequestSnooze: (List<Long>) -> Unit,
    onMarkDone: (Long) -> Unit,
    onSilenceOrDismiss: () -> Unit,
) {
    val silenceLabel =
        if (ringsLikeAlarm && !isSilenced) {
            stringResource(R.string.critical_alarm_silence_all)
        } else {
            stringResource(R.string.critical_alarm_dismiss)
        }
    val silenceIcon = if (ringsLikeAlarm && !isSilenced) "notifications_off" else "close"

    CriticalAlarmUnifiedSheet(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
        ) {
            LazyColumn(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(
                    items = displays,
                    key = { display -> display.noteId },
                ) { display ->
                    val formattedDueTime =
                        display.dueAtMillis?.let { dueMillis ->
                            ZonedDateTime
                                .ofInstant(Instant.ofEpochMilli(dueMillis), zoneId)
                                .format(timeFormatter)
                        }
                    CriticalAlarmMultiNoteCard(
                        display = display,
                        dueTimeText = formattedDueTime,
                        onOpen = { onOpenNote(display.noteId) },
                        onSnooze = { onRequestSnooze(listOf(display.noteId)) },
                        onMarkDone = { onMarkDone(display.noteId) },
                        modifier = Modifier.animateItem(),
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            HorizontalDivider(
                thickness = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
            )
            Spacer(Modifier.height(12.dp))

            // Pinned multi-alert footer: Snooze all (left) + Silence all (right).
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                RememberFilledTonalButton(
                    onClick = { onRequestSnooze(displays.map { display -> display.noteId }) },
                    modifier =
                        Modifier
                            .weight(1f)
                            .height(50.dp),
                ) {
                    RememberMaterialRoundedSymbol(name = "snooze", size = 18.dp)
                    Spacer(Modifier.width(6.dp))
                    RememberActionLabel(text = stringResource(R.string.critical_alarm_snooze_all))
                }
                RememberOutlinedButton(
                    onClick = onSilenceOrDismiss,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                    colors =
                        ButtonDefaults.outlinedButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.45f),
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        ),
                    modifier =
                        Modifier
                            .weight(1f)
                            .height(50.dp),
                ) {
                    RememberMaterialRoundedSymbol(name = silenceIcon, size = 18.dp)
                    Spacer(Modifier.width(6.dp))
                    RememberActionLabel(text = silenceLabel)
                }
            }
        }
    }
}

@Composable
private fun CriticalAlarmMultiNoteCard(
    display: CriticalAlarmNoteDisplay,
    dueTimeText: String?,
    onOpen: () -> Unit,
    onSnooze: () -> Unit,
    onMarkDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val liquidGlass = LocalLiquidGlass.current
    val isDark = LocalIsDark.current
    val showNoteContent = LocalShowNoteContentOnCards.current
    val cardColor =
        when {
            liquidGlass && isDark -> Color.White.copy(alpha = 0.07f)
            liquidGlass -> Color.White.copy(alpha = 0.55f)
            else -> MaterialTheme.colorScheme.surfaceContainerHigh
        }
    val cardBorder =
        BorderStroke(
            width = 1.dp,
            color =
                if (isDark) {
                    Color.White.copy(alpha = 0.08f)
                } else {
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                },
        )

    RememberSurface(
        onClick = onOpen,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = cardColor,
        border = cardBorder,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CriticalAlarmNoteBadge(
                    display = display,
                    size = 34.dp,
                    iconSize = 17.dp,
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = display.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (dueTimeText != null) {
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = dueTimeText,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                            )
                        }
                    }
                    if (display.isRedacted) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            RememberMaterialRoundedSymbol(
                                name = "lock",
                                size = 13.dp,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = stringResource(R.string.critical_alarm_content_hidden),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    } else if (showNoteContent && display.previewLines.isNotEmpty()) {
                        Text(
                            text =
                                display.previewLines.joinToString("\n") { line ->
                                    if (display.isChecklist) "$NOTIFICATION_CHECKBOX_UNCHECKED $line" else line
                                },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                RememberFilledTonalButton(
                    onClick = onSnooze,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier =
                        Modifier
                            .weight(1f)
                            .height(40.dp),
                ) {
                    RememberMaterialRoundedSymbol(name = "snooze", size = 16.dp)
                    Spacer(Modifier.width(6.dp))
                    RememberActionLabel(
                        text = stringResource(R.string.action_type_snooze),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
                RememberButton(
                    onClick = onMarkDone,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier =
                        Modifier
                            .weight(1f)
                            .height(40.dp),
                ) {
                    RememberMaterialRoundedSymbol(name = "check", size = 16.dp)
                    Spacer(Modifier.width(6.dp))
                    RememberActionLabel(
                        text = stringResource(R.string.critical_alarm_done_short),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CriticalAlarmNoteBadge(
    display: CriticalAlarmNoteDisplay,
    size: Dp,
    iconSize: Dp,
) {
    val badgeShape = MaterialShapes.Cookie9Sided.toShape()
    val resolvedIcon =
        remember(display.iconKey, display.noteKind, display.isRedacted) {
            if (display.isRedacted) null else resolveNoteIcon(display.iconKey, display.noteKind)
        }
    Surface(
        shape = badgeShape,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.size(size),
    ) {
        Box(contentAlignment = Alignment.Center) {
            when (resolvedIcon) {
                null -> RememberMaterialRoundedSymbol(name = "lock", size = iconSize)
                is NoteIcon.Emoji ->
                    Text(
                        text = resolvedIcon.text,
                        fontSize = (iconSize.value * 0.95f).sp,
                        textAlign = TextAlign.Center,
                    )
                is NoteIcon.Symbol ->
                    RememberMaterialRoundedSymbol(
                        name = resolvedIcon.name,
                        size = iconSize,
                        filled = resolvedIcon.filled,
                    )
                is NoteIcon.Drawable ->
                    Icon(
                        painter = painterResource(resolvedIcon.resId),
                        contentDescription = null,
                        modifier = Modifier.size(iconSize),
                    )
                NoteIcon.NotePlaceholder ->
                    RememberMaterialRoundedSymbol(name = DEFAULT_NOTE_HEADER_SYMBOL, size = iconSize)
                NoteIcon.ListPlaceholder ->
                    RememberMaterialRoundedSymbol(name = DEFAULT_LIST_HEADER_SYMBOL, size = iconSize)
            }
        }
    }
}
