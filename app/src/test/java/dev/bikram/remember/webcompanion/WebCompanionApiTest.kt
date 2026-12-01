package dev.bikram.remember.webcompanion

import dev.bikram.remember.data.NoteEntity
import dev.bikram.remember.data.NoteKind
import dev.bikram.remember.data.Visibility
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebCompanionApiTest {
    @Test
    fun secretAndLegacyLockedNotesRespectIncludeSecretFlag() {
        val normalNote = sampleNote(locked = false, visibility = Visibility.DEFAULT)
        val lockedNote = sampleNote(locked = true, visibility = Visibility.DEFAULT)
        val secretNote = sampleNote(locked = false, visibility = Visibility.SECRET)

        assertTrue(WebCompanionApi.isNoteAccessible(normalNote, includeSecret = false))
        assertFalse(WebCompanionApi.isNoteAccessible(lockedNote, includeSecret = false))
        assertFalse(WebCompanionApi.isNoteAccessible(secretNote, includeSecret = false))

        assertTrue(WebCompanionApi.isNoteAccessible(lockedNote, includeSecret = true))
        assertTrue(WebCompanionApi.isNoteAccessible(secretNote, includeSecret = true))
    }

    @Test
    fun mimeTypeMappingCoversPwaAssets() {
        assertEquals("text/html; charset=utf-8", WebCompanionApi.mimeTypeForPath("index.html"))
        assertEquals("text/css; charset=utf-8", WebCompanionApi.mimeTypeForPath("styles.css"))
        assertEquals("application/javascript; charset=utf-8", WebCompanionApi.mimeTypeForPath("app.js"))
        assertEquals("application/manifest+json; charset=utf-8", WebCompanionApi.mimeTypeForPath("manifest.webmanifest"))
        assertEquals("image/svg+xml", WebCompanionApi.mimeTypeForPath("icon.svg"))
        assertEquals("font/ttf", WebCompanionApi.mimeTypeForPath("fonts/material_symbols_rounded.ttf"))
    }

    @Test
    fun pinAndSessionTokenGeneratorsProduceValidFormats() {
        val pin = WebCompanionPrefs.generatePin()
        val token = WebCompanionPrefs.generateSessionToken()
        assertEquals(6, pin.length)
        assertTrue(pin.all { ch -> ch.isDigit() })
        assertEquals(48, token.length)
        assertTrue(token.all { ch -> ch in '0'..'9' || ch in 'a'..'f' })
    }

    private fun sampleNote(
        locked: Boolean,
        visibility: Visibility,
    ): NoteEntity =
        NoteEntity(
            id = 1L,
            kind = NoteKind.NOTE,
            title = "Test",
            body = "Body",
            colorIndex = 0,
            starred = false,
            trashed = false,
            createdAt = 1000L,
            updatedAt = 1000L,
            locked = locked,
            visibility = visibility,
        )
}
