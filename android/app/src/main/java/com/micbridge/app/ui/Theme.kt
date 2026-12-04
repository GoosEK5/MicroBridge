package com.micbridge.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** The same palette is used by the Windows app (Themes/Styles.xaml). */
object Palette {
    val Bg = Color(0xFF0E1014)
    val Surface = Color(0xFF161A21)
    val SurfaceHigh = Color(0xFF1F242E)
    val Outline = Color(0xFF2A303B)
    val Accent = Color(0xFF8B7CFF)
    val Live = Color(0xFF3DDC97)
    val Warn = Color(0xFFFFB547)
    val Danger = Color(0xFFFF5C6C)
    val TextPrimary = Color(0xFFF2F4F8)
    val TextSecondary = Color(0xFF9AA3B2)
    val OnAccent = Color(0xFF0E1014)
}

@Composable
fun MicBridgeTheme(content: @Composable () -> Unit) {
    val scheme = darkColorScheme(
        primary = Palette.Accent,
        onPrimary = Palette.OnAccent,
        secondary = Palette.Live,
        background = Palette.Bg,
        onBackground = Palette.TextPrimary,
        surface = Palette.Surface,
        onSurface = Palette.TextPrimary,
        surfaceVariant = Palette.SurfaceHigh,
        onSurfaceVariant = Palette.TextSecondary,
        outline = Palette.Outline,
        error = Palette.Danger,
    )
    MaterialTheme(colorScheme = scheme, typography = Typography(), content = content)
}
