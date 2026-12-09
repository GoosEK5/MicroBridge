package com.micbridge.app.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.micbridge.app.R
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/**
 * The Christmas theme's backdrop: a winter night with a little house on the hill on the main
 * screen, and inside that house — a fireplace, a tree, a window onto the same night and Arthur,
 * the MicBridge elephant (drawn by GoosEK5) — everywhere else. Moving between them "walks into"
 * the house: the night zooms into its lit window and the room fades in.
 *
 * Drawn from shapes, so it is sharp on any screen; laid out on a 393×852 (portrait) or
 * 1044×720 (landscape) design canvas anchored to the bottom.
 */
internal val LocalSceneInside = compositionLocalOf { false }

@Composable
fun ChristmasScene(modifier: Modifier) {
    val inside = LocalSceneInside.current
    val animations = LocalAnimations.current
    val p by animateFloatAsState(
        if (inside) 1f else 0f,
        if (animations) tween(750, easing = FastOutSlowInEasing) else snap(),
        label = "christmas-scene",
    )
    BoxWithConstraints(modifier) {
        val size = Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
        val f = remember(size) { SceneFrame(size) }
        if (p < 1f) {
            val door = f.cottageWindow()
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    val zoom = 1f + 6f * p * p
                    scaleX = zoom
                    scaleY = zoom
                    transformOrigin = TransformOrigin(door.x / size.width.coerceAtLeast(1f), door.y / size.height.coerceAtLeast(1f))
                    alpha = 1f - smooth(0.45f, 1f, p)
                },
            ) {
                Canvas(Modifier.fillMaxSize()) { drawNight(f) }
                Snowfall(Modifier.fillMaxSize())
            }
        }
        if (p > 0f) {
            val arthur = ImageBitmap.imageResource(R.drawable.arthur)
            val shadow = ImageBitmap.imageResource(R.drawable.arthur_shadow)
            val t by rememberFrameSeconds()
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    alpha = smooth(0.3f, 0.95f, p)
                    val s = 1.1f - 0.1f * p
                    scaleX = s
                    scaleY = s
                },
            ) {
                // the still room in its own layer, recorded once; only the moving bits are redrawn every frame
                Canvas(Modifier.fillMaxSize().graphicsLayer()) { drawRoom(f, 0f, arthur, shadow, moving = false) }
                Canvas(Modifier.fillMaxSize()) { drawRoom(f, t, arthur, shadow, moving = true) }
            }
        }
    }
}

private fun smooth(a: Float, b: Float, x: Float): Float {
    val k = ((x - a) / (b - a)).coerceIn(0f, 1f)
    return k * k * (3 - 2 * k)
}

private fun c(hex: Long) = Color(hex)

// ------------------------------------------------------------------------------ layout

/** Maps the design canvas onto the screen: bottom-anchored, centred when wider than the design. */
private class SceneFrame(val size: Size) {
    val portrait = size.width < size.height * 0.8f
    val dw = if (portrait) 393f else 1044f
    val dh = if (portrait) 852f else 720f
    val u = if (portrait) size.width / dw else min(size.width / dw, size.height / dh)
    val dx = (size.width - dw * u) / 2f
    fun x(v: Float) = dx + v * u
    fun yb(v: Float) = size.height - (dh - v) * u
    fun s(v: Float) = v * u

    // night
    val horizon get() = yb(if (portrait) 650f else 560f)
    val moon get() = if (portrait) Triple(x(330f), s(96f), s(16f)) else Triple(size.width - s(54f), s(58f), s(20f))
    val cottage get() = if (portrait) Triple(x(300f), yb(660f), 0.9f) else Triple(x(840f), yb(615f), 1.0f)
    val pines get() = if (portrait) listOf(Triple(40f, 690f, 70f), Triple(82f, 700f, 52f), Triple(120f, 712f, 40f), Triple(352f, 705f, 60f), Triple(230f, 720f, 34f))
    else listOf(Triple(300f, 600f, 80f), Triple(360f, 612f, 58f), Triple(640f, 610f, 52f), Triple(980f, 600f, 74f), Triple(700f, 622f, 40f))

    fun cottageWindow(): Offset {
        val (cx, cy, k) = cottage
        return Offset(cx, cy + s(7f * k))
    }

    // room
    val floorY get() = yb(if (portrait) 690f else 600f)
    val window get() = if (portrait) Rect(x(215f), s(70f), x(365f), s(260f)) else Rect(x(330f), s(90f), x(520f), s(300f))
    val fireplace get() = if (portrait) Triple(x(110f), yb(692f), 0.78f) else Triple(x(560f), yb(602f), 0.95f)
    val tree get() = if (portrait) Triple(x(320f), yb(704f), 0.82f) else Triple(x(900f), yb(610f), 1.05f)
    // Arthur lies across the rug, head towards the fire; his mug of cocoa stands by his trunk
    val arthur get() = if (portrait) Triple(x(196f), yb(736f), 0.47f) else Triple(x(770f), yb(662f), 0.686f)
    val rug get() = if (portrait) Rect(x(196f - 110f), yb(738f - 40f), x(196f + 110f), yb(738f + 40f))
    else Rect(x(770f - 125f), yb(664f - 44f), x(770f + 125f), yb(664f + 44f))
    val cocoa get() = if (portrait) Triple(x(140f), yb(752f), 0.8f) else Triple(x(688f), yb(680f), 1.0f)
}

// ------------------------------------------------------------------------------ night

private val Stars = run {
    val r = java.util.Random(3)
    List(90) { floatArrayOf(r.nextFloat(), r.nextFloat() * 0.55f, 0.5f + r.nextFloat() * 0.9f, 0.25f + r.nextFloat() * 0.45f) }
}

private fun DrawScope.drawNight(f: SceneFrame) {
    val w = size.width
    val h = size.height
    drawRect(Brush.verticalGradient(listOf(c(0xFF090E1B), c(0xFF18223B))))
    for (s in Stars) drawCircle(c(0xFFDCE3F0).copy(alpha = s[3]), f.s(s[2]).coerceAtLeast(1f), Offset(s[0] * w, s[1] * h))
    val (mx, my, mr) = f.moon
    drawCircle(Brush.radialGradient(listOf(c(0x38ECE6D2), Color.Transparent), Offset(mx, my), mr * 5), mr * 5, Offset(mx, my))
    drawCircle(c(0xEBECE6D2), mr, Offset(mx, my))

    val hz = f.horizon
    val far = Path().apply {
        moveTo(0f, hz + f.s(20f))
        quadraticTo(w * 0.25f, hz - f.s(30f), w * 0.5f, hz + f.s(5f))
        quadraticTo(w * 0.75f, hz + f.s(40f), w, hz - f.s(10f))
        lineTo(w, h); lineTo(0f, h); close()
    }
    drawPath(far, Brush.verticalGradient(listOf(c(0xFF3A4560), c(0xFF1D2640)), startY = hz - f.s(30f), endY = h))
    val near = Path().apply {
        moveTo(0f, hz + f.s(60f))
        quadraticTo(w * 0.35f, hz + f.s(10f), w * 0.7f, hz + f.s(45f))
        quadraticTo(w * 1.05f, hz + f.s(80f), w, hz + f.s(40f))
        lineTo(w, h); lineTo(0f, h); close()
    }
    drawPath(near, Brush.verticalGradient(listOf(c(0xE65F6B84), c(0xE62A3349)), startY = hz, endY = h))
    for ((px, py, ph) in f.pines) pine(f.x(px), f.yb(py), f.s(ph))
    val (cx, cy, k) = f.cottage
    cottage(cx, cy, f.s(k))
}

private fun DrawScope.pine(x: Float, y: Float, h: Float, dark: Color = c(0xFF0E1828), snow: Color = c(0xFF6C7891)) {
    val w = h * 0.62f
    drawRect(c(0xFF16121A), Offset(x - h * 0.04f, y - h * 0.06f), Size(h * 0.08f, h * 0.1f))
    for ((k, ww) in listOf(0f to 1f, 0.28f to 0.78f, 0.52f to 0.56f)) {
        val top = y - h * (0.55f + k * 0.8f)
        val base = y - h * k * 0.85f
        drawPath(Path().apply { moveTo(x - w * ww / 2, base); lineTo(x, top); lineTo(x + w * ww / 2, base); close() }, dark)
        drawPath(Path().apply { moveTo(x - w * ww * 0.18f, top + h * 0.12f); lineTo(x, top); lineTo(x + w * ww * 0.18f, top + h * 0.12f); close() }, snow)
    }
}

/** The little house: s is pixels per design unit. */
private fun DrawScope.cottage(x: Float, y: Float, s: Float) = translate(x, y) {
    fun o(a: Float, b: Float) = Offset(a * s, b * s)
    val warm = Brush.radialGradient(listOf(c(0x8CFFB15E), Color.Transparent), o(0f, 7f), 18 * s)
    drawRect(c(0xFF2A2232), o(-26f, -8f), Size(52 * s, 32 * s))
    drawPath(Path().apply { moveTo(-32 * s, -6 * s); lineTo(0f, -30 * s); lineTo(32 * s, -6 * s); close() }, c(0xFF8F9AB0))
    drawRect(c(0xFF2A2232), o(12f, -30f), Size(7 * s, 14 * s))
    drawPath(
        Path().apply { moveTo(15 * s, -34 * s); quadraticTo(21 * s, -42 * s, 15 * s, -48 * s); quadraticTo(9 * s, -55 * s, 17 * s, -62 * s) },
        c(0x597D879C), style = Stroke(2.5f * s),
    )
    drawRect(c(0xFFFFC970), o(-16f, 2f), Size(11 * s, 10 * s))
    drawRect(c(0xFFFFC970), o(5f, 2f), Size(11 * s, 10 * s))
    drawCircle(warm, 18 * s, o(0f, 7f))
}

// ------------------------------------------------------------------------------ room

private val WindowSnow = run {
    val r = java.util.Random(11)
    List(16) { floatArrayOf(r.nextFloat(), r.nextFloat(), 6f + r.nextFloat() * 8f, r.nextFloat() * 6.3f, 0.6f + r.nextFloat() * 0.9f) }
}

private val Bulbs = listOf(
    Triple(-22f, -60f, 0xFFD7B56D), Triple(18f, -72f, 0xFFC95A64), Triple(-8f, -110f, 0xFF8FB9D6), Triple(26f, -118f, 0xFFD7B56D),
    Triple(-26f, -128f, 0xFFC95A64), Triple(6f, -160f, 0xFFD7B56D), Triple(-14f, -176f, 0xFF8FB9D6), Triple(12f, -198f, 0xFFC95A64),
    Triple(-34f, -86f, 0xFF8FB9D6), Triple(36f, -90f, 0xFFC95A64),
)

/**
 * The room in two passes: [moving] false draws what stands still (once, into its own layer), true draws what
 * moves on top of it every frame: snow behind the window panes, the fire's flicker, lights, a blink, the steam.
 */
private fun DrawScope.drawRoom(f: SceneFrame, t: Float, elephant: ImageBitmap, shadow: ImageBitmap, moving: Boolean) {
    val w = size.width
    val h = size.height
    val fy = f.floorY
    if (moving) {
        window(f, t, moving = true)
        val (fx, fyy, fs) = f.fireplace
        fireplace(fx, fyy, f.s(fs), t, moving = true)
        val (tx, ty, ts) = f.tree
        tree(tx, ty, f.s(ts), t, moving = true)
        val (ax, ay, a) = f.arthur
        arthur(elephant, shadow, ax, ay, f.s(140f * a), t, moving = true)
        val (cx, cy, ck) = f.cocoa
        cocoa(cx, cy, f.s(ck), t, moving = true)
        // a touch darker overall, so text over the room stays easy to read
        drawRect(c(0x1F000000))
        return
    }
    drawRect(Brush.verticalGradient(listOf(c(0xFF141A2B), c(0xFF1D1A28)), endY = fy))
    var sx = 0f
    while (sx < w) {
        drawRect(c(0x05FFFFFF), Offset(sx, 0f), Size(f.s(14f), fy))
        sx += f.s(44f)
    }
    drawRect(c(0xFF1A1826), Offset(0f, fy - f.s(70f)), Size(w, f.s(70f)))
    drawRect(c(0xFF26222F), Offset(0f, fy - f.s(72f)), Size(w, f.s(4f)))
    drawRect(Brush.verticalGradient(listOf(c(0xFF2B2019), c(0xFF1B140F)), startY = fy, endY = h), Offset(0f, fy), Size(w, h - fy))
    var py = fy + f.s(16f)
    while (py < h) {
        drawLine(c(0x38000000), Offset(0f, py), Offset(w, py), f.s(2f))
        py += f.s(22f)
    }

    window(f, t, moving = false)
    val (fx, fyy, fs) = f.fireplace
    fireplace(fx, fyy, f.s(fs), t, moving = false)
    val rug = f.rug
    drawOval(c(0xFF6B2732), rug.topLeft, rug.size)
    drawOval(c(0xFF8A3A44), Offset(rug.left + f.s(12f), rug.top + f.s(6f)), Size(rug.width - f.s(24f), rug.height - f.s(12f)), style = Stroke(f.s(3f)))
    val (tx, ty, ts) = f.tree
    tree(tx, ty, f.s(ts), t, moving = false)
    val (ax, ay, a) = f.arthur
    arthur(elephant, shadow, ax, ay, f.s(140f * a), t, moving = false)
    val (cx, cy, ck) = f.cocoa
    cocoa(cx, cy, f.s(ck), t, moving = false)
}

private fun DrawScope.window(f: SceneFrame, t: Float, moving: Boolean) {
    val r = f.window
    val frame = c(0xFF3A2C24)
    fun bars() {
        drawRoundRect(frame, r.topLeft, r.size, androidx.compose.ui.geometry.CornerRadius(f.s(4f)), style = Stroke(f.s(9f)))
        drawLine(frame, Offset(r.center.x, r.top), Offset(r.center.x, r.bottom), f.s(6f))
        drawLine(frame, Offset(r.left, r.top + r.height * 0.45f), Offset(r.right, r.top + r.height * 0.45f), f.s(6f))
    }
    if (moving) {
        // snow outside, then the frame again over it: the flakes stay behind the glass
        clipRect(r.left, r.top, r.right, r.bottom) {
            for (s in WindowSnow) {
                val y = r.top + ((s[1] * r.height + f.s(s[2]) * t) % (r.height + f.s(4f))) - f.s(2f)
                val x = r.left + s[0] * r.width + sin(t * 0.7f + s[3]) * f.s(2f)
                drawCircle(c(0xCCFFFFFF), f.s(s[4]), Offset(x, y))
            }
        }
        bars()
        return
    }
    clipRect(r.left, r.top, r.right, r.bottom) {
        drawRect(Brush.verticalGradient(listOf(c(0xFF090E1B), c(0xFF18223B)), startY = r.top, endY = r.bottom), r.topLeft, r.size)
        for (i in 0 until 14) {
            val s = Stars[i]
            drawCircle(c(0xFFDCE3F0).copy(alpha = s[3]), f.s(s[2]).coerceAtLeast(1f), Offset(r.left + s[0] * r.width, r.top + s[1] * r.height * 0.9f))
        }
        drawCircle(c(0xE6ECE6D2), r.width * 0.09f, Offset(r.left + r.width * 0.72f, r.top + r.height * 0.24f))
        val hill = Path().apply {
            moveTo(r.left, r.top + r.height * 0.78f)
            quadraticTo(r.left + r.width * 0.5f, r.top + r.height * 0.62f, r.right, r.top + r.height * 0.8f)
            lineTo(r.right, r.bottom); lineTo(r.left, r.bottom); close()
        }
        drawPath(hill, Brush.verticalGradient(listOf(c(0xFF5F6B84), c(0xFF2A3349)), startY = r.top + r.height * 0.6f, endY = r.bottom))
        pine(r.left + r.width * 0.22f, r.top + r.height * 0.82f, r.height * 0.34f)
        pine(r.left + r.width * 0.4f, r.top + r.height * 0.8f, r.height * 0.26f)
        pine(r.left + r.width * 0.8f, r.top + r.height * 0.84f, r.height * 0.3f)
    }
    bars()
    drawRoundRect(c(0xFF46362C), Offset(r.left - f.s(10f), r.bottom), Size(r.width + f.s(20f), f.s(9f)), androidx.compose.ui.geometry.CornerRadius(f.s(2f)))
    drawRoundRect(c(0xBFC9D1DE), Offset(r.left - f.s(6f), r.bottom - f.s(4f)), Size(r.width + f.s(12f), f.s(5f)), androidx.compose.ui.geometry.CornerRadius(f.s(3f)))
}

/** Fireplace with its base centred at (x, y); s is pixels per design unit. The fire flickers with [t]. */
private fun DrawScope.fireplace(x: Float, y: Float, s: Float, t: Float, moving: Boolean) = translate(x, y) {
    fun o(a: Float, b: Float) = Offset(a * s, b * s)
    fun glow(alpha: Float) = drawCircle(
        Brush.radialGradient(listOf(c(0xFFFF9A4A).copy(alpha = alpha), c(0xFFFF9A4A).copy(alpha = alpha * 0.33f), Color.Transparent), o(0f, -60f), 240 * s),
        240 * s, o(0f, -60f),
    )
    if (moving) {
        // the warm light breathes over the still glow
        glow((0.06f + 0.05f * sin(t * 3.1f) + 0.03f * sin(t * 7.3f)).coerceAtLeast(0f))
        flames(s, t)
        listOf(Triple(-62f, -191f, 0xFFD7B56D), Triple(-14f, -193f, 0xFFC95A64), Triple(30f, -192f, 0xFF8FB9D6), Triple(72f, -191f, 0xFFD7B56D))
            .forEachIndexed { i, (bx, by, col) -> bulb(o(bx, by), 4 * s, c(col), twinkle(t, i + 20)) }
        return@translate
    }
    glow(0.2f)
    drawRect(c(0xFF3B3337), o(-85f, -185f), Size(170 * s, 185 * s))
    val joint = c(0xFF2C2629)
    for (row in listOf(-150f, -115f, -80f, -45f)) {
        if (row == -150f) drawLine(joint, o(-85f, row), o(85f, row), 2 * s)
        else {
            drawLine(joint, o(-85f, row), o(-50f, row), 2 * s)
            drawLine(joint, o(50f, row), o(85f, row), 2 * s)
        }
    }
    for ((ax, ay, by) in listOf(Triple(-40f, -185f, -150f), Triple(20f, -185f, -150f), Triple(-60f, -150f, -115f), Triple(60f, -150f, -115f))) drawLine(joint, o(ax, ay), o(ax, by), 2 * s)
    drawRoundRect(c(0xFF4C3A2F), o(-100f, -200f), Size(200 * s, 18 * s), androidx.compose.ui.geometry.CornerRadius(3 * s))
    drawPath(Path().apply { moveTo(-50 * s, 0f); lineTo(-50 * s, -95 * s); quadraticTo(0f, -130 * s, 50 * s, -95 * s); lineTo(50 * s, 0f); close() }, c(0xFF0F0A0B))
    drawRoundRect(c(0xFF4A2E20), o(-38f, -14f), Size(76 * s, 9 * s), androidx.compose.ui.geometry.CornerRadius(4 * s))
    withTransform({ rotate(-8f, o(0f, -18f)) }) { drawRoundRect(c(0xFF5A3826), o(-30f, -22f), Size(60 * s, 9 * s), androidx.compose.ui.geometry.CornerRadius(4 * s)) }

    // garland on the mantel (its lights twinkle in the moving pass)
    val swag = Path().apply {
        moveTo(-96 * s, -200 * s)
        quadraticTo(-60 * s, -186 * s, -30 * s, -198 * s)
        quadraticTo(0f, -186 * s, 30 * s, -198 * s)
        quadraticTo(60 * s, -186 * s, 96 * s, -200 * s)
    }
    drawPath(swag, c(0xFF1F5A42), style = Stroke(9 * s, cap = StrokeCap.Round))
    // a stocking
    translate(55 * s, -182 * s) {
        drawPath(
            Path().apply {
                moveTo(0f, 0f); lineTo(18 * s, 0f); lineTo(18 * s, 34 * s)
                quadraticTo(18 * s, 44 * s, 8 * s, 44 * s); lineTo(-8 * s, 44 * s)
                quadraticTo(-16 * s, 44 * s, -16 * s, 37 * s); quadraticTo(-16 * s, 30 * s, -8 * s, 30 * s); lineTo(0f, 30 * s); close()
            },
            c(0xFFA83A46),
        )
        drawRoundRect(c(0xFFE9E4DA), Offset(-2 * s, -4 * s), Size(22 * s, 9 * s), androidx.compose.ui.geometry.CornerRadius(2 * s))
    }
}

/** The fire in the fireplace (inside its translate): the tips sway and stretch a little. */
private fun DrawScope.flames(s: Float, t: Float) {
    val a1 = sin(t * 5.1f); val a2 = sin(t * 4.3f + 1f); val b1 = sin(t * 7.3f); val b2 = sin(t * 6.1f + 2f)
    val outer = Path().apply {
        moveTo(-30 * s, -14 * s)
        cubicTo(-34 * s, -40 * s, -14 * s, -46 * s, (-12 + 3 * a1) * s, (-70 + 4 * b1) * s)
        cubicTo(-2 * s, -52 * s, 6 * s, -60 * s, (4 + 4 * a2) * s, (-84 + 5 * b2) * s)
        cubicTo(20 * s, -62 * s, 30 * s, -44 * s, 28 * s, -14 * s)
        close()
    }
    drawPath(outer, Brush.verticalGradient(listOf(c(0xFFE0663A), c(0xFFF2A541), c(0xFFFFD98A)), startY = -84 * s, endY = -14 * s))
    val inner = Path().apply {
        moveTo(-12 * s, -14 * s)
        cubicTo(-14 * s, -30 * s, -4 * s, -36 * s, (-2 + 2 * a2) * s, (-50 + 3 * b1) * s)
        cubicTo(6 * s, -38 * s, 14 * s, -32 * s, 12 * s, -14 * s)
        close()
    }
    drawPath(inner, c(0xE6FFE7A8))
}

private fun twinkle(t: Float, i: Int) = 0.55f + 0.45f * (0.5f + 0.5f * sin(t * 1.3f + i * 1.7f))

private fun DrawScope.bulb(at: Offset, r: Float, colour: Color, k: Float) {
    drawCircle(colour.copy(alpha = 0.16f * k + 0.04f), r * 2.4f, at)
    drawCircle(lerpTo(colour, Color.Black, 0.35f * (1 - k)), r, at)
}

private fun lerpTo(a: Color, b: Color, k: Float) = Color(a.red + (b.red - a.red) * k, a.green + (b.green - a.green) * k, a.blue + (b.blue - a.blue) * k, a.alpha)

/** Christmas tree with its base centred at (x, y); its lights come and go one by one. */
private fun DrawScope.tree(x: Float, y: Float, s: Float, t: Float, moving: Boolean) = translate(x, y) {
    fun o(a: Float, b: Float) = Offset(a * s, b * s)
    if (moving) {
        Bulbs.forEachIndexed { i, (bx, by, col) -> bulb(o(bx, by), 5 * s, c(col), twinkle(t, i)) }
        drawCircle(c(0xFFE7C877).copy(alpha = 0.12f + 0.08f * sin(t * 1.1f)), 18 * s, o(0f, -224f))
        return@translate
    }
    fun tri(l: Float, top: Float, r: Float, base: Float, col: Long) =
        drawPath(Path().apply { moveTo(l * s, base * s); lineTo(0f, top * s); lineTo(r * s, base * s); close() }, c(col))
    drawRect(c(0xFF3B291E), o(-9f, -28f), Size(18 * s, 28 * s))
    tri(-62f, -120f, 62f, -28f, 0xFF1D5340)
    tri(-50f, -170f, 50f, -84f, 0xFF22614B)
    tri(-36f, -222f, 36f, -140f, 0xFF287054)
    val tinsel = c(0x80D7B56D)
    drawPath(Path().apply { moveTo(-50 * s, -48 * s); quadraticTo(0f, -30 * s, 46 * s, -60 * s) }, tinsel, style = Stroke(2 * s))
    drawPath(Path().apply { moveTo(-36 * s, -104 * s); quadraticTo(4 * s, -90 * s, 36 * s, -116 * s) }, tinsel, style = Stroke(2 * s))
    drawPath(Path().apply { moveTo(-24 * s, -160 * s); quadraticTo(2 * s, -150 * s, 22 * s, -170 * s) }, tinsel, style = Stroke(2 * s))
    val star = Path().apply {
        val pts = listOf(0f to -240f, 6f to -228f, 19f to -226f, 9f to -217f, 12f to -204f, 0f to -211f, -12f to -204f, -9f to -217f, -19f to -226f, -6f to -228f)
        pts.forEachIndexed { i, (px, py) -> if (i == 0) moveTo(px * s, py * s) else lineTo(px * s, py * s) }
        close()
    }
    drawPath(star, c(0xFFE7C877))
    drawRect(c(0xFFA83A46), o(-58f, -32f), Size(36 * s, 30 * s))
    drawRect(c(0xFFD7B56D), o(-43f, -32f), Size(6 * s, 30 * s))
    drawRect(c(0xFFD7B56D), o(-58f, -21f), Size(36 * s, 6 * s))
    drawRect(c(0xFF3E5E86), o(26f, -24f), Size(30 * s, 22 * s))
    drawRect(c(0xFFE9E4DA), o(38f, -24f), Size(6 * s, 22 * s))
}

/**
 * Arthur lying across the rug, centred at (x, y): his drawing [width] pixels wide (as GoosEK5 drew it,
 * never squashed), turned a quarter clockwise so his head points at the fire. A soft shadow of his own
 * outline keeps him on the rug; now and then he blinks.
 */
private fun DrawScope.arthur(image: ImageBitmap, shadow: ImageBitmap, x: Float, y: Float, width: Float, t: Float, moving: Boolean) {
    val height = width * image.height / image.width
    val dst = Rect(x - width / 2, y - height / 2, x + width / 2, y + height / 2)
    if (moving) {
        val phase = t % 5.2f
        if (phase >= 0.18f) return
        rotate(90f, Offset(x, y)) {
            val shut = sin(phase / 0.18f * PI.toFloat()) // 0 → 1 → 0
            for ((cx, cy, rx, ry) in listOf(floatArrayOf(0.2795f, 0.6230f, 0.110f, 0.0783f), floatArrayOf(0.7011f, 0.6275f, 0.1228f, 0.0727f))) {
                val eye = Rect(dst.left + (cx - rx) * dst.width, dst.top + (cy - ry) * dst.height, dst.left + (cx + rx) * dst.width, dst.top + (cy + ry) * dst.height)
                clipPath(Path().apply { addOval(eye) }) {
                    drawRect(c(0xFFBDA689), eye.topLeft, Size(eye.width, eye.height * shut))
                    drawLine(c(0xFF8E7A5E), Offset(eye.left, eye.top + eye.height * shut), Offset(eye.right, eye.top + eye.height * shut), width * 0.012f)
                }
            }
        }
        return
    }
    val pad = width * 0.1208f // the shadow picture's margin around him
    translate(width * 0.02f, width * 0.03f) { // the fire is on the left: the shadow falls a little right and down
        rotate(90f, Offset(x, y)) {
            drawImage(
                shadow,
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(shadow.width, shadow.height),
                dstOffset = IntOffset((dst.left - pad).toInt(), (dst.top - pad).toInt()),
                dstSize = IntSize((dst.width + 2 * pad).toInt(), (dst.height + 2 * pad).toInt()),
                filterQuality = FilterQuality.High,
            )
        }
    }
    rotate(90f, Offset(x, y)) {
        drawImage(
            image,
            srcOffset = IntOffset.Zero,
            srcSize = IntSize(image.width, image.height),
            dstOffset = IntOffset(dst.left.toInt(), dst.top.toInt()),
            dstSize = IntSize(dst.width.toInt(), dst.height.toInt()),
            filterQuality = FilterQuality.High,
        )
    }
}

/** A mug of hot cocoa by Arthur's trunk, its base centred at (x, y); s is pixels per design unit. The steam drifts up. */
private fun DrawScope.cocoa(x: Float, y: Float, s: Float, t: Float, moving: Boolean) = translate(x, y) {
    fun o(a: Float, b: Float) = Offset(a * s, b * s)
    if (moving) {
        steam(s, t)
        return@translate
    }
    drawOval(c(0x47000000), o(-13f, -2.5f), Size(26 * s, 5 * s))
    drawCircle(c(0xFFB5453F), 5 * s, o(-10.5f, -11f), style = Stroke(2.6f * s)) // the handle, away from Arthur
    drawPath(
        Path().apply {
            moveTo(-10 * s, -20 * s); lineTo(10 * s, -20 * s); lineTo(9 * s, -2 * s)
            quadraticTo(9 * s, 0f, 7 * s, 0f); lineTo(-7 * s, 0f); quadraticTo(-9 * s, 0f, -9 * s, -2 * s); close()
        },
        c(0xFFB5453F),
    )
    drawRect(c(0xFFE9E4DA), o(-9.6f, -13f), Size(19.2f * s, 3f * s))
    drawOval(c(0xFFD9CFC0), o(-10f, -22.5f), Size(20 * s, 5 * s))
    drawOval(c(0xFF6B3F2A), o(-8.5f, -21.8f), Size(17 * s, 3.6f * s))
    drawRoundRect(c(0xFFF4EFE6), o(-5f, -22.4f), Size(4.5f * s, 2.8f * s), androidx.compose.ui.geometry.CornerRadius(1 * s))
    drawRoundRect(c(0xFFF4EFE6), o(1f, -22.9f), Size(4.5f * s, 2.8f * s), androidx.compose.ui.geometry.CornerRadius(1 * s))
}

/** Steam over the mug (inside its translate): three wisps rising and fading, one after another. */
private fun DrawScope.steam(s: Float, t: Float) {
    for (i in 0 until 3) {
        val phase = (t * 0.35f + i / 3f) % 1f
        val alpha = sin(phase * PI.toFloat()) * 0.45f
        val bx = -4f + i * 4f
        val y0 = -24f - phase * 14f
        val sway = sin(t * 1.7f + i * 2.1f) * 2f
        drawPath(
            Path().apply {
                moveTo(bx * s, y0 * s)
                quadraticTo((bx + 3 + sway) * s, (y0 - 5) * s, (bx + sway * 0.5f) * s, (y0 - 10) * s)
                quadraticTo((bx - 3 + sway) * s, (y0 - 15) * s, (bx + sway) * s, (y0 - 20) * s)
            },
            Color.White.copy(alpha = alpha),
            style = Stroke(1.6f * s, cap = StrokeCap.Round),
        )
    }
}

