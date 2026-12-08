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
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.micbridge.app.AppTheme
import com.micbridge.app.R

/**
 * How a theme draws its pieces, beyond colours:
 * FLAT — modern rounded cards; GLASS — translucent cards over a moving background;
 * AERO — glossy Windows 7 style; HUD — retro shooter menu; CLASSIC — bevelled 2004 launcher;
 * STEAM — modern game launcher; LAUNCHER — blocky game launcher with a picture on top.
 */
enum class Look { FLAT, GLASS, AERO, HUD, CLASSIC, STEAM, LAUNCHER }

/** One set of colours and shapes per theme; the Windows app uses the same values (Themes folder). */
@Immutable
data class AppPalette(
    val bg: Color,
    val side: Color,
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
    val isLight: Boolean,
    val look: Look = Look.FLAT,
    val radius: Dp = 16.dp,
    val font: FontFamily = FontFamily.SansSerif,
    val snow: Boolean = false,
    val summer: Boolean = false,
    val hazard: Boolean = false,
    val banner: Boolean = false,
    val bevelLight: Color = Color.Transparent,
    val bevelDark: Color = Color.Transparent,
    val select: Color = Color.Transparent,
)

/** Amber's typeface: Ubuntu (Ubuntu Font Licence 1.0, text in assets/licences), the free look-alike of the PC's Trebuchet MS. */
private val Ubuntu = FontFamily(
    Font(R.font.ubuntu_regular, FontWeight.Normal),
    Font(R.font.ubuntu_medium, FontWeight.Medium),
    Font(R.font.ubuntu_bold, FontWeight.Bold),
)

val DarkPalette = AppPalette(
    bg = Color(0xFF0E1014), side = Color(0xFF0A0C10), surface = Color(0xFF161A21), surfaceHigh = Color(0xFF1F242E),
    outline = Color(0xFF2A303B), accent = Color(0xFF8B7CFF), onAccent = Color(0xFF0E1014), live = Color(0xFF3DDC97),
    warn = Color(0xFFFFB547), danger = Color(0xFFFF5C6C), textPrimary = Color(0xFFF2F4F8),
    textSecondary = Color(0xFFA3ABB9), textMuted = Color(0xFF7F8796), isLight = false,
)

val LightPalette = AppPalette(
    bg = Color(0xFFF0F2F6), side = Color(0xFFE5E8EE), surface = Color(0xFFFFFFFF), surfaceHigh = Color(0xFFE9ECF2),
    outline = Color(0xFFD7DBE4), accent = Color(0xFF5B4BD6), onAccent = Color(0xFFFFFFFF), live = Color(0xFF087A50),
    warn = Color(0xFFA04A06), danger = Color(0xFFC8243F), textPrimary = Color(0xFF151821),
    textSecondary = Color(0xFF4F5869), textMuted = Color(0xFF5F687A), isLight = true,
)

/** A winter night sky: deep ink blue with snow; pine green, soft gold and cranberry only as accents. */
val ChristmasPalette = AppPalette(
    bg = Color(0xFF0F1522), side = Color(0xFF0C111C), surface = Color(0xFF161E2D), surfaceHigh = Color(0xFF1D2738),
    outline = Color(0xFF2A3548), accent = Color(0xFFD7B56D), onAccent = Color(0xFF1C170D), live = Color(0xFF6DB58C),
    warn = Color(0xFF8FB9D6), danger = Color(0xFFD9707A), textPrimary = Color(0xFFEEF1F6),
    textSecondary = Color(0xFFAEB8C8), textMuted = Color(0xFF7F8AA0), isLight = false, snow = true,
)

val SummerPalette = AppPalette(
    bg = Color(0xFFFFF7EA), side = Color(0xFFFFEFD3), surface = Color(0xFFFFFFFF), surfaceHigh = Color(0xFFFFEACB),
    outline = Color(0xFFF0D6A8), accent = Color(0xFF0A7C86), onAccent = Color(0xFFFFFFFF), live = Color(0xFF1F8A4C),
    warn = Color(0xFFB0520A), danger = Color(0xFFC8323C), textPrimary = Color(0xFF2B2118),
    textSecondary = Color(0xFF664F3A), textMuted = Color(0xFF76604A), isLight = true, radius = 18.dp, summer = true,
)

val IndigoPalette = AppPalette(
    bg = Color(0xFF2B2D33), side = Color(0xFF1F2024), surface = Color(0xFF313339), surfaceHigh = Color(0xFF3A3C43),
    outline = Color(0xFF43464D), accent = Color(0xFF5160E6), onAccent = Color(0xFFFFFFFF), live = Color(0xFF2BAA60),
    warn = Color(0xFFEEB23A), danger = Color(0xFFEE5A5E), textPrimary = Color(0xFFF2F3F5),
    textSecondary = Color(0xFFC1C5CC), textMuted = Color(0xFFA3A9B2), isLight = false, radius = 8.dp,
)

val GlassPalette = AppPalette(
    bg = Color(0xFF05070D), side = Color(0x12FFFFFF), surface = Color(0x1CFFFFFF), surfaceHigh = Color(0x2EFFFFFF),
    outline = Color(0x42FFFFFF), accent = Color(0xFF0A84FF), onAccent = Color(0xFFFFFFFF), live = Color(0xFF30D158),
    warn = Color(0xFFFFD60A), danger = Color(0xFFFF6961), textPrimary = Color(0xFFFFFFFF),
    textSecondary = Color(0xCCFFFFFF), textMuted = Color(0xB3FFFFFF), isLight = false, look = Look.GLASS, radius = 24.dp,
)

val AeroPalette = AppPalette(
    bg = Color(0xFFF3F6FA), side = Color(0xFF1F3550), surface = Color(0xFFFFFFFF), surfaceHigh = Color(0xFFF0F0F0),
    outline = Color(0xFFD5DFE5), accent = Color(0xFF2B79C2), onAccent = Color(0xFFFFFFFF), live = Color(0xFF06B025),
    warn = Color(0xFFB8650A), danger = Color(0xFFC42B1C), textPrimary = Color(0xFF1E1E1E),
    textSecondary = Color(0xFF4A5866), textMuted = Color(0xFF56636F), isLight = true, look = Look.AERO, radius = 4.dp,
)

val AmberPalette = AppPalette(
    bg = Color(0xFF000000), side = Color(0xFF000000), surface = Color(0x12FFA000), surfaceHigh = Color(0x24FFA000),
    outline = Color(0x4DFFA000), accent = Color(0xFFFFA000), onAccent = Color(0xFF000000), live = Color(0xFFFFA000),
    warn = Color(0xFFFF6A00), danger = Color(0xFFFF3B1F), textPrimary = Color(0xFFF4D7A4),
    textSecondary = Color(0xFFD9A65C), textMuted = Color(0xFFB98B48), isLight = false, look = Look.HUD, radius = 0.dp,
    font = Ubuntu, hazard = true,
)

val OlivePalette = AppPalette(
    bg = Color(0xFF4C5844), side = Color(0xFF3E4637), surface = Color(0xFF3E4637), surfaceHigh = Color(0xFF4C5844),
    outline = Color(0xFF282E22), accent = Color(0xFFC4B550), onAccent = Color(0xFFFFFFFF), live = Color(0xFFA6C46A),
    warn = Color(0xFFE8C547), danger = Color(0xFFE07B5F), textPrimary = Color(0xFFD8DED3),
    textSecondary = Color(0xFFAEB6A4), textMuted = Color(0xFFA9B1A0), isLight = false, look = Look.CLASSIC, radius = 0.dp,
    bevelLight = Color(0xFF889180), bevelDark = Color(0xFF292C21), select = Color(0xFF7F7429),
)

val NavyPalette = AppPalette(
    bg = Color(0xFF1B2838), side = Color(0xFF171A21), surface = Color(0x3D000000), surfaceHigh = Color(0xFF2A475E),
    outline = Color(0x12FFFFFF), accent = Color(0xFF66C0F4), onAccent = Color(0xFF0E1A26), live = Color(0xFF5BA32B),
    warn = Color(0xFFE8734F), danger = Color(0xFFE0594A), textPrimary = Color(0xFFC7D5E0),
    textSecondary = Color(0xFF8F98A0), textMuted = Color(0xFF7D8A96), isLight = false, look = Look.STEAM, radius = 3.dp,
)

val PixelPalette = AppPalette(
    bg = Color(0xFF262626), side = Color(0xFF1E1E1F), surface = Color(0xFF313233), surfaceHigh = Color(0xFF48494A),
    outline = Color(0xFF1A1A1B), accent = Color(0xFF3C8527), onAccent = Color(0xFFFFFFFF), live = Color(0xFF52A535),
    warn = Color(0xFFE9B23C), danger = Color(0xFFE64F4F), textPrimary = Color(0xFFFFFFFF),
    textSecondary = Color(0xFFB1B2B5), textMuted = Color(0xFFA2A3A6), isLight = false, look = Look.LAUNCHER, radius = 4.dp,
    banner = true,
)

fun paletteFor(theme: AppTheme): AppPalette = when (theme) {
    AppTheme.DARK -> DarkPalette
    AppTheme.LIGHT -> LightPalette
    AppTheme.CHRISTMAS -> ChristmasPalette
    AppTheme.SUMMER -> SummerPalette
    AppTheme.INDIGO -> IndigoPalette
    AppTheme.GLASS -> GlassPalette
    AppTheme.AERO -> AeroPalette
    AppTheme.AMBER -> AmberPalette
    AppTheme.OLIVE -> OlivePalette
    AppTheme.NAVY -> NavyPalette
    AppTheme.PIXEL -> PixelPalette
}

val LocalPalette = staticCompositionLocalOf { DarkPalette }

/** Colours of the current theme; read inside composables. */
object Palette {
    val Current: AppPalette
        @Composable @ReadOnlyComposable get() = LocalPalette.current
    val Bg: Color
        @Composable @ReadOnlyComposable get() = LocalPalette.current.bg
    val Side: Color
        @Composable @ReadOnlyComposable get() = LocalPalette.current.side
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
    val Snow: Boolean
        @Composable @ReadOnlyComposable get() = LocalPalette.current.snow
    val Style: Look
        @Composable @ReadOnlyComposable get() = LocalPalette.current.look
}

@Composable
fun MicBridgeTheme(theme: AppTheme, content: @Composable () -> Unit) {
    val p = paletteFor(theme)
    // Material pieces (dialogs, text fields) get solid colours even in the translucent themes.
    val solidSurface = if (p.surface.alpha < 1f) (if (p.look == Look.GLASS) Color(0xFF1A1D2A) else Color(0xFF1A1A1A)) else p.surface
    val scheme = if (p.isLight) {
        lightColorScheme(
            primary = p.accent, onPrimary = p.onAccent, secondary = p.live, background = p.bg, onBackground = p.textPrimary,
            surface = solidSurface, onSurface = p.textPrimary, surfaceVariant = p.surfaceHigh.copy(alpha = 1f),
            onSurfaceVariant = p.textSecondary, outline = p.outline, error = p.danger,
        )
    } else {
        darkColorScheme(
            primary = p.accent, onPrimary = p.onAccent, secondary = p.live, background = p.bg, onBackground = p.textPrimary,
            surface = solidSurface, onSurface = p.textPrimary, surfaceVariant = solidSurface,
            onSurfaceVariant = p.textSecondary, outline = p.outline, error = p.danger,
        )
    }
    val base = Typography()
    val typography = if (p.font == FontFamily.SansSerif) base else Typography(
        bodyLarge = base.bodyLarge.copy(fontFamily = p.font),
        bodyMedium = base.bodyMedium.copy(fontFamily = p.font),
        bodySmall = base.bodySmall.copy(fontFamily = p.font),
        titleLarge = base.titleLarge.copy(fontFamily = p.font),
        titleMedium = base.titleMedium.copy(fontFamily = p.font),
        labelLarge = base.labelLarge.copy(fontFamily = p.font),
    )
    CompositionLocalProvider(LocalPalette provides p) {
        MaterialTheme(colorScheme = scheme, typography = typography, content = content)
    }
}
