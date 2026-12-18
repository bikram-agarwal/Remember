package dev.bikram.remember.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.text.SpannableString
import android.text.Spanned
import android.text.style.StrikethroughSpan
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import androidx.annotation.Keep
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import dev.bikram.remember.R
import dev.bikram.remember.data.NoteKind
import dev.bikram.remember.data.Visibility
import kotlinx.coroutines.runBlocking

@Keep
class SingleNoteWidgetRemoteViewsService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory {
        val appWidgetId =
            intent.getIntExtra(
                AppWidgetManager.EXTRA_APPWIDGET_ID,
                AppWidgetManager.INVALID_APPWIDGET_ID,
            )
        return SingleNoteRemoteViewsFactory(applicationContext, appWidgetId)
    }
}

private sealed interface SingleNoteFactoryRow {
    val itemId: Long

    data class ChecklistRow(
        override val itemId: Long,
        val noteId: Long,
        val checklistItemId: Long,
        val text: String,
        val displayChecked: Boolean,
        val indented: Boolean,
    ) : SingleNoteFactoryRow

    data class GhostParentRow(
        override val itemId: Long,
        val text: String,
        val parentChecked: Boolean,
    ) : SingleNoteFactoryRow

    data class CheckedHeaderRow(
        override val itemId: Long,
        val count: Int,
    ) : SingleNoteFactoryRow

    data class MarkdownCheckboxRow(
        override val itemId: Long,
        val noteId: Long,
        val lineIndex: Int,
        val text: String,
        val checked: Boolean,
        val indented: Boolean,
    ) : SingleNoteFactoryRow

    data class HeadingRow(
        override val itemId: Long,
        val noteId: Long,
        val text: String,
    ) : SingleNoteFactoryRow

    data class QuoteRow(
        override val itemId: Long,
        val noteId: Long,
        val text: String,
    ) : SingleNoteFactoryRow

    data class TextBodyRow(
        override val itemId: Long,
        val noteId: Long,
        val text: String,
        val indented: Boolean,
    ) : SingleNoteFactoryRow

    data class DividerRow(
        override val itemId: Long,
    ) : SingleNoteFactoryRow
}

private class SingleNoteRemoteViewsFactory(
    private val context: Context,
    private val appWidgetId: Int,
) : RemoteViewsService.RemoteViewsFactory {
    @Volatile
    private var rows: List<SingleNoteFactoryRow> = emptyList()

    override fun onCreate() = Unit

    override fun onDataSetChanged() {
        val noteId = SingleNoteWidgetConfigStore.loadConfig(context, appWidgetId).noteId
        if (noteId == INVALID_WIDGET_NOTE_ID) {
            rows = emptyList()
            return
        }
        val noteWithItems =
            runBlocking {
                widgetEntryPoint(context).noteRepository().get(noteId)
            }
        val visibleNote =
            noteWithItems?.takeUnless { candidate ->
                candidate.note.trashed ||
                    candidate.note.visibility != Visibility.DEFAULT ||
                    candidate.note.locked
            }
        if (visibleNote == null) {
            rows = emptyList()
            return
        }

        val note = visibleNote.note
        rows =
            if (note.kind == NoteKind.LIST) {
                val pendingOverrides = SingleNoteWidgetPendingToggles.currentOverridesFor(note.id)
                singleNoteWidgetChecklistEntries(visibleNote.items).map { entry ->
                    val stableId = singleNoteChecklistEntryItemId(entry)
                    when (entry) {
                        is SingleNoteChecklistEntry.Row ->
                            SingleNoteFactoryRow.ChecklistRow(
                                itemId = stableId,
                                noteId = note.id,
                                checklistItemId = entry.item.id,
                                text = stripWidgetInlineMarkdown(entry.item.text),
                                displayChecked = pendingOverrides[entry.item.id] ?: entry.item.checked,
                                indented = entry.item.depth > 0,
                            )
                        is SingleNoteChecklistEntry.GhostParent ->
                            SingleNoteFactoryRow.GhostParentRow(
                                itemId = stableId,
                                text = stripWidgetInlineMarkdown(entry.text),
                                parentChecked = pendingOverrides[entry.parentId] ?: entry.parentChecked,
                            )
                        is SingleNoteChecklistEntry.CheckedHeader ->
                            SingleNoteFactoryRow.CheckedHeaderRow(
                                itemId = stableId,
                                count = entry.count,
                            )
                    }
                }
            } else {
                singleNoteWidgetBodyLines(note.body).mapIndexed { index, bodyLine ->
                    val stableId = singleNoteBodyLineItemId(index, bodyLine)
                    when (bodyLine) {
                        is SingleNoteBodyLine.Checkbox ->
                            SingleNoteFactoryRow.MarkdownCheckboxRow(
                                itemId = stableId,
                                noteId = note.id,
                                lineIndex = bodyLine.lineIndex,
                                text = bodyLine.text,
                                checked = bodyLine.checked,
                                indented = bodyLine.indented,
                            )
                        is SingleNoteBodyLine.Heading ->
                            SingleNoteFactoryRow.HeadingRow(
                                itemId = stableId,
                                noteId = note.id,
                                text = bodyLine.text,
                            )
                        is SingleNoteBodyLine.Quote ->
                            SingleNoteFactoryRow.QuoteRow(
                                itemId = stableId,
                                noteId = note.id,
                                text = bodyLine.text,
                            )
                        is SingleNoteBodyLine.TextRow ->
                            SingleNoteFactoryRow.TextBodyRow(
                                itemId = stableId,
                                noteId = note.id,
                                text = bodyLine.text,
                                indented = bodyLine.indented,
                            )
                        SingleNoteBodyLine.Divider ->
                            SingleNoteFactoryRow.DividerRow(itemId = stableId)
                    }
                }
            }
    }

    override fun onDestroy() {
        rows = emptyList()
    }

    override fun getCount(): Int = rows.size

    override fun getViewAt(position: Int): RemoteViews {
        val currentRows = rows
        if (position !in currentRows.indices) {
            return RemoteViews(context.packageName, R.layout.widget_single_note_item_divider)
        }
        return when (val row = currentRows[position]) {
            is SingleNoteFactoryRow.ChecklistRow -> bindChecklistRow(row)
            is SingleNoteFactoryRow.GhostParentRow -> bindGhostParentRow(row)
            is SingleNoteFactoryRow.CheckedHeaderRow -> bindCheckedHeaderRow(row)
            is SingleNoteFactoryRow.MarkdownCheckboxRow -> bindMarkdownCheckboxRow(row)
            is SingleNoteFactoryRow.HeadingRow -> bindHeadingRow(row)
            is SingleNoteFactoryRow.QuoteRow -> bindQuoteRow(row)
            is SingleNoteFactoryRow.TextBodyRow -> bindTextBodyRow(row)
            is SingleNoteFactoryRow.DividerRow ->
                RemoteViews(context.packageName, R.layout.widget_single_note_item_divider)
        }
    }

    private fun bindChecklistRow(row: SingleNoteFactoryRow.ChecklistRow): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_single_note_item_checklist)
        views.setViewVisibility(
            R.id.widget_single_note_row_indent,
            if (row.indented) View.VISIBLE else View.GONE,
        )
        views.setImageViewResource(
            R.id.widget_single_note_row_checkbox,
            if (row.displayChecked) R.drawable.ic_widget_checkbox_checked else R.drawable.ic_widget_checkbox_unchecked,
        )
        views.setContentDescription(
            R.id.widget_single_note_row_checkbox,
            context.getString(
                if (row.displayChecked) R.string.widget_single_note_uncheck_item_cd else R.string.widget_single_note_check_item_cd,
            ),
        )
        views.setInt(
            R.id.widget_single_note_row_checkbox,
            "setColorFilter",
            ContextCompat.getColor(
                context,
                if (row.displayChecked) R.color.widget_single_note_primary else R.color.widget_single_note_on_surface_variant,
            ),
        )
        views.setTextViewText(
            R.id.widget_single_note_row_text,
            styledRowText(row.text, struckThrough = row.displayChecked),
        )
        views.setTextColor(
            R.id.widget_single_note_row_text,
            ContextCompat.getColor(
                context,
                if (row.displayChecked) R.color.widget_single_note_on_surface_variant else R.color.widget_single_note_on_surface,
            ),
        )
        val fillInIntent =
            Intent().apply {
                putExtra(SingleNoteWidgetReceiver.EXTRA_CLICK_TYPE, SingleNoteWidgetReceiver.CLICK_TYPE_TOGGLE_CHECKLIST_ITEM)
                putExtra(SingleNoteWidgetReceiver.EXTRA_NOTE_ID, row.noteId)
                putExtra(SingleNoteWidgetReceiver.EXTRA_ITEM_ID, row.checklistItemId)
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            }
        views.setOnClickFillInIntent(R.id.widget_single_note_row_root, fillInIntent)
        return views
    }

    private fun bindGhostParentRow(row: SingleNoteFactoryRow.GhostParentRow): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_single_note_item_ghost)
        val widgetBackgroundColor = ContextCompat.getColor(context, R.color.widget_single_note_bg)
        val surfaceColor = ContextCompat.getColor(context, R.color.widget_single_note_surface)
        val onSurfaceVariantColor = ContextCompat.getColor(context, R.color.widget_single_note_on_surface_variant)
        val onSurfaceColor = ContextCompat.getColor(context, R.color.widget_single_note_on_surface)

        val mutedPillColor = ColorUtils.blendARGB(widgetBackgroundColor, surfaceColor, GHOST_PARENT_ALPHA)
        val mutedCheckboxColor = ColorUtils.blendARGB(mutedPillColor, onSurfaceVariantColor, GHOST_PARENT_ALPHA)
        val mutedTextColor = ColorUtils.blendARGB(mutedPillColor, onSurfaceColor, GHOST_PARENT_ALPHA)

        views.setColorStateList(
            R.id.widget_single_note_ghost_root,
            "setBackgroundTintList",
            ColorStateList.valueOf(mutedPillColor),
        )
        views.setImageViewResource(
            R.id.widget_single_note_ghost_checkbox,
            if (row.parentChecked) R.drawable.ic_widget_checkbox_checked else R.drawable.ic_widget_checkbox_unchecked,
        )
        views.setInt(R.id.widget_single_note_ghost_checkbox, "setColorFilter", mutedCheckboxColor)
        views.setTextViewText(
            R.id.widget_single_note_ghost_text,
            styledRowText(row.text, struckThrough = row.parentChecked),
        )
        views.setTextColor(R.id.widget_single_note_ghost_text, mutedTextColor)
        return views
    }

    private fun bindCheckedHeaderRow(row: SingleNoteFactoryRow.CheckedHeaderRow): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_single_note_item_checked_header)
        views.setTextViewText(
            R.id.widget_single_note_checked_header_text,
            context.resources.getQuantityString(R.plurals.checked_items_count, row.count, row.count),
        )
        return views
    }

    private fun bindMarkdownCheckboxRow(row: SingleNoteFactoryRow.MarkdownCheckboxRow): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_single_note_item_checklist)
        views.setViewVisibility(
            R.id.widget_single_note_row_indent,
            if (row.indented) View.VISIBLE else View.GONE,
        )
        views.setImageViewResource(
            R.id.widget_single_note_row_checkbox,
            if (row.checked) R.drawable.ic_widget_checkbox_checked else R.drawable.ic_widget_checkbox_unchecked,
        )
        views.setContentDescription(
            R.id.widget_single_note_row_checkbox,
            context.getString(
                if (row.checked) R.string.widget_single_note_uncheck_item_cd else R.string.widget_single_note_check_item_cd,
            ),
        )
        views.setInt(
            R.id.widget_single_note_row_checkbox,
            "setColorFilter",
            ContextCompat.getColor(
                context,
                if (row.checked) R.color.widget_single_note_primary else R.color.widget_single_note_on_surface_variant,
            ),
        )
        views.setTextViewText(
            R.id.widget_single_note_row_text,
            styledRowText(row.text, struckThrough = row.checked),
        )
        views.setTextColor(
            R.id.widget_single_note_row_text,
            ContextCompat.getColor(
                context,
                if (row.checked) R.color.widget_single_note_on_surface_variant else R.color.widget_single_note_on_surface,
            ),
        )
        val fillInIntent =
            Intent().apply {
                putExtra(SingleNoteWidgetReceiver.EXTRA_CLICK_TYPE, SingleNoteWidgetReceiver.CLICK_TYPE_TOGGLE_MARKDOWN_CHECKBOX)
                putExtra(SingleNoteWidgetReceiver.EXTRA_NOTE_ID, row.noteId)
                putExtra(SingleNoteWidgetReceiver.EXTRA_LINE_INDEX, row.lineIndex)
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            }
        views.setOnClickFillInIntent(R.id.widget_single_note_row_root, fillInIntent)
        return views
    }

    private fun bindHeadingRow(row: SingleNoteFactoryRow.HeadingRow): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_single_note_item_heading)
        views.setTextViewText(R.id.widget_single_note_body_text, row.text)
        views.setOnClickFillInIntent(R.id.widget_single_note_body_root, openNoteFillInIntent(row.noteId))
        return views
    }

    private fun bindQuoteRow(row: SingleNoteFactoryRow.QuoteRow): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_single_note_item_quote)
        views.setTextViewText(R.id.widget_single_note_body_text, row.text)
        views.setOnClickFillInIntent(R.id.widget_single_note_body_root, openNoteFillInIntent(row.noteId))
        return views
    }

    private fun bindTextBodyRow(row: SingleNoteFactoryRow.TextBodyRow): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_single_note_item_text)
        views.setViewVisibility(
            R.id.widget_single_note_body_indent,
            if (row.indented) View.VISIBLE else View.GONE,
        )
        views.setTextViewText(R.id.widget_single_note_body_text, row.text)
        views.setOnClickFillInIntent(R.id.widget_single_note_body_root, openNoteFillInIntent(row.noteId))
        return views
    }

    private fun openNoteFillInIntent(noteId: Long): Intent =
        Intent().apply {
            putExtra(SingleNoteWidgetReceiver.EXTRA_CLICK_TYPE, SingleNoteWidgetReceiver.CLICK_TYPE_OPEN_NOTE)
            putExtra(SingleNoteWidgetReceiver.EXTRA_NOTE_ID, noteId)
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        }

    private fun styledRowText(
        text: String,
        struckThrough: Boolean,
    ): CharSequence {
        if (!struckThrough || text.isEmpty()) return text
        return SpannableString(text).apply {
            setSpan(StrikethroughSpan(), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    override fun getLoadingView(): RemoteViews? = null

    override fun getViewTypeCount(): Int = 7

    override fun getItemId(position: Int): Long = rows.getOrNull(position)?.itemId ?: position.toLong()

    override fun hasStableIds(): Boolean = true
}
