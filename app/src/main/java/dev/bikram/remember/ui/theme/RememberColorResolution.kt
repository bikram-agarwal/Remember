package dev.bikram.remember.ui.theme

import android.content.Context
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.core.graphics.toColorInt
import com.materialkolor.Contrast
import com.materialkolor.material3.rememberDynamicColorScheme
import dev.bikram.remember.data.ColorSource
import dev.bikram.remember.data.PaletteStyleOpt
import dev.bikram.remember.data.ThemeState

// SchemeCmf (SPEC_2026) already tints neutral surfaces at 0.2x seed chroma and places containers
// at high chroma, so full-strength surface tinting and container boosting double-stack saturation.
// Kept in parity with FilePipe (Theme.kt, CMF_SHADING_SCALE).
internal const val CMF_SHADING_SCALE = 0.45f

internal data class WallpaperSeedColors(
    val primary: Color,
    val secondary: Color? = null,
)

internal data class RememberColorResolution(
    val colorScheme: ColorScheme,
    val backgroundScheme: ColorScheme,
)

@Composable
internal fun rememberResolvedColorScheme(
    context: Context,
    themeState: ThemeState,
    darkTheme: Boolean,
    black: Boolean,
    contrastLevel: Double = Contrast.Default.value,
    wallpaperSeedColors: WallpaperSeedColors? = null,
): RememberColorResolution {
    val configuration = LocalConfiguration.current
    val spec = colorSourceSpecFor(themeState.colorSource)
    val materialYouAvailable = spec.source == ColorSource.MATERIAL_YOU
    val useNativeMaterialYou =
        materialYouAvailable &&
            (themeState.paletteStyle == PaletteStyleOpt.TONAL_SPOT || wallpaperSeedColors == null)
    // Curated or custom triplet, chroma-scaled exactly as the swatches show it (see forAppliedScheme).
    val appliedTriplet =
        remember(spec.source, spec.triplet, themeState.activeCustomSeed) {
            val sourceTriplet =
                when {
                    materialYouAvailable -> null
                    spec.triplet != null -> spec.triplet
                    spec.source == ColorSource.CUSTOM -> parseCustomTriplet(themeState.activeCustomSeed)
                    else -> null
                }
            sourceTriplet?.forAppliedScheme()
        }
    val base =
        when {
            useNativeMaterialYou ->
                remember(context, configuration, darkTheme) {
                    if (darkTheme) {
                        dynamicDarkColorScheme(context)
                    } else {
                        dynamicLightColorScheme(context)
                    }
                }
            materialYouAvailable && wallpaperSeedColors != null ->
                rememberDynamicColorScheme(
                    seedColor = wallpaperSeedColors.primary,
                    isDark = darkTheme,
                    style = themeState.paletteStyle.toLib(tertiarySeedColor = wallpaperSeedColors.secondary),
                    isAmoled = black,
                    contrastLevel = contrastLevel,
                    specVersion = RememberColorSpecVersion,
                )
            appliedTriplet != null -> rememberCuratedColorScheme(appliedTriplet, themeState, darkTheme, black, contrastLevel)
            else -> rememberSeededColorScheme(spec, themeState, darkTheme, black, contrastLevel)
        }
    val isCmf = themeState.paletteStyle == PaletteStyleOpt.CMF
    val effectiveShading =
        themeState.effectiveShadingIntensity(black) * if (isCmf) CMF_SHADING_SCALE else 1f
    // Memoize the derived ColorSchemes so animateColorScheme's updateTransition sees the same
    // ColorScheme reference across recompositions (ColorScheme uses reference equality).
    return remember(base, darkTheme, black, effectiveShading, useNativeMaterialYou, isCmf) {
        val oledAdjusted = if (black) base.toOled() else base
        val tinted =
            if (!black) {
                oledAdjusted.tintSurfacesTowardPrimary(darkTheme, effectiveShading)
            } else {
                oledAdjusted
            }
        val themed =
            when {
                useNativeMaterialYou -> {
                    tinted.separateMaterialYouSecondaryContainerWhenNeeded(dark = darkTheme)
                }

                isCmf -> {
                    tinted.boostOutlineForVisibility(darkTheme)
                }

                else -> {
                    tinted
                        .boostOutlineForVisibility(darkTheme)
                        .boostContainersForSeedThemes(darkTheme)
                }
            }
        // CMF primaryContainer sits at mid-bright tone (~47-64) even in dark mode; use its calmer
        // secondaryContainer for the full-page gradient wash while keeping UI containers intact.
        val backgroundScheme =
            if (isCmf) {
                oledAdjusted.copy(primaryContainer = oledAdjusted.secondaryContainer)
            } else {
                oledAdjusted
            }
        RememberColorResolution(
            colorScheme = themed,
            backgroundScheme = backgroundScheme,
        )
    }
}

@Composable
private fun rememberCuratedColorScheme(
    curated: CuratedPalette,
    themeState: ThemeState,
    darkTheme: Boolean,
    black: Boolean,
    contrastLevel: Double,
): ColorScheme {
    val style = themeState.paletteStyle.toLib(tertiarySeedColor = curated.tertiary)
    val tripletOverrides =
        curated.takeIf { themeState.paletteStyle == PaletteStyleOpt.TONAL_SPOT }
    return rememberDynamicColorScheme(
        seedColor = curated.primary,
        isDark = darkTheme,
        primary = tripletOverrides?.primary,
        secondary = tripletOverrides?.secondary,
        tertiary = tripletOverrides?.tertiary,
        style = style,
        isAmoled = black,
        contrastLevel = contrastLevel,
        specVersion = RememberColorSpecVersion,
    )
}

@Composable
private fun rememberSeededColorScheme(
    spec: ColorSourceSpec,
    themeState: ThemeState,
    darkTheme: Boolean,
    black: Boolean,
    contrastLevel: Double,
): ColorScheme {
    val seed =
        when (spec.fallbackBehavior) {
            ColorSourceFallback.DEFAULT_SEED_WHEN_UNAVAILABLE -> DefaultSeed
            ColorSourceFallback.DEFAULT_SEED_WHEN_INVALID,
            ColorSourceFallback.NONE,
            -> colorSourceSeedFor(spec, themeState.activeCustomSeed)
        }
    return rememberDynamicColorScheme(
        seedColor = seed,
        isDark = darkTheme,
        style = themeState.paletteStyle.toLib(),
        isAmoled = black,
        contrastLevel = contrastLevel,
        specVersion = RememberColorSpecVersion,
    )
}

internal fun parseCustomTriplet(activeCustomSeed: String): CuratedPalette? {
    if (activeCustomSeed.isBlank()) return null
    val parts = activeCustomSeed.split("|")
    val primaryHex = parts.getOrNull(0) ?: return null
    val primaryColor = runCatching { Color(primaryHex.toColorInt()) }.getOrNull() ?: return null

    if (parts.size >= 3) {
        val secondaryHex = parts[1]
        val tertiaryHex = parts[2]
        val secondaryColor = runCatching { Color(secondaryHex.toColorInt()) }.getOrNull()
        val tertiaryColor = runCatching { Color(tertiaryHex.toColorInt()) }.getOrNull()
        if (secondaryColor != null && tertiaryColor != null) {
            return CuratedPalette(primaryColor, secondaryColor, tertiaryColor)
        }
    }
    return generateTripletForSeed(primaryColor)
}
