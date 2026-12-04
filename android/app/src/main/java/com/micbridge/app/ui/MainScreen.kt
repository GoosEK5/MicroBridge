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
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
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
import com.micbridge.app.PairedPc
import com.micbridge.app.StreamEngine
import com.micbridge.app.UpdateState
import com.micbridge.app.Updates
import com.micbridge.app.net.Discovery
import com.micbridge.app.net.FoundPc
import com.micbridge.app.net.PairingKey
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
    onBlackScreen: () -> Unit,
    onScanQr: () -> Unit,
    onCheckUpdates: () -> Unit,
    onUpdateAction: () -> Unit,
    onPostponeUpdate: () -> Unit,
) {
    val link by AppState.link.collectAsState()
    val muted by AppState.muted.collectAsState()
    val level by AppState.level.collectAsState()
    val visible by AppState.uiVisible.collectAsState()
    val pairingVersion by AppState.pairingVersion.collectAsState()
    val update by AppState.update.collectAsState()
    val context = LocalContext.current

    var mode by remember { mutableStateOf(settings.mode) }
    var host by remember { mutableStateOf(settings.host) }
    var micSource by remember { mutableStateOf(settings.micSource) }
    var noiseSuppression by remember { mutableStateOf(settings.noiseSuppression) }
    var autoGain by remember { mutableStateOf(settings.autoGain) }
    var autoBlack by remember { mutableStateOf(settings.autoBlackScreen) }
    var showCodeDialog by remember { mutableStateOf(false) }
    val paired = remember(pairingVersion) { settings.pairedPcs }
    val targetId = remember(pairingVersion) { settings.targetPc()?.id ?: "" }

    val discovery = remember { Discovery() }
    DisposableEffect(mode, visible) {
        if (mode == ConnectionMode.WIFI && visible) discovery.start()
        onDispose { discovery.stop() }
    }
    val found by discovery.found.collectAsState()

    fun setHost(newHost: String) {
        host = newHost
        settings.host = newHost
        AppState.bumpConnection()
    }

    fun selectPc(pc: PairedPc, foundHost: String?) {
        settings.selectedPcId = pc.id
        val newHost = foundHost ?: Discovery.pickReachable(pc.hosts)
        if (newHost != null) {
            host = newHost
            settings.host = newHost
        }
        AppState.bumpPairing()
        AppState.bumpConnection()
    }

    fun pairWithCode(code: String): String? {
        val key = PairingKey.fromCode(code) ?: return "Код має 16 символів, наприклад ABCD-EFGH-IJKL-MNOP."
        val match = found.firstOrNull { it.pcId == key.pcIdHex }
        val pc = PairedPc(key.pcIdHex, match?.name ?: "ПК", key.code, listOfNotNull(match?.host))
        settings.savePaired(pc)
        selectPc(pc, match?.host)
        return null
    }

    fun forget(pc: PairedPc) {
        settings.forgetPaired(pc.id)
        AppState.bumpPairing()
        AppState.bumpConnection()
    }

    // Follow the chosen PC when the router gives it a new IP: it is recognised by its id.
    LaunchedEffect(found, pairingVersion) {
        val target = settings.targetPc()
        val match = if (target == null) null else found.firstOrNull { it.pcId == target.id }
        if (match != null && match.host != host) setHost(match.host)
    }

    if (showCodeDialog) {
        CodeDialog(onDismiss = { showCodeDialog = false }) { code ->
            val error = pairWithCode(code)
            if (error == null) showCodeDialog = false
            error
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

        val header: @Composable () -> Unit = {
            Header(link, muted)
            UpdateCard(update, onAction = onUpdateAction, onLater = onPostponeUpdate)
        }
        val hero: @Composable () -> Unit = {
            HeroCard(
                link = link,
                muted = muted,
                level = level,
                micSize = micSize,
                onToggle = { if (link.streaming) onStop() else onStart() },
                onMute = { AppState.toggleMute() },
                onBlackScreen = onBlackScreen,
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
            if (paired.isEmpty()) {
                PairingIntro(onScan = onScanQr, onEnterCode = { showCodeDialog = true })
            }
            if (mode == ConnectionMode.WIFI) {
                PcList(
                    found = found,
                    paired = paired,
                    targetId = targetId,
                    onSelect = { pc, h -> selectPc(pc, h) },
                    onPair = { pc ->
                        discovery.requestPairing(pc.host, StreamEngine.buildDeviceName(context))
                        onScanQr()
                    },
                    onScan = onScanQr,
                    onEnterCode = { showCodeDialog = true },
                    onForget = { forget(it) },
                    onManualHost = { setHost(it) },
                )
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
            Panel {
                ToggleRow(
                    "Чорний екран автоматично",
                    "Вмикається через 5 с після підключення. Економить батарею; двічі торкнись, щоб вийти.",
                    autoBlack,
                ) {
                    autoBlack = it
                    settings.autoBlackScreen = it
                }
            }
        }
        val footer: @Composable () -> Unit = {
            Text(
                "Підсилення, шумовий поріг і фільтр гулу налаштовуються в програмі на ПК.",
                color = Palette.TextSecondary,
                fontSize = 13.sp,
                lineHeight = 18.sp,
            )
            Column(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("MicBridge ${Updates.current}", color = Palette.TextMuted, fontSize = 12.sp, textAlign = TextAlign.Center)
                TextButton(onClick = onCheckUpdates) { Text("Перевірити оновлення", color = Palette.Accent, fontSize = 13.sp) }
                Text(
                    "Створено з допомогою Claude (Anthropic)",
                    color = Palette.TextMuted,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                )
            }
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

// ------------------------------------------------------------------ update

/** The app's own update, in the colours of the current theme. */
@Composable
private fun UpdateCard(state: UpdateState, onAction: () -> Unit, onLater: () -> Unit) {
    val title: String
    val text: String?
    val action: String?
    when (state) {
        is UpdateState.Available -> {
            title = if (state.release.isMajor) "Велике оновлення — ${state.release.display}" else "Оновлення ${state.release.display}"
            text = state.release.notes.ifBlank { null }
            action = "Оновити"
        }
        is UpdateState.Downloading -> {
            title = "Завантажую ${state.release.display}…"
            text = null
            action = null
        }
        is UpdateState.Ready -> {
            title = "${state.release.display} завантажено"
            text = "Android попросить підтвердити встановлення. Трансляція зупиниться на кілька секунд."
            action = "Встановити"
        }
        is UpdateState.Failed -> {
            title = "Оновлення не вдалося"
            text = state.message
            action = "Спробувати ще"
        }
        UpdateState.UpToDate -> {
            title = "У тебе найновіша версія"
            text = "MicBridge ${Updates.current}"
            action = null
        }
        UpdateState.Checking -> {
            title = "Шукаю оновлення…"
            text = null
            action = null
        }
        is UpdateState.Updated -> {
            title = "MicBridge оновлено — ${Updates.current}"
            text = state.notes.ifBlank { null }
            action = null
        }
        UpdateState.None -> return
    }

    val shape = RoundedCornerShape(20.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Palette.Surface)
            .border(1.dp, Palette.Accent, shape)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.SystemUpdate, contentDescription = null, tint = Palette.Accent, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Text(title, color = Palette.TextPrimary, fontWeight = FontWeight.SemiBold)
        }
        if (text != null) {
            Spacer(Modifier.height(6.dp))
            Text(text, color = Palette.TextSecondary, fontSize = 13.sp, lineHeight = 18.sp, maxLines = 8, overflow = TextOverflow.Ellipsis)
        }
        if (state is UpdateState.Downloading) {
            Spacer(Modifier.height(12.dp))
            LinearProgressIndicator(
                progress = { state.progress },
                modifier = Modifier.fillMaxWidth(),
                color = Palette.Accent,
                trackColor = Palette.SurfaceHigh,
            )
        }
        if (state !is UpdateState.Downloading && state !is UpdateState.Checking) {
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (action != null) {
                    FilledTonalButton(
                        onClick = onAction,
                        colors = ButtonDefaults.filledTonalButtonColors(containerColor = Palette.Accent, contentColor = Palette.OnAccent),
                    ) { Text(action) }
                }
                TextButton(onClick = onLater) {
                    Text(if (action == null) "Добре" else "Пізніше", color = Palette.TextSecondary)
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
    onBlackScreen: () -> Unit,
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
                TextButton(onClick = onBlackScreen, modifier = Modifier.padding(top = 6.dp)) {
                    Icon(Icons.Rounded.DarkMode, contentDescription = null, modifier = Modifier.size(18.dp), tint = Palette.TextSecondary)
                    Spacer(Modifier.width(8.dp))
                    Text("Чорний екран", color = Palette.TextSecondary)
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
private fun PairingIntro(onScan: () -> Unit, onEnterCode: () -> Unit) {
    Panel {
        Text("Сполучи телефон з ПК — один раз", color = Palette.TextPrimary, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Text(
            "Відкрий MicBridge на комп'ютері й відскануй QR-код з картки «Сполучення». " +
                "Після цього підключатимуться лише твої телефони, а звук шифрується.",
            color = Palette.TextSecondary,
            fontSize = 14.sp,
            lineHeight = 20.sp,
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            FilledTonalButton(
                onClick = onScan,
                colors = ButtonDefaults.filledTonalButtonColors(containerColor = Palette.Accent, contentColor = Palette.OnAccent),
            ) {
                Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Сканувати QR-код")
            }
            TextButton(onClick = onEnterCode) { Text("Ввести код", color = Palette.Accent) }
        }
    }
}

@Composable
private fun PcList(
    found: List<FoundPc>,
    paired: List<PairedPc>,
    targetId: String,
    onSelect: (PairedPc, String?) -> Unit,
    onPair: (FoundPc) -> Unit,
    onScan: () -> Unit,
    onEnterCode: () -> Unit,
    onForget: (PairedPc) -> Unit,
    onManualHost: (String) -> Unit,
) {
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
    val unpaired = found.filter { f -> paired.none { it.id == f.pcId } }
    val target = paired.firstOrNull { it.id == targetId }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for (pc in paired) {
            val here = found.firstOrNull { it.pcId == pc.id }
            PcRow(
                name = pc.name,
                subtitle = here?.host ?: "Не в мережі зараз",
                selected = pc.id == targetId,
                onClick = { onSelect(pc, here?.host) },
            )
        }
        for (f in unpaired) {
            PcRow(name = f.name, subtitle = "${f.host} · не сполучено", selected = false, onClick = { onPair(f) }) {
                TextButton(onClick = { onPair(f) }) { Text("Сполучити", color = Palette.Accent) }
            }
        }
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
        if (paired.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onScan) { Text("Додати ПК (QR)", color = Palette.Accent) }
                TextButton(onClick = onEnterCode) { Text("Ввести код", color = Palette.Accent) }
                if (target != null) {
                    TextButton(onClick = { onForget(target) }) { Text("Забути ${target.name}", color = Palette.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
            }
        }
        if (target != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = manual,
                    onValueChange = { manual = it.trim() },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    label = { Text("IP ${target.name} вручну") },
                    placeholder = { Text("192.168.1.20") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    shape = RoundedCornerShape(14.dp),
                )
                Spacer(Modifier.width(10.dp))
                FilledTonalButton(
                    onClick = {
                        onManualHost(manual)
                        manual = ""
                    },
                    enabled = manual.isNotBlank(),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.height(56.dp),
                ) { Text("OK") }
            }
        }
    }
}

@Composable
private fun PcRow(
    name: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
    trailing: (@Composable () -> Unit)? = null,
) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Palette.Surface)
            .border(1.dp, if (selected) Palette.Accent else Palette.Outline, shape)
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Computer, contentDescription = null, tint = if (selected) Palette.Accent else Palette.TextSecondary)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(name, color = Palette.TextPrimary, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, color = Palette.TextSecondary, fontSize = 13.sp)
        }
        when {
            trailing != null -> trailing()
            selected -> Icon(
                Icons.Rounded.CheckCircle,
                contentDescription = "Вибрано",
                tint = Palette.Accent,
                modifier = Modifier.padding(end = 8.dp),
            )
        }
    }
}

/** Fallback when the camera can't be used: type the 16-letter code shown under the QR on the PC. */
@Composable
private fun CodeDialog(onDismiss: () -> Unit, onConfirm: (String) -> String?) {
    var code by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Код сполучення") },
        text = {
            Column {
                Text(
                    "Введи код, що показано під QR-кодом у MicBridge на ПК.",
                    color = Palette.TextSecondary,
                    fontSize = 14.sp,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = code,
                    onValueChange = {
                        code = it.uppercase()
                        error = null
                    },
                    singleLine = true,
                    placeholder = { Text("ABCD-EFGH-IJKL-MNOP") },
                    isError = error != null,
                    supportingText = { error?.let { e -> Text(e) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { error = onConfirm(code) }) { Text("Сполучити") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Скасувати") }
        },
        containerColor = Palette.Surface,
    )
}

@Composable
private fun UsbPanel() {
    Panel {
        Text("Як підключити через USB", color = Palette.TextPrimary, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(10.dp))
        Step(1, "Налаштування → Про телефон → 7 разів торкнись «Номер збірки». Потім у «Для розробників» увімкни «Налагодження по USB».")
        Step(2, "У MicBridge на ПК, у розділі USB, натисни «Завантажити ADB автоматично» (лише перший раз).")
        Step(3, "Під'єднай кабель. На телефоні з'явиться запит — постав «Завжди дозволяти» й натисни «Дозволити».")
        Step(4, "Коли на ПК з'явиться «USB готовий», натисни мікрофон угорі. Сполучати ще раз не треба.")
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
