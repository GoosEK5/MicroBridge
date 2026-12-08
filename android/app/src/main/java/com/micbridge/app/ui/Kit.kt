package com.micbridge.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlinx.coroutines.delay

// The pieces every screen is built from. Each theme draws them its own way (see Look).

@Composable
fun themeShape(): Shape {
    val r = Palette.Current.radius
    return if (r == 0.dp) RectangleShape else RoundedCornerShape(r)
}

/** 1-px raised or sunken edges, as in the 2004 launcher. */
fun Modifier.bevel(raised: Boolean, light: Color, dark: Color, width: Dp = 1.dp): Modifier = drawBehind {
    val w = width.toPx()
    val tl = if (raised) light else dark
    val br = if (raised) dark else light
    drawRect(tl, Offset.Zero, Size(size.width, w))
    drawRect(tl, Offset.Zero, Size(w, size.height))
    drawRect(br, Offset(0f, size.height - w), Size(size.width, w))
    drawRect(br, Offset(size.width - w, 0f), Size(w, size.height))
}

/** A panel of the current theme. */
@Composable
fun Card(modifier: Modifier = Modifier, padding: Dp = 16.dp, content: @Composable ColumnScope.() -> Unit) {
    val p = Palette.Current
    val shape = themeShape()
    val base = modifier.fillMaxWidth()
    val styled = when (p.look) {
        Look.GLASS -> base.clip(shape).background(GlassFill).border(1.dp, GlassRim, shape)
        Look.AERO, Look.LAUNCHER -> base.clip(shape).background(p.surface).border(1.dp, p.outline, shape)
        Look.CLASSIC -> base.background(p.surface).bevel(raised = false, light = p.bevelLight, dark = p.bevelDark)
        else -> base.clip(shape).background(if (p.snow) p.surface.copy(alpha = 0.86f) else p.surface) // Christmas: the room shows through
    }
    Column(styled.padding(padding), content = content)
}

@Composable
private fun ButtonLabel(text: String, color: Color, size: TextUnit, primary: Boolean) {
    val p = Palette.Current
    val upper = p.look == Look.HUD || (p.look == Look.LAUNCHER && primary)
    // a label too long for its button (a long word, a wide theme font) shrinks a little instead of being cut
    var scale by remember(text, size, p.font) { mutableStateOf(1f) }
    Text(
        if (upper) text.uppercase() else text,
        color = color,
        fontSize = size * scale,
        onTextLayout = { if (it.hasVisualOverflow && scale > 0.72f) scale -= 0.04f },
        fontWeight = if (p.look == Look.AERO || (p.look == Look.CLASSIC && !primary)) FontWeight.Normal else FontWeight.SemiBold,
        letterSpacing = if (p.look == Look.HUD) 2.sp else 0.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        style = if (p.look == Look.HUD && primary) LocalTextStyle.current.copy(shadow = Shadow(Color(0xA6FFA000), blurRadius = 10f)) else LocalTextStyle.current,
    )
}

/** The main action of a screen, drawn in the current theme. */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    height: Dp = 52.dp,
    fontSize: TextUnit = 16.sp,
) = ThemedButton(text, onClick, modifier, icon, height, fontSize, primary = true)

/** A second-level action. */
@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    height: Dp = 52.dp,
    fontSize: TextUnit = 15.sp,
) = ThemedButton(text, onClick, modifier, icon, height, fontSize, primary = false)

@Composable
private fun ThemedButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier,
    icon: ImageVector?,
    height: Dp,
    fontSize: TextUnit,
    primary: Boolean,
) {
    val p = Palette.Current
    val pill = RoundedCornerShape(50)
    var shape: Shape = themeShape()
    var m = modifier.heightIn(min = height)
    val fg: Color
    when (p.look) {
        Look.GLASS -> {
            shape = pill
            m = (if (primary) m.clip(shape).background(p.accent.copy(alpha = 0.88f)).background(GlassShine) else m.clip(shape).background(GlassFill))
                .border(1.dp, GlassRim, shape)
            fg = Color.White
        }
        Look.AERO -> {
            shape = RoundedCornerShape(3.dp)
            val brush = if (primary) {
                Brush.verticalGradient(0f to Color(0xFFEAF6FD), 0.49f to Color(0xFFD9F0FC), 0.5f to Color(0xFFBEE6FD), 1f to Color(0xFFA7D9F5))
            } else {
                Brush.verticalGradient(0f to Color(0xFFF2F2F2), 0.49f to Color(0xFFEBEBEB), 0.5f to Color(0xFFDDDDDD), 1f to Color(0xFFCFCFCF))
            }
            m = m.clip(shape).background(brush).border(1.dp, if (primary) Color(0xFF3C7FB1) else Color(0xFF707070), shape)
            fg = Color.Black
        }
        Look.HUD -> {
            shape = RectangleShape
            m = m.background(if (primary) Color(0x0FFFA000) else Color(0x14FFA000)).border(1.dp, if (primary) Color(0xBFFFA000) else Color(0x40FFA000))
            fg = if (primary) Color(0xFFFFA000) else p.textPrimary
        }
        Look.CLASSIC -> {
            shape = RectangleShape
            m = m.background(p.surfaceHigh).bevel(raised = true, light = p.bevelLight, dark = p.bevelDark)
            fg = if (primary) Color(0xFFE4D86A) else p.textPrimary
        }
        Look.STEAM -> {
            shape = RoundedCornerShape(2.dp)
            m = if (primary) {
                m.clip(shape).background(Brush.horizontalGradient(listOf(Color(0xFF6FA720), Color(0xFF4E7F17))))
            } else {
                m.clip(shape).background(Color(0x2E66C0F4))
            }
            fg = if (primary) Color(0xFFE9F7D3) else Color(0xFF66C0F4)
        }
        Look.LAUNCHER -> {
            shape = RoundedCornerShape(4.dp)
            val face = if (primary) Color(0xFF3C8527) else Color(0xFF48494A)
            val lip = if (primary) Color(0xFF1D4D13) else Color(0xFF2B2C2D)
            val shine = if (primary) Color(0xFF52A535) else Color(0xFF5E5F60)
            m = m.clip(shape).background(face).drawBehind {
                drawRect(lip, Offset(0f, size.height - 4.dp.toPx()), Size(size.width, 4.dp.toPx()))
                drawRect(shine, Offset.Zero, Size(size.width, 2.dp.toPx()))
            }
            fg = Color.White
        }
        Look.FLAT -> {
            m = m.clip(shape).background(if (primary) p.accent else p.surfaceHigh)
            fg = if (primary) p.onAccent else p.textPrimary
        }
    }
    Box(
        m.clickable(role = Role.Button, onClick = onClick).padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
            }
            ButtonLabel(text, fg, fontSize, primary)
        }
    }
}

/** On/off control: a switch, or a check box in the themes that never had switches. */
@Composable
fun ThemedToggle(checked: Boolean, onChange: (Boolean) -> Unit) {
    val p = Palette.Current
    when (p.look) {
        Look.AERO, Look.CLASSIC -> Checkbox(
            checked = checked,
            onCheckedChange = onChange,
            colors = CheckboxDefaults.colors(
                checkedColor = if (p.look == Look.AERO) Color(0xFF2F6FB4) else p.select,
                uncheckedColor = if (p.look == Look.AERO) Color(0xFF8E8F8F) else p.bevelLight,
                checkmarkColor = Color.White,
            ),
        )
        else -> Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = if (p.look == Look.HUD) Color(0xFFFFA000) else Color.White,
                checkedTrackColor = when (p.look) {
                    Look.GLASS -> p.live
                    Look.HUD -> Color(0x40FFA000)
                    else -> p.accent
                },
                checkedBorderColor = if (p.look == Look.HUD) Color(0xFFFFA000) else Color.Transparent,
                uncheckedThumbColor = p.textMuted,
                uncheckedTrackColor = if (p.surfaceHigh.alpha < 1f) Color(0x33000000) else p.surfaceHigh,
                uncheckedBorderColor = p.outline,
            ),
        )
    }
}

/** Small heading above a group of settings. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    val p = Palette.Current
    when (p.look) {
        Look.HUD -> Text(text.uppercase(), modifier, color = p.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
        Look.CLASSIC -> Text(text, modifier, color = p.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Look.STEAM -> Text(text.uppercase(), modifier, color = Color.White, fontSize = 13.sp, letterSpacing = 1.5.sp)
        Look.AERO -> Text(text, modifier, color = Color(0xFF1E395B), fontSize = 14.sp)
        Look.GLASS -> Text(text, modifier, color = Color(0xC7FFFFFF), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        else -> Text(text.uppercase(), modifier, color = p.textSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.2.sp)
    }
}

/** Big screen title. */
@Composable
fun Heading(text: String, modifier: Modifier = Modifier, size: TextUnit = 28.sp, center: Boolean = false) {
    val p = Palette.Current
    val align = if (center) TextAlign.Center else TextAlign.Start
    when (p.look) {
        Look.HUD -> Text(
            text.uppercase(), modifier, color = p.accent, fontSize = size * 0.85f, fontWeight = FontWeight.Bold, letterSpacing = 3.sp,
            textAlign = align, style = LocalTextStyle.current.copy(shadow = Shadow(Color(0x8CFFA000), blurRadius = 14f)),
        )
        Look.STEAM -> Text(text, modifier, color = Color.White, fontSize = size, fontWeight = FontWeight.Light, textAlign = align)
        Look.AERO -> Text(text, modifier, color = Color(0xFF1E395B), fontSize = size * 0.85f, fontWeight = FontWeight.Normal, textAlign = align)
        Look.CLASSIC -> Text(text, modifier, color = p.textPrimary, fontSize = size * 0.72f, fontWeight = FontWeight.Normal, textAlign = align)
        else -> Text(text, modifier, color = p.textPrimary, fontSize = size, fontWeight = FontWeight.Bold, textAlign = align)
    }
}

/** A row in a settings list: icon, title, and whatever goes on the right. */
@Composable
fun ListRow(
    title: String,
    icon: ImageVector,
    onClick: (() -> Unit)? = null,
    subtitle: String? = null,
    titleColor: Color? = null,
    trailing: @Composable () -> Unit = {},
) {
    val p = Palette.Current
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconTile(icon)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = titleColor ?: p.textPrimary, fontSize = 15.sp)
            if (subtitle != null) Text(subtitle, color = p.textSecondary, fontSize = 13.sp, lineHeight = 18.sp)
        }
        trailing()
    }
}

@Composable
fun IconTile(icon: ImageVector, size: Dp = 32.dp) {
    val p = Palette.Current
    val shape = if (p.radius == 0.dp) RectangleShape else RoundedCornerShape((p.radius - 6.dp).coerceAtLeast(4.dp))
    val bg = when (p.look) {
        Look.STEAM -> Color(0x2466C0F4)
        Look.GLASS -> Color(0x29FFFFFF)
        Look.HUD -> Color(0x1AFFA000)
        else -> p.surfaceHigh
    }
    val tint = when (p.look) {
        Look.GLASS -> Color.White
        Look.LAUNCHER -> Color(0xFF6CC349)
        else -> p.accent
    }
    Box(
        Modifier.size(size).clip(shape).background(bg).then(
            if (p.look == Look.CLASSIC) Modifier.bevel(raised = true, light = p.bevelLight, dark = p.bevelDark) else Modifier,
        ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.56f))
    }
}

@Composable
fun RowDivider() {
    Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(1.dp).background(Palette.Outline))
}

// ------------------------------------------------------------------ background

/** The screen behind everything, with the theme's own decoration (snow, sun, moving colours). */
@Composable
fun ThemedBackground(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val p = Palette.Current
    val base = when {
        p.look == Look.STEAM -> Modifier.background(Brush.verticalGradient(0f to Color(0xFF2A475E), 0.35f to Color(0xFF1B2838), 1f to Color(0xFF1B2838)))
        p.look == Look.HUD -> Modifier.background(Brush.radialGradient(listOf(Color(0xFF2B1B05), Color.Black), center = Offset(200f, 0f), radius = 1400f))
        p.look == Look.AERO -> Modifier.background(Brush.verticalGradient(listOf(Color.White, Color(0xFFF1F5FA))))
        else -> Modifier.background(p.bg)
    }
    Box(modifier.fillMaxSize().then(base)) {
        if (p.look == Look.GLASS) MovingColours(Modifier.matchParentSize())
        if (p.summer) Sun(Modifier.align(Alignment.TopEnd).padding(top = 28.dp, end = 10.dp).size(96.dp))
        if (p.snow) ChristmasScene(Modifier.matchParentSize())
        content()
    }
}

/**
 * A clock for the slow backdrops (glass, snow): 0..1 over [periodMs] (and back if [reverse]), ticking
 * about 20 times a second instead of at the screen's 60–120 Hz. They move slowly, so it looks the
 * same and costs several times less.
 */
@Composable
fun rememberSlowClock(periodMs: Long, reverse: Boolean = false, tickMs: Long = 50): State<Float> {
    val t = remember { mutableFloatStateOf(0f) }
    val animations = LocalAnimations.current
    LaunchedEffect(periodMs, reverse, animations) {
        if (!animations) {
            t.floatValue = 0.3f // "Remove animations" is on: the backdrop stands still
            return@LaunchedEffect
        }
        val start = System.nanoTime()
        while (true) {
            val ms = (System.nanoTime() - start) / 1_000_000L
            val span = if (reverse) periodMs * 2 else periodMs
            val phase = (ms % span).toFloat() / periodMs
            t.floatValue = if (reverse && phase > 1f) 2f - phase else phase
            delay(tickMs)
        }
    }
    return t
}

/** Glass lit from above: a little brighter at the top, like a pane catching light. */
val GlassFill = Brush.verticalGradient(listOf(Color(0x33FFFFFF), Color(0x14FFFFFF)))

/** The bright rim of a glass pane: strong along the top-left edge, faint in the middle, lit again at the bottom. */
val GlassRim = Brush.linearGradient(0f to Color(0xA6FFFFFF), 0.4f to Color(0x1FFFFFFF), 1f to Color(0x47FFFFFF))

/** The shine on a tinted glass button: light on its upper half. */
val GlassShine = Brush.verticalGradient(0f to Color(0x47FFFFFF), 0.55f to Color(0x00FFFFFF))

/** Four soft colour blobs drifting slowly: the "liquid glass" backdrop. */
@Composable
private fun MovingColours(modifier: Modifier) {
    val t by rememberSlowClock(16000, reverse = true)
    Canvas(modifier) {
        drawRect(Color(0xFF05070D))
        // deep blue, violet, a warm sunset glow and a little sky blue: soft, like a modern phone wallpaper
        val blobs = listOf(
            Triple(Offset(0.2f, 0.12f), Color(0xE62B5CFF), 0.6f),
            Triple(Offset(0.85f, 0.3f), Color(0xCC8E44EC), 0.5f),
            Triple(Offset(0.5f, 0.95f), Color(0xBFFF6A3D), 0.65f),
            Triple(Offset(0.05f, 0.65f), Color(0x9900A3FF), 0.45f),
        )
        blobs.forEachIndexed { i, (pos, color, r) ->
            val a = t * 2f * PI.toFloat() + i * 1.7f
            val c = Offset(
                (pos.x + 0.08f * cos(a)) * size.width,
                (pos.y + 0.06f * sin(a)) * size.height,
            )
            val radius = r * size.minDimension * 1.1f
            drawCircle(Brush.radialGradient(listOf(color, color.copy(alpha = 0f)), center = c, radius = radius), radius, c)
        }
    }
}

@Composable
private fun Sun(modifier: Modifier) {
    Canvas(modifier) {
        val c = Offset(size.width / 2, size.height / 2)
        val r = size.minDimension * 0.23f
        drawCircle(Color(0xFFFFC93C), r, c)
        val ray = Stroke(width = size.minDimension * 0.05f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        for (i in 0 until 8) {
            val a = i * PI.toFloat() / 4f
            val p1 = Offset(c.x + cos(a) * r * 1.45f, c.y + sin(a) * r * 1.45f)
            val p2 = Offset(c.x + cos(a) * r * 1.95f, c.y + sin(a) * r * 1.95f)
            drawLine(Color(0xFFFFB21E), p1, p2, ray.width, ray.cap)
        }
    }
}

/** Sea waves along the top edge of the bottom bar in the summer theme. */
@Composable
fun Waves(modifier: Modifier) {
    Canvas(modifier) {
        fun wave(base: Float, amp: Float, color: Color) {
            val path = Path()
            path.moveTo(0f, size.height)
            path.lineTo(0f, base)
            val step = size.width / 6f
            var x = 0f
            var up = true
            while (x < size.width) {
                path.quadraticBezierTo(x + step / 2, if (up) base - amp else base + amp, x + step, base)
                x += step
                up = !up
            }
            path.lineTo(size.width, size.height)
            path.close()
            drawPath(path, color)
        }
        wave(size.height * 0.45f, size.height * 0.35f, Color(0xFF7CCFD6))
        wave(size.height * 0.7f, size.height * 0.25f, Color(0xFF0A7C86))
    }
}

/** Black-and-amber hazard stripe of the retro theme. */
@Composable
fun HazardStripe() {
    Canvas(Modifier.fillMaxWidth().height(6.dp)) {
        val w = 10.dp.toPx()
        var x = -size.height
        var i = 0
        while (x < size.width + size.height) {
            val path = Path().apply {
                moveTo(x, size.height)
                lineTo(x + w, size.height)
                lineTo(x + w + size.height, 0f)
                lineTo(x + size.height, 0f)
                close()
            }
            drawPath(path, if (i % 2 == 0) Color(0xFFFFA000) else Color.Black)
            x += w
            i++
        }
    }
}


/**
 * Gentle snow for the Christmas theme, in three depths: far flakes are small, dim and slow, near ones
 * bigger and a little faster. Positions come from the time alone, redrawn in step with the screen
 * (a fixed 20 Hz tick made fast flakes jump), and every flake melts away near the bottom.
 */
@Composable
fun Snowfall(modifier: Modifier) {
    val flakes = remember {
        val r = java.util.Random(7)
        List(42) { i ->
            val depth = i % 3 // 0 far, 1 middle, 2 near
            Flake(
                x = r.nextFloat(), y = r.nextFloat(),
                speed = floatArrayOf(12f, 20f, 30f)[depth] * (0.85f + r.nextFloat() * 0.3f),
                radius = floatArrayOf(0.9f, 1.4f, 2.1f)[depth] + r.nextFloat() * 0.5f,
                alpha = floatArrayOf(0.28f, 0.45f, 0.62f)[depth] + r.nextFloat() * 0.12f,
                phase = r.nextFloat() * 2f * PI.toFloat(),
                sway = floatArrayOf(3f, 5f, 8f)[depth],
            )
        }
    }
    val t by rememberFrameSeconds()
    Canvas(modifier) {
        val h = size.height
        val margin = 8.dp.toPx()
        val travel = h + margin * 2
        for (f in flakes) {
            val dist = f.y * travel + f.speed.dp.toPx() * t
            val y = dist % travel - margin
            val lap = floor(dist / travel)
            val x = ((f.x + lap * 0.618f) % 1f) * size.width + sin(t * 0.7f + f.phase) * f.sway.dp.toPx()
            val melt = ((h - y) / (h * 0.2f)).coerceIn(0f, 1f) // the lowest fifth of the screen
            drawCircle(
                Color.White.copy(alpha = f.alpha * melt),
                radius = f.radius.dp.toPx() * (0.6f + 0.4f * melt),
                center = Offset(x, y),
            )
        }
    }
}

private class Flake(val x: Float, val y: Float, val speed: Float, val radius: Float, val alpha: Float, val phase: Float, val sway: Float)

/**
 * Seconds since the backdrop appeared, updated in step with the screen (at most ~60 times a second,
 * also on 120 Hz phones). Stands still when animations are off.
 */
@Composable
fun rememberFrameSeconds(): State<Float> {
    val t = remember { mutableFloatStateOf(0f) }
    val animations = LocalAnimations.current
    LaunchedEffect(animations) {
        if (!animations) {
            t.floatValue = 30f
            return@LaunchedEffect
        }
        val start = withFrameNanos { it }
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                if (now - last >= 15_000_000L) {
                    last = now
                    t.floatValue = (((now - start) / 1_000_000L) % 3_600_000L) / 1000f // wraps once an hour
                }
            }
        }
    }
    return t
}
