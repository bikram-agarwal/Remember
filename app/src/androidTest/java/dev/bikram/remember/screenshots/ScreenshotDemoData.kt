package dev.bikram.remember.screenshots

import android.content.Context
import dev.bikram.remember.BuildConfig
import dev.bikram.remember.data.ColorSource
import dev.bikram.remember.data.GroupBy
import dev.bikram.remember.data.IconPickerPrefs
import dev.bikram.remember.data.NoteLayoutMode
import dev.bikram.remember.data.PaletteStyleOpt
import dev.bikram.remember.data.SortDir
import dev.bikram.remember.data.SortKey
import dev.bikram.remember.data.ThemeMode
import dev.bikram.remember.data.UpdateCheckSchedule
import dev.bikram.remember.data.ViewOptions
import dev.bikram.remember.di.DevOptionsDependenciesEntryPoint
import dev.bikram.remember.ui.settings.seedSettingsCollapsedSectionKeysForScreenshots

internal data class DemoThemeConfig(
    val themeMode: ThemeMode = ThemeMode.LIGHT,
    val useBlackTheme: Boolean = false,
    val colorSource: ColorSource = ColorSource.DEFAULT,
    val paletteStyle: PaletteStyleOpt = PaletteStyleOpt.TONAL_SPOT,
    val customSeeds: List<String> = emptyList(),
    val activeCustomSeed: String = "",
    val noteLayoutMode: NoteLayoutMode = NoteLayoutMode.LIST,
    /** Tint an open note's page from its cover image (off = same colours as the list pane). */
    val adaptiveNoteThemes: Boolean = true,
    val liquidGlass: Boolean? = null,
    val developerOptionsEnabled: Boolean = false,
)

internal object ScreenshotDemoData {
    suspend fun resetAndConfigureEnvironment(
        context: Context,
        deps: DevOptionsDependenciesEntryPoint,
        themeConfig: DemoThemeConfig,
    ) {
        deps.noteRepository().deleteAllNotes()
        // Starred icons/emojis would add a "Favorites" row to the icon picker shots.
        val iconPickerPrefs = IconPickerPrefs(context.applicationContext)
        iconPickerPrefs.setStarredIconKeys(emptyList())
        iconPickerPrefs.setStarredEmojis(emptyList())
        deps.lockPrefs().reset()
        deps.notesUiPrefs().reset()
        deps.interactionPrefs().reset()
        deps.reminderPrefs().reset()
        deps.defaultNotePrefs().reset()
        deps.quickCapturePrefs().reset()
        deps.backupPrefs().reset()
        deps.devModePrefs().setEnabled(themeConfig.developerOptionsEnabled)

        deps.onboardingPrefs().markIntroSeen()
        deps.updatePrefs().reset()
        deps.updatePrefs().setUpdateCheckSchedule(UpdateCheckSchedule.NEVER)
        deps.updatePrefs().setLastSeenAppVersion(BuildConfig.VERSION_NAME)

        val themePrefs = deps.themePrefs()
        themePrefs.reset()
        themePrefs.setThemeMode(themeConfig.themeMode)
        themePrefs.setUseBlackTheme(themeConfig.useBlackTheme)
        themePrefs.setPaletteStyle(themeConfig.paletteStyle)
        themeConfig.liquidGlass?.let { enabled ->
            themePrefs.setLiquidGlass(enabled)
        }
        themeConfig.customSeeds.forEach { seedHex ->
            themePrefs.addCustomSeed(seedHex)
        }
        if (themeConfig.colorSource == ColorSource.CUSTOM && themeConfig.activeCustomSeed.isNotBlank()) {
            themePrefs.setActiveCustomSeed(themeConfig.activeCustomSeed)
        } else {
            themePrefs.setColorSource(themeConfig.colorSource)
        }

        deps.notesUiPrefs().setAdaptiveNoteThemes(themeConfig.adaptiveNoteThemes)
        deps.notesUiPrefs().setHeroOnCards(true)
        deps.notesUiPrefs().setShowNoteContentOnCards(true)

        deps.viewOptionsPrefs().setViewOptions(
            ViewOptions(
                sortKey = SortKey.REMINDER,
                sortDir = SortDir.ASC,
                groupBy = GroupBy.DATE,
                noteLayoutMode = themeConfig.noteLayoutMode,
            ),
        )
        // Settings starts fully collapsed on a cold start (the state is no longer persisted), so seed the
        // store-listing look: only Appearance, Notifications and the web companion open.
        seedSettingsCollapsedSectionKeysForScreenshots(
            setOf("notes_ui", "defaults", "interaction", "security", "backup", "updates"),
        )
    }
}
