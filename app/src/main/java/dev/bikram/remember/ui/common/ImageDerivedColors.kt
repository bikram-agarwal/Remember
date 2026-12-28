package dev.bikram.remember.ui.common

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.animation.core.snap
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import com.materialkolor.ktx.isLight
import com.materialkolor.ktx.toColor
import com.materialkolor.ktx.toHct
import com.materialkolor.material3.ktx.animateColorScheme
import com.materialkolor.material3.rememberDynamicColorScheme
import com.materialkolor.quantize.QuantizerCelebi
import com.materialkolor.score.Score
import dev.bikram.remember.data.PaletteStyleOpt
import dev.bikram.remember.ui.theme.AppShapes
import dev.bikram.remember.ui.theme.AppTypography
import dev.bikram.remember.ui.theme.CMF_SHADING_SCALE
import dev.bikram.remember.ui.theme.LocalIsDark
import dev.bikram.remember.ui.theme.LocalReducedMotion
import dev.bikram.remember.ui.theme.LocalSystemContrastLevel
import dev.bikram.remember.ui.theme.LocalThemeState
import dev.bikram.remember.ui.theme.RememberColorSpecVersion
import dev.bikram.remember.ui.theme.boostContainersForSeedThemes
import dev.bikram.remember.ui.theme.boostOutlineForVisibility
import dev.bikram.remember.ui.theme.tintSurfacesTowardPrimary
import dev.bikram.remember.ui.theme.toLib
import dev.bikram.remember.ui.theme.toOled
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max

data class ImageDerivedColors(
    val seedColor: Color,
    val onImageColor: Color,
    val imageScrimColor: Color,
    val secondarySeedColor: Color? = null,
)

@Composable
fun rememberImageDerivedColors(
    imageUri: String?,
    cacheRevision: Long = 0L,
): ImageDerivedColors? {
    if (imageUri == null) return null
    val context = LocalContext.current
    val cachedSeeds = remember(imageUri, cacheRevision) { ImageColorCache.peek(imageUri, cacheRevision) }
    val extractedSeeds by produceState(initialValue = cachedSeeds, imageUri, cacheRevision, context) {
        if (value == null) {
            value = ImageColorCache.colorsFor(context.applicationContext, imageUri, cacheRevision)
        }
    }
    return remember(extractedSeeds) {
        extractedSeeds?.toImageDerivedColors()
    }
}

/**
 * Mirrors [dev.bikram.remember.ui.theme.RememberColorResolution]: the full tinted [colorScheme]
 * is used by [MaterialExpressiveTheme] for UI components, while [backgroundScheme] (pre-tinting,
 * same as [dev.bikram.remember.ui.theme.RememberColorResolution.backgroundScheme]) is used for
 * the page gradient so that surface containers retain contrast against the background.
 */
data class ImageDerivedColorResolution(
    val colorScheme: ColorScheme,
    val backgroundScheme: ColorScheme,
)

// Quantizer/Score picks the most chromatic pixels in a photo (often HCT chroma 80-110).
// SchemeCmf preserves 100% of seed chroma without clamping, so cap hero-image seeds to keep
// adaptive note pages calm and readable in CMF.
private const val MAX_CMF_IMAGE_SEED_CHROMA = 38.0

private fun Color.withCappedChroma(maxChroma: Double): Color {
    val hct = toHct()
    return if (hct.chroma > maxChroma) hct.withChroma(maxChroma).toColor() else this
}

@Composable
fun rememberImageDerivedColorScheme(imageColors: ImageDerivedColors?): ImageDerivedColorResolution? {
    val seed = imageColors?.seedColor ?: return null
    val darkTheme = LocalIsDark.current
    val themeState = LocalThemeState.current
    val systemContrastLevel = LocalSystemContrastLevel.current
    val blackThemeActive = themeState.blackThemeActive(darkTheme)
    val isCmf = themeState.paletteStyle == PaletteStyleOpt.CMF
    val resolvedSeed =
        remember(seed, isCmf) {
            if (isCmf) seed.withCappedChroma(MAX_CMF_IMAGE_SEED_CHROMA) else seed
        }
    val resolvedSecondarySeed =
        remember(imageColors.secondarySeedColor, isCmf) {
            val secondary = imageColors.secondarySeedColor ?: return@remember null
            if (isCmf) secondary.withCappedChroma(MAX_CMF_IMAGE_SEED_CHROMA) else secondary
        }
    val generated =
        rememberDynamicColorScheme(
            seedColor = resolvedSeed,
            isDark = darkTheme,
            style = themeState.paletteStyle.toLib(tertiarySeedColor = resolvedSecondarySeed),
            isAmoled = blackThemeActive,
            contrastLevel = systemContrastLevel,
            specVersion = RememberColorSpecVersion,
        )
    val effectiveShading =
        themeState.effectiveShadingIntensity(blackThemeActive) * if (isCmf) CMF_SHADING_SCALE else 1f
    return remember(generated, darkTheme, blackThemeActive, effectiveShading, isCmf) {
        val base = if (blackThemeActive) generated.toOled() else generated
        val shaded =
            if (!blackThemeActive) {
                base.tintSurfacesTowardPrimary(darkTheme, effectiveShading)
            } else {
                base
            }
        val themed =
            if (isCmf) {
                shaded.boostOutlineForVisibility(darkTheme)
            } else {
                shaded
                    .boostOutlineForVisibility(darkTheme)
                    .boostContainersForSeedThemes(darkTheme)
            }
        val backgroundScheme =
            if (isCmf) {
                base.copy(primaryContainer = base.secondaryContainer)
            } else {
                base
            }
        ImageDerivedColorResolution(
            colorScheme = themed,
            backgroundScheme = backgroundScheme,
        )
    }
}

/**
 * Applies the image-derived theme as a [MaterialExpressiveTheme] override only when [resolution]
 * is non-null. Pass-through when null so imageless notes use the parent theme unchanged.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun NoteAdaptiveTheme(
    resolution: ImageDerivedColorResolution?,
    content: @Composable () -> Unit,
) {
    if (resolution != null) {
        val motionScheme = remember { MotionScheme.expressive() }
        val reducedMotion = LocalReducedMotion.current
        val colorAnimationSpec =
            remember(reducedMotion, motionScheme) {
                if (reducedMotion) snap() else motionScheme.defaultEffectsSpec<Color>()
            }
        val animatedScheme =
            animateColorScheme(
                colorScheme = resolution.colorScheme,
                animationSpec = { colorAnimationSpec },
            )
        MaterialExpressiveTheme(
            colorScheme = animatedScheme,
            motionScheme = motionScheme,
            shapes = AppShapes,
            typography = AppTypography,
            content = content,
        )
    } else {
        content()
    }
}

private data class ImageSeedColors(
    val primaryColorInt: Int,
    val secondaryColorInt: Int? = null,
)

private object ImageColorCache {
    private val cache = LruCache<String, ImageSeedColors>(64)

    fun peek(
        imageUri: String,
        cacheRevision: Long,
    ): ImageSeedColors? = cache.get("$imageUri#$cacheRevision")

    suspend fun colorsFor(
        context: Context,
        imageUri: String,
        cacheRevision: Long,
    ): ImageSeedColors? {
        val key = "$imageUri#$cacheRevision"
        cache.get(key)?.let { return it }
        val extracted = extractImageSeedColors(context, imageUri) ?: return null
        cache.put(key, extracted)
        return extracted
    }
}

private suspend fun extractImageSeedColors(
    context: Context,
    imageUri: String,
): ImageSeedColors? =
    withContext(Dispatchers.IO) {
        runCatching {
            val uri = imageUri.toUri()
            val bounds =
                BitmapFactory.Options().apply {
                    inJustDecodeBounds = true
                }
            context.contentResolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(input, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

            val decodeOptions =
                BitmapFactory.Options().apply {
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                    inSampleSize = sampleSizeFor(bounds.outWidth, bounds.outHeight, targetSide = 112)
                }
            val bitmap =
                context.contentResolver.openInputStream(uri)?.use { input ->
                    BitmapFactory.decodeStream(input, null, decodeOptions)
                } ?: return@runCatching null

            try {
                bitmap.extractSeedColors()
            } finally {
                bitmap.recycle()
            }
        }.getOrNull()
    }

private fun sampleSizeFor(
    width: Int,
    height: Int,
    targetSide: Int,
): Int {
    var sample = 1
    val largest = max(width, height)
    while (largest / (sample * 2) >= targetSide) {
        sample *= 2
    }
    return sample
}

private const val MAX_QUANTIZED_COLORS = 128

private fun Bitmap.extractSeedColors(): ImageSeedColors? {
    if (width <= 0 || height <= 0) return null
    val pixels = IntArray(width * height)
    getPixels(pixels, 0, width, 0, 0, width, height)
    val quantized = QuantizerCelebi.quantize(pixels, MAX_QUANTIZED_COLORS)
    if (quantized.isEmpty()) return null
    val scored = Score.score(quantized, 2, 0, true).filter { colorInt -> colorInt != 0 }
    val primarySeed = scored.firstOrNull()
    if (primarySeed != null) {
        val secondarySeed = scored.getOrNull(1)?.takeIf { colorInt -> colorInt != primarySeed }
        return ImageSeedColors(primaryColorInt = primarySeed, secondaryColorInt = secondarySeed)
    }
    val fallbackSeed =
        Score
            .score(quantized, 1, 0, false)
            .firstOrNull()
            ?.takeIf { colorInt -> colorInt != 0 }
            ?: quantized.maxByOrNull { entry -> entry.value }?.key
            ?: return null
    return ImageSeedColors(primaryColorInt = fallbackSeed)
}

private fun ImageSeedColors.toImageDerivedColors(): ImageDerivedColors {
    val primaryColor = Color(primaryColorInt)
    val onImage = readableContentFor(primaryColor)
    return ImageDerivedColors(
        seedColor = primaryColor,
        onImageColor = onImage,
        imageScrimColor = if (onImage.isLight()) Color.Black else Color.White,
        secondarySeedColor = secondaryColorInt?.let(::Color),
    )
}

private fun readableContentFor(background: Color): Color =
    if (background.isLight()) {
        Color(0xFF1C1B1F)
    } else {
        Color(0xFFF3EFF7)
    }
