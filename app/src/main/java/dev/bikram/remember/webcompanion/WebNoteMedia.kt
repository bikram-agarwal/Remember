package dev.bikram.remember.webcompanion

import dev.bikram.remember.data.NoteAction
import dev.bikram.remember.data.NoteRepository
import dev.bikram.remember.data.NoteWithItems

/**
 * A note's pictures and files for the browser: its cover, an attachment, and the picture an action shows on the phone.
 * Each is found through the same check as the note itself, so a note the browser may not see has no media either, and
 * the answer is the same "not found" as for a note that doesn't exist.
 */
internal class WebNoteMedia(
    private val noteRepository: NoteRepository,
    private val includeSecretNotes: () -> Boolean,
    private val mediaReader: (String) -> Pair<ByteArray, String>?,
    private val actionIcon: suspend (NoteAction) -> ByteArray?,
) {
    suspend fun hero(noteId: Long): HttpResponse {
        val existing = visibleNote(noteId) ?: return HttpResponse.error(404, "Note not found")
        val uriString = existing.note.pictureUri ?: return HttpResponse.error(404, "No hero image")
        val media = mediaReader(uriString) ?: return HttpResponse.error(404, "Media unavailable")
        return response(media.first, media.second, downloadName = null)
    }

    suspend fun attachment(
        noteId: Long,
        attachmentId: Long,
    ): HttpResponse {
        val existing = visibleNote(noteId) ?: return HttpResponse.error(404, "Note not found")
        val attachment =
            existing.attachments.firstOrNull { candidate -> candidate.id == attachmentId }
                ?: return HttpResponse.error(404, "Attachment not found")
        val media = mediaReader(attachment.uri) ?: return HttpResponse.error(404, "Attachment unavailable")
        return response(media.first, attachment.mimeType ?: media.second, downloadName = attachment.displayName)
    }

    /** The picture of the note's [index]th action, as the phone draws it (a contact's avatar, an app's or a shortcut's icon). */
    suspend fun actionPicture(
        noteId: Long,
        index: Int,
    ): HttpResponse {
        val existing = visibleNote(noteId) ?: return HttpResponse.error(404, "Note not found")
        val action = existing.note.actions.getOrNull(index) ?: return HttpResponse.error(404, "No such action")
        val png = actionIcon(action) ?: return HttpResponse.error(404, "No icon")
        return response(png, "image/png", downloadName = null)
    }

    private suspend fun visibleNote(noteId: Long): NoteWithItems? {
        val found = noteRepository.get(noteId) ?: return null
        return found.takeIf { WebCompanionApi.isNoteAccessible(it.note, includeSecretNotes()) }
    }

    /**
     * Media is served from the same origin as the app (and its stored token), so it must never be
     * able to run script: the `sandbox` CSP neutralises HTML/SVG, and anything that is not an image
     * is forced to download instead of rendering inline.
     */
    private fun response(
        bytes: ByteArray,
        contentType: String,
        downloadName: String?,
    ): HttpResponse {
        val headers = mutableMapOf("Content-Security-Policy" to "sandbox")
        if (!contentType.startsWith("image/")) {
            headers["Content-Disposition"] = "attachment; filename=\"${safeDownloadName(downloadName)}\""
        }
        return HttpResponse.bytes(bytes, contentType, cacheControl = "private, max-age=300", extraHeaders = headers)
    }

    private fun safeDownloadName(raw: String?): String {
        val cleaned =
            raw.orEmpty().map { ch -> if (ch.code in 0x20..0x7E && ch != '"' && ch != '\\') ch else '_' }.joinToString("")
        return cleaned.ifBlank { "attachment" }
    }
}
