package dev.bikram.remember.ui.modifiers

import android.annotation.SuppressLint
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import dev.bikram.remember.ui.theme.LocalBlurBars
import dev.bikram.remember.ui.theme.LocalLiquidGlass
import dev.bikram.remember.ui.theme.ProgressiveBlurStyle

// 1D separable Gaussian pass run horizontally then vertically via RenderEffect.createChainEffect.
// Scales sample offsets continuously down to 0 px so there is no hard 1 px step/cliff (unlike
// Compose 1.14.0-alpha03's built-in BlurShaders which floors radius and cuts off at r < 1.0).
private val dualEdgeSeparableBlurAgsl =
    """
    uniform shader content;
    uniform float2 direction;
    uniform float2 contentSize;
    uniform float blurRadius;
    uniform float topHeight;
    uniform float bottomHeight;
    uniform float topBlurProgressPower;

    half4 main(float2 fragCoord) {
        float topProgress = topHeight > 0.0
            ? 1.0 - clamp(fragCoord.y / topHeight, 0.0, 1.0)
            : 0.0;
        float bottomProgress = bottomHeight > 0.0
            ? 1.0 - clamp((contentSize.y - fragCoord.y) / bottomHeight, 0.0, 1.0)
            : 0.0;

        // Higher exponent = blur stays low longer and only ramps up near the edge,
        // which avoids the "solid halo" look when the band is tall.
        float topBlur = topProgress > 0.0 ? pow(topProgress, topBlurProgressPower) : 0.0;
        float bottomBlur = bottomProgress > 0.0 ? pow(bottomProgress, 2.5) : 0.0;
        float radius = max(topBlur, bottomBlur) * blurRadius;

        if (radius <= 0.001) {
            return content.eval(fragCoord);
        }

        const int SAMPLES = 12;

        // Only apply subtle sub-step jitter once tap spacing grows wide enough to risk faint
        // banding on thin strokes; keep the fade-out zone (< 16 px) noise-free.
        float jitterAmount = smoothstep(16.0, 48.0, radius) * 0.4;
        float dither = fract(sin(dot(fragCoord, float2(12.9898, 78.233))) * 43758.5453) - 0.5;
        float jitter = dither * jitterAmount;

        float2 maxCoord = max(contentSize - float2(0.5), float2(0.5));
        half4 accum = content.eval(fragCoord);
        float weightSum = 1.0;

        for (int i = 1; i <= SAMPLES; i++) {
            float tPos = (float(i) + jitter) / float(SAMPLES);
            float tNeg = (float(i) - jitter) / float(SAMPLES);

            float weightPos = exp(-3.0 * tPos * tPos);
            float weightNeg = exp(-3.0 * tNeg * tNeg);

            float2 posCoord = clamp(fragCoord + direction * (tPos * radius), float2(0.5), maxCoord);
            float2 negCoord = clamp(fragCoord - direction * (tNeg * radius), float2(0.5), maxCoord);

            accum += content.eval(posCoord) * weightPos;
            accum += content.eval(negCoord) * weightNeg;
            weightSum += weightPos + weightNeg;
        }

        return accum / weightSum;
    }
    """.trimIndent()

fun Modifier.progressiveBlur(
    blurRadius: Float,
    topHeight: Float = 0f,
    bottomHeight: Float = 0f,
    showGradientOverlay: Boolean = true,
    overlayAlpha: Float = 0.28f,
    overlayAlphaBottom: Float = overlayAlpha,
    topBlurProgressPower: Float = 2.5f,
    topAlphaMultiplier: Float = 1f,
    bottomAlphaMultiplier: Float = 1f,
): Modifier =
    composed {
        val surfaceContainer = MaterialTheme.colorScheme.surfaceContainer
        val finalAlphaTop = (if (blurRadius <= 0f) 1.0f else overlayAlpha) * topAlphaMultiplier
        val finalAlphaBottom = (if (blurRadius <= 0f) 1.0f else overlayAlphaBottom) * bottomAlphaMultiplier

        val overlayColorTop =
            remember(surfaceContainer, finalAlphaTop) {
                surfaceContainer.copy(alpha = finalAlphaTop)
            }
        val overlayColorBottom =
            remember(surfaceContainer, finalAlphaBottom) {
                surfaceContainer.copy(alpha = finalAlphaBottom)
            }

        val blurModifier =
            if (
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                blurRadius > 0f &&
                (topHeight > 0f || bottomHeight > 0f)
            ) {
                val horizontalShader = remember { RuntimeShader(dualEdgeSeparableBlurAgsl) }
                val verticalShader = remember { RuntimeShader(dualEdgeSeparableBlurAgsl) }
                Modifier.graphicsLayer {
                    val activeTopHeight = (topHeight * topAlphaMultiplier).coerceAtLeast(0f)
                    val activeBottomHeight = (bottomHeight * bottomAlphaMultiplier).coerceAtLeast(0f)
                    if (
                        (activeTopHeight <= 0f && activeBottomHeight <= 0f) ||
                        size.width <= 0f ||
                        size.height <= 0f
                    ) {
                        renderEffect = null
                        return@graphicsLayer
                    }
                    horizontalShader.setFloatUniform("direction", 1f, 0f)
                    horizontalShader.setFloatUniform("contentSize", size.width, size.height)
                    horizontalShader.setFloatUniform("blurRadius", blurRadius)
                    horizontalShader.setFloatUniform("topHeight", activeTopHeight)
                    horizontalShader.setFloatUniform("bottomHeight", activeBottomHeight)
                    horizontalShader.setFloatUniform("topBlurProgressPower", topBlurProgressPower)

                    verticalShader.setFloatUniform("direction", 0f, 1f)
                    verticalShader.setFloatUniform("contentSize", size.width, size.height)
                    verticalShader.setFloatUniform("blurRadius", blurRadius)
                    verticalShader.setFloatUniform("topHeight", activeTopHeight)
                    verticalShader.setFloatUniform("bottomHeight", activeBottomHeight)
                    verticalShader.setFloatUniform("topBlurProgressPower", topBlurProgressPower)

                    val horizontalEffect = RenderEffect.createRuntimeShaderEffect(horizontalShader, "content")
                    val verticalEffect = RenderEffect.createRuntimeShaderEffect(verticalShader, "content")
                    renderEffect =
                        RenderEffect
                            .createChainEffect(verticalEffect, horizontalEffect)
                            .asComposeRenderEffect()
                }
            } else {
                Modifier
            }

        val gradientModifier =
            if (showGradientOverlay) {
                Modifier.drawWithCache {
                    val activeTopHeight = topHeight * topAlphaMultiplier
                    val topBrush =
                        if (activeTopHeight > 0f) {
                            if (blurRadius <= 0f) {
                                Brush.verticalGradient(
                                    colorStops =
                                        arrayOf(
                                            0.0f to overlayColorTop,
                                            0.75f to overlayColorTop.copy(alpha = overlayColorTop.alpha * 0.95f),
                                            1.0f to Color.Transparent,
                                        ),
                                    endY = activeTopHeight,
                                )
                            } else {
                                Brush.verticalGradient(
                                    colors = listOf(overlayColorTop, Color.Transparent),
                                    endY = activeTopHeight,
                                )
                            }
                        } else {
                            null
                        }
                    val activeBottomHeight = bottomHeight * bottomAlphaMultiplier
                    val bottomBrush =
                        if (activeBottomHeight > 0f) {
                            if (blurRadius <= 0f) {
                                Brush.verticalGradient(
                                    colorStops =
                                        arrayOf(
                                            0.0f to Color.Transparent,
                                            0.65f to overlayColorBottom.copy(alpha = overlayColorBottom.alpha * 0.9f),
                                            1.0f to overlayColorBottom,
                                        ),
                                    startY = size.height - activeBottomHeight,
                                    endY = size.height,
                                )
                            } else {
                                Brush.verticalGradient(
                                    colors = listOf(Color.Transparent, overlayColorBottom),
                                    startY = size.height - activeBottomHeight,
                                )
                            }
                        } else {
                            null
                        }
                    onDrawWithContent {
                        drawContent()
                        if (topBrush != null) {
                            drawRect(brush = topBrush)
                        }
                        if (bottomBrush != null) {
                            drawRect(brush = bottomBrush)
                        }
                    }
                }
            } else {
                Modifier
            }

        this.then(blurModifier).then(gradientModifier)
    }

/** Default pill height (matches HorizontalFloatingToolbar + its bottom padding in MainTabScaffold). */
val PillBottomBarHeight = 64.dp
val PillBottomScrimExtra = 24.dp

/** Blur band above the fold. Extended to cover LargeTopAppBar's expanded area when the title is in-frame. */
val TopAppBarHeight = 56.dp

/**
 * Compose-ready progressive blur style for a screen. Returns null when [LocalBlurBars] is off
 * so consumers can avoid applying the modifier. [bottomExtra] is the additional blur band past
 * the navigation bar inset (e.g. height of the floating pill on tab screens; 0 on edit screens).
 */
@Composable
fun rememberProgressiveBlurStyle(
    bottomExtra: androidx.compose.ui.unit.Dp = PillBottomBarHeight + PillBottomScrimExtra,
    topExtra: androidx.compose.ui.unit.Dp = TopAppBarHeight,
    blurRadius: Float = 90f,
    overlayAlpha: Float = 0.36f,
    overlayAlphaBottom: Float = 0.48f,
    topBlurProgressPower: Float = 2.5f,
    blurTop: Boolean = true,
): ProgressiveBlurStyle? {
    val enabled = LocalBlurBars.current
    val liquidGlass = LocalLiquidGlass.current
    val density = LocalDensity.current
    val statusBarInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBarInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val topPx = if (blurTop) with(density) { (statusBarInset + topExtra).toPx() } else 0f
    // When Liquid Glass is active, drop the pre-blur/scrim band behind the floating bottom bar so
    // scrolling cards stay crisp right into the glass pill's live optical lens refraction.
    val bottomPx = if (liquidGlass) 0f else with(density) { (navBarInset + bottomExtra).toPx() }
    val radius = if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) blurRadius else 0f
    val finalOverlayAlpha = if (!enabled) (overlayAlpha + 0.15f).coerceAtMost(0.65f) else overlayAlpha
    val finalOverlayAlphaBottom = if (!enabled) (overlayAlphaBottom + 0.15f).coerceAtMost(0.65f) else overlayAlphaBottom
    return remember(topPx, bottomPx, radius, finalOverlayAlpha, finalOverlayAlphaBottom, topBlurProgressPower) {
        ProgressiveBlurStyle(
            topHeightPx = topPx,
            bottomHeightPx = bottomPx,
            blurRadius = radius,
            overlayAlpha = finalOverlayAlpha,
            overlayAlphaBottom = finalOverlayAlphaBottom,
            topBlurProgressPower = topBlurProgressPower,
        )
    }
}

@SuppressLint("ModifierFactoryExtensionFunction")
fun ProgressiveBlurStyle.applyToScrollableList(
    topAlphaMultiplier: Float = 1f,
    bottomAlphaMultiplier: Float = 1f,
): Modifier =
    Modifier.progressiveBlur(
        blurRadius = blurRadius,
        topHeight = topHeightPx,
        bottomHeight = bottomHeightPx,
        showGradientOverlay = true,
        overlayAlpha = overlayAlpha,
        overlayAlphaBottom = overlayAlphaBottom,
        topBlurProgressPower = topBlurProgressPower,
        topAlphaMultiplier = topAlphaMultiplier,
        bottomAlphaMultiplier = bottomAlphaMultiplier,
    )

@SuppressLint("ModifierFactoryExtensionFunction")
fun ProgressiveBlurStyle.applyToFullBleedLayer(
    topAlphaMultiplier: Float = 1f,
    bottomAlphaMultiplier: Float = 1f,
): Modifier =
    Modifier.progressiveBlur(
        blurRadius = blurRadius,
        topHeight = topHeightPx,
        bottomHeight = bottomHeightPx,
        showGradientOverlay = true,
        overlayAlpha = overlayAlpha,
        overlayAlphaBottom = overlayAlphaBottom,
        topBlurProgressPower = topBlurProgressPower,
        topAlphaMultiplier = topAlphaMultiplier,
        bottomAlphaMultiplier = bottomAlphaMultiplier,
    )
