package dev.bikram.remember.webcompanion

import android.content.Intent

/**
 * The system share sheet for [text] as plain text: the browser address or the pairing PIN, from Settings and from the
 * server's notification alike.
 */
internal fun sharePlainTextChooser(
    text: String,
    chooserTitle: String,
): Intent {
    val send =
        Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
    return Intent.createChooser(send, chooserTitle)
}
