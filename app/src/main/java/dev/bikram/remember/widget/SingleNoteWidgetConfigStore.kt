package dev.bikram.remember.widget

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.datastore.preferences.core.longPreferencesKey

val KEY_SINGLE_NOTE_WIDGET_NOTE_ID = longPreferencesKey("single_note_widget_note_id")

const val INVALID_WIDGET_NOTE_ID: Long = -1L

data class SingleNoteWidgetConfig(
    val noteId: Long = INVALID_WIDGET_NOTE_ID,
)

object SingleNoteWidgetConfigStore {
    private const val PREFS_NAME = "single_note_widget_prefs"
    private const val KEY_NOTE_ID_PREFIX = "widget_note_id_"
    private const val KEY_REVISION = "widget_config_revision"

    private fun getPreferences(context: Context): SharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getRevision(context: Context): Long = getPreferences(context).getLong(KEY_REVISION, 0L)

    fun loadConfig(
        context: Context,
        appWidgetId: Int,
    ): SingleNoteWidgetConfig {
        val preferences = getPreferences(context)
        val noteId = preferences.getLong("$KEY_NOTE_ID_PREFIX$appWidgetId", INVALID_WIDGET_NOTE_ID)
        return SingleNoteWidgetConfig(noteId = noteId)
    }

    fun saveConfig(
        context: Context,
        appWidgetId: Int,
        config: SingleNoteWidgetConfig,
    ) {
        val nextRevision = getRevision(context) + 1L
        getPreferences(context).edit {
            putLong("$KEY_NOTE_ID_PREFIX$appWidgetId", config.noteId)
            putLong(KEY_REVISION, nextRevision)
        }
    }

    fun deleteConfig(
        context: Context,
        appWidgetId: Int,
    ) {
        getPreferences(context).edit {
            remove("$KEY_NOTE_ID_PREFIX$appWidgetId")
        }
    }

    fun deleteConfigs(
        context: Context,
        appWidgetIds: IntArray,
    ) {
        getPreferences(context).edit {
            for (widgetId in appWidgetIds) {
                remove("$KEY_NOTE_ID_PREFIX$widgetId")
            }
        }
    }
}
