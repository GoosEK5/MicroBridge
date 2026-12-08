package com.micbridge.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.micbridge.app.AppTheme
import com.micbridge.app.R
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** The theme that is on. */
internal val LocalAppTheme = staticCompositionLocalOf { AppTheme.DARK }

/**
 * Arthur keeps one hiding place in a few themes (in the Christmas one he lives in the room and never
 * leaves). A tap sends him away until the app starts again from scratch: this list lives as long as the
 * process. On purpose, the changelog says nothing about it. The drawing is GoosEK5's, only turned and
 * scaled (docs/mascot).
 */
internal object Hideouts {
    private val gone = mutableStateListOf<String>()
    fun here(id: String) = id !in gone
    fun leave(id: String) {
        if (id !in gone) gone += id
    }
}

/**
 * Arthur, [width] wide as drawn, turned by [angle] degrees around [center] (worked out from this box's size).
 * With [clip] only what lies inside the box shows; without it, the parent's edges cut him off.
 */
@Composable
internal fun PeekingArthur(
    id: String,
    theme: AppTheme,
    width: Dp,
    angle: Float,
    modifier: Modifier,
    clip: Boolean = true,
    center: Density.(Size) -> Offset,
) {
    if (LocalAppTheme.current != theme || !Hideouts.here(id)) return
    val image = ImageBitmap.imageResource(R.drawable.arthur_peek)
    val animations by rememberUpdatedState(LocalAnimations.current)
    val where by rememberUpdatedState(center)
    val leaving = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    Canvas(
        modifier
            .then(if (clip) Modifier.clipToBounds() else Modifier)
            .pointerInput(id, width, angle) {
                detectTapGestures { tap ->
                    // only a tap on Arthur himself, not on the empty part of the box
                    val w = width.toPx()
                    val h = w * image.height / image.width
                    val c = where(Size(size.width.toFloat(), size.height.toFloat()))
                    val a = -angle * PI.toFloat() / 180f
                    val dx = tap.x - c.x
                    val dy = tap.y - c.y
                    val rx = dx * cos(a) - dy * sin(a)
                    val ry = dx * sin(a) + dy * cos(a)
                    if (abs(rx) <= w / 2 && abs(ry) <= h / 2) {
                        if (animations) {
                            scope.launch {
                                leaving.animateTo(0f, tween(220))
                                Hideouts.leave(id)
                            }
                        } else {
                            Hideouts.leave(id)
                        }
                    }
                }
            },
    ) {
        val w = width.toPx()
        val h = w * image.height / image.width
        val c = where(size)
        val k = leaving.value
        withTransform({
            rotate(angle, c)
            scale(k, k, c)
        }) {
            drawImage(
                image,
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(image.width, image.height),
                dstOffset = IntOffset((c.x - w / 2).toInt(), (c.y - h / 2).toInt()),
                dstSize = IntSize(w.toInt(), h.toInt()),
                alpha = k,
                filterQuality = FilterQuality.High,
            )
        }
    }
}

/** Arthur's drawing is this much taller than wide. */
internal const val ARTHUR_RATIO = 894f / 619f
