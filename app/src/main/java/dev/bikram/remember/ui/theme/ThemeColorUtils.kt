package dev.bikram.remember.ui.theme

import androidx.compose.ui.graphics.Color
import com.materialkolor.ktx.isLight

/**
 * Pick dark or light text for a small label sitting on top of [bg], using MaterialKolor's
 * HCT-based luminance check.
 */
fun contrastingTextColor(bg: Color): Color =
    if (bg.isLight()) {
        Color.Black.copy(alpha = 0.78f)
    } else {
        Color.White.copy(alpha = 0.86f)
    }
