package dev.bikram.remember.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.annotation.Keep
import dev.bikram.remember.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Keep
class SingleNoteWidgetReceiver : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        val pendingResult = goAsync()
        receiverScope.launch {
            try {
                SingleNoteWidget.updateWidgets(context.applicationContext, appWidgetIds, fullRebuild = true)
            } finally {
                pendingResult.finish()
            }
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle?,
    ) {
        val pendingResult = goAsync()
        receiverScope.launch {
            try {
                SingleNoteWidget.updateWidget(context.applicationContext, appWidgetId, fullRebuild = true)
            } finally {
                pendingResult.finish()
            }
        }
    }

    override fun onDeleted(
        context: Context,
        appWidgetIds: IntArray,
    ) {
        super.onDeleted(context, appWidgetIds)
        SingleNoteWidgetConfigStore.deleteConfigs(context, appWidgetIds)
        SingleNoteWidget.clearBoundState(appWidgetIds)
    }

    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        super.onReceive(context, intent)
        val appContext = context.applicationContext
        when (intent.action) {
            ACTION_LIST_ITEM_CLICK -> handleListItemClick(appContext, intent)
            ACTION_MARK_DONE -> handleMarkDone(appContext, intent)
            ACTION_REFRESH -> handleRefresh(appContext, intent)
        }
    }

    private fun handleListItemClick(
        context: Context,
        intent: Intent,
    ) {
        val clickType = intent.getStringExtra(EXTRA_CLICK_TYPE) ?: return
        val noteId = intent.getLongExtra(EXTRA_NOTE_ID, INVALID_WIDGET_NOTE_ID)
        val appWidgetId =
            intent.getIntExtra(
                AppWidgetManager.EXTRA_APPWIDGET_ID,
                AppWidgetManager.INVALID_APPWIDGET_ID,
            )
        if (noteId == INVALID_WIDGET_NOTE_ID) return

        when (clickType) {
            CLICK_TYPE_OPEN_NOTE -> {
                context.startActivity(openNoteIntent(context, noteId))
            }
            CLICK_TYPE_TOGGLE_CHECKLIST_ITEM -> {
                val itemId = intent.getLongExtra(EXTRA_ITEM_ID, -1L)
                if (itemId == -1L || appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
                val pendingResult = goAsync()
                receiverScope.launch {
                    try {
                        val appWidgetManager = AppWidgetManager.getInstance(context)
                        val noteRepository = widgetEntryPoint(context).noteRepository()
                        val currentNote = noteRepository.get(noteId)
                        val pendingOverrides =
                            if (currentNote != null) {
                                computePendingChecklistToggleOverrides(
                                    items = currentNote.items,
                                    existingOverrides = SingleNoteWidgetPendingToggles.currentOverridesFor(noteId),
                                    targetItemId = itemId,
                                )
                            } else {
                                emptyMap()
                            }

                        if (pendingOverrides.isNotEmpty()) {
                            val token =
                                SingleNoteWidgetPendingToggles.add(
                                    noteId = noteId,
                                    checkedOverrides = pendingOverrides,
                                )
                            try {
                                SingleNoteWidget.notifyListDataChanged(appWidgetManager, appWidgetId)
                                delay(CHECKLIST_TOGGLE_VISUAL_BEAT_MILLIS)
                                noteRepository.toggleChecklistItemById(noteId = noteId, itemId = itemId)
                            } finally {
                                SingleNoteWidgetPendingToggles.remove(token)
                            }
                        } else {
                            noteRepository.toggleChecklistItemById(noteId = noteId, itemId = itemId)
                        }
                        SingleNoteWidget.updateWidget(context, appWidgetId, fullRebuild = false)
                    } finally {
                        pendingResult.finish()
                    }
                }
            }
            CLICK_TYPE_TOGGLE_MARKDOWN_CHECKBOX -> {
                val lineIndex = intent.getIntExtra(EXTRA_LINE_INDEX, -1)
                if (lineIndex < 0 || appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
                val pendingResult = goAsync()
                receiverScope.launch {
                    try {
                        widgetEntryPoint(context).noteRepository().toggleMarkdownChecklistLine(
                            noteId = noteId,
                            lineIndex = lineIndex,
                        )
                        SingleNoteWidget.updateWidget(context, appWidgetId, fullRebuild = false)
                    } finally {
                        pendingResult.finish()
                    }
                }
            }
        }
    }

    private fun handleMarkDone(
        context: Context,
        intent: Intent,
    ) {
        val noteId = intent.getLongExtra(EXTRA_NOTE_ID, INVALID_WIDGET_NOTE_ID)
        val appWidgetId =
            intent.getIntExtra(
                AppWidgetManager.EXTRA_APPWIDGET_ID,
                AppWidgetManager.INVALID_APPWIDGET_ID,
            )
        if (noteId == INVALID_WIDGET_NOTE_ID || appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
        val pendingResult = goAsync()
        receiverScope.launch {
            try {
                widgetEntryPoint(context).noteRepository().markCompleted(noteId)
                SingleNoteWidget.updateWidget(context, appWidgetId, fullRebuild = false)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun handleRefresh(
        context: Context,
        intent: Intent,
    ) {
        val appWidgetId =
            intent.getIntExtra(
                AppWidgetManager.EXTRA_APPWIDGET_ID,
                AppWidgetManager.INVALID_APPWIDGET_ID,
            )
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
        val pendingResult = goAsync()
        receiverScope.launch {
            try {
                SingleNoteWidget.updateWidget(context, appWidgetId, fullRebuild = true)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        const val ACTION_LIST_ITEM_CLICK = "dev.bikram.remember.widget.ACTION_SINGLE_NOTE_LIST_ITEM_CLICK"
        const val ACTION_MARK_DONE = "dev.bikram.remember.widget.ACTION_SINGLE_NOTE_MARK_DONE"
        const val ACTION_REFRESH = "dev.bikram.remember.widget.ACTION_SINGLE_NOTE_REFRESH"

        const val EXTRA_CLICK_TYPE = "click_type"
        const val EXTRA_NOTE_ID = "note_id"
        const val EXTRA_ITEM_ID = "item_id"
        const val EXTRA_LINE_INDEX = "line_index"

        const val CLICK_TYPE_TOGGLE_CHECKLIST_ITEM = "toggle_checklist_item"
        const val CLICK_TYPE_TOGGLE_MARKDOWN_CHECKBOX = "toggle_markdown_checkbox"
        const val CLICK_TYPE_OPEN_NOTE = "open_note"
    }
}
