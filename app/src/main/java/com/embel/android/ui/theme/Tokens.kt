package com.embel.android.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Embel's design tokens, from `src/styles/embel/tokens.css` in the web app (the December 1, 2026
 * look: sharp corners, flat depth, a neutral ink accent) and the iPhone app's Tokens.swift. Keep
 * the three in step; the names match the CSS custom properties.
 */
object Palette {
    // Primitives
    val neutral0 = Color(0xFFFFFFFF)
    val neutral50 = Color(0xFFF7F7F5)
    val neutral100 = Color(0xFFF1F0EE)
    val neutral200 = Color(0xFFE4E3DF)
    val neutral300 = Color(0xFFC9C8C2)
    val neutral400 = Color(0xFF8A8985)
    val neutral500 = Color(0xFF85847F)
    val neutral600 = Color(0xFF696965)
    val neutral700 = Color(0xFF52524E)
    val neutral800 = Color(0xFF3A3A37)
    val neutral900 = Color(0xFF191919)
    val red50 = Color(0xFFFAEEEE)
    val red100 = Color(0xFFF2DADA)
    val red700 = Color(0xFFA42A2A)

    // Semantic
    val bgCanvas = neutral50
    val bgPaper = neutral0
    val bgSunken = neutral100
    val bgSelected = neutral100

    /** A pressed control: one step past the web app's hover (`--color-bg-pressed`). */
    val bgPressed = neutral200
    val bgDangerSoft = red50
    val bgDangerSoftPressed = red100
    val text = neutral900
    val textMuted = neutral600
    val textDisabled = neutral500
    val textDanger = red700
    val border = neutral200
    val borderStrong = neutral300
    val borderControl = neutral400
    val borderSelected = neutral900
    val accent = neutral900
    val accentHover = neutral800
    val accentPressed = neutral700
    val onAccent = neutral0
}

/**
 * Motion, from the spec shared with the web and iPhone apps (`docs/motion.md` in the web app's
 * repository). Only alpha and position move; entrances ease out and exits are a little quicker; a
 * pressed control changes colour at once and does not shrink. Compose animations start from the
 * current value, so each of these can be interrupted. What a finger drags (the back swipe) follows
 * the finger instead.
 */
object Motion {
    /** `--duration-fast`: colour changes, and every fade when animations are reduced. */
    const val fast = 120

    /** `--menu-duration`: what closes. */
    const val leave = 150

    /** `--duration-base`: content entering. */
    const val base = 200

    /** `--duration-slow`: sheets, drawers and finished results. */
    const val slow = 300

    /** How far behind Embel's reply the options of its question start. */
    const val afterReply = 80

    /** `--ease-out`: entrances and exits. */
    val easeOut = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)

    /** `--ease-drawer`: a panel sliding in or out without a finger on it. */
    val easeDrawer = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)

    /** Content entering: `--ease-out` over `--duration-base`. */
    fun <T> enter() = tween<T>(base, easing = easeOut)

    /** Content leaving: `--ease-out` over `--menu-duration`. */
    fun <T> exit() = tween<T>(leave, easing = easeOut)
}

/** Spacing (`--space-*`). */
object Space {
    val s1 = 4.dp
    val s2 = 8.dp
    val s3 = 12.dp
    val s4 = 16.dp
    val s5 = 20.dp
    val s6 = 24.dp
    val s8 = 32.dp
    val s10 = 40.dp
    val s12 = 48.dp
}

/** Corner radius (`--radius-*`): 6 for controls, 8 for cards and panels, nothing pill-shaped. */
object Radius {
    val inset = 3.dp
    val control = 6.dp
    val card = 8.dp
}

object EmbelShapes {
    val inset = RoundedCornerShape(Radius.inset)
    val control = RoundedCornerShape(Radius.control)
    val card = RoundedCornerShape(Radius.card)
}

/** Component sizes. */
object Size {
    /** `--button-height` and `--target-min`: nothing tappable is smaller. */
    val control = 44.dp
    /** `--field-max`: forms stay this narrow on wide screens. */
    val fieldMax = 480.dp
    val border = 1.dp
    val emptyVisual = 56.dp
    /** The conversation's reading width, as on the web. */
    val conversationMax = 792.dp
}

/**
 * Text roles (`--text-*`). The web app's typefaces (Geist, and Instrument Sans for large titles)
 * are not bundled yet; the system font stands in, as on iPhone.
 */
object Type {
    val display = TextStyle(fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Medium)
    val titleLarge = TextStyle(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Medium)
    val titleMedium = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Medium)
    val titleSmall = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium)
    val body = TextStyle(fontSize = 16.sp, lineHeight = 24.sp)
    val label = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium)
    val small = TextStyle(fontSize = 13.sp, lineHeight = 18.sp)
    val caption = TextStyle(fontSize = 12.sp, lineHeight = 16.sp)
}

private val colors: ColorScheme = lightColorScheme(
    primary = Palette.accent,
    onPrimary = Palette.onAccent,
    primaryContainer = Palette.bgSunken,
    onPrimaryContainer = Palette.text,
    secondary = Palette.accent,
    onSecondary = Palette.onAccent,
    secondaryContainer = Palette.bgSelected,
    onSecondaryContainer = Palette.text,
    tertiary = Palette.accent,
    onTertiary = Palette.onAccent,
    background = Palette.bgCanvas,
    onBackground = Palette.text,
    surface = Palette.bgCanvas,
    onSurface = Palette.text,
    surfaceVariant = Palette.bgSunken,
    onSurfaceVariant = Palette.textMuted,
    surfaceContainerLowest = Palette.bgPaper,
    surfaceContainerLow = Palette.bgPaper,
    surfaceContainer = Palette.bgPaper,
    surfaceContainerHigh = Palette.bgPaper,
    surfaceContainerHighest = Palette.bgSunken,
    surfaceTint = Color.Transparent,
    outline = Palette.borderControl,
    outlineVariant = Palette.border,
    error = Palette.textDanger,
    onError = Palette.onAccent,
    errorContainer = Palette.bgDangerSoft,
    onErrorContainer = Palette.textDanger,
)

/** The app's theme: light only, as the web app is (`color-scheme: light`). */
@Composable
fun EmbelTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = colors,
        shapes = Shapes(
            extraSmall = EmbelShapes.inset,
            small = EmbelShapes.control,
            medium = EmbelShapes.card,
            large = EmbelShapes.card,
            extraLarge = EmbelShapes.card,
        ),
        typography = Typography(
            headlineSmall = Type.titleLarge,
            titleLarge = Type.titleMedium,
            titleMedium = Type.titleSmall,
            bodyLarge = Type.body,
            bodyMedium = Type.small,
            labelLarge = Type.label,
            labelMedium = Type.caption,
        ),
        content = content,
    )
}
