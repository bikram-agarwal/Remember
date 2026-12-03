package dev.bikram.remember.webcompanion

import android.graphics.BitmapFactory
import dev.bikram.remember.data.AppMediaStorage
import dev.bikram.remember.data.MediaCopyResult
import java.io.File

/**
 * Where a file uploaded from the browser ends up. The API only talks to this, so it can be tested without a phone;
 * [AppWebMediaStore] is the real one, over the same storage the phone's own "add picture" and "attach file" use
 * (so the "compress images" setting applies to uploads too).
 *
 * Every function takes ownership of the [file] it is given: it is moved into the app's storage, or deleted.
 */
interface WebMediaStore {
    /** Whether [file] is a picture the phone can decode (a hero must be; this is what keeps SVG and renamed files out). */
    fun isPicture(file: File): Boolean

    /** Stores [file] as a note's cover picture and returns its URI, or null if it couldn't be saved. */
    suspend fun saveHero(
        file: File,
        mimeType: String?,
    ): String?

    /** Stores [file] as an attachment of [noteId]; null if it couldn't be saved. */
    suspend fun saveAttachment(
        noteId: Long,
        file: File,
        displayName: String,
        mimeType: String?,
    ): MediaCopyResult?
}

class AppWebMediaStore(
    private val storage: AppMediaStorage,
) : WebMediaStore {
    override fun isPicture(file: File): Boolean {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        return bounds.outWidth > 0 && bounds.outHeight > 0
    }

    override suspend fun saveHero(
        file: File,
        mimeType: String?,
    ): String? = storage.promoteStagedFileToHero(file, mimeType)

    override suspend fun saveAttachment(
        noteId: Long,
        file: File,
        displayName: String,
        mimeType: String?,
    ): MediaCopyResult? =
        // A failed copy hands back the (already deleted) upload as if it were stored; a row pointing at it would be a dead link.
        storage.promoteStagedFileToAttachment(noteId, file, displayName, mimeType).takeIf { copied -> copied.copiedToAppStorage }
}
