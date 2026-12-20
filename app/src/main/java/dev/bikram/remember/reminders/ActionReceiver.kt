package dev.bikram.remember.reminders

import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.core.net.toUri
import dagger.hilt.android.AndroidEntryPoint
import dev.bikram.remember.R
import dev.bikram.remember.data.ActionType
import dev.bikram.remember.data.NoteAction
import dev.bikram.remember.data.NoteRepository
import dev.bikram.remember.data.ReminderPrefs
import dev.bikram.remember.di.ApplicationScope
import dev.bikram.remember.diagnostics.DiagnosticLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject

@AndroidEntryPoint
class ActionReceiver : BroadcastReceiver() {
    @Inject lateinit var repository: NoteRepository

    @Inject lateinit var reminderPrefs: ReminderPrefs

    @ApplicationScope @Inject
    lateinit var applicationScope: CoroutineScope

    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (intent.action == ACTION_TOGGLE_CHECKLIST_ITEM) {
            handleChecklistToggle(context, intent)
            return
        }

        val noteId = intent.getLongExtra(EXTRA_NOTE_ID, -1L)
        val index = intent.getIntExtra(EXTRA_ACTION_INDEX, -1)
        if (noteId <= 0L || index < 0) {
            return
        }
        val pendingResult = goAsync()
        applicationScope.launch {
            try {
                val noteWithItems = repository.get(noteId)
                if (noteWithItems == null) return@launch
                val note = noteWithItems.note
                val action =
                    if (index == 1) {
                        NoteAction(ActionType.SNOOZE, context.getString(R.string.action_type_snooze), "")
                    } else if (index == 2) {
                        NoteAction(ActionType.MARK_AS_DONE, context.getString(R.string.action_type_mark_as_done), "")
                    } else {
                        note.actions.firstOrNull() ?: return@launch
                    }

                try {
                    fire(context, repository, noteWithItems, action)
                } catch (t: Throwable) {
                    DiagnosticLog.record(context, "Notification action failed: ${action.type}", t)
                    val message = t.message.orEmpty().ifBlank { context.getString(R.string.common_empty) }
                    Toast
                        .makeText(
                            context,
                            context.getString(R.string.action_receiver_run_error, message),
                            Toast.LENGTH_SHORT,
                        ).show()
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    private suspend fun fire(
        context: Context,
        repository: NoteRepository,
        noteWithItems: dev.bikram.remember.data.NoteWithItems,
        action: dev.bikram.remember.data.NoteAction,
    ): Boolean {
        val noteId = noteWithItems.note.id
        if (action.type == ActionType.COPY_TO_CLIPBOARD) {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clipLabel = action.title.ifBlank { context.getString(R.string.toast_copied) }
            cm.setPrimaryClip(ClipData.newPlainText(clipLabel, getNoteContent(noteWithItems)))
            Toast.makeText(context, context.getString(R.string.toast_copied), Toast.LENGTH_SHORT).show()
            return true
        }
        if (action.type == ActionType.MARK_AS_DONE) {
            return repository.clearReminderFromNotificationAction(noteId)
        }
        if (action.type == ActionType.SNOOZE) {
            val snoozeIntent =
                Intent(context, SnoozeActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    putExtra(SnoozeActivity.EXTRA_NOTE_ID, noteId)
                }
            context.startActivity(snoozeIntent)
            return true
        }

        val intent: Intent =
            when (action.type) {
                ActionType.CALL_NUMBER -> callIntent(action.details)
                ActionType.SEND_MESSAGE -> Intent(Intent.ACTION_SENDTO, "smsto:${action.details}".toUri())
                ActionType.SEND_EMAIL -> Intent(Intent.ACTION_SENDTO, "mailto:${action.details}".toUri())
                ActionType.GET_DIRECTIONS -> Intent(Intent.ACTION_VIEW, "geo:0,0?q=${Uri.encode(action.details)}".toUri())
                ActionType.OPEN_LINK -> Intent(Intent.ACTION_VIEW, normalizeUrl(action.details).toUri())
                ActionType.OPEN_APP -> context.packageManager.getLaunchIntentForPackage(action.details) ?: return false
                ActionType.OPEN_SHORTCUT ->
                    runCatching { Intent.parseUri(action.details, Intent.URI_INTENT_SCHEME) }
                        .getOrNull() ?: return false
                ActionType.SHARE_CONTENT ->
                    Intent.createChooser(
                        Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, getNoteContent(noteWithItems))
                        },
                        action.title.ifBlank { context.getString(R.string.share_chooser_generic) },
                    )
                ActionType.COPY_TO_CLIPBOARD, ActionType.MARK_AS_DONE, ActionType.SNOOZE -> return false
            }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return true
    }

    private fun getNoteContent(noteWithItems: dev.bikram.remember.data.NoteWithItems): String {
        val note = noteWithItems.note
        return if (note.kind == dev.bikram.remember.data.NoteKind.NOTE) {
            note.body
        } else {
            noteWithItems.items.sortedBy { it.sortOrder }.joinToString("\n") {
                if (it.checked) "[x] ${it.text}" else "[ ] ${it.text}"
            }
        }
    }

    private fun callIntent(
        number: String,
    ): Intent = Intent(Intent.ACTION_DIAL, "tel:$number".toUri())

    private fun normalizeUrl(s: String): String = if (s.startsWith("http://") || s.startsWith("https://")) s else "https://$s"

    private fun handleChecklistToggle(
        context: Context,
        intent: Intent,
    ) {
        val noteId = intent.getLongExtra(EXTRA_NOTE_ID, -1L)
        val itemId = intent.getLongExtra(EXTRA_CHECKLIST_ITEM_ID, -1L)
        if (noteId <= 0L || itemId <= 0L) return

        val pendingResult = goAsync()
        applicationScope.launch {
            try {
                val before = repository.get(noteId) ?: return@launch
                val beforeCheckedIds =
                    before.items
                        .filter { item -> item.checked }
                        .map { item -> item.id }
                        .toSet()

                val toggled = repository.toggleChecklistItemById(noteId, itemId)
                val updated = repository.get(noteId) ?: return@launch
                if (updated.note.trashed) return@launch

                val prefs = reminderPrefs.snapshot()
                val newlyCheckedIds =
                    if (toggled) {
                        updated.items
                            .filter { item -> item.checked && item.id !in beforeCheckedIds }
                            .map { item -> item.id }
                    } else {
                        emptyList()
                    }

                if (newlyCheckedIds.isEmpty()) {
                    ReminderReceiver.showNotification(
                        context = context,
                        note = updated.note,
                        items = updated.items,
                        keepUntilDone = prefs.keepReminderNotificationsUntilDone,
                        onlyAlertOnce = true,
                        silent = true,
                    )
                    return@launch
                }

                val pendingSet = pendingCheckedIdsByNote.computeIfAbsent(noteId) { ConcurrentHashMap.newKeySet() }
                pendingSet.addAll(newlyCheckedIds)
                val generation =
                    toggleGenerationByNote
                        .computeIfAbsent(noteId) { AtomicLong(0L) }
                        .incrementAndGet()

                // Stage 1: briefly show the checked state (checked box + strikethrough) in place
                // so the item doesn't abruptly vanish on tap.
                ReminderReceiver.showNotification(
                    context = context,
                    note = updated.note,
                    items = updated.items,
                    keepUntilDone = prefs.keepReminderNotificationsUntilDone,
                    onlyAlertOnce = true,
                    silent = true,
                    recentlyCheckedItemIds = pendingSet.toSet(),
                )

                delay(CHECKLIST_SETTLE_DELAY_MS)
                if (toggleGenerationByNote[noteId]?.get() != generation) return@launch

                pendingCheckedIdsByNote.remove(noteId)
                val settled = repository.get(noteId) ?: return@launch
                if (!settled.note.trashed) {
                    ReminderReceiver.showNotification(
                        context = context,
                        note = settled.note,
                        items = settled.items,
                        keepUntilDone = reminderPrefs.snapshot().keepReminderNotificationsUntilDone,
                        onlyAlertOnce = true,
                        silent = true,
                    )
                }
            } catch (throwable: Throwable) {
                DiagnosticLog.record(context, "Checklist notification toggle failed for noteId=$noteId itemId=$itemId", throwable)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_FIRE = "dev.bikram.remember.reminders.ACTION_FIRE"
        const val ACTION_TOGGLE_CHECKLIST_ITEM = "dev.bikram.remember.reminders.ACTION_TOGGLE_CHECKLIST_ITEM"
        const val EXTRA_NOTE_ID = "note_id"
        const val EXTRA_ACTION_INDEX = "action_index"
        const val EXTRA_CHECKLIST_ITEM_ID = "checklist_item_id"

        private const val CHECKLIST_SETTLE_DELAY_MS = 550L
        private val pendingCheckedIdsByNote = ConcurrentHashMap<Long, MutableSet<Long>>()
        private val toggleGenerationByNote = ConcurrentHashMap<Long, AtomicLong>()
    }
}
