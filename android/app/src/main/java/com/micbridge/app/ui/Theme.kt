package com.micbridge.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.micbridge.app.AppTheme

/** One set of colours per theme; the Windows app uses the same values (Themes/*.xaml). */
@Immutable
data class AppPalette(
    val bg: Color,
    val surface: Color,
    val surfaceHigh: Color,
    val outline: Color,
    val accent: Color,
    val onAccent: Color,
    val live: Color,
    val warn: Color,
    val danger: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val brand: Color,
    val isLight: Boolean,
    val snow: Boolean,
)

val DarkPalette = AppPalette(
    bg = Color(0xFF0E1014),
    surface = Color(0xFF161A21),
    surfaceHigh = Color(0xFF1F242E),
    outline = Color(0xFF2A303B),
    accent = Color(0xFF8B7CFF),
    onAccent = Color(0xFF0E1014),
    live = Color(0xFF3DDC97),
    warn = Color(0xFFFFB547),
    danger = Color(0xFFFF5C6C),
    textPrimary = Color(0xFFF2F4F8),
    textSecondary = Color(0xFF9AA3B2),
    textMuted = Color(0xFF7A8291),
    brand = Color(0xFFF2F4F8),
    isLight = false,
    snow = false,
)

val LightPalette = AppPalette(
    bg = Color(0xFFEDEFF4),
    surface = Color(0xFFFFFFFF),
    surfaceHigh = Color(0xFFE9ECF2),
    outline = Color(0xFFDCE0E8),
    accent = Color(0xFF5B4BD6),
    onAccent = Color(0xFFFFFFFF),
    live = Color(0xFF087A50),
    warn = Color(0xFFB45309),
    danger = Color(0xFFD42A45),
    textPrimary = Color(0xFF151821),
    textSecondary = Color(0xFF596273),
    textMuted = Color(0xFF6B7486),
    brand = Color(0xFF151821),
    isLight = true,
    snow = false,
)

val ChristmasPalette = AppPalette(
    bg = Color(0xFF0B1A14),
    surface = Color(0xFF11261C),
    surfaceHigh = Color(0xFF183426),
    outline = Color(0xFF23463A),
    accent = Color(0xFFF2C14E),
    onAccent = Color(0xFF1A1306),
    live = Color(0xFF5EE6A0),
    warn = Color(0xFF7CC6FE),
    danger = Color(0xFFFF5A5F),
    textPrimary = Color(0xFFF6F2E7),
    textSecondary = Color(0xFFA8BFB3),
    textMuted = Color(0xFF7E978B),
    brand = Color(0xFFFF6B6B),
    isLight = false,
    snow = true,
)

fun paletteFor(theme: AppTheme): AppPalette = when (theme) {
    AppTheme.DARK -> DarkPalette
    AppTheme.LIGHT -> LightPalette
    AppTheme.CHRISTMAS -> ChristmasPalette
}

val LocalPalette = staticCompositionLocalOf { DarkPalette }

/** Colours of the current theme; read inside composables. */
object Palette {
    val Bg: Color
        @Composable @ReadOnlyComposable get() = LocalPalette.current.bg
    val Surface: Color
        @Composable @ReadOnlyComposable get() = LocalPalette.current.surface
    val SurfaceHigh: Color
        @Composable @ReadOnlyComposable get() = LocalPalette.current.surfaceHigh
    val Outline: Color
        @Composable @ReadOnlyComposable get() = LocalPalette.current.outline
    val Accent: Color
        @Composable @ReadOnlyComposable get() = LocalPalette.current.accent
    val OnAccent: Color
        @Composable @ReadOnlyComposable get() = LocalPalette.current.onAccent
    val Live: Color
        @Composable @ReadOnlyComposable get() = LocalPalette.current.live
    val Warn: Color
        @Composable @ReadOnlyComposable get() = LocalPalette.current.warn
    val Danger: Color
        @Composable @ReadOnlyComposable get() = LocalPalette.current.danger
    val TextPrimary: Color
        @Composable @ReadOnlyComposable get() = LocalPalette.current.textPrimary
    val TextSecondary: Color
        @Composable @ReadOnlyComposable get() = LocalPalette.current.textSecondary
    val TextMuted: Color
        @Composable @ReadOnlyComposable get() = LocalPalette.current.textMuted
    val Brand: Color
        @Composable @ReadOnlyComposable get() = LocalPalette.current.brand
    val Snow: Boolean
        @Composable @ReadOnlyComposable get() = LocalPalette.current.snow
}

@Composable
fun MicBridgeTheme(theme: AppTheme, content: @Composable () -> Unit) {
    val p = paletteFor(theme)
    val scheme = if (p.isLight) {
        lightColorScheme(
            primary = p.accent,
            onPrimary = p.onAccent,
            secondary = p.live,
            background = p.bg,
            onBackground = p.textPrimary,
            surface = p.surface,
            onSurface = p.textPrimary,
            surfaceVariant = p.surfaceHigh,
            onSurfaceVariant = p.textSecondary,
            outline = p.outline,
            error = p.danger,
        )
    } else {
        darkColorScheme(
            primary = p.accent,
            onPrimary = p.onAccent,
            secondary = p.live,
            background = p.bg,
            onBackground = p.textPrimary,
            surface = p.surface,
            onSurface = p.textPrimary,
            surfaceVariant = p.surfaceHigh,
            onSurfaceVariant = p.textSecondary,
            outline = p.outline,
            error = p.danger,
        )
    }
    CompositionLocalProvider(LocalPalette provides p) {
        MaterialTheme(colorScheme = scheme, typography = Typography(), content = content)
    }
}
