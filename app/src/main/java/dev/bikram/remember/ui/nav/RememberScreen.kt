package dev.bikram.remember.ui.nav

import androidx.navigation3.runtime.NavKey
import dev.bikram.remember.data.NoteKind
import kotlinx.serialization.Serializable

@Serializable
sealed interface RememberScreen : NavKey {
    @Serializable
    data object OnboardingTitle : RememberScreen

    @Serializable
    data object OnboardingPermissions : RememberScreen

    @Serializable
    data object ExternalLaunch : RememberScreen

    @Serializable
    data object Notes : RememberScreen

    @Serializable
    data object History : RememberScreen

    @Serializable
    data object Settings : RememberScreen

    @Serializable
    data class EditContent(
        val id: Long? = null,
        val type: NoteKind? = null,
        val prefill: String = "",
        val forceEdit: Boolean = false,
        val searchQuery: String? = null,
    ) : RememberScreen

    @Serializable
    data object GoogleTasksImport : RememberScreen

    @Serializable
    data class Help(
        val focusSection: String = "",
    ) : RememberScreen

    @Serializable
    data object DevOptions : RememberScreen
}
