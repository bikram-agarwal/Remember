package dev.bikram.remember.ui.theme

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import com.kyant.backdrop.backdrops.LayerBackdrop
import dev.bikram.remember.data.NotesUiState
import dev.bikram.remember.data.ThemeState

val LocalSnackbarHostState = staticCompositionLocalOf<SnackbarHostState> { error("No SnackbarHostState provided") }

data class ProgressiveBlurStyle(
    val topHeightPx: Float,
    val bottomHeightPx: Float,
    val blurRadius: Float,
    val overlayAlpha: Float,
    val overlayAlphaBottom: Float,
    /** Top-edge blur curve exponent; lower values keep blur stronger over overlaid chrome. */
    val topBlurProgressPower: Float = 2.5f,
)

val LocalProgressiveBlurStyle = staticCompositionLocalOf<ProgressiveBlurStyle?> { null }

val LocalUseGradient = compositionLocalOf { false }

data class GradientBackgroundColors(
    val pageBackground: Color,
    val gradientBase: Color,
    val gradientTop: Color,
)

val LocalGradientBackgroundColors =
    compositionLocalOf {
        GradientBackgroundColors(
            pageBackground = Color.Unspecified,
            gradientBase = Color.Unspecified,
            gradientTop = Color.Unspecified,
        )
    }

val LocalHeroOnCards = compositionLocalOf { false }

/** When false, note cards show the title and metadata only. Defaults to showing content. */
val LocalShowNoteContentOnCards = compositionLocalOf { true }

val LocalAdaptiveNoteThemes = compositionLocalOf { true }

/**
 * Notes UI preferences, already collected. Provided from [RememberTheme] so settings can read them
 * on first composition.
 */
val LocalNotesUiState = compositionLocalOf { NotesUiState() }

val LocalBlurBars = compositionLocalOf { true }

val LocalLiquidGlass = compositionLocalOf { false }

/**
 * Shared [LayerBackdrop] capturing the scrolling/background content behind floating chrome
 * (bottom nav pill, FABs, alert bars, selection bars). Null when Liquid Glass is disabled or
 * outside a backdrop host.
 */
val LocalLiquidGlassBackdrop = compositionLocalOf<LayerBackdrop?> { null }

/**
 * Root Activity-window backdrop captured at the top of [RememberTheme] for separate-window
 * overlays (`DropdownMenuPopup`, etc.) that render outside the Activity's draw pass. Never attach
 * to in-window Activity children (that would recurse); in-window chrome uses
 * [LocalLiquidGlassBackdrop].
 */
data class WindowLiquidGlassBackdrop(
    val layerBackdrop: LayerBackdrop,
    val coordinates: State<LayoutCoordinates?>,
    /** Ref-count of mounted cross-window glass popups so the root layer only records when needed. */
    val activePopupCount: MutableIntState,
    /** Incremented when the Activity window redraws while a popup is open so popups stay live. */
    val redrawVersion: MutableIntState,
)

val LocalLiquidGlassWindowBackdrop = compositionLocalOf<WindowLiquidGlassBackdrop?> { null }

val LocalUseEnhancedShading = compositionLocalOf { false }

val LocalReducedMotion = compositionLocalOf { false }

/**
 * The full, already-collected [ThemeState]. Provided once from RememberTheme so downstream
 * screens (Settings, etc.) can read it synchronously on first composition — no flash from
 * default values → DataStore-backed values.
 */
val LocalThemeState = compositionLocalOf { ThemeState() }
