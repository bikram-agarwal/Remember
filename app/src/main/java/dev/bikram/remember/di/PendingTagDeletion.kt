package dev.bikram.remember.di

import kotlinx.coroutines.flow.MutableStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Hand-off when the user taps "Show notes" from the delete-tag confirmation dialog inside an
 * editor. `HomeViewModel` consumes the tag name once, filters Home to that tag, and keeps a
 * sticky delete snackbar pinned at the bottom until the user confirms or dismisses it.
 */
@Singleton
class PendingTagDeletion
    @Inject
    constructor() {
        val tagName = MutableStateFlow<String?>(null)

        fun offer(tag: String) {
            val trimmed = tag.trim()
            if (trimmed.isNotBlank()) tagName.value = trimmed
        }
    }
