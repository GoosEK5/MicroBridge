package com.micbridge.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.micbridge.app.LinkState
import com.micbridge.app.LinkStatus
import kotlinx.coroutines.delay
import com.micbridge.app.tr

/**
 * Almost-black screen while streaming: saves battery on OLED screens, stops pocket touches
 * and keeps the phone cool. A small dim indicator wanders slowly so nothing burns in.
 * Double tap (or Back) to leave.
 */
@Composable
fun BlackScreen(link: LinkState, muted: Boolean, level: Float, onExit: () -> Unit) {
    var hintVisible by remember { mutableStateOf(true) }
    var fx by remember { mutableFloatStateOf(0.5f) }
    var fy by remember { mutableFloatStateOf(0.45f) }

    LaunchedEffect(hintVisible) {
        if (hintVisible) {
            delay(4000)
            hintVisible = false
        }
    }
    LaunchedEffect(Unit) {
        val random = java.util.Random()
        while (true) {
            delay(20_000)
            fx = 0.2f + random.nextFloat() * 0.6f
            fy = 0.2f + random.nextFloat() * 0.6f
        }
    }

    val connected = link.status == LinkStatus.CONNECTED
    val color = when {
        link.inCall -> Palette.Warn
        muted -> Palette.Danger
        connected -> Palette.Live
        else -> Palette.Warn
    }
    val label = when {
        link.inCall -> tr("Дзвінок — пауза")
        muted -> tr("Звук вимкнено")
        connected -> tr("Транслюю")
        else -> tr("Підключаюся…")
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { hintVisible = true },
                    onDoubleTap = { onExit() },
                )
            },
    ) {
        Column(
            Modifier
                .offset(x = maxWidth * fx - 60.dp, y = maxHeight * fy - 20.dp)
                .width(120.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            androidx.compose.foundation.layout.Box(
                Modifier
                    .size(8.dp + 12.dp * (if (muted) 0f else level))
                    .clip(CircleShape)
                    .background(color.copy(alpha = 0.35f)),
            )
            Spacer(Modifier.height(6.dp))
            Text(label, color = Color.White.copy(alpha = 0.22f), fontSize = 12.sp, textAlign = TextAlign.Center)
        }
        if (hintVisible) {
            Text(
                tr("Двічі торкнись, щоб вийти"),
                color = Color.White.copy(alpha = 0.45f),
                fontSize = 14.sp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 56.dp),
            )
        }
    }
}
