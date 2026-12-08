package com.micbridge.app.ui

import androidx.compose.ui.res.painterResource
import androidx.annotation.DrawableRes
import android.content.Context
import android.os.BatteryManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import com.micbridge.app.AppTheme
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.micbridge.app.AppSettings
import com.micbridge.app.AppState
import com.micbridge.app.net.FoundPc
import com.micbridge.app.LinkState
import com.micbridge.app.LinkStatus
import com.micbridge.app.PairedPc
import com.micbridge.app.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import com.micbridge.app.tr

/** A scrolling column of limited width, centred on wide screens. */
@Composable
fun ScreenColumn(content: @Composable ColumnScope.() -> Unit) {
    // the screenshot test opens a page already scrolled to the bottom; the app never does
    val start = if (LocalStartAtEnd.current) Int.MAX_VALUE else 0
    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState(start)), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            content = content,
        )
    }
}

/** Screenshot tests only: pages start scrolled to the end (the scroll is clamped on first layout). */
internal val LocalStartAtEnd = staticCompositionLocalOf { false }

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
    found: List<FoundPc> = emptyList(),
    onPairFound: (FoundPc) -> Unit = {},
) {
    val link by AppState.link.collectAsState()
    val muted by AppState.muted.collectAsState()
    val level by AppState.level.collectAsState()
    val update by AppState.update.collectAsState()
    val p = Palette.Current
    val connectFx = rememberConnectFx(link.streaming && link.status == LinkStatus.CONNECTED, p.motion)

    Box(Modifier.fillMaxSize()) {
        ScreenColumn {
            if (paired.isEmpty()) {
                UpdateCard(update, onUpdateAction, onPostponeUpdate)
                Welcome(onScanQr, onEnterCode)
            } else {
                PcChip(settings.targetPc()?.name ?: tr("Вибери комп'ютер"), link, onOpenComputers)
                UpdateCard(update, onUpdateAction, onPostponeUpdate)

                val toggle = { if (link.streaming) onStop() else onStart() }
                // during a call the button looks paused, like when the sound is off
                val quiet = muted || link.inCall
                // the level shows only once the sound really goes to the PC, never while still connecting
                val shownLevel = if (link.status == LinkStatus.CONNECTED) level else 0f
                if (p.banner) BannerHero(link, quiet, shownLevel, connectFx, toggle) else Hero(link, quiet, shownLevel, connectFx, toggle)

                // the chosen PC isn't around, but another MicBridge PC is — most likely the one in front of you
                val target = settings.targetPc()
                val stranger = if (link.status == LinkStatus.CONNECTED || found.any { it.pcId == target?.id }) null
                else found.firstOrNull { f -> paired.none { it.id == f.pcId } }
                if (stranger != null) StrangerCard(stranger) { onPairFound(stranger) }

                if (p.look == Look.HUD) {
                    HudReadouts(link)
                    HudMenu(link.streaming, muted, onBlackScreen, onOpenComputers)
                } else if (link.streaming) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        SecondaryButton(
                            if (muted) tr("Увімкнути звук") else tr("Вимкнути звук"),
                            onClick = { AppState.toggleMute() },
                            modifier = Modifier.weight(1f),
                            icon = Icons.Rounded.MicOff,
                            height = 60.dp,
                        )
                        SecondaryButton(tr("Чорний екран"), onClick = onBlackScreen, modifier = Modifier.weight(1f), icon = Icons.Rounded.DarkMode, height = 60.dp)
                    }
                }
            }
        }
        // effects over the whole screen: the scan line of the amber theme, the notice of the navy one
        if (p.motion == Motion.HUD) ScanLine(connectFx)
        if (p.motion == Motion.STEAM) {
            ConnectNotice(connectFx, settings.targetPc()?.name ?: link.pcName ?: tr("Комп'ютер"), Modifier.align(Alignment.BottomCenter))
        }
    }
}

// ------------------------------------------------------------------ first launch

/** A MicBridge PC nearby that this phone hasn't been paired with: pairing is one tap away. */
@Composable
private fun StrangerCard(pc: FoundPc, onPair: () -> Unit) {
    val p = Palette.Current
    Card(padding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(Icons.Rounded.Computer, 44.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(tr("Поруч є «{0}»", pc.name), color = p.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(2.dp))
                Text(
                    tr("Телефон ще не сполучений з ним, тому звук туди не йде."),
                    color = p.textSecondary, fontSize = 13.sp, lineHeight = 18.sp,
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        PrimaryButton(tr("Сполучити"), onClick = onPair, modifier = Modifier.fillMaxWidth(), icon = Icons.Rounded.QrCodeScanner)
    }
}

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
    Heading(tr("Під'єднай телефон до комп'ютера"), size = 26.sp, center = true, modifier = Modifier.fillMaxWidth())
    Text(
        tr("Один раз — далі телефон знаходитиме комп'ютер сам."),
        color = p.textSecondary, fontSize = 15.sp, lineHeight = 22.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
    )
    Card(padding = 18.dp) {
        Steps(
            listOf(
                tr("Відкрий MicBridge на комп'ютері") to tr("Ще немає? Завантаж з github.com/GoosEK5/MicroBridge"),
                tr("На екрані з'явиться QR-код") to tr("Він одразу на головній сторінці програми"),
                tr("Натисни кнопку нижче й наведи камеру") to tr("Готово — телефон запам'ятає цей комп'ютер"),
            ),
        )
    }
    PrimaryButton(tr("Сканувати QR-код"), onClick = onScanQr, modifier = Modifier.fillMaxWidth(), icon = Icons.Rounded.QrCodeScanner, height = 56.dp, fontSize = 17.sp)
    TextButton(onClick = onEnterCode, modifier = Modifier.fillMaxWidth()) {
        Text(tr("Ввести код вручну"), color = if (p.look == Look.GLASS) Color.White else p.accent, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun Steps(items: List<Pair<String, String?>>, pictures: List<Int?> = emptyList()) {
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
                    pictures.getOrNull(i)?.let { StepPicture(it) }
                }
            }
        }
    }
}

/** A real phone's screen under a step: as wide as the text, never stretched. */
@Composable
private fun StepPicture(@DrawableRes id: Int) {
    val p = Palette.Current
    val shape = RoundedCornerShape(if (p.radius == 0.dp) 0.dp else 12.dp)
    Image(
        painterResource(id),
        contentDescription = null,
        contentScale = ContentScale.FillWidth,
        modifier = Modifier.padding(top = 8.dp).fillMaxWidth().clip(shape),
    )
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
        Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = tr("Змінити комп'ютер"), tint = p.textSecondary, modifier = Modifier.size(20.dp))
    }
}

private fun statusTexts(link: LinkState, muted: Boolean): Pair<String, String> = when {
    !link.streaming -> tr("Натисни, щоб почати") to tr("Звук піде на комп'ютер, щойно він відповість")
    link.inCall -> tr("Дзвінок — мікрофон на паузі") to tr("Після дзвінка звук повернеться сам")
    link.status == LinkStatus.CONNECTED ->
        (if (muted) tr("Звук вимкнено") else tr("Тебе чути на комп'ютері")) to
            ((if (link.viaUsb) "USB" else "Wi‑Fi") + (link.pingMs?.let { tr(" · затримка {0} мс", it) } ?: ""))
    else -> tr("Під'єднуюся…") to (link.hint ?: tr("Шукаю MicBridge на комп'ютері"))
}

@Composable
private fun Hero(link: LinkState, muted: Boolean, level: Float, connectFx: Animatable<Float, AnimationVector1D>, onToggle: () -> Unit) {
    val p = Palette.Current
    val motion = p.motion
    val animations = LocalAnimations.current
    val texts = statusTexts(link, muted)
    val fade = if (animations) motion.textFadeMs else 0
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        MicButton(link, muted, level, 230.dp, connectFx, onToggle)
        Spacer(Modifier.height(16.dp))
        when {
            // the amber terminal types its new status, with a cursor
            motion == Motion.HUD && animations -> {
                TypewriterHeading(texts.first)
                Spacer(Modifier.height(6.dp))
                StatusLine(texts.second)
            }
            fade > 0 -> AnimatedContent(
                texts,
                transitionSpec = { fadeIn(tween(fade, fade)) togetherWith fadeOut(tween(fade)) },
                contentKey = { it.first }, // a new ping alone changes the line in place
                contentAlignment = Alignment.TopCenter,
                label = "status",
            ) { (title, subtitle) ->
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Heading(title, size = 22.sp, center = true)
                    Spacer(Modifier.height(6.dp))
                    StatusLine(subtitle)
                }
            }
            else -> {
                // the old launcher blinks its title twice on connecting; the others just change
                val blink = if (motion == Motion.CLASSIC) Modifier.graphicsLayer { alpha = blinkAlpha(connectFx.value) } else Modifier
                Heading(texts.first, modifier = blink, size = 22.sp, center = true)
                Spacer(Modifier.height(6.dp))
                StatusLine(texts.second)
            }
        }
        Spacer(Modifier.height(16.dp))
        LevelBar(
            if (link.streaming && !muted) level else 0f,
            running = link.streaming && !muted && link.status == LinkStatus.CONNECTED,
        )
    }
}

@Composable
private fun StatusLine(text: String) {
    Text(text, color = Palette.Current.textSecondary, fontSize = 14.sp, lineHeight = 20.sp, textAlign = TextAlign.Center)
}

/** Prints a new title letter by letter with a cursor; the first title just appears. */
@Composable
private fun TypewriterHeading(text: String) {
    var shown by remember { mutableStateOf(text) }
    var first by remember { mutableStateOf(true) }
    LaunchedEffect(text) {
        if (first) {
            first = false
            shown = text
            return@LaunchedEffect
        }
        for (i in 0..text.length) {
            shown = text.take(i) + "_"
            delay(40)
        }
        repeat(2) {
            shown = text
            delay(120)
            shown = text + "_"
            delay(120)
        }
        shown = text
    }
    Heading(shown, size = 22.sp, center = true)
}

/**
 * The voice level. Old themes draw it in segments (blocks in the blocky one); in the blue-glass one a
 * shine runs along it while the voice is sent.
 */
@Composable
fun LevelBar(level: Float, height: Dp = 10.dp, track: Color? = null, running: Boolean = false) {
    val p = Palette.Current
    val anim by animateFloatAsState(level, tween(90), label = "levelBar")
    val segments = when (p.motion) {
        Motion.HUD -> Triple(12, Color(0xFFFFA000), Color(0x26FFA000))
        Motion.CLASSIC -> Triple(10, Color(0xFFA6C46A), Color(0xFF3E4637))
        Motion.BLOCKS -> Triple(10, Color(0xFF52A535), Color(0xFF48494A))
        else -> null
    }
    if (segments != null) {
        val (count, on, off) = segments
        val lit = (anim.coerceIn(0f, 1f) * count).roundToInt()
        Row(Modifier.fillMaxWidth().height(height), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            for (i in 0 until count) Box(Modifier.weight(1f).fillMaxHeight().background(if (i < lit) on else off))
        }
    } else {
        val shape = if (p.radius == 0.dp) RectangleShape else RoundedCornerShape(50)
        Box(Modifier.fillMaxWidth().height(height).clip(shape).background(track ?: (if (p.surfaceHigh.alpha < 1f) Color(0x33000000) else p.surfaceHigh))) {
            Box(Modifier.fillMaxWidth(anim.coerceIn(0f, 1f)).height(height).clip(shape).background(p.live))
            if (p.motion == Motion.AERO && running && LocalAnimations.current) AeroShine(Modifier.matchParentSize())
        }
    }
}

/** A light running along the bar, like the progress bars of those years. */
@Composable
private fun AeroShine(modifier: Modifier) {
    val t by rememberSlowClock(1100, tickMs = 40)
    Canvas(modifier) {
        val w = size.width * 0.3f
        val x = -w + (size.width + w) * t
        drawRect(
            Brush.horizontalGradient(listOf(Color(0x00FFFFFF), Color(0x99FFFFFF), Color(0x00FFFFFF)), startX = x, endX = x + w),
            Offset(x, 0f),
            Size(w, size.height),
        )
    }
}

/** Big round button; its glow follows the microphone level. Each theme draws it its own way. */
@Composable
private fun MicButton(
    link: LinkState,
    muted: Boolean,
    level: Float,
    diameter: Dp,
    connectFx: Animatable<Float, AnimationVector1D>,
    onClick: () -> Unit,
) {
    val p = Palette.Current
    val motion = p.motion
    val animations = LocalAnimations.current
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
    val color by animateColorAsState(stateColor, stateSpec(motion, animations), label = "micColor")
    val press = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    // the old themes show a pressed (or inverted) button for a moment
    val down by remember { derivedStateOf { press.value < 0.9f } }
    val buttonShape: Shape = if (p.look == Look.CLASSIC) RectangleShape else CircleShape

    Box(Modifier.size(diameter), contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val outer = size.minDimension / 2f
            val base = outer * 0.64f
            val glow = base + (outer - base) * animLevel
            if (p.look != Look.CLASSIC) {
                drawCircle(color.copy(alpha = 0.10f), radius = glow)
                drawCircle(color.copy(alpha = 0.20f), radius = base + (glow - base) * 0.55f)
            }
            drawVoice(motion, base, animLevel, p.live)
            drawConnect(motion, base, connectFx.value, p.live, p.accent)
            if (motion == Motion.AERO) {
                // the blue glow of a pressed glass button
                val a = track(press.value, 0f to 0f, .3f to .55f, 1f to 0f)
                if (a > 0f) drawCircle(Color(0xFF6EBEFF).copy(alpha = a), radius = base + 3.5.dp.toPx(), style = Stroke(7.dp.toPx()))
            }
        }
        var m = Modifier.graphicsLayer { pressTransform(motion, press.value) }.size(diameter * 0.64f).clip(buttonShape)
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
                    .drawWithContent {
                        drawContent()
                        // a glint running over the glass when the computer answers
                        val t = connectFx.value
                        if (t < 1f) {
                            val x = -0.3f * size.width + 1.6f * size.width * androidx.compose.animation.core.FastOutSlowInEasing.transform(t)
                            val w = size.width * 0.16f
                            val band = Path().apply {
                                moveTo(x + w * 0.6f, 0f)
                                lineTo(x + w * 1.6f, 0f)
                                lineTo(x + w, size.height)
                                lineTo(x, size.height)
                                close()
                            }
                            drawPath(band, Color(0x99FFFFFF))
                        }
                    }
                iconTint = Color.White
            }
            Look.HUD -> {
                m = m.background(if (down) Color(0xFFFFA000) else Color(0x14FFA000)).border(2.dp, color, buttonShape)
                iconTint = if (down) Color.Black else color
            }
            Look.CLASSIC -> {
                m = m.background(if (active && connected) p.select else p.surfaceHigh).bevel(raised = !down, light = p.bevelLight, dark = p.bevelDark, width = 2.dp)
                iconTint = Color.White
            }
            Look.STEAM -> {
                m = m.background(
                    if (active && connected && !muted) Brush.linearGradient(listOf(Color(0xFF6FA720), Color(0xFF4E7F17)))
                    else Brush.linearGradient(listOf(Color(0xFF2A475E), Color(0xFF2A475E))),
                ).drawWithContent {
                    drawContent()
                    val a = track(press.value, 0f to 0f, .3f to .3f, 1f to 0f)
                    if (a > 0f) drawRect(Color.White.copy(alpha = a))
                }
                iconTint = Color.White
            }
            else -> {
                m = m.background(color)
                iconTint = p.onAccent
            }
        }
        val tap = {
            if (animations) scope.launch { press.press(motion) }
            onClick()
        }
        Box(m.clickable(role = Role.Button, onClick = tap), contentAlignment = Alignment.Center) {
            Icon(
                if (active && muted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                contentDescription = if (active) tr("Зупинити трансляцію") else tr("Почати трансляцію"),
                tint = iconTint,
                modifier = Modifier.size(diameter * 0.26f),
            )
        }
    }
}

/** Blocky-launcher theme: a picture on top and a big green button under it. */
@Composable
private fun BannerHero(link: LinkState, muted: Boolean, level: Float, connectFx: Animatable<Float, AnimationVector1D>, onToggle: () -> Unit) {
    val (title, subtitle) = statusTexts(link, muted)
    val image = ImageBitmap.imageResource(R.drawable.banner_blocks)
    val painter = remember(image) { BitmapPainter(image, filterQuality = FilterQuality.None) }
    val animations = LocalAnimations.current
    val press = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .height(280.dp)
            .clip(RoundedCornerShape(4.dp))
            .border(1.dp, Color(0xFF1A1A1B), RoundedCornerShape(4.dp)),
    ) {
        Image(painter, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
        // behind the grass ledge on the right (the picture's pixels 750, 320), cropped and centred like the picture
        val k = maxOf(maxWidth.value / 960f, 280f / 480f)
        val ledgeX = (maxWidth.value - 960f * k) / 2f + 750f * k
        val ledgeY = (280f - 480f * k) / 2f + 320f * k
        val aw = 56f * k
        val shown = aw * ARTHUR_RATIO * 0.55f
        PeekingArthur(
            "banner", AppTheme.PIXEL, width = aw.dp, angle = 180f,
            modifier = Modifier.offset(x = (ledgeX - aw / 2f).dp, y = (ledgeY - shown).dp).size(aw.dp, shown.dp),
        ) { s -> Offset(s.width / 2, (aw * ARTHUR_RATIO / 2f).dp.toPx()) }
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(0.35f to Color.Transparent, 1f to Color(0xCC000000))))
        // square bits jump out of the picture when the computer answers
        Canvas(Modifier.matchParentSize()) { drawBlocks(connectFx.value, Offset(size.width / 2, size.height * 0.38f), Color(0xFF52A535)) }
        Column(Modifier.align(Alignment.BottomStart).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val shadow = LocalTextStyle.current.copy(shadow = Shadow(Color(0xBF000000), blurRadius = 8f))
            Text(subtitle.uppercase(), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp, style = shadow)
            Text(title, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold, style = shadow)
            LevelBar(if (link.streaming && !muted) level else 0f, height = 8.dp, track = Color(0x8C000000))
        }
    }
    val tap = {
        if (animations) scope.launch { press.press(Motion.BLOCKS) }
        onToggle()
    }
    // the button drops by a few pixels when pressed, like a block button
    Box(Modifier.graphicsLayer { pressTransform(Motion.BLOCKS, press.value) }) {
        if (link.streaming) {
            SecondaryButton(tr("Зупинити"), onClick = tap, modifier = Modifier.fillMaxWidth(), height = 64.dp, fontSize = 20.sp)
        } else {
            PrimaryButton(tr("Почати трансляцію"), onClick = tap, modifier = Modifier.fillMaxWidth(), height = 64.dp, fontSize = 20.sp)
        }
    }
}

/** Amber theme: a bright line runs down the screen, like the sweep of an old monitor. */
@Composable
private fun ScanLine(connectFx: Animatable<Float, AnimationVector1D>) {
    Canvas(Modifier.fillMaxSize()) {
        val t = connectFx.value
        if (t < 1f) {
            val y = size.height * t
            val band = 24.dp.toPx()
            drawRect(Color(0x1FFFA000), Offset(0f, y - band), Size(size.width, band))
            drawRect(Color(0xCCFFA000), Offset(0f, y), Size(size.width, 2.dp.toPx()))
        }
    }
}

/** Navy theme: "connected" slides up from the bottom for a moment, like a friend coming online. */
@Composable
private fun ConnectNotice(connectFx: Animatable<Float, AnimationVector1D>, name: String, modifier: Modifier) {
    val showing by remember { derivedStateOf { connectFx.value < 1f } }
    if (showing) {
        Row(
            modifier
                .padding(16.dp)
                .fillMaxWidth()
                .graphicsLayer { translationY = track(connectFx.value, 0f to 1f, .15f to 0f, .85f to 0f, 1f to 1f) * 160.dp.toPx() }
                .background(Color(0xFF2A475E))
                .drawBehind { drawRect(Color(0xFF5BA32B), size = Size(3.dp.toPx(), size.height)) }
                .padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Computer, contentDescription = null, tint = Color(0xFF66C0F4), modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Text(tr("«{0}» підключено", name), color = Color(0xFFC7D5E0), fontSize = 14.sp)
        }
    }
}

// ------------------------------------------------------------------ retro theme

@Composable
private fun HudReadouts(link: LinkState) {
    val context = LocalContext.current
    val digits = Palette.Current.font // the readouts use the theme's typeface, as on the PC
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
            Icon(Icons.Rounded.BatteryFull, contentDescription = tr("Заряд"), tint = Color(0xFFFFA000), modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(8.dp))
            Text(if (battery >= 0) "$battery" else "--", color = Color(0xFFFFA000), fontSize = 38.sp, fontWeight = FontWeight.Bold, fontFamily = digits, style = glow)
        }
        Row(verticalAlignment = Alignment.Bottom) {
            Text(link.pingMs?.toString() ?: "--", color = Color(0xFFFFA000), fontSize = 38.sp, fontWeight = FontWeight.Bold, fontFamily = digits, style = glow)
            Spacer(Modifier.width(6.dp))
            Text(tr("МС"), color = Color(0xFFFFA000), fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp, modifier = Modifier.padding(bottom = 6.dp))
        }
    }
}

/** Big capitals with grey hints beside them, like the old shooter's main menu. */
@Composable
private fun HudMenu(streaming: Boolean, muted: Boolean, onBlackScreen: () -> Unit, onComputers: () -> Unit) {
    val items = buildList {
        if (streaming) add(HudItem(if (muted) tr("Увімкнути звук") else tr("Вимкнути звук"), if (muted) tr("тебе знову чутимуть") else tr("тебе не чути на ПК")) { AppState.toggleMute() })
        if (streaming) add(HudItem(tr("Чорний екран"), tr("економить батарею"), onBlackScreen))
        add(HudItem(tr("Комп'ютери"), tr("вибрати або додати ПК"), onComputers))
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
