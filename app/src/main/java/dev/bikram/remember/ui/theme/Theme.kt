package dev.bikram.remember.ui.theme

import android.app.UiModeManager
import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.Context
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.ViewTreeObserver
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalRippleThemeConfiguration
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.RippleDefaults
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Density
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.materialkolor.Contrast
import com.materialkolor.ktx.blend
import com.materialkolor.material3.ktx.animateColorScheme
import dev.bikram.remember.data.ColorSource
import dev.bikram.remember.data.NotesUiState
import dev.bikram.remember.data.PaletteStyleOpt
import dev.bikram.remember.data.ThemeState
import dev.bikram.remember.data.effectiveDarkTheme
import dev.bikram.remember.ui.common.responsiveTextScaleForWidth
import dev.bikram.remember.ui.feedback.LocalHapticEnabled

private const val MAX_APP_DISPLAY_SCALE = 1.15f

// ro.sf.lcd_density is optional, and DENSITY_DEVICE_STABLE falls back to 160 dpi when a ROM leaves
// it unset. Android's display-size setting stays within 1.5x of the real default, so a larger gap
// means the stable value is not the default and capping against it would shrink the whole app.
// Kept in parity with FilePipe.
private const val MAX_SYSTEM_DISPLAY_SIZE_SCALE = 1.5f

internal fun appDisplayDensity(
    systemDensity: Float,
    stableDensity: Float,
): Float =
    if (systemDensity > stableDensity * MAX_SYSTEM_DISPLAY_SIZE_SCALE) {
        systemDensity
    } else {
        systemDensity.coerceAtMost(stableDensity * MAX_APP_DISPLAY_SCALE)
    }

// Modest cap so text on extreme OS font settings stays large enough to honor the user's
// choice, but not so large that sheets/lists balloon far past the (necessarily shrunk)
// date/time pickers. Kept in parity with FilePipe.
private const val MAX_APP_FONT_SCALE = 1.10f

val LocalIsDark = staticCompositionLocalOf { false }

val LocalSystemContrastLevel = staticCompositionLocalOf { Contrast.Default.value }

/**
 * Pass [paintBackground] = false when the host activity is translucent (e.g. the snooze
 * dialog floating over the home screen). The full-screen [GradientBackground] otherwise
 * paints [scheme.background] across the whole window and hides the live wallpaper /
 * caller activity behind it, defeating the translucent theme.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RememberTheme(
    themeState: ThemeState = ThemeState(),
    notesUiState: NotesUiState = NotesUiState(),
    paintBackground: Boolean = true,
    hapticFeedbackEnabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val darkTheme = themeState.themeMode.effectiveDarkTheme(systemDark)
    val blackThemeActive = themeState.blackThemeActive(darkTheme)
    val effectiveUseGradient = themeState.effectiveUseGradient(blackThemeActive)

    val context = LocalContext.current
    val reducedMotion = rememberSystemReducedMotionEnabled(context)
    val customFontFamily =
        remember(themeState.customFontPath) {
            CustomFontStorage.loadFontFamily(themeState.customFontPath)
        }
    val typography =
        remember(customFontFamily) {
            customFontFamily?.let { fontFamily -> Typography(fontFamily = fontFamily) } ?: AppTypography
        }
    val baseDensity = LocalDensity.current
    val stableDensity = DisplayMetrics.DENSITY_DEVICE_STABLE.toFloat() / DisplayMetrics.DENSITY_DEFAULT
    val responsiveTextScale =
        with(baseDensity) {
            responsiveTextScaleForWidth(
                LocalWindowInfo.current.containerSize.width
                    .toDp(),
            )
        }
    val responsiveDensity =
        remember(baseDensity.density, baseDensity.fontScale, responsiveTextScale, stableDensity, themeState.uiScale) {
            Density(
                density = appDisplayDensity(baseDensity.density, stableDensity) * themeState.uiScale,
                fontScale = (baseDensity.fontScale * responsiveTextScale).coerceAtMost(MAX_APP_FONT_SCALE),
            )
        }
    val needsMaterialYouSeed =
        themeState.colorSource == ColorSource.MATERIAL_YOU && themeState.paletteStyle != PaletteStyleOpt.TONAL_SPOT
    val wallpaperSeeds =
        rememberWallpaperSeedColors(context, enabled = effectiveUseGradient || needsMaterialYouSeed)
    val materialYouSeeds =
        rememberMaterialYouSeedColors(
            context = context,
            enabled = needsMaterialYouSeed,
            fallback = wallpaperSeeds,
        )
    val systemContrastLevel = rememberSystemContrastLevel(context)
    val colorResolution =
        rememberResolvedColorScheme(
            context = context,
            themeState = themeState,
            darkTheme = darkTheme,
            black = blackThemeActive,
            contrastLevel = systemContrastLevel,
            wallpaperSeedColors = materialYouSeeds,
        )

    val view = LocalView.current
    LaunchedEffect(view, darkTheme) {
        if (view.isInEditMode) return@LaunchedEffect
        val window = (view.context as? android.app.Activity)?.window ?: return@LaunchedEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !darkTheme
            isAppearanceLightNavigationBars = !darkTheme
        }
    }

    val motionScheme = remember { MotionScheme.expressive() }
    val themeColorAnimationSpec =
        remember(reducedMotion, motionScheme) {
            if (reducedMotion) {
                snap()
            } else {
                motionScheme.defaultEffectsSpec<Color>()
            }
        }
    val animatedColorScheme =
        animateColorScheme(
            colorScheme = colorResolution.colorScheme,
            animationSpec = { themeColorAnimationSpec },
        )
    val targetBackgroundScheme = colorResolution.backgroundScheme
    val wallpaperPrimaryTint = wallpaperSeeds?.primary
    val targetGradientTop =
        if (wallpaperPrimaryTint != null) {
            targetBackgroundScheme.primaryContainer.blend(wallpaperPrimaryTint, amount = 0.28f)
        } else {
            targetBackgroundScheme.primaryContainer
        }
    val animatedPageBackground by animateColorAsState(
        targetValue = targetBackgroundScheme.background,
        animationSpec = themeColorAnimationSpec,
        label = "theme_page_background",
    )
    val animatedGradientBase by animateColorAsState(
        targetValue = targetBackgroundScheme.surface,
        animationSpec = themeColorAnimationSpec,
        label = "theme_gradient_base",
    )
    val animatedGradientTop by animateColorAsState(
        targetValue = targetGradientTop,
        animationSpec = themeColorAnimationSpec,
        label = "theme_gradient_top",
    )
    val gradientBackgroundColors =
        GradientBackgroundColors(
            pageBackground = animatedPageBackground,
            gradientBase = animatedGradientBase,
            gradientTop = animatedGradientTop,
        )
    val windowBackdropBaseColor =
        if (effectiveUseGradient) gradientBackgroundColors.gradientBase else gradientBackgroundColors.pageBackground
    val windowLayerBackdrop =
        rememberLayerBackdrop {
            drawRect(windowBackdropBaseColor)
            drawContent()
        }
    val windowBackdropCoordinates =
        remember {
            mutableStateOf<LayoutCoordinates?>(null, policy = neverEqualPolicy())
        }
    val windowBackdropActivePopupCount = remember { mutableIntStateOf(0) }
    val windowBackdropRedrawVersion = remember { mutableIntStateOf(0) }
    val windowLiquidGlassBackdrop =
        remember(windowLayerBackdrop) {
            WindowLiquidGlassBackdrop(
                layerBackdrop = windowLayerBackdrop,
                coordinates = windowBackdropCoordinates,
                activePopupCount = windowBackdropActivePopupCount,
                redrawVersion = windowBackdropRedrawVersion,
            )
        }
    val captureWindowBackdrop =
        themeState.liquidGlass && paintBackground && windowBackdropActivePopupCount.intValue > 0

    // While a cross-window glass popup (e.g. Sort menu) is open, notify it whenever the Activity
    // redraws underneath (such as after re-sorting notes) so no group retains a stale ghost frame.
    // The Activity itself never reads windowBackdropRedrawVersion, preventing any redraw loop.
    DisposableEffect(view, captureWindowBackdrop) {
        if (!captureWindowBackdrop) {
            return@DisposableEffect onDispose { }
        }
        val observer = view.viewTreeObserver
        val drawListener =
            ViewTreeObserver.OnDrawListener {
                windowBackdropRedrawVersion.intValue += 1
            }
        if (observer.isAlive) {
            observer.addOnDrawListener(drawListener)
        }
        // Trigger one fresh Activity frame immediately so newly-opened popups capture right away.
        view.postInvalidateOnAnimation()
        onDispose {
            if (view.viewTreeObserver.isAlive) {
                view.viewTreeObserver.removeOnDrawListener(drawListener)
            }
        }
    }

    CompositionLocalProvider(
        LocalDensity provides responsiveDensity,
        LocalIsDark provides darkTheme,
        LocalSystemContrastLevel provides systemContrastLevel,
        LocalUseGradient provides effectiveUseGradient,
        LocalGradientBackgroundColors provides gradientBackgroundColors,
        LocalHeroOnCards provides notesUiState.heroOnCards,
        LocalShowNoteContentOnCards provides notesUiState.showNoteContentOnCards,
        LocalAdaptiveNoteThemes provides notesUiState.adaptiveNoteThemes,
        LocalNotesUiState provides notesUiState,
        LocalBlurBars provides themeState.blurBars,
        LocalLiquidGlass provides themeState.liquidGlass,
        // Translucent overlay hosts (paintBackground = false) do not capture an in-app backdrop;
        // expose null so sheets/menus use OS window blur or solid surfaces instead of unblurred fallback.
        LocalLiquidGlassWindowBackdrop provides windowLiquidGlassBackdrop.takeIf { paintBackground },
        LocalUseEnhancedShading provides themeState.useEnhancedShading,
        LocalThemeState provides themeState,
        LocalReducedMotion provides reducedMotion,
        LocalHapticEnabled provides hapticFeedbackEnabled,
    ) {
        MaterialExpressiveTheme(
            colorScheme = animatedColorScheme,
            motionScheme = motionScheme,
            shapes = AppShapes,
            typography = typography,
        ) {
            CompositionLocalProvider(
                LocalContentColor provides animatedColorScheme.onBackground,
                LocalRippleThemeConfiguration provides RippleDefaults.InsetFocusRingThemeConfiguration,
            ) {
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .then(
                                if (captureWindowBackdrop) {
                                    Modifier
                                        .onGloballyPositioned { coordinates ->
                                            if (coordinates.isAttached) {
                                                windowBackdropCoordinates.value = coordinates
                                            }
                                        }.layerBackdrop(windowLayerBackdrop)
                                } else {
                                    Modifier
                                },
                            ),
                ) {
                    // Page background uses the base scheme so card/panel surface adjustments
                    // never change the page backdrop.
                    if (paintBackground) {
                        GradientBackground(
                            colors = gradientBackgroundColors,
                            useGradient = effectiveUseGradient,
                        )
                    }
                    content()
                }
            }
        }
    }
}

@Composable
internal fun GradientBackground(
    colors: GradientBackgroundColors,
    useGradient: Boolean,
) {
    if (useGradient) {
        val gradientBrush =
            remember(colors.gradientBase, colors.gradientTop) {
                Brush.verticalGradient(
                    colorStops =
                        arrayOf(
                            0f to colors.gradientTop.copy(alpha = 0.48f),
                            0.55f to colors.gradientBase.copy(alpha = 0f),
                        ),
                )
            }
        Box(
            Modifier
                .fillMaxSize()
                .background(colors.gradientBase)
                .background(gradientBrush),
        )
    } else {
        Box(Modifier.fillMaxSize().background(colors.pageBackground))
    }
}

@Composable
private fun rememberSystemReducedMotionEnabled(context: android.content.Context): Boolean {
    val contentResolver = context.contentResolver

    fun readReducedMotion(): Boolean {
        val animationScale =
            Settings.Global.getFloat(
                contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            )
        return animationScale == 0f
    }

    var reducedMotion by remember(contentResolver) { mutableStateOf(readReducedMotion()) }
    DisposableEffect(contentResolver) {
        val observer =
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    reducedMotion = readReducedMotion()
                }
            }
        contentResolver.registerContentObserver(
            Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
            false,
            observer,
        )
        onDispose {
            contentResolver.unregisterContentObserver(observer)
        }
    }
    return reducedMotion
}

/**
 * Read Android's active Material You accent palette (`system_accent1_500` + `system_accent3_500`)
 * so non-TonalSpot styles stay aligned with the user's Wallpaper & Style theme rather than a raw
 * (often muted/gray) wallpaper pixel cluster. Kept in parity with FilePipe.
 */
@Composable
private fun rememberMaterialYouSeedColors(
    context: Context,
    enabled: Boolean,
    fallback: WallpaperSeedColors?,
): WallpaperSeedColors? {
    if (!enabled) return null
    val configuration = LocalConfiguration.current
    return remember(context, configuration, fallback) {
        runCatching {
            val primary = Color(ContextCompat.getColor(context, android.R.color.system_accent1_500))
            val tertiary = Color(ContextCompat.getColor(context, android.R.color.system_accent3_500))
            WallpaperSeedColors(
                primary = primary,
                secondary = tertiary.takeIf { color -> color != primary },
            )
        }.getOrNull() ?: fallback
    }
}

@Composable
private fun rememberWallpaperSeedColors(
    context: android.content.Context,
    enabled: Boolean,
): WallpaperSeedColors? {
    if (!enabled) return null

    val applicationContext = context.applicationContext
    val wallpaperManager = remember(applicationContext) { WallpaperManager.getInstance(applicationContext) }

    fun readWallpaperSeeds(): WallpaperSeedColors? {
        val colors =
            runCatching {
                wallpaperManager.getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
            }.getOrNull()
        return colors?.toWallpaperSeedColors()
    }

    var wallpaperSeeds by remember(wallpaperManager) { mutableStateOf(readWallpaperSeeds()) }
    DisposableEffect(wallpaperManager) {
        val listener =
            WallpaperManager.OnColorsChangedListener { colors, which ->
                if (which and WallpaperManager.FLAG_SYSTEM != 0) {
                    wallpaperSeeds = colors?.toWallpaperSeedColors()
                }
            }
        wallpaperManager.addOnColorsChangedListener(listener, Handler(Looper.getMainLooper()))
        onDispose {
            wallpaperManager.removeOnColorsChangedListener(listener)
        }
    }
    return wallpaperSeeds
}

private fun WallpaperColors.toWallpaperSeedColors(): WallpaperSeedColors {
    val primary = Color(primaryColor.toArgb())
    val secondaryCandidate = (secondaryColor ?: tertiaryColor)?.toArgb()?.let(::Color)
    return WallpaperSeedColors(
        primary = primary,
        secondary = secondaryCandidate?.takeIf { color -> color != primary },
    )
}

@Composable
private fun rememberSystemContrastLevel(context: Context): Double {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        return Contrast.Default.value
    }
    val appContext = context.applicationContext
    val uiModeManager = remember(appContext) { appContext.getSystemService(UiModeManager::class.java) }
    if (uiModeManager == null) {
        return Contrast.Default.value
    }
    var contrast by remember(uiModeManager) { mutableStateOf(uiModeManager.contrast.toDouble()) }
    DisposableEffect(uiModeManager, appContext) {
        val listener =
            UiModeManager.ContrastChangeListener { updatedContrast ->
                contrast = updatedContrast.toDouble()
            }
        uiModeManager.addContrastChangeListener(appContext.mainExecutor, listener)
        onDispose {
            uiModeManager.removeContrastChangeListener(listener)
        }
    }
    return contrast
}
