package com.micbridge.app.ui

import android.content.Context
import android.os.BatteryManager
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryFull
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.micbridge.app.AppSettings
import com.micbridge.app.AppState
import com.micbridge.app.LinkState
import com.micbridge.app.LinkStatus
import com.micbridge.app.PairedPc
import com.micbridge.app.R
import kotlinx.coroutines.delay

/** A scrolling column of limited width, centred on wide screens. */
@Composable
fun ScreenColumn(content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            content = content,
        )
    }
}

@Composable
fun MicTab(
    settings: AppSettings,
    paired: List<PairedPc>,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onBlackScreen: () -> Unit,
    onScanQr: () -> Unit,
    onEnterCode: () -> Unit,
    onOpenComputers: () -> Unit,
    onUpdateAction: () -> Unit,
    onPostponeUpdate: () -> Unit,
) {
    val link by AppState.link.collectAsState()
    val muted by AppState.muted.collectAsState()
    val level by AppState.level.collectAsState()
    val update by AppState.update.collectAsState()
    val p = Palette.Current

    ScreenColumn {
        if (paired.isEmpty()) {
            UpdateCard(update, onUpdateAction, onPostponeUpdate)
            Welcome(onScanQr, onEnterCode)
        } else {
            PcChip(settings.targetPc()?.name ?: "Вибери комп'ютер", link, onOpenComputers)
            UpdateCard(update, onUpdateAction, onPostponeUpdate)

            val toggle = { if (link.streaming) onStop() else onStart() }
            // during a call the button looks paused, like when the sound is off
            val quiet = muted || link.inCall
            if (p.banner) BannerHero(link, quiet, level, toggle) else Hero(link, quiet, level, toggle)

            if (p.look == Look.HUD) {
                HudReadouts(link)
                HudMenu(link.streaming, muted, onBlackScreen, onOpenComputers)
            } else if (link.streaming) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SecondaryButton(
                        if (muted) "Увімкнути звук" else "Вимкнути звук",
                        onClick = { AppState.toggleMute() },
                        modifier = Modifier.weight(1f),
                        icon = Icons.Rounded.MicOff,
                        height = 60.dp,
                    )
                    SecondaryButton("Чорний екран", onClick = onBlackScreen, modifier = Modifier.weight(1f), icon = Icons.Rounded.DarkMode, height = 60.dp)
                }
            }
        }
    }
}

// ------------------------------------------------------------------ first launch

@Composable
private fun Welcome(onScanQr: () -> Unit, onEnterCode: () -> Unit) {
    val p = Palette.Current
    Row(Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 6.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        IconTile(Icons.Rounded.PhoneAndroid, 64.dp)
        Canvas(Modifier.width(92.dp).height(20.dp)) {
            val path = androidx.compose.ui.graphics.Path().apply {
                moveTo(2f, size.height / 2)
                val step = size.width / 4
                for (i in 0 until 4) {
                    quadraticBezierTo(step * i + step / 2, if (i % 2 == 0) 0f else size.height, step * (i + 1), size.height / 2)
                }
            }
            drawPath(path, p.accent, style = Stroke(width = 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 14f))))
        }
        IconTile(Icons.Rounded.Computer, 64.dp)
    }
    Heading("Під'єднай телефон до комп'ютера", size = 26.sp, center = true, modifier = Modifier.fillMaxWidth())
    Text(
        "Один раз — далі телефон знаходитиме комп'ютер сам.",
        color = p.textSecondary, fontSize = 15.sp, lineHeight = 22.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
    )
    Card(padding = 18.dp) {
        Steps(
            listOf(
                "Відкрий MicBridge на комп'ютері" to "Ще немає? Завантаж з github.com/GoosEK5/MicroBridge",
                "На екрані з'явиться QR-код" to "Він одразу на головній сторінці програми",
                "Натисни кнопку нижче й наведи камеру" to "Готово — телефон запам'ятає цей комп'ютер",
            ),
        )
    }
    PrimaryButton("Сканувати QR-код", onClick = onScanQr, modifier = Modifier.fillMaxWidth(), icon = Icons.Rounded.QrCodeScanner, height = 56.dp, fontSize = 17.sp)
    TextButton(onClick = onEnterCode, modifier = Modifier.fillMaxWidth()) {
        Text("Ввести код вручну", color = if (p.look == Look.GLASS) Color.White else p.accent, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun Steps(items: List<Pair<String, String?>>) {
    val p = Palette.Current
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        items.forEachIndexed { i, (title, sub) ->
            Row(verticalAlignment = Alignment.Top) {
                Box(
                    Modifier.size(26.dp).clip(if (p.radius == 0.dp) RectangleShape else CircleShape).background(
                        if (p.surfaceHigh.alpha < 1f) Color(0x33FFFFFF) else p.surfaceHigh,
                    ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("${i + 1}", color = if (p.look == Look.GLASS) Color.White else p.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(title, color = p.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, lineHeight = 21.sp)
                    if (sub != null) Text(sub, color = p.textSecondary, fontSize = 13.sp, lineHeight = 18.sp)
                }
            }
        }
    }
}

// ------------------------------------------------------------------ microphone

@Composable
private fun PcChip(name: String, link: LinkState, onClick: () -> Unit) {
    val p = Palette.Current
    val dot = when {
        link.status == LinkStatus.CONNECTED -> p.live
        link.streaming -> p.warn
        else -> p.textMuted
    }
    Row(
        Modifier
            .clip(themeShape())
            .background(if (p.surfaceHigh.alpha < 1f) Color(0x29FFFFFF) else p.surfaceHigh)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 44.dp)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Computer, contentDescription = null, tint = if (p.look == Look.GLASS) Color.White else p.accent, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(name, color = p.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Spacer(Modifier.width(10.dp))
        Box(Modifier.size(8.dp).clip(CircleShape).background(dot))
        Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Змінити комп'ютер", tint = p.textSecondary, modifier = Modifier.size(20.dp))
    }
}

private fun statusTexts(link: LinkState, muted: Boolean): Pair<String, String> = when {
    !link.streaming -> "Натисни, щоб почати" to "Звук піде на комп'ютер, щойно він відповість"
    link.inCall -> "Дзвінок — мікрофон на паузі" to "Після дзвінка звук повернеться сам"
    link.status == LinkStatus.CONNECTED ->
        (if (muted) "Звук вимкнено" else "Тебе чути на комп'ютері") to
            ((if (link.viaUsb) "USB" else "Wi‑Fi") + (link.pingMs?.let { " · затримка $it мс" } ?: ""))
    else -> "Під'єднуюся…" to (link.hint ?: "Шукаю MicBridge на комп'ютері")
}

@Composable
private fun Hero(link: LinkState, muted: Boolean, level: Float, onToggle: () -> Unit) {
    val p = Palette.Current
    val (title, subtitle) = statusTexts(link, muted)
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        MicButton(link, muted, level, 230.dp, onToggle)
        Spacer(Modifier.height(16.dp))
        Heading(title, size = 22.sp, center = true)
        Spacer(Modifier.height(6.dp))
        Text(subtitle, color = p.textSecondary, fontSize = 14.sp, lineHeight = 20.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.height(16.dp))
        LevelBar(if (link.streaming && !muted) level else 0f)
    }
}

@Composable
fun LevelBar(level: Float, height: Dp = 10.dp, track: Color? = null) {
    val p = Palette.Current
    val anim by animateFloatAsState(level, tween(90), label = "levelBar")
    val shape = if (p.radius == 0.dp) RectangleShape else RoundedCornerShape(50)
    Box(Modifier.fillMaxWidth().height(height).clip(shape).background(track ?: (if (p.surfaceHigh.alpha < 1f) Color(0x33000000) else p.surfaceHigh))) {
        Box(Modifier.fillMaxWidth(anim.coerceIn(0f, 1f)).height(height).clip(shape).background(p.live))
    }
}

/** Big round button; its glow follows the microphone level. Each theme draws it its own way. */
@Composable
private fun MicButton(link: LinkState, muted: Boolean, level: Float, diameter: Dp, onClick: () -> Unit) {
    val p = Palette.Current
    val active = link.streaming
    val connected = link.status == LinkStatus.CONNECTED
    val target = if (active && !muted) level else 0f
    val animLevel by animateFloatAsState(target, animationSpec = tween(90), label = "level")
    val stateColor = when {
        !active -> p.accent
        muted -> p.danger
        connected -> p.live
        else -> p.warn
    }
    val color by animateColorAsState(stateColor, label = "micColor")
    // the breathing rings belong to the glass theme only; other themes need no running animation here
    val pulse = if (p.look == Look.GLASS) {
        rememberInfiniteTransition(label = "pulse").animateFloat(
            0f, 1f, infiniteRepeatable(tween(2600, easing = LinearEasing)), label = "pulseT",
        ).value
    } else {
        0f
    }
    val buttonShape: Shape = if (p.look == Look.CLASSIC) RectangleShape else CircleShape

    Box(Modifier.size(diameter), contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val outer = size.minDimension / 2f
            val base = outer * 0.64f
            val glow = base + (outer - base) * animLevel
            if (p.look == Look.GLASS) {
                // two rings breathing outwards
                for (k in 0..1) {
                    val t = (pulse + k * 0.5f) % 1f
                    drawCircle(Color.White.copy(alpha = 0.35f * (1f - t)), radius = base * (0.95f + 0.6f * t), style = Stroke(2.dp.toPx()))
                }
            }
            if (p.look != Look.CLASSIC) {
                drawCircle(color.copy(alpha = 0.10f), radius = glow)
                drawCircle(color.copy(alpha = 0.20f), radius = base + (glow - base) * 0.55f)
            }
        }
        var m = Modifier.size(diameter * 0.64f).clip(buttonShape)
        val iconTint: Color
        when (p.look) {
            Look.GLASS -> {
                m = (if (active) m.background(p.accent.copy(alpha = 0.85f)).background(GlassShine) else m.background(GlassFill).background(GlassShine))
                    .border(1.5.dp, GlassRim, buttonShape)
                iconTint = Color.White
            }
            Look.AERO -> {
                m = m.background(
                    Brush.radialGradient(
                        if (!active || connected) listOf(Color(0xFFCFEAFF), Color(0xFF5AABEA), Color(0xFF1D5FA8))
                        else listOf(Color(0xFFFFF0D0), Color(0xFFF0B040), Color(0xFFB86E0A)),
                        center = Offset.Unspecified,
                    ),
                ).border(1.dp, Color(0xFF1B4F8A), buttonShape)
                iconTint = Color.White
            }
            Look.HUD -> {
                m = m.background(Color(0x14FFA000)).border(2.dp, color, buttonShape)
                iconTint = color
            }
            Look.CLASSIC -> {
                m = m.background(if (active && connected) p.select else p.surfaceHigh).bevel(raised = true, light = p.bevelLight, dark = p.bevelDark, width = 2.dp)
                iconTint = Color.White
            }
            Look.STEAM -> {
                m = m.background(
                    if (active && connected && !muted) Brush.linearGradient(listOf(Color(0xFF6FA720), Color(0xFF4E7F17)))
                    else Brush.linearGradient(listOf(Color(0xFF2A475E), Color(0xFF2A475E))),
                )
                iconTint = Color.White
            }
            else -> {
                m = m.background(color)
                iconTint = p.onAccent
            }
        }
        Box(m.clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
            Icon(
                if (active && muted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                contentDescription = if (active) "Зупинити трансляцію" else "Почати трансляцію",
                tint = iconTint,
                modifier = Modifier.size(diameter * 0.26f),
            )
        }
    }
}

/** Blocky-launcher theme: a picture on top and a big green button under it. */
@Composable
private fun BannerHero(link: LinkState, muted: Boolean, level: Float, onToggle: () -> Unit) {
    val (title, subtitle) = statusTexts(link, muted)
    val image = ImageBitmap.imageResource(R.drawable.banner_blocks)
    val painter = remember(image) { BitmapPainter(image, filterQuality = FilterQuality.None) }
    Box(
        Modifier
            .fillMaxWidth()
            .height(280.dp)
            .clip(RoundedCornerShape(4.dp))
            .border(1.dp, Color(0xFF1A1A1B), RoundedCornerShape(4.dp)),
    ) {
        Image(painter, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(0.35f to Color.Transparent, 1f to Color(0xCC000000))))
        Column(Modifier.align(Alignment.BottomStart).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val shadow = LocalTextStyle.current.copy(shadow = Shadow(Color(0xBF000000), blurRadius = 8f))
            Text(subtitle.uppercase(), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp, style = shadow)
            Text(title, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold, style = shadow)
            LevelBar(if (link.streaming && !muted) level else 0f, height = 8.dp, track = Color(0x8C000000))
        }
    }
    val live = link.streaming
    if (live) {
        SecondaryButton("Зупинити", onClick = onToggle, modifier = Modifier.fillMaxWidth(), height = 64.dp, fontSize = 20.sp)
    } else {
        PrimaryButton("Почати трансляцію", onClick = onToggle, modifier = Modifier.fillMaxWidth(), height = 64.dp, fontSize = 20.sp)
    }
}

// ------------------------------------------------------------------ retro theme

@Composable
private fun HudReadouts(link: LinkState) {
    val context = LocalContext.current
    var battery by remember { mutableIntStateOf(-1) }
    LaunchedEffect(Unit) {
        while (true) {
            battery = (context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager)
                ?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
            delay(10_000)
        }
    }
    val glow = LocalTextStyle.current.copy(shadow = Shadow(Color(0xA6FFA000), blurRadius = 14f))
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.BatteryFull, contentDescription = "Заряд", tint = Color(0xFFFFA000), modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(8.dp))
            Text(if (battery >= 0) "$battery" else "--", color = Color(0xFFFFA000), fontSize = 38.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, style = glow)
        }
        Row(verticalAlignment = Alignment.Bottom) {
            Text(link.pingMs?.toString() ?: "--", color = Color(0xFFFFA000), fontSize = 38.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, style = glow)
            Spacer(Modifier.width(6.dp))
            Text("МС", color = Color(0xFFFFA000), fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp, modifier = Modifier.padding(bottom = 6.dp))
        }
    }
}

/** Big capitals with grey hints beside them, like the old shooter's main menu. */
@Composable
private fun HudMenu(streaming: Boolean, muted: Boolean, onBlackScreen: () -> Unit, onComputers: () -> Unit) {
    val items = buildList {
        if (streaming) add(HudItem(if (muted) "Увімкнути звук" else "Вимкнути звук", if (muted) "тебе знову чутимуть" else "тебе не чути на ПК") { AppState.toggleMute() })
        if (streaming) add(HudItem("Чорний екран", "економить батарею", onBlackScreen))
        add(HudItem("Комп'ютери", "вибрати або додати ПК", onComputers))
    }
    Column {
        items.forEachIndexed { i, (label, hint, action) ->
            val first = i == 0
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
                    .clickable(role = Role.Button, onClick = action)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    label.uppercase(),
                    color = if (first) Color(0xFFFFD27A) else Color(0xFFC27A12),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.sp,
                    style = if (first) LocalTextStyle.current.copy(shadow = Shadow(Color(0xE6FFA000), blurRadius = 14f)) else LocalTextStyle.current,
                )
                Spacer(Modifier.width(14.dp))
                Text(hint, color = Color(0xFF8C8C8C), fontSize = 12.sp)
            }
        }
    }
}

private data class HudItem(val label: String, val hint: String, val action: () -> Unit)
