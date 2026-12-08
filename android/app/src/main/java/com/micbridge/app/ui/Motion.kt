package com.micbridge.app.ui

import android.provider.Settings
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

/*
 * Small one-shot animations, in three groups (chosen by the user):
 *   main themes (Dark, Light, Indigo, Glass) — smooth: colours flow, buttons spring;
 *   themed ones (Christmas, Summer)          — festive: snowflakes, a garland, water rings, sun rays;
 *   old ones (Aero, Amber, Olive, Navy, Blocks) — each moves the way its era did.
 * Nothing here runs in the background: each effect lasts well under a second (the Navy notice 2.4 s)
 * and only the voice feedback follows the level that the app measures anyway.
 */

/** How a theme moves. [pressMs] and [connectMs] are the lengths of the press and "connected" effects. */
enum class Motion(val pressMs: Int, val connectMs: Int, val textFadeMs: Int) {
    MAIN(320, 750, 150),
    GLASS(460, 800, 150),
    XMAS(560, 950, 150),
    SUMMER(460, 1340, 150),
    AERO(420, 650, 120),
    HUD(160, 700, 0),
    CLASSIC(220, 700, 0),
    STEAM(220, 2400, 120),
    BLOCKS(200, 600, 0),
}

val AppPalette.motion: Motion
    get() = when (look) {
        Look.GLASS -> Motion.GLASS
        Look.AERO -> Motion.AERO
        Look.HUD -> Motion.HUD
        Look.CLASSIC -> Motion.CLASSIC
        Look.STEAM -> Motion.STEAM
        Look.LAUNCHER -> Motion.BLOCKS
        Look.FLAT -> when {
            snow -> Motion.XMAS
            summer -> Motion.SUMMER
            else -> Motion.MAIN
        }
    }

/** False when the phone's "Remove animations" is on: then the app stands still too. */
val LocalAnimations = staticCompositionLocalOf { true }

@Composable
fun rememberSystemAnimations(): Boolean {
    val context = LocalContext.current
    return remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    }
}

/** Jumps in [n] steps instead of moving smoothly, for the blocky and old themes. */
fun steps(n: Int) = Easing { f -> if (f >= 1f) 1f else floor(f * n) / n }

/** A value through (time, value) points, straight between them; [t] runs 0..1. */
fun track(t: Float, vararg points: Pair<Float, Float>): Float {
    if (t <= points.first().first) return points.first().second
    for (i in 1 until points.size) {
        val (t1, v1) = points[i]
        if (t <= t1) {
            val (t0, v0) = points[i - 1]
            return v0 + (v1 - v0) * ((t - t0) / (t1 - t0))
        }
    }
    return points.last().second
}

/** How the button colour follows a state change. */
fun <T> stateSpec(m: Motion, animations: Boolean): AnimationSpec<T> = when {
    !animations || m == Motion.HUD || m == Motion.CLASSIC -> snap()
    m == Motion.BLOCKS -> tween(300, easing = steps(3))
    m == Motion.AERO -> tween(200)
    m == Motion.STEAM -> tween(150)
    else -> tween(300)
}

/** 0..1 while the "connected" effect plays, 1 at rest. Fires only when a connection is made, not on opening. */
@Composable
fun rememberConnectFx(connected: Boolean, m: Motion): Animatable<Float, AnimationVector1D> {
    val fx = remember { Animatable(1f) }
    val animations = LocalAnimations.current
    var was by remember { mutableStateOf(connected) }
    LaunchedEffect(connected) {
        val fire = connected && !was
        was = connected
        if (fire && animations) {
            fx.snapTo(0f)
            fx.animateTo(1f, tween(m.connectMs, easing = LinearEasing))
        }
    }
    return fx
}

/** Plays the press effect: 0..1 over the theme's length (1 at rest). */
suspend fun Animatable<Float, AnimationVector1D>.press(m: Motion) {
    snapTo(0f)
    animateTo(1f, tween(m.pressMs, easing = LinearEasing))
}

/** The press as a transform of the whole button. */
fun GraphicsLayerScope.pressTransform(m: Motion, t: Float) {
    if (t >= 1f) return
    when (m) {
        Motion.MAIN -> track(t, 0f to 1f, .35f to .93f, .75f to 1.03f, 1f to 1f).let { scaleX = it; scaleY = it }
        Motion.GLASS -> track(t, 0f to 1f, .3f to .86f, .7f to 1.07f, 1f to 1f).let { scaleX = it; scaleY = it }
        Motion.XMAS -> {
            transformOrigin = TransformOrigin(0.5f, 0f) // swings from the top, like a bell
            rotationZ = track(t, 0f to 0f, .2f to -10f, .45f to 8f, .7f to -4f, 1f to 0f)
        }
        Motion.SUMMER -> {
            scaleX = track(t, 0f to 1f, .3f to 1.12f, .6f to .94f, 1f to 1f)
            scaleY = track(t, 0f to 1f, .3f to .86f, .6f to 1.07f, 1f to 1f)
        }
        Motion.CLASSIC -> if (t < .9f) {
            translationX = 1.dp.toPx()
            translationY = 1.dp.toPx()
        }
        Motion.BLOCKS -> if (t < .9f) translationY = 3.dp.toPx()
        else -> {}
    }
}

/** Old menus blinked their title twice when something happened. */
fun blinkAlpha(t: Float): Float = if (t < 1f && floor(t * 4).toInt() % 2 == 1) 0f else 1f

/** Tab and screen changes. Sizes in pixels come from the caller (8, 12 and 16 dp). */
fun tabTransition(m: Motion, animations: Boolean, d8: Int, d12: Int, d16: Int): ContentTransform {
    val gone = fadeOut(snap())
    if (!animations) return fadeIn(snap()) togetherWith gone
    val out = fadeOut(tween(90))
    val bouncy = spring<Float>(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow)
    return when (m) {
        Motion.MAIN -> (fadeIn(tween(220, 60)) + slideInVertically(tween(220, 60, FastOutSlowInEasing)) { d8 }) togetherWith out
        Motion.GLASS -> (
            fadeIn(tween(240, 60)) +
                slideInVertically(spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow)) { d8 } +
                scaleIn(bouncy, initialScale = 0.98f)
            ) togetherWith out
        Motion.XMAS -> (fadeIn(tween(320, 60)) + slideInVertically(tween(320, 60, LinearOutSlowInEasing)) { -d12 }) togetherWith out
        Motion.SUMMER -> (
            fadeIn(tween(260, 60)) +
                slideInHorizontally(spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow)) { d16 }
            ) togetherWith out
        Motion.AERO, Motion.STEAM -> fadeIn(tween(150, 50)) togetherWith fadeOut(tween(70))
        Motion.HUD -> fadeIn(
            keyframes {
                durationMillis = 180
                0f at 0
                1f at 54
                0.3f at 90
                1f at 180
            },
        ) togetherWith gone
        Motion.CLASSIC -> fadeIn(snap()) togetherWith gone
        Motion.BLOCKS -> slideInHorizontally(tween(200, easing = steps(4))) { d16 } togetherWith gone
    }
}

// ------------------------------------------------------------------ drawing around the round button

/** Live feedback of the voice around the button; [level] is 0 when nothing is sent. */
fun DrawScope.drawVoice(m: Motion, base: Float, level: Float, live: Color) {
    when (m) {
        Motion.MAIN, Motion.GLASS -> if (level > 0.01f) {
            val ring = if (m == Motion.GLASS) Color.White else live
            drawCircle(ring.copy(alpha = 0.15f + 0.65f * level), radius = base * 1.16f * (1f + 0.08f * level), style = Stroke(2.dp.toPx()))
        }
        Motion.XMAS -> {
            // a garland: the louder, the more lights
            val lit = (level * 12).roundToInt()
            val colours = listOf(Color(0xFFD7B56D), Color(0xFFC95A64), Color(0xFF6DB58C))
            for (i in 0 until 12) {
                val a = i / 12f * 2f * PI.toFloat() - PI.toFloat() / 2f
                val c = center + Offset(cos(a), sin(a)) * (base * 1.32f)
                drawCircle(if (i < lit) colours[i % 3] else Color(0x24FFFFFF), 4.dp.toPx(), c)
            }
        }
        Motion.SUMMER -> {
            // sun rays that grow with the voice
            val len = 12.dp.toPx() * (0.3f + 1.4f * level)
            for (i in 0 until 8) {
                val a = i / 8f * 2f * PI.toFloat() - PI.toFloat() / 2f
                val dir = Offset(cos(a), sin(a))
                val start = center + dir * (base * 1.18f)
                drawLine(Color(0xFFFFB21E), start, start + dir * len, 3.dp.toPx(), StrokeCap.Round)
            }
        }
        else -> {}
    }
}

/** The "connected" moment around the button; [t] runs 0..1. */
fun DrawScope.drawConnect(m: Motion, base: Float, t: Float, live: Color, accent: Color) {
    if (t >= 1f) return
    when (m) {
        Motion.MAIN -> ring(base, 2f, t, live)
        Motion.GLASS -> ring(base, 2.1f, t, Color.White)
        Motion.SUMMER -> for (k in 0..1) {
            // two rings, like a drop falling into water
            val local = (t * 1340f - k * 240f) / 1100f
            if (local in 0f..1f) ring(base, 2.3f, local, accent)
        }
        Motion.XMAS -> {
            val e = FastOutSlowInEasing.transform(t)
            for (i in 0 until 12) {
                val jitter = (i * 37 % 11) / 11f
                val a = i / 12f * 2f * PI.toFloat() + jitter * 0.4f
                val dist = base * 0.85f + (70.dp.toPx() + jitter * 16.dp.toPx()) * e
                val c = center + Offset(cos(a), sin(a)) * dist
                if (i % 2 == 1) {
                    drawCircle(Color(0xFFD7B56D).copy(alpha = 1f - t), 3.dp.toPx(), c)
                } else {
                    snowflake(c, 6.dp.toPx(), Color(0xFFF6F2E7).copy(alpha = 1f - t))
                }
            }
        }
        else -> {}
    }
}

/** Square bits flying out in jumps, for the blocky theme; [c] is where they start. */
fun DrawScope.drawBlocks(t: Float, c: Offset, colour: Color) {
    if (t >= 1f) return
    val s = floor(t * 6f) / 6f
    val side = 8.dp.toPx()
    for (i in 0 until 8) {
        val jitter = (i * 37 % 11) / 11f
        val a = i / 8f * 2f * PI.toFloat() + jitter * 0.4f
        val p = c + Offset(cos(a), sin(a)) * (24.dp.toPx() + (70.dp.toPx() + jitter * 16.dp.toPx()) * s)
        drawRect(colour.copy(alpha = 1f - s), p - Offset(side / 2, side / 2), androidx.compose.ui.geometry.Size(side, side))
    }
}

private fun DrawScope.ring(base: Float, to: Float, t: Float, colour: Color) {
    val e = LinearOutSlowInEasing.transform(t)
    drawCircle(colour.copy(alpha = 0.75f * (1f - e)), radius = base * (1f + (to - 1f) * e), style = Stroke(2.dp.toPx()))
}

private fun DrawScope.snowflake(c: Offset, r: Float, colour: Color) {
    for (k in 0..2) {
        val a = k * PI.toFloat() / 3f
        val d = Offset(cos(a), sin(a)) * r
        drawLine(colour, c - d, c + d, 1.5.dp.toPx(), StrokeCap.Round)
    }
}
