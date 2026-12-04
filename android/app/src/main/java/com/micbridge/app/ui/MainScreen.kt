package com.micbridge.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.micbridge.app.AppSettings
import com.micbridge.app.AppState
import com.micbridge.app.AppTheme
import com.micbridge.app.BuildConfig
import com.micbridge.app.ConnectionMode
import com.micbridge.app.LinkState
import com.micbridge.app.LinkStatus
import com.micbridge.app.MicSource
import com.micbridge.app.net.Discovery
import com.micbridge.app.net.FoundPc
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.sin

@Composable
fun MainScreen(
    settings: AppSettings,
    theme: AppTheme,
    onThemeChange: (AppTheme) -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
) {
    val link by AppState.link.collectAsState()
    val muted by AppState.muted.collectAsState()
    val level by AppState.level.collectAsState()
    val visible by AppState.uiVisible.collectAsState()

    var mode by remember { mutableStateOf(settings.mode) }
    var host by remember { mutableStateOf(settings.host) }
    var micSource by remember { mutableStateOf(settings.micSource) }
    var noiseSuppression by remember { mutableStateOf(settings.noiseSuppression) }
    var autoGain by remember { mutableStateOf(settings.autoGain) }

    val discovery = remember { Discovery() }
    DisposableEffect(mode, visible) {
        if (mode == ConnectionMode.WIFI && visible) discovery.start()
        onDispose { discovery.stop() }
    }
    val found by discovery.found.collectAsState()

    fun selectHost(newHost: String, name: String) {
        host = newHost
        settings.host = newHost
        settings.hostName = name
        AppState.bumpConnection()
    }

    LaunchedEffect(found) {
        val savedName = settings.hostName
        if (host.isBlank() && found.size == 1) {
            // The only PC around becomes the target automatically.
            selectHost(found[0].host, found[0].name)
        } else if (savedName.isNotBlank() && found.none { it.host == host }) {
            // The chosen PC got a new IP from the router: follow it by name.
            found.firstOrNull { it.name == savedName }?.let { selectHost(it.host, it.name) }
        }
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(Palette.Bg)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        // Adapt to the screen: two columns on tablets, foldables and phones in landscape,
        // one centred column of limited width otherwise, smaller pieces on small screens.
        val twoPane = maxWidth >= 720.dp
        val narrow = maxWidth < 360.dp
        val micSize = when {
            maxHeight < 480.dp -> 148.dp
            narrow -> 168.dp
            else -> 200.dp
        }
        val sidePadding = if (narrow) 14.dp else 20.dp

        val header: @Composable () -> Unit = { Header(link, muted) }
        val hero: @Composable () -> Unit = {
            HeroCard(
                link = link,
                muted = muted,
                level = level,
                micSize = micSize,
                onToggle = { if (link.streaming) onStop() else onStart() },
                onMute = { AppState.toggleMute() },
            )
        }
        val connection: @Composable () -> Unit = {
            SectionTitle("Підключення")
            ModeSwitch(mode) { newMode ->
                if (newMode != mode) {
                    mode = newMode
                    settings.mode = newMode
                    AppState.bumpConnection()
                }
            }
            if (mode == ConnectionMode.WIFI) {
                WifiPanel(found = found, selectedHost = host, onSelect = { h, name -> selectHost(h, name) })
            } else {
                UsbPanel()
            }
        }
        val microphone: @Composable () -> Unit = {
            SectionTitle("Мікрофон")
            Panel {
                MicSource.entries.forEachIndexed { index, source ->
                    if (index > 0) HorizontalDivider(color = Palette.Outline, modifier = Modifier.padding(vertical = 4.dp))
                    ChoiceRow(source.title, source.subtitle, selected = source == micSource) {
                        micSource = source
                        settings.micSource = source
                        AppState.bumpAudioConfig()
                    }
                }
            }
            Panel {
                ToggleRow("Шумозаглушення", "Фільтр шуму, вбудований у телефон", noiseSuppression) {
                    noiseSuppression = it
                    settings.noiseSuppression = it
                    AppState.bumpAudioConfig()
                }
                HorizontalDivider(color = Palette.Outline, modifier = Modifier.padding(vertical = 8.dp))
                ToggleRow("Автопідсилення", "Телефон сам вирівнює гучність голосу", autoGain) {
                    autoGain = it
                    settings.autoGain = it
                    AppState.bumpAudioConfig()
                }
            }
        }
        val appearance: @Composable () -> Unit = {
            SectionTitle("Вигляд")
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Palette.Surface)
                    .padding(4.dp),
            ) {
                val icons = !narrow
                ModeTab("Темна", Icons.Rounded.DarkMode, theme == AppTheme.DARK, Modifier.weight(1f), icons) { onThemeChange(AppTheme.DARK) }
                ModeTab("Світла", Icons.Rounded.LightMode, theme == AppTheme.LIGHT, Modifier.weight(1f), icons) { onThemeChange(AppTheme.LIGHT) }
                ModeTab("Різдвяна", Icons.Rounded.AcUnit, theme == AppTheme.CHRISTMAS, Modifier.weight(1f), icons) { onThemeChange(AppTheme.CHRISTMAS) }
            }
        }
        val footer: @Composable () -> Unit = {
            Text(
                "Підсилення, шумовий поріг і фільтр гулу налаштовуються в програмі на ПК.",
                color = Palette.TextSecondary,
                fontSize = 13.sp,
                lineHeight = 18.sp,
            )
            Text(
                "MicBridge ${BuildConfig.VERSION_NAME}",
                color = Palette.TextMuted,
                fontSize = 12.sp,
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                textAlign = TextAlign.Center,
            )
        }

        if (twoPane) {
            Row(
                Modifier
                    .align(Alignment.TopCenter)
                    .widthIn(max = 1080.dp)
                    .fillMaxHeight()
                    .padding(horizontal = sidePadding),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    header()
                    hero()
                    connection()
                }
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    microphone()
                    appearance()
                    footer()
                }
            }
        } else {
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(
                    Modifier
                        .widthIn(max = 600.dp)
                        .fillMaxWidth()
                        .padding(horizontal = sidePadding, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    header()
                    hero()
                    connection()
                    microphone()
                    appearance()
                    footer()
                }
            }
        }
    }
}

// ------------------------------------------------------------------ header & hero

@Composable
private fun Header(link: LinkState, muted: Boolean) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Text("MicBridge", color = Palette.Brand, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            if (Palette.Snow) {
                Spacer(Modifier.width(8.dp))
                Icon(Icons.Rounded.AcUnit, contentDescription = null, tint = Palette.Accent, modifier = Modifier.size(22.dp))
            }
        }
        StatusChip(link, muted)
    }
}

@Composable
private fun StatusChip(link: LinkState, muted: Boolean) {
    val (color, text) = when {
        !link.streaming -> Palette.TextSecondary to "Вимкнено"
        muted -> Palette.Danger to "Без звуку"
        link.status == LinkStatus.CONNECTED -> Palette.Live to (if (link.viaUsb) "USB" else "Wi‑Fi")
        else -> Palette.Warn to "Підключення"
    }
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(8.dp))
        Text(text, color = color, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun HeroCard(
    link: LinkState,
    muted: Boolean,
    level: Float,
    micSize: Dp,
    onToggle: () -> Unit,
    onMute: () -> Unit,
) {
    val (title, subtitle) = when {
        !link.streaming ->
            "Готовий до роботи" to "Натисни на мікрофон, щоб почати трансляцію"
        link.status == LinkStatus.CONNECTED ->
            (if (muted) "Звук вимкнено" else "Транслюю на ${link.pcName ?: "ПК"}") to
                ((if (link.viaUsb) "Через USB" else "Через Wi‑Fi · ${link.target}") + "\nНатисни ще раз, щоб зупинити")
        else ->
            "Підключаюся…" to (link.hint ?: "Шукаю MicBridge на комп'ютері")
    }

    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(Palette.Surface),
    ) {
        if (Palette.Snow) Snowfall(Modifier.matchParentSize())
        Column(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 28.dp, horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            MicButton(
                active = link.streaming,
                connected = link.status == LinkStatus.CONNECTED,
                muted = muted,
                level = level,
                diameter = micSize,
                onClick = onToggle,
            )
            Spacer(Modifier.height(18.dp))
            Text(title, color = Palette.TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(6.dp))
            Text(subtitle, color = Palette.TextSecondary, fontSize = 14.sp, lineHeight = 20.sp, textAlign = TextAlign.Center)

            if (link.streaming) {
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilledTonalButton(
                        onClick = onMute,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = if (muted) Palette.Danger.copy(alpha = 0.18f) else Palette.SurfaceHigh,
                            contentColor = if (muted) Palette.Danger else Palette.TextPrimary,
                        ),
                    ) {
                        Icon(if (muted) Icons.Rounded.MicOff else Icons.Rounded.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (muted) "Увімкнути звук" else "Вимкнути звук")
                    }
                    link.pingMs?.let { InfoPill("Пінг $it мс") }
                }
            }
        }
    }
}

private class Flake(val x: Float, val y: Float, val radius: Float, val laps: Int, val phase: Float, val alpha: Float)

/** Gentle falling snow for the Christmas theme. Every flake loops seamlessly. */
@Composable
private fun Snowfall(modifier: Modifier) {
    val flakes = remember {
        val r = java.util.Random(7)
        List(42) {
            Flake(
                x = r.nextFloat(),
                y = r.nextFloat(),
                radius = 1.2f + r.nextFloat() * 2.2f,
                laps = 1 + r.nextInt(2),
                phase = r.nextFloat() * 2f * PI.toFloat(),
                alpha = 0.35f + r.nextFloat() * 0.55f,
            )
        }
    }
    val transition = rememberInfiniteTransition(label = "snow")
    val t by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(16000, easing = LinearEasing)),
        label = "snowTime",
    )
    Canvas(modifier) {
        val sway = 6.dp.toPx()
        for (f in flakes) {
            val y = ((f.y + t * f.laps) % 1f) * size.height
            val x = f.x * size.width + sin(t * 4f * PI.toFloat() + f.phase) * sway
            drawCircle(Color.White.copy(alpha = f.alpha), radius = f.radius.dp.toPx(), center = Offset(x, y))
        }
    }
}

/** Big round button; the glow around it follows the microphone level. */
@Composable
private fun MicButton(active: Boolean, connected: Boolean, muted: Boolean, level: Float, diameter: Dp, onClick: () -> Unit) {
    val target = if (active && !muted) level else 0f
    val animLevel by animateFloatAsState(target, animationSpec = tween(90), label = "level")
    val color = when {
        !active -> Palette.Accent
        muted -> Palette.Danger
        connected -> Palette.Live
        else -> Palette.Warn
    }
    val animColor by animateColorAsState(color, label = "micColor")

    Box(Modifier.size(diameter), contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val outer = size.minDimension / 2f
            val base = outer * 0.62f
            val glow = base + (outer - base) * animLevel
            drawCircle(animColor.copy(alpha = 0.10f), radius = glow)
            drawCircle(animColor.copy(alpha = 0.20f), radius = base + (glow - base) * 0.55f)
        }
        Box(
            Modifier
                .size(diameter * 0.62f)
                .clip(CircleShape)
                .background(animColor)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (active && muted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                contentDescription = if (active) "Зупинити" else "Почати",
                tint = Palette.OnAccent,
                modifier = Modifier.size(diameter * 0.26f),
            )
        }
    }
}

@Composable
private fun InfoPill(text: String) {
    Text(
        text,
        color = Palette.TextSecondary,
        fontSize = 13.sp,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(Palette.SurfaceHigh)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    )
}

// ------------------------------------------------------------------ connection

@Composable
private fun ModeSwitch(mode: ConnectionMode, onChange: (ConnectionMode) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Palette.Surface)
            .padding(4.dp),
    ) {
        ModeTab("Wi‑Fi", Icons.Rounded.Wifi, mode == ConnectionMode.WIFI, Modifier.weight(1f)) { onChange(ConnectionMode.WIFI) }
        ModeTab("USB", Icons.Rounded.Usb, mode == ConnectionMode.USB, Modifier.weight(1f)) { onChange(ConnectionMode.USB) }
    }
}

@Composable
private fun ModeTab(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    modifier: Modifier,
    showIcon: Boolean = true,
    onClick: () -> Unit,
) {
    val bg by animateColorAsState(if (selected) Palette.SurfaceHigh else Color.Transparent, label = "tab")
    Row(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showIcon) {
            Icon(icon, contentDescription = null, tint = if (selected) Palette.Accent else Palette.TextSecondary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(
            label,
            color = if (selected) Palette.TextPrimary else Palette.TextSecondary,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun WifiPanel(found: List<FoundPc>, selectedHost: String, onSelect: (host: String, name: String) -> Unit) {
    var manual by remember { mutableStateOf("") }
    // After a few seconds with nothing found, say what to check instead of spinning forever.
    var searchingLong by remember { mutableStateOf(false) }
    LaunchedEffect(found.isEmpty()) {
        searchingLong = false
        if (found.isEmpty()) {
            delay(6000)
            searchingLong = true
        }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (found.isEmpty()) {
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Palette.Accent)
                    Spacer(Modifier.width(12.dp))
                    Text("Шукаю комп'ютери з MicBridge у цій мережі…", color = Palette.TextSecondary, fontSize = 14.sp)
                }
                if (searchingLong) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Поки не бачу ПК. Перевір, що:\n" +
                            "• MicBridge відкрито на комп'ютері;\n" +
                            "• телефон і ПК в одній Wi‑Fi мережі;\n" +
                            "• у програмі на ПК немає жовтого блоку «Ще кілька кліків».\n" +
                            "Або введи IP комп'ютера вручну нижче.",
                        color = Palette.TextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                    )
                }
            }
        }
        for (pc in found) {
            PcRow(pc.name, pc.host, selected = pc.host == selectedHost) { onSelect(pc.host, pc.name) }
        }
        if (selectedHost.isNotBlank() && found.none { it.host == selectedHost }) {
            PcRow("Вибраний вручну", selectedHost, selected = true) {}
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = manual,
                onValueChange = { manual = it.trim() },
                modifier = Modifier.weight(1f),
                singleLine = true,
                label = { Text("IP вручну") },
                placeholder = { Text("192.168.1.20") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                shape = RoundedCornerShape(14.dp),
            )
            Spacer(Modifier.width(10.dp))
            FilledTonalButton(
                onClick = {
                    onSelect(manual, "")
                    manual = ""
                },
                enabled = manual.isNotBlank(),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.height(56.dp),
            ) { Text("OK") }
        }
    }
}

@Composable
private fun PcRow(name: String, host: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Palette.Surface)
            .border(1.dp, if (selected) Palette.Accent else Palette.Outline, shape)
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Computer, contentDescription = null, tint = if (selected) Palette.Accent else Palette.TextSecondary)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(name, color = Palette.TextPrimary, fontWeight = FontWeight.SemiBold)
            Text(host, color = Palette.TextSecondary, fontSize = 13.sp)
        }
        if (selected) Icon(Icons.Rounded.CheckCircle, contentDescription = "Вибрано", tint = Palette.Accent)
    }
}

@Composable
private fun UsbPanel() {
    Panel {
        Text("Як підключити через USB", color = Palette.TextPrimary, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(10.dp))
        Step(1, "Увімкни «Налагодження по USB» у параметрах розробника.")
        Step(2, "Підключи телефон кабелем і дозволь налагодження для цього ПК.")
        Step(3, "У MicBridge на ПК увімкни «Автопідключення USB» або натисни «Підключити».")
        Step(4, "Натисни мікрофон угорі. Через USB затримка найменша.")
    }
}

@Composable
private fun Step(number: Int, text: String) {
    Row(Modifier.padding(vertical = 5.dp), verticalAlignment = Alignment.Top) {
        Box(
            Modifier.size(22.dp).clip(CircleShape).background(Palette.SurfaceHigh),
            contentAlignment = Alignment.Center,
        ) {
            Text("$number", color = Palette.Accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(12.dp))
        Text(text, color = Palette.TextSecondary, fontSize = 14.sp, lineHeight = 20.sp)
    }
}

// ------------------------------------------------------------------ building blocks

@Composable
private fun SectionTitle(text: String) {
    Text(
        text.uppercase(),
        color = Palette.TextSecondary,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 1.2.sp,
        modifier = Modifier.padding(top = 8.dp, start = 4.dp),
    )
}

@Composable
private fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Palette.Surface)
            .padding(16.dp),
        content = content,
    )
}

@Composable
private fun ChoiceRow(title: String, subtitle: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
            colors = RadioButtonDefaults.colors(selectedColor = Palette.Accent, unselectedColor = Palette.TextSecondary),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Palette.TextPrimary, fontWeight = FontWeight.Medium)
            Text(subtitle, color = Palette.TextSecondary, fontSize = 13.sp, lineHeight = 18.sp)
        }
    }
}

@Composable
private fun ToggleRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Palette.TextPrimary, fontWeight = FontWeight.Medium)
            Text(subtitle, color = Palette.TextSecondary, fontSize = 13.sp, lineHeight = 18.sp)
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = Palette.Accent,
                uncheckedThumbColor = Palette.TextSecondary,
                uncheckedTrackColor = Palette.SurfaceHigh,
                uncheckedBorderColor = Palette.Outline,
            ),
        )
    }
}
