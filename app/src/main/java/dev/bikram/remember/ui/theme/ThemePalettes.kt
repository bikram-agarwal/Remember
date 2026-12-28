package dev.bikram.remember.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.core.graphics.toColorInt
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamiccolor.ColorSpec
import com.materialkolor.hct.Hct
import com.materialkolor.ktx.toColor
import com.materialkolor.ktx.toHct
import dev.bikram.remember.data.ColorSource
import dev.bikram.remember.data.PaletteStyleOpt

/** Primary seed for DEFAULT and fallback seed for invalid custom / unavailable Material You. */
internal val DefaultSeed = Color(0xFF16A34A)

// SPEC_2026 powers PaletteStyle.Cmf; MaterialKolor automatically falls back to SPEC_2025 for
// TonalSpot/Neutral/Vibrant/Expressive and SPEC_2021 for legacy styles.
internal val RememberColorSpecVersion = ColorSpec.SpecVersion.SPEC_2026

// Since material-kolor 5.0.1 the 2025 spec is fully applied to the curated/custom triplet
// overrides, and those triplets are full-strength seeds (e.g. Ember #F97316): containers - chips,
// tonal buttons, reminder pills, the FAB - came out near the seed itself, far more saturated than the
// app looked through 5.0.0. Scaling the triplet's chroma (hue and tone unchanged) before it seeds the
// scheme calms every role together while keeping the 2025 spec. Wallpaper (Material You) and
// cover-image schemes are untouched. The Settings swatches use the same [forAppliedScheme] so they
// match what gets applied.
// Tuning: the effect is not linear (2025 containers sit at the palette's most chromatic tone), so
// 0.7 lands back on the pre-5.0.1 look (pale light-theme chips); 0.8 is visibly milder; 1.0 = off.
// Kept in parity with FilePipe (Theme.kt, SEED_TRIPLET_CHROMA_SCALE).
private const val SEED_TRIPLET_CHROMA_SCALE = 0.7

private fun Color.withScaledChroma(scale: Double): Color {
    val hct = toHct()
    return hct.withChroma(hct.chroma * scale).toColor()
}

/**
 * Hand-tuned primary/secondary/tertiary triplets. The primary seed drives surfaces,
 * outlines, and error roles; secondary/tertiary slots are then overridden from their
 * own separately seeded schemes.
 */
data class CuratedPalette(
    val primary: Color,
    val secondary: Color,
    val tertiary: Color,
)

/** The triplet as it actually seeds the theme; the Settings swatches draw this too. */
internal fun CuratedPalette.forAppliedScheme(): CuratedPalette =
    CuratedPalette(
        primary = primary.withScaledChroma(SEED_TRIPLET_CHROMA_SCALE),
        secondary = secondary.withScaledChroma(SEED_TRIPLET_CHROMA_SCALE),
        tertiary = tertiary.withScaledChroma(SEED_TRIPLET_CHROMA_SCALE),
    )

enum class ColorSourceSwatchType {
    MATERIAL_YOU,
    SOLID,
    TRIPLET,
}

enum class ColorSourceFallback {
    NONE,
    DEFAULT_SEED_WHEN_UNAVAILABLE,
    DEFAULT_SEED_WHEN_INVALID,
}

data class ColorSourceSpec(
    val source: ColorSource,
    val representativeColor: Color,
    val triplet: CuratedPalette? = null,
    val supportsPaletteStyle: Boolean,
    val swatchType: ColorSourceSwatchType,
    val fallbackBehavior: ColorSourceFallback = ColorSourceFallback.NONE,
)

val colorSourceSpecsInPickerOrder: List<ColorSourceSpec> =
    listOf(
        ColorSourceSpec(
            source = ColorSource.MATERIAL_YOU,
            representativeColor = Color(0xFF9B9DA7),
            supportsPaletteStyle = true,
            swatchType = ColorSourceSwatchType.MATERIAL_YOU,
            fallbackBehavior = ColorSourceFallback.DEFAULT_SEED_WHEN_UNAVAILABLE,
        ),
        ColorSourceSpec(
            source = ColorSource.DEFAULT,
            representativeColor = DefaultSeed,
            triplet = generateTripletForSeed(DefaultSeed),
            supportsPaletteStyle = true,
            swatchType = ColorSourceSwatchType.TRIPLET,
        ),
        curatedColorSourceSpec(
            source = ColorSource.CURATED_EMBER,
            primary = Color(0xFFF97316),
        ),
        curatedColorSourceSpec(
            source = ColorSource.CURATED_GROVE,
            primary = Color(0xFF6B8E23),
        ),
        curatedColorSourceSpec(
            source = ColorSource.CURATED_HONEY,
            primary = Color(0xFFFACC15),
        ),
        curatedColorSourceSpec(
            source = ColorSource.CURATED_OCEAN,
            primary = Color(0xFF0284C7),
        ),
        curatedColorSourceSpec(
            source = ColorSource.CURATED_IRIS,
            primary = Color(0xFF7C3AED),
        ),
        curatedColorSourceSpec(
            source = ColorSource.CURATED_DUSK,
            primary = Color(0xFF6B7280),
        ),
        curatedColorSourceSpec(
            source = ColorSource.CURATED_BERRY,
            primary = Color(0xFFD946EF),
        ),
    )

private val customColorSourceSpec =
    ColorSourceSpec(
        source = ColorSource.CUSTOM,
        representativeColor = DefaultSeed,
        supportsPaletteStyle = true,
        swatchType = ColorSourceSwatchType.SOLID,
        fallbackBehavior = ColorSourceFallback.DEFAULT_SEED_WHEN_INVALID,
    )

private val colorSourceSpecsBySource =
    (colorSourceSpecsInPickerOrder + customColorSourceSpec).associateBy { spec -> spec.source }

private fun curatedColorSourceSpec(
    source: ColorSource,
    primary: Color,
): ColorSourceSpec =
    ColorSourceSpec(
        source = source,
        representativeColor = primary,
        triplet = generateTripletForSeed(primary),
        supportsPaletteStyle = true,
        swatchType = ColorSourceSwatchType.TRIPLET,
    )

fun colorSourceSpecFor(source: ColorSource): ColorSourceSpec =
    colorSourceSpecsBySource[source]
        ?: ColorSourceSpec(
            source = source,
            representativeColor = DefaultSeed,
            supportsPaletteStyle = true,
            swatchType = ColorSourceSwatchType.SOLID,
            fallbackBehavior = ColorSourceFallback.DEFAULT_SEED_WHEN_INVALID,
        )

internal fun colorSourceSeedFor(
    spec: ColorSourceSpec,
    activeCustomHex: String,
): Color =
    when (spec.source) {
        ColorSource.CUSTOM -> {
            val primaryHex = activeCustomHex.split("|").first()
            runCatching { Color(primaryHex.toColorInt()) }
                .getOrElse { spec.representativeColor }
        }
        else -> spec.representativeColor
    }

internal fun PaletteStyleOpt.toLib(tertiarySeedColor: Color? = null): PaletteStyle =
    when (this) {
        PaletteStyleOpt.TONAL_SPOT -> PaletteStyle.TonalSpot
        PaletteStyleOpt.NEUTRAL -> PaletteStyle.Neutral
        PaletteStyleOpt.VIBRANT -> PaletteStyle.Vibrant
        PaletteStyleOpt.EXPRESSIVE -> PaletteStyle.Expressive
        PaletteStyleOpt.CMF -> PaletteStyle.Cmf(tertiarySeedColor = tertiarySeedColor)
        PaletteStyleOpt.RAINBOW -> PaletteStyle.Rainbow
        PaletteStyleOpt.FRUIT_SALAD -> PaletteStyle.FruitSalad
        PaletteStyleOpt.MONOCHROME -> PaletteStyle.Monochrome
        PaletteStyleOpt.FIDELITY -> PaletteStyle.Fidelity
        PaletteStyleOpt.CONTENT -> PaletteStyle.Content
    }

internal fun generateTripletForSeed(primaryColor: Color): CuratedPalette {
    val hct = primaryColor.toHct()
    val hue = hct.hue
    val chroma = hct.chroma
    val tone = hct.tone

    // Secondary: shift hue +20° in HCT, softer chroma (70%, floored when chromatic), gentle tone nudge.
    val secHue = (hue + 20.0) % 360.0
    val secChroma = if (chroma < 16.0) chroma else (chroma * 0.70).coerceIn(24.0, 72.0)
    val secTone =
        if (tone < 50.0) {
            (tone + 4.0).coerceIn(0.0, 100.0)
        } else {
            (tone - 4.0).coerceIn(0.0, 100.0)
        }
    val secondaryColor = Hct.from(secHue, secChroma, secTone).toColor()

    // Tertiary: shift hue -40° in HCT, lively chroma (85%, floored when chromatic), gentle tone nudge.
    val terHue = (hue - 40.0 + 360.0) % 360.0
    val terChroma = if (chroma < 20.0) chroma else (chroma * 0.85).coerceIn(30.0, 84.0)
    val terTone =
        if (tone < 50.0) {
            (tone + 8.0).coerceIn(0.0, 100.0)
        } else {
            (tone - 8.0).coerceIn(0.0, 100.0)
        }
    val tertiaryColor = Hct.from(terHue, terChroma, terTone).toColor()

    return CuratedPalette(primaryColor, secondaryColor, tertiaryColor)
}
