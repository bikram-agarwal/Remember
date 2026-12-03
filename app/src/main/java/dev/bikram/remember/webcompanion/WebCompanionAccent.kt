package dev.bikram.remember.webcompanion

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import dev.bikram.remember.data.ColorSource
import dev.bikram.remember.data.ThemeState
import dev.bikram.remember.ui.theme.DefaultSeed
import dev.bikram.remember.ui.theme.colorSourceSeedFor
import dev.bikram.remember.ui.theme.colorSourceSpecFor
import dev.bikram.remember.ui.theme.forAppliedScheme
import dev.bikram.remember.ui.theme.parseCustomTriplet

/**
 * The phone's accent colour as "#RRGGBB", for the browser to build its palette from.
 *
 * It follows the same source rules as `rememberResolvedColorScheme` (the phone's own theme
 * resolution, which is @Composable and so can't run here): Material You uses the wallpaper's primary,
 * a curated or custom triplet uses its chroma-scaled primary, anything else uses its seed.
 * [materialYouPrimary] is a lambda because reading the wallpaper colours needs an Android context.
 */
internal fun webAccentHex(
    themeState: ThemeState,
    materialYouPrimary: () -> Color?,
): String {
    val spec = colorSourceSpecFor(themeState.colorSource)
    val accent: Color =
        if (spec.source == ColorSource.MATERIAL_YOU) {
            materialYouPrimary() ?: DefaultSeed
        } else {
            val triplet =
                when {
                    spec.triplet != null -> spec.triplet
                    spec.source == ColorSource.CUSTOM -> parseCustomTriplet(themeState.activeCustomSeed)
                    else -> null
                }
            triplet?.forAppliedScheme()?.primary ?: colorSourceSeedFor(spec, themeState.activeCustomSeed)
        }
    return "#%06X".format(accent.toArgb() and 0xFFFFFF)
}

/**
 * Whether the page should use the phone's pure-black dark theme: the "Use pure black dark theme" switch, which the
 * phone itself only honours while its UI is dark and its theme mode isn't Light. The browser has its own light/dark
 * switch, so the page applies this only while it is in dark mode; here it is asked as "if dark".
 */
internal fun webPureBlack(themeState: ThemeState): Boolean = themeState.blackThemeActive(isDarkTheme = true)
