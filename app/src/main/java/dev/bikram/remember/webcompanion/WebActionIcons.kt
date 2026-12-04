package dev.bikram.remember.webcompanion

import android.content.Context
import android.util.Base64
import dev.bikram.remember.data.ActionType
import dev.bikram.remember.data.NoteAction
import dev.bikram.remember.data.recycleNoteActionIconBitmap
import dev.bikram.remember.data.toNoteActionIconData
import dev.bikram.remember.ui.edit.actionOptionsIcon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The picture the phone draws for a note's action (a contact's avatar, an app's or a shortcut's icon), as a PNG for the
 * browser. It is the phone's own choice of picture, [actionOptionsIcon]; the browser only shows what it is sent.
 *
 * A saved avatar or shortcut icon is already a PNG, so it is passed on as it is. An app's icon is drawn by the phone's
 * package manager and has to be rendered, which is the slow part, so the last few are kept.
 */
internal class WebActionIcons(
    context: Context,
) {
    private val context = context.applicationContext

    // Access-ordered, so the least recently asked-for picture is the one dropped.
    private val rendered =
        object : LinkedHashMap<String, ByteArray?>(MAX_KEPT, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ByteArray?>?): Boolean = size > MAX_KEPT
        }

    suspend fun png(action: NoteAction): ByteArray? =
        withContext(Dispatchers.IO) {
            val saved = action.iconData?.takeIf { it.isNotBlank() && action.type != ActionType.OPEN_APP }
            if (saved != null) {
                // The phone draws the saved picture first for these, and so does the page.
                val bytes = runCatching { Base64.decode(saved, Base64.DEFAULT) }.getOrNull()
                if (bytes != null && bytes.isNotEmpty()) return@withContext bytes
            }
            val key = "${action.type}|${action.details}"
            synchronized(rendered) { if (rendered.containsKey(key)) return@withContext rendered[key] }
            val png = render(action)
            synchronized(rendered) { rendered[key] = png }
            png
        }

    private fun render(action: NoteAction): ByteArray? {
        val drawable = actionOptionsIcon(context, action) ?: return null
        return try {
            drawable.toNoteActionIconData()?.let { Base64.decode(it, Base64.DEFAULT) }
        } finally {
            drawable.recycleNoteActionIconBitmap()
        }
    }

    private companion object {
        const val MAX_KEPT = 32
    }
}
