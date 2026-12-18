package dev.bikram.remember.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import dev.bikram.remember.R
import dev.bikram.remember.data.ChecklistItemEntity
import dev.bikram.remember.data.NoteKind
import dev.bikram.remember.data.NoteWithItems
import dev.bikram.remember.data.Visibility
import dev.bikram.remember.domain.checklist.ChecklistEditor
import dev.bikram.remember.domain.checklist.EditableItem
import dev.bikram.remember.ui.common.MarkdownBlockKind
import dev.bikram.remember.ui.common.parseMarkdownLines
import dev.bikram.remember.ui.edit.DEFAULT_LIST_HEADER_SYMBOL
import dev.bikram.remember.ui.edit.DEFAULT_NOTE_HEADER_SYMBOL
import dev.bikram.remember.ui.edit.NoteIcon
import dev.bikram.remember.ui.edit.resolveNoteIcon
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

internal sealed interface SingleNoteChecklistEntry {
    data class Row(
        val item: ChecklistItemEntity,
    ) : SingleNoteChecklistEntry

    data class GhostParent(
        val parentId: Long,
        val text: String,
        val parentChecked: Boolean,
    ) : SingleNoteChecklistEntry

    data class CheckedHeader(
        val count: Int,
    ) : SingleNoteChecklistEntry
}

internal sealed interface SingleNoteBodyLine {
    data class Checkbox(
        val lineIndex: Int,
        val text: String,
        val checked: Boolean,
        val indented: Boolean,
    ) : SingleNoteBodyLine

    data class Heading(
        val text: String,
    ) : SingleNoteBodyLine

    data class Quote(
        val text: String,
    ) : SingleNoteBodyLine

    data class TextRow(
        val text: String,
        val indented: Boolean = false,
    ) : SingleNoteBodyLine

    data object Divider : SingleNoteBodyLine
}

internal object SingleNoteWidgetPendingToggles {
    internal data class PendingEntry(
        val token: Long,
        val noteId: Long,
        val checkedOverrides: Map<Long, Boolean>,
    )

    private val nextToken = AtomicLong(1L)
    private val entriesFlow = MutableStateFlow<List<PendingEntry>>(emptyList())

    fun overridesFor(
        entries: List<PendingEntry>,
        noteId: Long,
    ): Map<Long, Boolean> {
        val merged = LinkedHashMap<Long, Boolean>()
        for (entry in entries) {
            if (entry.noteId == noteId) {
                merged.putAll(entry.checkedOverrides)
            }
        }
        return merged
    }

    fun currentOverridesFor(noteId: Long): Map<Long, Boolean> = overridesFor(entriesFlow.value, noteId)

    fun add(
        noteId: Long,
        checkedOverrides: Map<Long, Boolean>,
    ): Long {
        val token = nextToken.getAndIncrement()
        entriesFlow.update { current ->
            current + PendingEntry(token = token, noteId = noteId, checkedOverrides = checkedOverrides)
        }
        return token
    }

    fun remove(token: Long) {
        entriesFlow.update { current ->
            current.filterNot { entry -> entry.token == token }
        }
    }
}

internal fun computePendingChecklistToggleOverrides(
    items: List<ChecklistItemEntity>,
    existingOverrides: Map<Long, Boolean>,
    targetItemId: Long,
): Map<Long, Boolean> {
    val effectiveItems =
        items.map { item ->
            EditableItem(
                localId = item.id,
                text = item.text,
                checked = existingOverrides[item.id] ?: item.checked,
                sortOrder = item.sortOrder,
                parentLocalId = item.parentId,
                depth = item.depth,
                details = item.details,
            )
        }
    val beforeById = effectiveItems.associate { item -> item.localId to item.checked }
    val result = ChecklistEditor.toggleChecked(effectiveItems, targetItemId)
    if (!result.changed) return emptyMap()
    val changed = LinkedHashMap<Long, Boolean>()
    for (updated in result.items) {
        if (beforeById[updated.localId] != updated.checked) {
            changed[updated.localId] = updated.checked
        }
    }
    return changed
}

object SingleNoteWidget {
    private val listBoundStateByWidgetId = ConcurrentHashMap<Int, Boolean>()

    fun clearBoundState(appWidgetIds: IntArray) {
        for (widgetId in appWidgetIds) {
            listBoundStateByWidgetId.remove(widgetId)
        }
    }

    suspend fun updateAll(
        context: Context,
        fullRebuild: Boolean = false,
    ) {
        val appWidgetManager = AppWidgetManager.getInstance(context)
        val widgetIds =
            appWidgetManager.getAppWidgetIds(
                ComponentName(context, SingleNoteWidgetReceiver::class.java),
            )
        updateWidgets(context, widgetIds, fullRebuild = fullRebuild)
    }

    suspend fun updateWidgets(
        context: Context,
        appWidgetIds: IntArray,
        fullRebuild: Boolean,
    ) {
        if (appWidgetIds.isEmpty()) return
        val appWidgetManager = AppWidgetManager.getInstance(context)
        val noteRepository = widgetEntryPoint(context).noteRepository()
        for (appWidgetId in appWidgetIds) {
            updateWidget(
                context = context,
                appWidgetManager = appWidgetManager,
                noteRepository = noteRepository,
                appWidgetId = appWidgetId,
                fullRebuild = fullRebuild,
            )
        }
    }

    suspend fun updateWidget(
        context: Context,
        appWidgetId: Int,
        fullRebuild: Boolean,
    ) {
        val appWidgetManager = AppWidgetManager.getInstance(context)
        val noteRepository = widgetEntryPoint(context).noteRepository()
        updateWidget(
            context = context,
            appWidgetManager = appWidgetManager,
            noteRepository = noteRepository,
            appWidgetId = appWidgetId,
            fullRebuild = fullRebuild,
        )
    }

    private suspend fun updateWidget(
        context: Context,
        appWidgetManager: AppWidgetManager,
        noteRepository: dev.bikram.remember.data.NoteRepository,
        appWidgetId: Int,
        fullRebuild: Boolean,
    ) {
        val noteId = SingleNoteWidgetConfigStore.loadConfig(context, appWidgetId).noteId
        val noteWithItems =
            if (noteId != INVALID_WIDGET_NOTE_ID) {
                noteRepository.get(noteId)
            } else {
                null
            }
        val visibleNote =
            noteWithItems?.takeUnless { candidate ->
                candidate.note.trashed || candidate.note.visibility == Visibility.SECRET
            }
        val hasListContent =
            visibleNote != null &&
                visibleNote.note.visibility == Visibility.DEFAULT &&
                !visibleNote.note.locked &&
                if (visibleNote.note.kind == NoteKind.LIST) {
                    visibleNote.items.isNotEmpty()
                } else {
                    singleNoteWidgetBodyLines(visibleNote.note.body).isNotEmpty()
                }

        val wasListBound = listBoundStateByWidgetId[appWidgetId] == true
        if (!fullRebuild && wasListBound && hasListContent) {
            // Update only the header in place and notify the RemoteViewsFactory so ListView
            // never re-inflates and preserves the user's exact scroll position.
            val partialViews = RemoteViews(context.packageName, R.layout.widget_single_note)
            bindHeader(
                context = context,
                views = partialViews,
                visibleNote = visibleNote,
                appWidgetId = appWidgetId,
                now = System.currentTimeMillis(),
            )
            appWidgetManager.partiallyUpdateAppWidget(appWidgetId, partialViews)
            notifyListDataChanged(appWidgetManager, appWidgetId)
            return
        }

        val views = RemoteViews(context.packageName, R.layout.widget_single_note)
        bindHeader(
            context = context,
            views = views,
            visibleNote = visibleNote,
            appWidgetId = appWidgetId,
            now = System.currentTimeMillis(),
        )

        if (hasListContent) {
            views.setViewVisibility(R.id.widget_single_note_list, View.VISIBLE)
            views.setViewVisibility(R.id.widget_single_note_empty, View.GONE)

            val serviceIntent =
                Intent(context, SingleNoteWidgetRemoteViewsService::class.java).apply {
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                    data = "remember://single-note-widget/$appWidgetId".toUri()
                }
            bindListRemoteAdapter(views, serviceIntent)

            val itemClickTemplateIntent =
                Intent(context, SingleNoteWidgetReceiver::class.java).apply {
                    action = SingleNoteWidgetReceiver.ACTION_LIST_ITEM_CLICK
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                    data = "remember://single-note-widget-click/$appWidgetId".toUri()
                }
            val itemClickTemplatePendingIntent =
                PendingIntent.getBroadcast(
                    context,
                    appWidgetId,
                    itemClickTemplateIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
                )
            views.setPendingIntentTemplate(R.id.widget_single_note_list, itemClickTemplatePendingIntent)

            listBoundStateByWidgetId[appWidgetId] = true
            appWidgetManager.updateAppWidget(appWidgetId, views)
            notifyListDataChanged(appWidgetManager, appWidgetId)
        } else {
            views.setViewVisibility(R.id.widget_single_note_list, View.GONE)
            views.setViewVisibility(R.id.widget_single_note_empty, View.VISIBLE)
            bindEmptyState(
                context = context,
                views = views,
                visibleNote = visibleNote,
                appWidgetId = appWidgetId,
            )
            listBoundStateByWidgetId[appWidgetId] = false
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }

    private fun bindHeader(
        context: Context,
        views: RemoteViews,
        visibleNote: NoteWithItems?,
        appWidgetId: Int,
        now: Long,
    ) {
        if (visibleNote == null) {
            views.setTextViewText(R.id.widget_single_note_title, context.getString(R.string.widget_single_note_label))
            views.setViewVisibility(R.id.widget_single_note_subtitle, View.GONE)
            views.setViewVisibility(R.id.widget_single_note_mark_done, View.GONE)
            views.setInt(R.id.widget_single_note_icon_container, "setBackgroundResource", R.drawable.widget_single_note_action_bg)
            views.setViewVisibility(R.id.widget_single_note_icon_image, View.VISIBLE)
            views.setViewVisibility(R.id.widget_single_note_icon_emoji, View.GONE)
            views.setImageViewResource(R.id.widget_single_note_icon_image, R.drawable.ic_stat_remember)
            views.setInt(
                R.id.widget_single_note_icon_image,
                "setColorFilter",
                ContextCompat.getColor(context, R.color.widget_single_note_primary),
            )
            views.setOnClickPendingIntent(
                R.id.widget_single_note_header_click,
                activityPendingIntent(context, appWidgetId * 10 + 1, openNotesIntent(context)),
            )
        } else {
            val note = visibleNote.note
            val activeReminderAt = note.reminderAt?.takeIf { note.completedAt == null }
            val isOverdue = activeReminderAt != null && activeReminderAt < now

            views.setTextViewText(R.id.widget_single_note_title, noteWidgetTitle(context, visibleNote))
            val subtitle =
                when {
                    activeReminderAt != null -> summaryTimingLabel(context, activeReminderAt, now)
                    note.kind == NoteKind.LIST && visibleNote.items.isNotEmpty() -> {
                        val checkedCount = visibleNote.items.count { item -> item.checked }
                        context.getString(
                            R.string.widget_single_note_progress_format,
                            checkedCount,
                            visibleNote.items.size,
                        )
                    }
                    else -> null
                }
            if (subtitle != null) {
                views.setViewVisibility(R.id.widget_single_note_subtitle, View.VISIBLE)
                views.setTextViewText(R.id.widget_single_note_subtitle, subtitle)
                views.setTextColor(
                    R.id.widget_single_note_subtitle,
                    ContextCompat.getColor(
                        context,
                        if (isOverdue) R.color.widget_single_note_error else R.color.widget_single_note_primary,
                    ),
                )
            } else {
                views.setViewVisibility(R.id.widget_single_note_subtitle, View.GONE)
            }

            bindNoteIcon(context = context, views = views, noteWithItems = visibleNote, isOverdue = isOverdue)
            views.setOnClickPendingIntent(
                R.id.widget_single_note_header_click,
                activityPendingIntent(context, appWidgetId * 10 + 1, openNoteIntent(context, note.id)),
            )

            if (activeReminderAt != null) {
                views.setViewVisibility(R.id.widget_single_note_mark_done, View.VISIBLE)
                views.setInt(
                    R.id.widget_single_note_mark_done,
                    "setBackgroundResource",
                    if (isOverdue) R.drawable.widget_single_note_action_error_bg else R.drawable.widget_single_note_action_bg,
                )
                views.setInt(
                    R.id.widget_single_note_mark_done,
                    "setColorFilter",
                    ContextCompat.getColor(
                        context,
                        if (isOverdue) R.color.widget_single_note_on_error else R.color.widget_single_note_on_primary_container,
                    ),
                )
                val markDoneIntent =
                    Intent(context, SingleNoteWidgetReceiver::class.java).apply {
                        action = SingleNoteWidgetReceiver.ACTION_MARK_DONE
                        putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                        putExtra(SingleNoteWidgetReceiver.EXTRA_NOTE_ID, note.id)
                        data = "remember://single-note-widget-done/$appWidgetId/${note.id}".toUri()
                    }
                views.setOnClickPendingIntent(
                    R.id.widget_single_note_mark_done,
                    PendingIntent.getBroadcast(
                        context,
                        appWidgetId * 10 + 2,
                        markDoneIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    ),
                )
            } else {
                views.setViewVisibility(R.id.widget_single_note_mark_done, View.GONE)
            }
        }

        views.setOnClickPendingIntent(
            R.id.widget_single_note_settings,
            activityPendingIntent(context, appWidgetId * 10 + 3, singleNoteConfigIntent(context, appWidgetId)),
        )

        val refreshIntent =
            Intent(context, SingleNoteWidgetReceiver::class.java).apply {
                action = SingleNoteWidgetReceiver.ACTION_REFRESH
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                data = "remember://single-note-widget-refresh/$appWidgetId".toUri()
            }
        views.setOnClickPendingIntent(
            R.id.widget_single_note_refresh,
            PendingIntent.getBroadcast(
                context,
                appWidgetId * 10 + 4,
                refreshIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            ),
        )
    }

    private fun bindNoteIcon(
        context: Context,
        views: RemoteViews,
        noteWithItems: NoteWithItems,
        isOverdue: Boolean,
    ) {
        val tintColor =
            ContextCompat.getColor(
                context,
                if (isOverdue) R.color.widget_single_note_on_error else R.color.widget_single_note_primary,
            )
        views.setInt(
            R.id.widget_single_note_icon_container,
            "setBackgroundResource",
            if (isOverdue) R.drawable.widget_single_note_action_error_bg else R.drawable.widget_single_note_action_bg,
        )
        when (val icon = resolveNoteIcon(noteWithItems.note.iconKey, noteWithItems.note.kind)) {
            is NoteIcon.Emoji -> {
                views.setViewVisibility(R.id.widget_single_note_icon_image, View.GONE)
                views.setViewVisibility(R.id.widget_single_note_icon_emoji, View.VISIBLE)
                views.setTextViewText(R.id.widget_single_note_icon_emoji, icon.text)
                views.setTextColor(R.id.widget_single_note_icon_emoji, tintColor)
            }
            is NoteIcon.Drawable -> {
                views.setViewVisibility(R.id.widget_single_note_icon_emoji, View.GONE)
                views.setViewVisibility(R.id.widget_single_note_icon_image, View.VISIBLE)
                views.setImageViewResource(R.id.widget_single_note_icon_image, icon.resId)
                views.setInt(R.id.widget_single_note_icon_image, "setColorFilter", tintColor)
            }
            is NoteIcon.Symbol -> {
                bindSymbolBitmap(context, views, icon.name, icon.filled, tintColor)
            }
            NoteIcon.ListPlaceholder -> {
                bindSymbolBitmap(context, views, DEFAULT_LIST_HEADER_SYMBOL, filled = true, tintColor = tintColor)
            }
            NoteIcon.NotePlaceholder -> {
                bindSymbolBitmap(context, views, DEFAULT_NOTE_HEADER_SYMBOL, filled = true, tintColor = tintColor)
            }
        }
    }

    private fun bindSymbolBitmap(
        context: Context,
        views: RemoteViews,
        name: String,
        filled: Boolean,
        tintColor: Int,
    ) {
        val bitmap = materialSymbolBitmap(context.applicationContext, name, filled)
        if (bitmap != null) {
            views.setViewVisibility(R.id.widget_single_note_icon_emoji, View.GONE)
            views.setViewVisibility(R.id.widget_single_note_icon_image, View.VISIBLE)
            views.setImageViewBitmap(R.id.widget_single_note_icon_image, bitmap)
            views.setInt(R.id.widget_single_note_icon_image, "setColorFilter", tintColor)
        } else {
            views.setViewVisibility(R.id.widget_single_note_icon_image, View.GONE)
            views.setViewVisibility(R.id.widget_single_note_icon_emoji, View.VISIBLE)
            views.setTextViewText(R.id.widget_single_note_icon_emoji, "\u2022")
            views.setTextColor(R.id.widget_single_note_icon_emoji, tintColor)
        }
    }

    private fun bindEmptyState(
        context: Context,
        views: RemoteViews,
        visibleNote: NoteWithItems?,
        appWidgetId: Int,
    ) {
        val watermark: String
        val message: String
        val clickIntent: Intent
        if (visibleNote == null) {
            watermark = context.getString(R.string.widget_single_note_empty_watermark)
            message = context.getString(R.string.widget_single_note_choose_prompt)
            clickIntent = singleNoteConfigIntent(context, appWidgetId)
        } else if (visibleNote.note.visibility != Visibility.DEFAULT || visibleNote.note.locked) {
            watermark = context.getString(R.string.widget_single_note_hidden_watermark)
            message = context.getString(R.string.widget_single_note_content_hidden)
            clickIntent = openNoteIntent(context, visibleNote.note.id)
        } else if (visibleNote.note.kind == NoteKind.LIST) {
            watermark = context.getString(R.string.widget_empty_all_watermark)
            message = context.getString(R.string.widget_single_note_empty_checklist)
            clickIntent = openNoteIntent(context, visibleNote.note.id)
        } else {
            watermark = context.getString(R.string.widget_empty_all_watermark)
            message = context.getString(R.string.widget_single_note_empty_body)
            clickIntent = openNoteIntent(context, visibleNote.note.id)
        }
        views.setTextViewText(R.id.widget_single_note_empty_watermark, watermark)
        views.setTextViewText(R.id.widget_single_note_empty_message, message)
        views.setOnClickPendingIntent(
            R.id.widget_single_note_empty,
            activityPendingIntent(context, appWidgetId * 10 + 5, clickIntent),
        )
    }

    // RemoteViewsService + notifyAppWidgetViewDataChanged is intentionally used instead of
    // RemoteCollectionItems + updateAppWidget so Android launchers preserve ListView scroll
    // position when items are checked/unchecked.
    @Suppress("DEPRECATION")
    internal fun notifyListDataChanged(
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
    ) {
        appWidgetManager.notifyAppWidgetViewDataChanged(appWidgetId, R.id.widget_single_note_list)
    }

    @Suppress("DEPRECATION")
    private fun bindListRemoteAdapter(
        views: RemoteViews,
        serviceIntent: Intent,
    ) {
        views.setRemoteAdapter(R.id.widget_single_note_list, serviceIntent)
    }

    private fun activityPendingIntent(
        context: Context,
        requestCode: Int,
        intent: Intent,
    ): PendingIntent =
        PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
}

fun singleNoteConfigIntent(
    context: Context,
    appWidgetId: Int,
): Intent =
    Intent(context, SingleNoteWidgetConfigActivity::class.java).apply {
        action = AppWidgetManager.ACTION_APPWIDGET_CONFIGURE
        putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }

internal fun singleNoteWidgetChecklistEntries(items: List<ChecklistItemEntity>): List<SingleNoteChecklistEntry> {
    if (items.isEmpty()) return emptyList()
    val sortedItems = items.sortedBy { item -> item.sortOrder }
    val activeItems = sortedItems.filter { item -> !item.checked }
    val completedItems = sortedItems.filter { item -> item.checked }
    val activeParentsById =
        activeItems
            .filter { item -> item.depth == 0 }
            .associateBy { item -> item.id }
    val checkedParentsById =
        completedItems
            .filter { item -> item.depth == 0 }
            .associateBy { item -> item.id }

    val entries = ArrayList<SingleNoteChecklistEntry>(items.size)

    var lastActiveGhostParentId: Long? = null
    for (item in activeItems) {
        val parentId = item.parentId
        val needsGhost =
            parentId != null &&
                parentId !in activeParentsById &&
                parentId in checkedParentsById
        if (needsGhost && parentId != lastActiveGhostParentId) {
            checkedParentsById[parentId]?.let { parent ->
                entries.add(
                    SingleNoteChecklistEntry.GhostParent(
                        parentId = parent.id,
                        text = parent.text,
                        parentChecked = true,
                    ),
                )
                lastActiveGhostParentId = parentId
            }
        } else if (!needsGhost) {
            lastActiveGhostParentId = null
        }
        entries.add(SingleNoteChecklistEntry.Row(item))
    }

    if (completedItems.isNotEmpty()) {
        entries.add(SingleNoteChecklistEntry.CheckedHeader(count = completedItems.size))
    }

    var lastCompletedGhostParentId: Long? = null
    for (item in completedItems) {
        val parentId = item.parentId
        val needsGhost =
            parentId != null &&
                parentId !in checkedParentsById &&
                parentId in activeParentsById
        if (needsGhost && parentId != lastCompletedGhostParentId) {
            activeParentsById[parentId]?.let { parent ->
                entries.add(
                    SingleNoteChecklistEntry.GhostParent(
                        parentId = parent.id,
                        text = parent.text,
                        parentChecked = false,
                    ),
                )
                lastCompletedGhostParentId = parentId
            }
        } else if (!needsGhost) {
            lastCompletedGhostParentId = null
        }
        entries.add(SingleNoteChecklistEntry.Row(item))
    }

    return entries
}

internal fun singleNoteWidgetBodyLines(body: String): List<SingleNoteBodyLine> {
    if (body.isBlank()) return emptyList()
    val parsedLines = parseMarkdownLines(body)
    val result = ArrayList<SingleNoteBodyLine>(parsedLines.size)

    for ((index, lineSyntax) in parsedLines.withIndex()) {
        when (lineSyntax.kind) {
            MarkdownBlockKind.CodeFence -> Unit
            MarkdownBlockKind.Rule -> result.add(SingleNoteBodyLine.Divider)
            MarkdownBlockKind.Checklist -> {
                val rawContent = body.substring(lineSyntax.contentStart, lineSyntax.end)
                val displayText = stripWidgetInlineMarkdown(rawContent)
                result.add(
                    SingleNoteBodyLine.Checkbox(
                        lineIndex = index,
                        text = displayText,
                        checked = lineSyntax.checked,
                        indented = lineSyntax.indent.isNotEmpty(),
                    ),
                )
            }
            MarkdownBlockKind.Heading -> {
                val rawContent = body.substring(lineSyntax.contentStart, lineSyntax.end)
                val displayText = stripWidgetInlineMarkdown(rawContent)
                if (displayText.isNotBlank()) {
                    result.add(SingleNoteBodyLine.Heading(text = displayText))
                }
            }
            MarkdownBlockKind.Bullet -> {
                val rawContent = body.substring(lineSyntax.contentStart, lineSyntax.end)
                val displayText = stripWidgetInlineMarkdown(rawContent)
                if (displayText.isNotBlank()) {
                    result.add(
                        SingleNoteBodyLine.TextRow(
                            text = "\u2022 $displayText",
                            indented = lineSyntax.indent.isNotEmpty(),
                        ),
                    )
                }
            }
            MarkdownBlockKind.Numbered -> {
                val rawContent = body.substring(lineSyntax.contentStart, lineSyntax.end)
                val displayText = stripWidgetInlineMarkdown(rawContent)
                if (displayText.isNotBlank()) {
                    result.add(
                        SingleNoteBodyLine.TextRow(
                            text = "${lineSyntax.number}. $displayText",
                            indented = lineSyntax.indent.isNotEmpty(),
                        ),
                    )
                }
            }
            MarkdownBlockKind.Quote -> {
                val rawContent = body.substring(lineSyntax.contentStart, lineSyntax.end)
                val displayText = stripWidgetInlineMarkdown(rawContent)
                if (displayText.isNotBlank()) {
                    result.add(SingleNoteBodyLine.Quote(text = displayText))
                }
            }
            MarkdownBlockKind.Code -> {
                val rawLine = body.substring(lineSyntax.start, lineSyntax.end).trimEnd()
                if (rawLine.isNotBlank()) {
                    result.add(SingleNoteBodyLine.TextRow(text = rawLine))
                }
            }
            MarkdownBlockKind.Plain -> {
                val rawContent = body.substring(lineSyntax.contentStart, lineSyntax.end)
                val displayText = stripWidgetInlineMarkdown(rawContent)
                if (displayText.isNotBlank()) {
                    result.add(SingleNoteBodyLine.TextRow(text = displayText))
                }
            }
        }
    }

    return result
}

internal fun singleNoteChecklistEntryItemId(entry: SingleNoteChecklistEntry): Long =
    when (entry) {
        is SingleNoteChecklistEntry.Row -> (entry.item.id shl 2) + if (entry.item.checked) 5L else 4L
        is SingleNoteChecklistEntry.GhostParent -> (entry.parentId shl 2) + if (entry.parentChecked) 7L else 6L
        is SingleNoteChecklistEntry.CheckedHeader -> CHECKED_HEADER_ITEM_ID
    }

internal fun singleNoteBodyLineItemId(
    index: Int,
    bodyLine: SingleNoteBodyLine,
): Long =
    when (bodyLine) {
        is SingleNoteBodyLine.Checkbox -> (bodyLine.lineIndex.toLong() shl 2) + 4L
        else -> (index.toLong() shl 2) + 5L
    }

private const val CHECKED_HEADER_ITEM_ID: Long = 2L
internal const val GHOST_PARENT_ALPHA: Float = 0.45f
internal const val CHECKLIST_TOGGLE_VISUAL_BEAT_MILLIS: Long = 350L
