package dev.bikram.remember.reminders

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Bundle
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StrikethroughSpan
import android.view.View
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.IconCompat
import androidx.core.net.toUri
import dagger.hilt.android.AndroidEntryPoint
import dev.bikram.remember.BuildConfig
import dev.bikram.remember.MainActivity
import dev.bikram.remember.R
import dev.bikram.remember.data.ActionType
import dev.bikram.remember.data.ChecklistItemEntity
import dev.bikram.remember.data.Importance
import dev.bikram.remember.data.NoteAction
import dev.bikram.remember.data.NoteEntity
import dev.bikram.remember.data.NoteKind
import dev.bikram.remember.data.NoteRepository
import dev.bikram.remember.data.ReminderPrefs
import dev.bikram.remember.data.Visibility
import dev.bikram.remember.data.alertsAsAlarm
import dev.bikram.remember.data.getActiveReminders
import dev.bikram.remember.data.labelRes
import dev.bikram.remember.data.toNoteActionIconBitmap
import dev.bikram.remember.di.ApplicationScope
import dev.bikram.remember.diagnostics.DiagnosticLog
import dev.bikram.remember.notifications.canPostNotifications
import dev.bikram.remember.notifications.canUseFullScreenIntent
import dev.bikram.remember.notifications.postNotificationIfAllowed
import dev.bikram.remember.ui.common.HeroFraming
import dev.bikram.remember.ui.edit.iconEmojiPayload
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.ByteArrayOutputStream
import javax.inject.Inject
import kotlin.math.max
import kotlin.math.roundToInt

@AndroidEntryPoint
class ReminderReceiver : BroadcastReceiver() {
    @Inject lateinit var noteRepository: NoteRepository

    @Inject lateinit var reminderPrefs: ReminderPrefs

    @Inject lateinit var reminderScheduler: ReminderScheduler

    @ApplicationScope @Inject
    lateinit var applicationScope: CoroutineScope

    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val noteId = intent.getLongExtra(ReminderScheduler.EXTRA_NOTE_ID, -1L)
        if (noteId <= 0L) return
        val reminderIndex = intent.getIntExtra(ReminderScheduler.EXTRA_REMINDER_INDEX, 0)
        val scheduledAt = intent.getLongExtra(ReminderScheduler.EXTRA_SCHEDULED_AT, -1L).takeIf { it > 0L }

        val pendingResult = goAsync()

        applicationScope.launch {
            try {
                val noteWithItems = noteRepository.get(noteId)
                if (noteWithItems == null) {
                    DiagnosticLog.record(context, "Reminder alarm skipped: noteId=$noteId not found")
                    return@launch
                }
                val note = noteWithItems.note
                val now = System.currentTimeMillis()
                val reminder = note.getActiveReminders().getOrNull(reminderIndex)
                when (evaluateReminderDelivery(note, reminderIndex, now, scheduledAt)) {
                    ReminderDeliveryDecision.SKIP -> {
                        val deltaMillis = reminder?.let { it.reminderAt - now }
                        DiagnosticLog.record(
                            context,
                            "Reminder alarm skipped for noteId=$noteId reminderIndex=$reminderIndex " +
                                "deltaMs=$deltaMillis scheduledAt=$scheduledAt currentAt=${reminder?.reminderAt}",
                        )
                        return@launch
                    }
                    ReminderDeliveryDecision.RESCHEDULE -> {
                        if (reminder != null) {
                            reminderScheduler.schedule(note.id, reminderIndex, reminder.reminderAt, note.importance)
                            DiagnosticLog.record(
                                context,
                                "Reminder alarm arrived early for noteId=$noteId reminderIndex=$reminderIndex " +
                                    "deltaMs=${reminder.reminderAt - now}; rescheduled",
                            )
                        }
                        return@launch
                    }
                    ReminderDeliveryDecision.DELIVER -> Unit
                }

                val prefs = reminderPrefs.snapshot()
                if (note.importance == Importance.CRITICAL) {
                    staggerSimultaneousCriticalDelivery()
                }
                showNotification(
                    context = context,
                    note = note,
                    items = noteWithItems.items,
                    reminderIndex = reminderIndex,
                    keepUntilDone = prefs.keepReminderNotificationsUntilDone,
                    ringCritical = prefs.criticalRingDuration.ringsLikeAlarm,
                    triggerFullScreen = prefs.criticalFullScreenAlarmEnabled,
                )
                val effectiveNow = reminder?.let { maxOf(now, it.reminderAt) } ?: now
                if (needsCriticalRepeat(note, effectiveNow)) {
                    reminderScheduler.ensureCriticalRepeat(now)
                    prefs.criticalRingDuration.ringMillis?.let { ringMillis ->
                        reminderScheduler.scheduleCriticalRingStop(now + ringMillis)
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private const val NOTIFICATION_HERO_WIDTH_PX = 1280
        private const val NOTIFICATION_HERO_HEIGHT_PX = 720
        private const val NOTIFICATION_HERO_CORNER_RADIUS_PX = 36f
        private const val NOTIFICATION_MARKDOWN_INDENT_DP = 20f
        private const val MAX_INTERACTIVE_CHECKLIST_ROWS = 6

        private val checklistRowIds =
            intArrayOf(
                R.id.notification_checklist_row_0,
                R.id.notification_checklist_row_1,
                R.id.notification_checklist_row_2,
                R.id.notification_checklist_row_3,
                R.id.notification_checklist_row_4,
                R.id.notification_checklist_row_5,
            )
        private val checklistIndentIds =
            intArrayOf(
                R.id.notification_checklist_indent_0,
                R.id.notification_checklist_indent_1,
                R.id.notification_checklist_indent_2,
                R.id.notification_checklist_indent_3,
                R.id.notification_checklist_indent_4,
                R.id.notification_checklist_indent_5,
            )
        private val checklistCheckboxIds =
            intArrayOf(
                R.id.notification_checklist_checkbox_0,
                R.id.notification_checklist_checkbox_1,
                R.id.notification_checklist_checkbox_2,
                R.id.notification_checklist_checkbox_3,
                R.id.notification_checklist_checkbox_4,
                R.id.notification_checklist_checkbox_5,
            )
        private val checklistTextIds =
            intArrayOf(
                R.id.notification_checklist_text_0,
                R.id.notification_checklist_text_1,
                R.id.notification_checklist_text_2,
                R.id.notification_checklist_text_3,
                R.id.notification_checklist_text_4,
                R.id.notification_checklist_text_5,
            )

        /**
         * Posts or refreshes [note]'s reminder notification.
         *
         * [ringCritical] marks the reminder's own fire and the Critical repeat ticks, unless the
         * Critical alert style is a single chime. For a Critical note those posts ring
         * continuously until the ring-stop timer, Done, Snooze, or the user opening the
         * notification shade ends it. Every other alerting Critical post (edit, restore after
         * dismissal, posting from the editor, or any alert when set not to ring) sounds once
         * like High; see [channelImportance].
         *
         * [keepUntilDone] is the caller's choice of whether a swipe-dismiss brings the notification
         * back. A note the user pinned from the editor (long-press Notify) always comes back,
         * whichever path re-posts it (a reminder firing, a reschedule, an edit refresh), until
         * the pin is cleared by tapping Notify or the notification being cancelled.
         */
        fun showNotification(
            context: Context,
            note: NoteEntity,
            items: List<ChecklistItemEntity> = emptyList(),
            reminderIndex: Int = 0,
            keepUntilDone: Boolean = false,
            onlyAlertOnce: Boolean = false,
            silent: Boolean = false,
            ringCritical: Boolean = false,
            triggerFullScreen: Boolean = false,
            recentlyCheckedItemIds: Set<Long> = emptySet(),
        ) {
            if (note.trashed) return

            if (!canPostNotifications(context)) {
                DiagnosticLog.record(context, "Reminder notification skipped for noteId=${note.id}: notifications are not allowed")
                return
            }

            val channelId =
                when (channelImportance(note.importance, ringCritical, silent)) {
                    Importance.LOW -> ReminderScheduler.CHANNEL_ID_LOW
                    Importance.HIGH -> ReminderScheduler.CHANNEL_ID_HIGH
                    Importance.CRITICAL -> ReminderScheduler.CHANNEL_ID_CRITICAL
                    Importance.DEFAULT -> ReminderScheduler.CHANNEL_ID_DEFAULT
                }

            val restoreOnDismiss = keepUntilDone || ManualPinnedNotificationStore.isPinned(context, note.id)
            val checklistRows =
                if (note.kind == NoteKind.LIST && note.visibility == Visibility.DEFAULT) {
                    extractNotificationChecklistRows(items, recentlyCheckedItemIds)
                } else {
                    emptyList()
                }
            val richNoteBody =
                if (note.kind == NoteKind.NOTE && note.visibility == Visibility.DEFAULT) {
                    formatNotificationRichText(note.body)
                } else {
                    null
                }
            val titleText = notificationTitle(context, note)
            val collapsedSummary = collapsedSummary(context, note, checklistRows, richNoteBody)
            val builder =
                NotificationCompat
                    .Builder(context, channelId)
                    .setSmallIcon(R.drawable.ic_stat_remember)
                    .setContentTitle(titleText)
                    .setPriority(priorityFor(note.importance))
                    .setCategory(notificationCategory(note.importance))
                    .setVisibility(notificationVisibility(note))
                    .setSilent(silent)
                    .setContentIntent(openNotePendingIntent(context, note.id))
                    .setDeleteIntent(dismissPendingIntent(context, note.id, reminderIndex).takeIf { restoreOnDismiss })
                    .setOngoing(false)
                    .setAutoCancel(false)
                    .setOnlyAlertOnce(onlyAlertOnce)
                    .addExtras(Bundle().apply { putLong(NOTIFICATION_EXTRA_NOTE_ID, note.id) })

            if (collapsedSummary.isNotBlank()) {
                builder.setContentText(collapsedSummary)
            }

            val showInteractiveChecklist =
                note.kind == NoteKind.LIST &&
                    note.visibility == Visibility.DEFAULT &&
                    !note.locked &&
                    checklistRows.isNotEmpty()

            if (showInteractiveChecklist) {
                val expandedChecklistViews =
                    buildInteractiveChecklistRemoteViews(
                        context = context,
                        noteId = note.id,
                        title = titleText,
                        activeRows = checklistRows,
                        allItems = items,
                    )
                builder
                    .setStyle(NotificationCompat.DecoratedCustomViewStyle())
                    .setCustomBigContentView(expandedChecklistViews)
            } else {
                val heroBitmap = if (note.visibility == Visibility.DEFAULT) decodeNotificationHeroBitmap(context, note) else null
                val indentUnitPx = (NOTIFICATION_MARKDOWN_INDENT_DP * context.resources.displayMetrics.density).roundToInt()
                if (heroBitmap != null && note.kind == NoteKind.NOTE && richNoteBody != null && richNoteBody.text.isNotBlank()) {
                    val roundedHeroBitmap = roundBitmapCorners(heroBitmap, NOTIFICATION_HERO_CORNER_RADIUS_PX)
                    val expandedNoteViews =
                        RemoteViews(context.packageName, R.layout.notification_note_hero_expanded).apply {
                            setTextViewText(R.id.notification_note_hero_title, titleText)
                            setImageViewBitmap(R.id.notification_note_hero_image, roundedHeroBitmap)
                            setTextViewText(R.id.notification_note_hero_body, richNoteBody.toSpannable(indentUnitPx))
                        }
                    builder
                        .setStyle(NotificationCompat.DecoratedCustomViewStyle())
                        .setCustomBigContentView(expandedNoteViews)
                } else if (heroBitmap != null) {
                    val bigPictureStyle =
                        NotificationCompat
                            .BigPictureStyle()
                            .bigPicture(heroBitmap)
                            .setBigContentTitle(titleText)
                    if (collapsedSummary.isNotBlank()) {
                        bigPictureStyle.setSummaryText(collapsedSummary)
                    }
                    bigPictureStyle.showBigPictureWhenCollapsed(true)
                    builder.setStyle(bigPictureStyle)
                } else if (note.kind == NoteKind.LIST && note.visibility == Visibility.DEFAULT) {
                    val expandedChecklistText =
                        if (checklistRows.isEmpty()) {
                            context.getString(R.string.reminder_notification_all_items_checked)
                        } else {
                            checklistRows.joinToString("\n") { row ->
                                if (row.isNested) {
                                    "$NOTIFICATION_CHILD_CHECKBOX_INDENT${row.text}"
                                } else {
                                    "$NOTIFICATION_CHECKBOX_UNCHECKED ${row.text}"
                                }
                            }
                        }
                    builder.setStyle(
                        NotificationCompat
                            .BigTextStyle()
                            .bigText(expandedChecklistText),
                    )
                } else if (richNoteBody != null && richNoteBody.text.isNotBlank()) {
                    val expandedNoteViews =
                        RemoteViews(context.packageName, R.layout.notification_note_expanded).apply {
                            setTextViewText(R.id.notification_note_title, titleText)
                            setTextViewText(R.id.notification_note_body, richNoteBody.toSpannable(indentUnitPx))
                        }
                    builder
                        .setStyle(NotificationCompat.DecoratedCustomViewStyle())
                        .setCustomBigContentView(expandedNoteViews)
                }
            }

            if (note.importance.alertsAsAlarm) {
                // Heads-up + on-lockscreen popup. setDefaults provides the sound /
                // vibration / lights pattern when the per-channel sound has been
                // overridden by the user; the channel itself still drives behavior on
                // API 26+, but DEFAULT_ALL is a safe belt-and-braces for older devices
                // and lets the OS treat this as a high-attention notification.
                builder
                    .setDefaults(NotificationCompat.DEFAULT_ALL)
                    .setVibrate(longArrayOf(0, 250, 200, 250))
            }

            // Pre-compute the share text so SHARE_CONTENT can be served by a direct
            // PendingIntent.getActivity (with the text baked into Intent.EXTRA_TEXT)
            // instead of going through ActionReceiver, which is subject to BAL.
            val shareText = if (note.visibility != Visibility.SECRET) computeShareText(note, items) else ""

            val customAction = if (note.visibility != Visibility.SECRET) note.actions.firstOrNull() else null
            if (customAction != null) {
                builder.addAction(actionButton(context, note.id, 0, customAction, shareText))
            }

            val attachedFullScreen = attachFullScreenIntentIfEnabled(context, builder, note, triggerFullScreen, silent, onlyAlertOnce)
            val snoozeAction = NoteAction(ActionType.SNOOZE, context.getString(R.string.action_type_snooze), "")
            val markDoneLabel = context.getString(if (attachedFullScreen) R.string.critical_alarm_done_short else R.string.action_type_mark_as_done)
            val markDoneAction = NoteAction(ActionType.MARK_AS_DONE, markDoneLabel, "")

            builder.addAction(actionButton(context, note.id, 1, snoozeAction, shareText))
            builder.addAction(actionButton(context, note.id, 2, markDoneAction, shareText))

            val notificationId = ReminderScheduler.pendingRequestCodeForNote(note.id)
            val notification = builder.build()
            if (ringsContinuously(note.importance, ringCritical, silent, onlyAlertOnce)) {
                notification.flags = notification.flags or Notification.FLAG_INSISTENT
            } else {
                stopRinging(context, notificationId)
            }
            ReminderScheduler.cancelReminderSlotNotifications(context, note.id)
            postNotificationIfAllowed(
                context = context,
                notificationId = notificationId,
                notification = notification,
                source = "Reminder noteId=${note.id} reminderIndex=$reminderIndex",
            )
        }

        /**
         * Ends a looping Critical ring before [notificationId] is re-posted. Android keeps an
         * insistent sound playing through in-place updates, even silent ones; only cancelling
         * the notification stops it. Programmatic cancels do not fire the delete intent, so
         * Restore notifications does not treat this as a dismissal.
         */
        private fun stopRinging(
            context: Context,
            notificationId: Int,
        ) {
            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val ringing =
                runCatching {
                    notificationManager.activeNotifications.any { active ->
                        active.id == notificationId && active.notification.flags and Notification.FLAG_INSISTENT != 0
                    }
                }.getOrDefault(false)
            if (ringing) notificationManager.cancel(notificationId)
        }

        /** Note row id carried in every reminder notification's extras. */
        const val NOTIFICATION_EXTRA_NOTE_ID = "dev.bikram.remember.reminders.NOTE_ID"

        private fun decodeNotificationHeroBitmap(
            context: Context,
            note: NoteEntity,
        ): Bitmap? {
            val pictureUri = note.pictureUri?.takeIf { it.isNotBlank() } ?: return null
            val source =
                runCatching {
                    ImageDecoder.createSource(context.contentResolver, pictureUri.toUri())
                }.getOrNull() ?: return null
            val decodedBitmap =
                runCatching {
                    ImageDecoder.decodeBitmap(source) { decoder, imageInfo, _ ->
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                        decoder.setTargetSampleSize(
                            notificationHeroSampleSize(
                                sourceWidthPx = imageInfo.size.width,
                                sourceHeightPx = imageInfo.size.height,
                            ),
                        )
                    }
                }.getOrNull() ?: return null

            val framedBitmap =
                createCroppedBitmap(
                    sourceBitmap = decodedBitmap,
                    targetWidthPx = NOTIFICATION_HERO_WIDTH_PX,
                    targetHeightPx = NOTIFICATION_HERO_HEIGHT_PX,
                    framing = HeroFraming.fromJsonString(note.pictureHeroFraming),
                )
            if (framedBitmap !== decodedBitmap) {
                decodedBitmap.recycle()
            }
            return framedBitmap
        }

        private fun notificationHeroSampleSize(
            sourceWidthPx: Int,
            sourceHeightPx: Int,
        ): Int {
            if (sourceWidthPx <= 0 || sourceHeightPx <= 0) return 1

            var sampleSize = 1
            var nextSampleSize = sampleSize * 2
            while (
                sourceWidthPx / nextSampleSize >= NOTIFICATION_HERO_WIDTH_PX &&
                sourceHeightPx / nextSampleSize >= NOTIFICATION_HERO_HEIGHT_PX
            ) {
                sampleSize = nextSampleSize
                nextSampleSize = sampleSize * 2
            }
            return sampleSize
        }

        private fun createCroppedBitmap(
            sourceBitmap: Bitmap,
            targetWidthPx: Int,
            targetHeightPx: Int,
            framing: HeroFraming? = null,
        ): Bitmap {
            val sourceWidthPx = sourceBitmap.width.toFloat().coerceAtLeast(1f)
            val sourceHeightPx = sourceBitmap.height.toFloat().coerceAtLeast(1f)
            val clampedFraming = framing?.clamped()
            val coverScale = max(targetWidthPx / sourceWidthPx, targetHeightPx / sourceHeightPx)
            val displayScale = coverScale * (clampedFraming?.zoom ?: 1f).coerceIn(1f, 8f)
            val scaledWidthPx = sourceWidthPx * displayScale
            val scaledHeightPx = sourceHeightPx * displayScale
            val leftUnclamped =
                if (clampedFraming == null) {
                    (targetWidthPx - scaledWidthPx) / 2f
                } else {
                    targetWidthPx / 2f - clampedFraming.focalX * sourceWidthPx * displayScale
                }
            val topUnclamped =
                if (clampedFraming == null) {
                    (targetHeightPx - scaledHeightPx) / 2f
                } else {
                    targetHeightPx / 2f - clampedFraming.focalY * sourceHeightPx * displayScale
                }
            val destinationLeftPx = leftUnclamped.coerceIn(targetWidthPx - scaledWidthPx, 0f)
            val destinationTopPx = topUnclamped.coerceIn(targetHeightPx - scaledHeightPx, 0f)
            val destinationRect =
                Rect(
                    destinationLeftPx.roundToInt(),
                    destinationTopPx.roundToInt(),
                    (destinationLeftPx + scaledWidthPx).roundToInt(),
                    (destinationTopPx + scaledHeightPx).roundToInt(),
                )
            val outputBitmap = createBitmap(targetWidthPx, targetHeightPx)
            Canvas(outputBitmap).drawBitmap(sourceBitmap, null, destinationRect, null)
            return outputBitmap
        }

        private fun notificationTitle(
            context: Context,
            note: NoteEntity,
        ): String {
            if (note.visibility == Visibility.SECRET) return context.getString(R.string.reminder_notification_hidden_title)

            val title = note.title.ifBlank { context.getString(R.string.options_reminder) }
            val emoji = iconEmojiPayload(note.iconKey) ?: return title
            return "$emoji $title"
        }

        private fun roundBitmapCorners(
            sourceBitmap: Bitmap,
            cornerRadiusPx: Float,
        ): Bitmap {
            val outputBitmap = createBitmap(sourceBitmap.width, sourceBitmap.height)
            val paint =
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = BitmapShader(sourceBitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                }
            val bounds = RectF(0f, 0f, sourceBitmap.width.toFloat(), sourceBitmap.height.toFloat())
            Canvas(outputBitmap).drawRoundRect(bounds, cornerRadiusPx, cornerRadiusPx, paint)
            return outputBitmap
        }

        private fun collapsedSummary(
            context: Context,
            note: NoteEntity,
            checklistRows: List<NotificationChecklistRow>,
            richNoteBody: NotificationRichText?,
        ): String {
            when (note.visibility) {
                Visibility.SECRET,
                Visibility.PRIVATE,
                -> return context.getString(R.string.reminder_notification_hidden_body)
                Visibility.DEFAULT -> Unit
            }

            if (note.kind == NoteKind.LIST) {
                val firstUnchecked = checklistRows.firstOrNull { row -> !row.isChecked }
                if (firstUnchecked == null) {
                    return context.getString(R.string.reminder_notification_all_items_checked)
                }
                return "$NOTIFICATION_CHECKBOX_UNCHECKED ${firstUnchecked.text}".take(120)
            }

            val renderedBody = richNoteBody?.text.orEmpty()
            if (renderedBody.isBlank()) return ""
            return renderedBody
                .lineSequence()
                .firstOrNull { line -> line.isNotBlank() }
                ?.take(120)
                .orEmpty()
        }

        private fun buildInteractiveChecklistRemoteViews(
            context: Context,
            noteId: Long,
            title: String,
            activeRows: List<NotificationChecklistRow>,
            allItems: List<ChecklistItemEntity>,
        ): RemoteViews {
            val remoteViews = RemoteViews(context.packageName, R.layout.notification_checklist_expanded)
            remoteViews.setTextViewText(R.id.notification_checklist_title, title)
            val visibleRows = activeRows.take(MAX_INTERACTIVE_CHECKLIST_ROWS)
            val checkedTextColor = ContextCompat.getColor(context, R.color.notification_checklist_checked_text)

            for (rowIndex in 0 until MAX_INTERACTIVE_CHECKLIST_ROWS) {
                val rowId = checklistRowIds[rowIndex]
                val checkboxId = checklistCheckboxIds[rowIndex]
                val row = visibleRows.getOrNull(rowIndex)
                if (row == null) {
                    remoteViews.setViewVisibility(rowId, View.GONE)
                    continue
                }
                remoteViews.setViewVisibility(rowId, View.VISIBLE)
                remoteViews.setViewVisibility(
                    checklistIndentIds[rowIndex],
                    if (row.isNested) View.VISIBLE else View.GONE,
                )
                if (row.isChecked) {
                    remoteViews.setImageViewResource(checkboxId, R.drawable.ic_widget_checkbox_checked)
                    val checkedLabel =
                        SpannableString(row.text).apply {
                            setSpan(StrikethroughSpan(), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                            setSpan(ForegroundColorSpan(checkedTextColor), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        }
                    remoteViews.setTextViewText(checklistTextIds[rowIndex], checkedLabel)
                } else {
                    remoteViews.setImageViewResource(checkboxId, R.drawable.ic_widget_checkbox_unchecked)
                    remoteViews.setTextViewText(checklistTextIds[rowIndex], row.text)
                    remoteViews.setOnClickPendingIntent(
                        checkboxId,
                        toggleChecklistItemPendingIntent(context, noteId, row.itemId, rowIndex),
                    )
                }
            }

            val hiddenUncheckedCount = activeRows.drop(MAX_INTERACTIVE_CHECKLIST_ROWS).count { row -> !row.isChecked }
            val checkedCount = allItems.count { item -> item.checked && item.text.isNotBlank() }
            val uncheckedCount = allItems.count { item -> !item.checked && item.text.isNotBlank() }
            val totalCount = checkedCount + uncheckedCount
            val footerText =
                when {
                    hiddenUncheckedCount > 0 && checkedCount > 0 ->
                        context.getString(
                            R.string.reminder_notification_checklist_more_and_progress,
                            hiddenUncheckedCount,
                            checkedCount,
                            totalCount,
                        )
                    hiddenUncheckedCount > 0 ->
                        context.getString(R.string.reminder_notification_checklist_more_items, hiddenUncheckedCount)
                    checkedCount > 0 ->
                        context.getString(R.string.reminder_notification_checklist_progress, checkedCount, totalCount)
                    else -> null
                }

            if (footerText != null) {
                remoteViews.setViewVisibility(R.id.notification_checklist_footer, View.VISIBLE)
                remoteViews.setTextViewText(R.id.notification_checklist_footer, footerText)
            } else {
                remoteViews.setViewVisibility(R.id.notification_checklist_footer, View.GONE)
            }

            return remoteViews
        }

        private fun toggleChecklistItemPendingIntent(
            context: Context,
            noteId: Long,
            itemId: Long,
            rowIndex: Int,
        ): PendingIntent {
            val toggleIntent =
                Intent(context, ActionReceiver::class.java).apply {
                    action = ActionReceiver.ACTION_TOGGLE_CHECKLIST_ITEM
                    putExtra(ActionReceiver.EXTRA_NOTE_ID, noteId)
                    putExtra(ActionReceiver.EXTRA_CHECKLIST_ITEM_ID, itemId)
                }
            return PendingIntent.getBroadcast(
                context,
                ReminderScheduler.pendingRequestCodeForChecklistToggle(noteId, rowIndex),
                toggleIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        /**
         * Build the text payload for a SHARE_CONTENT action so it can be baked into the
         * notification action's [PendingIntent.getActivity] up front. Mirrors the
         * (formerly receiver-side) [ActionReceiver] logic so checklist items still get
         * the [x] / [ ] prefix.
         */
        private fun computeShareText(
            note: NoteEntity,
            items: List<ChecklistItemEntity>,
        ): String =
            if (note.kind == NoteKind.NOTE) {
                note.body
            } else {
                items.sortedBy { it.sortOrder }.joinToString("\n") { item ->
                    if (item.checked) "[x] ${item.text}" else "[ ] ${item.text}"
                }
            }

        private fun notificationVisibility(note: NoteEntity): Int =
            when (note.visibility) {
                Visibility.DEFAULT -> NotificationCompat.VISIBILITY_PUBLIC
                Visibility.PRIVATE -> NotificationCompat.VISIBILITY_PRIVATE
                Visibility.SECRET -> NotificationCompat.VISIBILITY_SECRET
            }

        private fun priorityFor(importance: Importance): Int =
            when (importance) {
                Importance.LOW -> NotificationCompat.PRIORITY_LOW
                Importance.DEFAULT -> NotificationCompat.PRIORITY_DEFAULT
                Importance.HIGH -> NotificationCompat.PRIORITY_HIGH
                Importance.CRITICAL -> NotificationCompat.PRIORITY_MAX
            }

        // Do Not Disturb lets alarms through by default, but only honours a channel's own
        // bypass request when the user grants it. Filing Critical as an alarm is what lets it
        // wake the user overnight - the reason to pick Critical over High.
        private fun notificationCategory(importance: Importance): String =
            if (importance == Importance.CRITICAL) {
                NotificationCompat.CATEGORY_ALARM
            } else {
                NotificationCompat.CATEGORY_REMINDER
            }

        private fun attachFullScreenIntentIfEnabled(
            context: Context,
            builder: NotificationCompat.Builder,
            note: NoteEntity,
            triggerFullScreen: Boolean,
            silent: Boolean,
            onlyAlertOnce: Boolean,
        ): Boolean {
            val qualifies =
                shouldUseFullScreenIntent(
                    importance = note.importance,
                    fullScreenFeatureEnabled = BuildConfig.FULL_SCREEN_CRITICAL_ALARM_ENABLED,
                    fullScreenPrefEnabled = triggerFullScreen,
                    canUseFullScreenIntent = canUseFullScreenIntent(context),
                    triggerFullScreen = triggerFullScreen,
                    silent = silent,
                    onlyAlertOnce = onlyAlertOnce,
                )
            if (!qualifies) return false
            CriticalAlarmCoordinator.notifyAlertFired(note.id)
            if (!CriticalAlarmCoordinator.tryClaimFullScreenIntent(System.currentTimeMillis())) {
                return false
            }
            builder.setFullScreenIntent(fullScreenAlarmPendingIntent(context, note.id), true)
            return true
        }

        private fun fullScreenAlarmPendingIntent(
            context: Context,
            noteId: Long,
        ): PendingIntent =
            PendingIntent.getActivity(
                context,
                ReminderScheduler.pendingRequestCodeForNote(noteId) xor CriticalAlarmActivity.FULL_SCREEN_REQUEST_CODE,
                CriticalAlarmActivity.createIntent(context, noteId),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

        private fun openNotePendingIntent(
            context: Context,
            noteId: Long,
        ): PendingIntent {
            val open =
                Intent(context, MainActivity::class.java).apply {
                    action = Intent.ACTION_VIEW
                    data = "remember://notification/open/$noteId".toUri()
                    // Deliberately no FLAG_ACTIVITY_CLEAR_TASK. It finishes the running MainActivity
                    // and starts a second one, and the outgoing instance is destroyed only after the
                    // new one has resumed - long enough for its still-live collector to consume the
                    // app-scoped launch action, so the fresh instance found nothing pending and sat
                    // on the Notes tab. SINGLE_TOP/CLEAR_TOP hand the intent to the live activity via
                    // onNewIntent instead, and the editor is opened on a back stack of its own making
                    // (see openEditRouteFor), so nothing here needs the task cleared.
                    addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP or
                            Intent.FLAG_ACTIVITY_CLEAR_TOP,
                    )
                    putExtra(MainActivity.EXTRA_OPEN_NOTE_ID, noteId)
                    putExtra(MainActivity.EXTRA_OPEN_NOTE_EXTERNAL_LAUNCH, true)
                }
            return PendingIntent.getActivity(
                context,
                ReminderScheduler.pendingRequestCodeForNote(noteId),
                open,
                // CANCEL_CURRENT rather than UPDATE_CURRENT: PendingIntent matching ignores intent
                // flags, and UPDATE_CURRENT replaces only the extras of the record it matches, so a
                // record left over from an older build would keep serving that build's launch flags.
                PendingIntent.FLAG_CANCEL_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        private fun dismissPendingIntent(
            context: Context,
            noteId: Long,
            reminderIndex: Int,
        ): PendingIntent {
            val dismiss =
                Intent(context, ReminderDismissReceiver::class.java).apply {
                    action = ReminderDismissReceiver.ACTION_DISMISSED
                    putExtra(ReminderDismissReceiver.EXTRA_NOTE_ID, noteId)
                }
            return PendingIntent.getBroadcast(
                context,
                ReminderScheduler.pendingRequestCodeForDismiss(noteId, reminderIndex),
                dismiss,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        private fun actionButton(
            context: Context,
            noteId: Long,
            index: Int,
            action: NoteAction,
            shareText: String,
        ): NotificationCompat.Action {
            // Activity-launching actions go through PendingIntent.getActivity directly,
            // not through ActionReceiver. The OS grants notification-driven activity
            // launches reliably; the ActionReceiver -> context.startActivity() path
            // depends on a Background Activity Launch grant that has expired by the
            // time our coroutine resumes from a Room IO suspend, which is exactly why
            // these actions fired intermittently when the app was backgrounded.
            val requestCode = ReminderScheduler.pendingRequestCodeForNoteAction(noteId, index)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            val launchIntent = buildActivityLaunchIntent(context, noteId, action, shareText)
            val pi =
                if (launchIntent != null) {
                    PendingIntent.getActivity(context, requestCode, launchIntent, flags)
                } else {
                    // Non-activity actions (MARK_AS_DONE, COPY_TO_CLIPBOARD) and any
                    // activity action whose data is unusable at notification-creation time
                    // (e.g. OPEN_APP for an uninstalled package) fall back to the receiver,
                    // which can surface a Toast for the failure case.
                    val i =
                        Intent(context, ActionReceiver::class.java).apply {
                            this.action = ActionReceiver.ACTION_FIRE
                            putExtra(ActionReceiver.EXTRA_NOTE_ID, noteId)
                            putExtra(ActionReceiver.EXTRA_ACTION_INDEX, index)
                        }
                    PendingIntent.getBroadcast(context, requestCode, i, flags)
                }
            val actionLabel =
                action.title.trim().ifBlank {
                    if (action.type == ActionType.MARK_AS_DONE) {
                        context.getString(R.string.action_type_mark_as_done)
                    } else {
                        context.getString(action.type.labelRes())
                    }
                }
            return NotificationCompat.Action
                .Builder(
                    actionNotificationIcon(context, action),
                    actionLabel,
                    pi,
                ).build()
        }

        /**
         * Returns a launchable [Intent] for activity-launching action types, or null when
         * the action does not start an activity (or its data could not be resolved).
         * Building the intent here - at notification creation time - lets us hand the
         * notification a [PendingIntent.getActivity] directly, which sidesteps Android's
         * Background Activity Launch (BAL) restrictions that were silently dropping
         * activity launches from [ActionReceiver] on a backgrounded app.
         */
        private fun buildActivityLaunchIntent(
            context: Context,
            noteId: Long,
            action: NoteAction,
            shareText: String,
        ): Intent? {
            val intent: Intent =
                when (action.type) {
                    ActionType.SNOOZE ->
                        Intent(context, SnoozeActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                            putExtra(SnoozeActivity.EXTRA_NOTE_ID, noteId)
                        }
                    ActionType.CALL_NUMBER -> Intent(Intent.ACTION_DIAL, "tel:${action.details}".toUri())
                    ActionType.SEND_MESSAGE -> Intent(Intent.ACTION_SENDTO, "smsto:${action.details}".toUri())
                    ActionType.SEND_EMAIL -> Intent(Intent.ACTION_SENDTO, "mailto:${action.details}".toUri())
                    ActionType.GET_DIRECTIONS -> Intent(Intent.ACTION_VIEW, "geo:0,0?q=${Uri.encode(action.details)}".toUri())
                    ActionType.OPEN_LINK -> Intent(Intent.ACTION_VIEW, normalizeUrl(action.details).toUri())
                    ActionType.OPEN_APP -> {
                        // Resolve at notification time. If the app is uninstalled return null
                        // so the receiver can Toast a useful error instead of silently no-oping.
                        context.packageManager.getLaunchIntentForPackage(action.details) ?: return null
                    }
                    ActionType.OPEN_SHORTCUT -> {
                        runCatching { Intent.parseUri(action.details, Intent.URI_INTENT_SCHEME) }
                            .getOrNull() ?: return null
                    }
                    ActionType.SHARE_CONTENT -> {
                        if (shareText.isBlank()) return null
                        Intent.createChooser(
                            Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, shareText)
                            },
                            action.title.trim().ifBlank { context.getString(R.string.share_chooser_generic) },
                        )
                    }
                    // Non-activity types - handled by ActionReceiver.
                    ActionType.MARK_AS_DONE,
                    ActionType.COPY_TO_CLIPBOARD,
                    -> return null
                }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return intent
        }

        private fun normalizeUrl(s: String): String = if (s.startsWith("http://") || s.startsWith("https://")) s else "https://$s"

        private fun actionNotificationIcon(
            context: Context,
            action: NoteAction,
        ): IconCompat {
            val bitmap =
                when (action.type) {
                    ActionType.OPEN_APP -> appNotificationIconBitmap(context, action.details)
                    ActionType.OPEN_SHORTCUT ->
                        action.iconData.toNoteActionIconBitmap()
                            ?: shortcutNotificationIconBitmap(context, action.details)
                    ActionType.CALL_NUMBER,
                    ActionType.SEND_MESSAGE,
                    -> action.iconData.toNoteActionIconBitmap()
                    else -> null
                }
            return if (bitmap != null) {
                bitmap.toNotificationIconCompatOrNull()
                    ?: IconCompat.createWithResource(context, R.drawable.ic_stat_remember)
            } else {
                IconCompat.createWithResource(context, R.drawable.ic_stat_remember)
            }
        }

        private fun Bitmap.toNotificationIconCompatOrNull(): IconCompat? =
            try {
                ByteArrayOutputStream().use { output ->
                    if (!compress(Bitmap.CompressFormat.PNG, 100, output)) {
                        null
                    } else {
                        val bytes = output.toByteArray()
                        if (bytes.isEmpty()) {
                            null
                        } else {
                            IconCompat.createWithData(bytes, 0, bytes.size)
                        }
                    }
                }
            } catch (_: Throwable) {
                null
            } finally {
                recycle()
            }

        private fun appNotificationIconBitmap(
            context: Context,
            packageName: String,
        ): Bitmap? =
            if (packageName.isBlank()) {
                null
            } else {
                runCatching {
                    context.packageManager
                        .getApplicationIcon(packageName)
                        .toNotificationActionBitmap()
                }.getOrNull()
            }

        private fun shortcutNotificationIconBitmap(
            context: Context,
            intentUri: String,
        ): Bitmap? {
            if (intentUri.isBlank()) return null
            val intent =
                runCatching { Intent.parseUri(intentUri, Intent.URI_INTENT_SCHEME) }
                    .getOrNull() ?: return null
            val packageManager = context.packageManager
            val packageName =
                intent.component?.packageName
                    ?: intent.`package`
                    ?: intent.resolveActivity(packageManager)?.packageName
                    ?: return null
            return appNotificationIconBitmap(context, packageName)
        }

        private fun Drawable.toNotificationActionBitmap(): Bitmap {
            val bitmap = createBitmap(NOTIFICATION_ACTION_ICON_SIZE_PX, NOTIFICATION_ACTION_ICON_SIZE_PX)
            var success = false
            try {
                val canvas = Canvas(bitmap)
                val oldBounds = Rect(bounds)
                try {
                    setBounds(0, 0, canvas.width, canvas.height)
                    draw(canvas)
                } finally {
                    setBounds(oldBounds)
                }
                success = true
                return bitmap
            } finally {
                if (!success) {
                    bitmap.recycle()
                }
            }
        }

        private const val NOTIFICATION_ACTION_ICON_SIZE_PX = 96
        private val criticalDeliveryMutex = Mutex()
        private var lastCriticalDeliveryAtMillis = 0L

        /**
         * Serializes simultaneous Critical alarms that land in the same millisecond so the first
         * notification has time to present its heads-up banner before the second posts.
         */
        private suspend fun staggerSimultaneousCriticalDelivery() {
            criticalDeliveryMutex.withLock {
                val now = System.currentTimeMillis()
                val elapsed = now - lastCriticalDeliveryAtMillis
                if (elapsed in 0L until CRITICAL_NOTIFICATION_BURST_STAGGER_MILLIS) {
                    delay(CRITICAL_NOTIFICATION_BURST_STAGGER_MILLIS - elapsed)
                }
                lastCriticalDeliveryAtMillis = System.currentTimeMillis()
            }
        }
    }
}

/**
 * Which importance's channel a post uses; the channel fixes the sound. A Critical note rings on
 * its own channel when [ringCritical] and stays there when posted silently. Its other alerting
 * posts use High's channel: on the Critical channel they would play the whole alarm tone once,
 * and some tones run 30 seconds or more. Everything else about the post (priority, alarm
 * category, heads-up) stays Critical.
 */
internal fun channelImportance(
    importance: Importance,
    ringCritical: Boolean,
    silent: Boolean,
): Importance = if (importance == Importance.CRITICAL && !ringCritical && !silent) Importance.HIGH else importance

/** Only a Critical note's own alerts ring continuously; quiet or refresh posts never do. */
internal fun ringsContinuously(
    importance: Importance,
    ringCritical: Boolean,
    silent: Boolean,
    onlyAlertOnce: Boolean,
): Boolean = ringCritical && importance == Importance.CRITICAL && !silent && !onlyAlertOnce

internal const val EARLY_DELIVERY_TOLERANCE_MILLIS = 5_000L

internal enum class ReminderDeliveryDecision {
    DELIVER,
    RESCHEDULE,
    SKIP,
}

internal fun evaluateReminderDelivery(
    note: NoteEntity,
    reminderIndex: Int,
    now: Long,
    scheduledAt: Long? = null,
): ReminderDeliveryDecision {
    if (note.trashed || note.archived || note.completedAt != null) return ReminderDeliveryDecision.SKIP
    val reminder = note.getActiveReminders().getOrNull(reminderIndex) ?: return ReminderDeliveryDecision.SKIP
    val hasScheduledAt = scheduledAt != null && scheduledAt > 0L
    if (hasScheduledAt && reminder.reminderAt != scheduledAt) {
        return ReminderDeliveryDecision.SKIP
    }
    if (reminder.reminderAt <= now + EARLY_DELIVERY_TOLERANCE_MILLIS) {
        return ReminderDeliveryDecision.DELIVER
    }
    return if (hasScheduledAt) {
        ReminderDeliveryDecision.RESCHEDULE
    } else {
        ReminderDeliveryDecision.SKIP
    }
}
