package com.micbridge.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.micbridge.app.AppSettings
import com.micbridge.app.AppState
import com.micbridge.app.AppTheme
import com.micbridge.app.ConnectionMode
import com.micbridge.app.Lang
import com.micbridge.app.LinkStatus
import com.micbridge.app.PairedPc
import com.micbridge.app.SyncChoice
import com.micbridge.app.UpdateState
import com.micbridge.app.Updates
import com.micbridge.app.net.FoundPc
import com.micbridge.app.net.Discovery
import com.micbridge.app.net.PairingKey
import com.micbridge.app.tr

enum class Tab { MIC, COMPUTERS, SETTINGS }
enum class Sub { NONE, THEMES, MIC_MODE, LANGUAGE, HELP }

/**
 * The whole app: three tabs (microphone, computers, settings) like a modern messenger,
 * plus sub-screens for themes, microphone mode and help. On tablets the tabs move to the side.
 */
@Composable
fun MainScreen(
    settings: AppSettings,
    theme: AppTheme,
    onThemeChange: (AppTheme, sendToPc: Boolean) -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onBlackScreen: () -> Unit,
    onScanQr: () -> Unit,
    onCheckUpdates: () -> Unit,
    onUpdateAction: () -> Unit,
    onPostponeUpdate: () -> Unit,
    // where the screen opens; the screenshot test uses these
    initialTab: Tab = Tab.MIC,
    initialSub: Sub = Sub.NONE,
    initialPendingTheme: AppTheme? = null,
    previewFound: List<FoundPc> = emptyList(), // screenshot tests only: PCs "found" in the network
) {
    val link by AppState.link.collectAsState()
    val visible by AppState.uiVisible.collectAsState()
    val pairingVersion by AppState.pairingVersion.collectAsState()
    val p = Palette.Current
    val context = LocalContext.current

    var tab by remember { mutableStateOf(initialTab) }
    var sub by remember { mutableStateOf(initialSub) }
    var mode by remember { mutableStateOf(settings.mode) }
    var showCodeDialog by remember { mutableStateOf(false) }
    var pendingTheme by remember { mutableStateOf(initialPendingTheme) }
    val paired = remember(pairingVersion) { settings.pairedPcs }

    // The PC search runs while the app is visible and Wi‑Fi is chosen.
    val discovery = remember { Discovery() }
    DisposableEffect(mode, visible) {
        if (mode == ConnectionMode.WIFI && visible) discovery.start()
        onDispose { discovery.stop() }
    }
    val foundLive by discovery.found.collectAsState()
    val found = previewFound.ifEmpty { foundLive }

    fun setHost(newHost: String) {
        settings.host = newHost
        AppState.bumpConnection()
    }

    fun selectPc(pc: PairedPc, foundHost: String?) {
        settings.selectedPcId = pc.id
        (foundHost ?: Discovery.pickReachable(pc.hosts))?.let { settings.host = it }
        AppState.bumpPairing()
        AppState.bumpConnection()
    }

    fun pairWithCode(code: String): String? {
        val key = PairingKey.fromCode(code) ?: return tr("Код має 16 символів, наприклад ABCD-EFGH-IJKL-MNOP.")
        val match = found.firstOrNull { it.pcId == key.pcIdHex }
        val pc = PairedPc(key.pcIdHex, match?.name ?: tr("ПК"), key.code, listOfNotNull(match?.host))
        settings.savePaired(pc)
        selectPc(pc, match?.host)
        return null
    }

    // Follow the chosen PC when the router gives it a new IP: it is recognised by its id.
    LaunchedEffect(found, pairingVersion) {
        val target = settings.targetPc()
        val match = if (target == null) null else found.firstOrNull { it.pcId == target.id }
        if (match != null && match.host != settings.host) setHost(match.host)
    }

    fun go(newTab: Tab) {
        tab = newTab
        sub = Sub.NONE
    }

    fun pickTheme(newTheme: AppTheme) {
        val connected = AppState.link.value.status == LinkStatus.CONNECTED
        when {
            newTheme == theme -> {}
            !connected -> onThemeChange(newTheme, false)
            settings.themeSync == SyncChoice.BOTH -> onThemeChange(newTheme, true)
            settings.themeSync == SyncChoice.LOCAL -> onThemeChange(newTheme, false)
            else -> pendingTheme = newTheme
        }
    }

    // the language: changed here, or on both devices (the same question and choice as for the theme)
    var languageChoice by remember { mutableStateOf(Lang.chosen(context)) }
    var pendingLanguage by remember { mutableStateOf<String?>(null) }

    fun applyLanguage(choice: String, sendToPc: Boolean) {
        Lang.choose(context, choice)
        languageChoice = choice
        if (sendToPc) AppState.sendPref("lang", Lang.current)
    }

    fun pickLanguage(choice: String) {
        val connected = AppState.link.value.status == LinkStatus.CONNECTED
        when {
            choice == languageChoice -> {}
            !connected -> applyLanguage(choice, false)
            settings.themeSync == SyncChoice.BOTH -> applyLanguage(choice, true)
            settings.themeSync == SyncChoice.LOCAL -> applyLanguage(choice, false)
            else -> pendingLanguage = choice
        }
    }

    // a language chosen on the PC with "both" arrives through AppState.incomingPref (MainActivity)
    LaunchedEffect(Lang.current) { languageChoice = Lang.chosen(context) }

    BackHandler(enabled = sub != Sub.NONE || tab != Tab.MIC) {
        if (sub != Sub.NONE) sub = Sub.NONE else tab = Tab.MIC
    }

    if (showCodeDialog) {
        CodeDialog(onDismiss = { showCodeDialog = false }) { code ->
            val error = pairWithCode(code)
            if (error == null) showCodeDialog = false
            error
        }
    }

    var animationsOff by remember { mutableStateOf(settings.animationsOff) }
    val animations = rememberSystemAnimations() && !animationsOff
    val density = LocalDensity.current
    val (d8, d12, d16) = with(density) { Triple(8.dp.roundToPx(), 12.dp.roundToPx(), 16.dp.roundToPx()) }

    // Christmas: the winter night belongs to the main screen; anywhere else you are inside the house
    CompositionLocalProvider(
        LocalAnimations provides animations,
        LocalSceneInside provides (tab != Tab.MIC || sub != Sub.NONE),
        LocalAppTheme provides theme,
    ) {
        ThemedBackground {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val wide = maxWidth >= 720.dp
                val content: @Composable () -> Unit = {
                    // each theme changes tabs its own way (see Motion.kt)
                    AnimatedContent(
                        tab to sub,
                        modifier = Modifier.fillMaxSize(),
                        transitionSpec = { tabTransition(p.motion, animations, d8, d12, d16) },
                        label = "tab",
                    ) { (shownTab, shownSub) ->
                        Box(Modifier.fillMaxSize()) {
                            when {
                                shownSub == Sub.THEMES -> ThemesScreen(
                                    theme,
                                    animationsOff = animationsOff,
                                    onAnimationsOff = { animationsOff = it; settings.animationsOff = it },
                                    onBack = { sub = Sub.NONE },
                                    onPick = { pickTheme(it) },
                                )
                                shownSub == Sub.MIC_MODE -> MicModeScreen(settings, onBack = { sub = Sub.NONE })
                                shownSub == Sub.LANGUAGE -> LanguageScreen(languageChoice, onPick = { pickLanguage(it) }, onBack = { sub = Sub.NONE })
                                shownSub == Sub.HELP -> HelpScreen(onBack = { sub = Sub.NONE })
                                shownTab == Tab.MIC -> MicTab(
                                    settings = settings,
                                    paired = paired,
                                    onStart = onStart,
                                    onStop = onStop,
                                    onBlackScreen = onBlackScreen,
                                    onScanQr = onScanQr,
                                    onEnterCode = { showCodeDialog = true },
                                    onOpenComputers = { go(Tab.COMPUTERS) },
                                    onUpdateAction = onUpdateAction,
                                    onPostponeUpdate = onPostponeUpdate,
                                    found = found,
                                    onPairFound = { f ->
                                        discovery.requestPairing(f.host, com.micbridge.app.StreamEngine.buildDeviceName(context))
                                        onScanQr()
                                    },
                                )
                                shownTab == Tab.COMPUTERS -> ComputersTab(
                                    settings = settings,
                                    paired = paired,
                                    found = found,
                                    mode = mode,
                                    onModeChange = { newMode ->
                                        if (newMode != mode) {
                                            mode = newMode
                                            settings.mode = newMode
                                            AppState.bumpConnection()
                                        }
                                    },
                                    onSelect = { pc, h -> selectPc(pc, h) },
                                    onPairFound = { f ->
                                        discovery.requestPairing(f.host, com.micbridge.app.StreamEngine.buildDeviceName(context))
                                        onScanQr()
                                    },
                                    onScanQr = onScanQr,
                                    onEnterCode = { showCodeDialog = true },
                                    onForget = { pc ->
                                        settings.forgetPaired(pc.id)
                                        AppState.bumpPairing()
                                        AppState.bumpConnection()
                                    },
                                    onManualHost = { setHost(it) },
                                    onHelp = { sub = Sub.HELP },
                                )
                                else -> SettingsTab(
                                    settings = settings,
                                    theme = theme,
                                    onOpen = { s -> sub = s },
                                    onCheckUpdates = onCheckUpdates,
                                    onUpdateAction = onUpdateAction,
                                    onPostponeUpdate = onPostponeUpdate,
                                )
                            }
                        }
                    }
                }

                Column(Modifier.fillMaxSize()) {
                    TopDecoration()
                    if (wide) {
                        Row(Modifier.weight(1f).windowInsetsPadding(WindowInsets.navigationBars)) {
                            NavRail(tab, sub) { go(it) }
                            Box(Modifier.weight(1f).fillMaxHeight().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
                                content()
                            }
                        }
                    } else {
                        Box(Modifier.weight(1f).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
                            content()
                        }
                        BottomBar(tab, sub) { go(it) }
                    }
                }

                pendingTheme?.let { t ->
                    SyncSheet(
                        title = tr("Змінити тему й на комп'ютері?"),
                        text = tr("«{0}» зараз під'єднаний. Тему «{1}» можна поставити лише тут або одразу на обох.", link.pcName ?: tr("ПК"), t.title),
                        onChoice = { both, keep ->
                            if (keep) settings.themeSync = if (both) SyncChoice.BOTH else SyncChoice.LOCAL
                            pendingTheme = null
                            onThemeChange(t, both)
                        },
                        onDismiss = { pendingTheme = null },
                    )
                }
                pendingLanguage?.let { choice ->
                    SyncSheet(
                        title = tr("Змінити мову й на комп'ютері?"),
                        text = tr("«{0}» зараз під'єднаний. Мову «{1}» можна поставити лише тут або одразу на обох.", link.pcName ?: tr("ПК"), Lang.nameOf(choice)),
                        onChoice = { both, keep ->
                            if (keep) settings.themeSync = if (both) SyncChoice.BOTH else SyncChoice.LOCAL
                            pendingLanguage = null
                            applyLanguage(choice, both)
                        },
                        onDismiss = { pendingLanguage = null },
                    )
                }
            }
        }
    }
}

// ------------------------------------------------------------------ chrome

/** What sits above the screens: the glossy Windows 7 title, or the retro hazard stripe. */
@Composable
private fun TopDecoration() {
    val p = Palette.Current
    when {
        p.look == Look.AERO -> Row(
            Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        0f to Color(0xFFB2CDE8), 0.46f to Color(0xFFA2C2E3), 0.54f to Color(0xFF8FB5DB), 1f to Color(0xFF7FA8D3),
                    ),
                )
                .windowInsetsPadding(WindowInsets.statusBars)
                .height(42.dp)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Mic, contentDescription = null, tint = Color(0xFF1E5A9C), modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("MicBridge", color = Color.Black, fontSize = 15.sp, style = LocalTextStyle.current.copy(shadow = Shadow(Color.White, blurRadius = 8f)))
        }
        p.hazard -> Column(Modifier.windowInsetsPadding(WindowInsets.statusBars)) { HazardStripe() }
        else -> Spacer(Modifier.windowInsetsPadding(WindowInsets.statusBars))
    }
}

private data class NavItem(val tab: Tab, val label: String, val icon: ImageVector)

private val navItems: List<NavItem> get() = listOf(
    NavItem(Tab.MIC, tr("Мікрофон"), Icons.Rounded.Mic),
    NavItem(Tab.COMPUTERS, tr("Комп'ютери"), Icons.Rounded.Computer),
    NavItem(Tab.SETTINGS, tr("Налаштування"), Icons.Rounded.Settings),
)

@Composable
private fun navBackground(): Modifier {
    val p = Palette.Current
    return when (p.look) {
        Look.AERO -> Modifier.background(
            Brush.verticalGradient(0f to Color(0xFF4F6C8C), 0.45f to Color(0xFF2F4A69), 0.5f to Color(0xFF22395A), 1f to Color(0xFF1A2F4B)),
        )
        Look.CLASSIC -> Modifier.background(p.side).bevel(raised = true, light = p.bevelLight, dark = p.bevelDark)
        else -> Modifier.background(if (p.snow) p.side.copy(alpha = 0.9f) else p.side)
    }
}

@Composable
private fun BottomBar(tab: Tab, sub: Sub, onSelect: (Tab) -> Unit) {
    val p = Palette.Current
    if (p.look == Look.GLASS) {
        // a floating glass capsule, like the tab bar of a modern iPhone
        val capsule = RoundedCornerShape(50)
        Row(
            Modifier
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 10.dp)
                .clip(capsule)
                .background(GlassFill)
                .border(1.dp, GlassRim, capsule)
                .padding(5.dp),
        ) {
            for (item in navItems) {
                NavButton(item, active = item.tab == tab, Modifier.weight(1f)) { onSelect(item.tab) }
            }
        }
        return
    }
    Box {
        Row(
            navBackground()
                .drawBehind { drawRect(p.outline, Offset.Zero, Size(size.width, 1.dp.toPx())) }
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 8.dp, vertical = 4.dp),
        ) {
            for (item in navItems) {
                NavButton(item, active = item.tab == tab, Modifier.weight(1f)) { onSelect(item.tab) }
            }
        }
        PeekingArthur(
            "sea", AppTheme.SUMMER, width = 44.dp, angle = 180f,
            modifier = Modifier.align(Alignment.TopEnd).offset(x = (-56).dp, y = (-48).dp).size(48.dp),
        ) { s -> Offset(s.width / 2, (2f + 44f * ARTHUR_RATIO / 2f).dp.toPx()) }
        if (p.summer) Waves(Modifier.fillMaxWidth().height(20.dp).align(Alignment.TopCenter).offset(y = (-19).dp))
    }
}

@Composable
private fun NavRail(tab: Tab, sub: Sub, onSelect: (Tab) -> Unit) {
    val p = Palette.Current
    val panel = if (p.look == Look.GLASS) {
        // a floating glass panel, like the sidebar of a modern Mac
        val shape = RoundedCornerShape(28.dp)
        Modifier.fillMaxHeight().width(124.dp).windowInsetsPadding(WindowInsets.navigationBars).padding(8.dp)
            .clip(shape).background(GlassFill).border(1.dp, GlassRim, shape)
    } else {
        navBackground().fillMaxHeight().width(112.dp)
    }
    Column(
        panel.padding(vertical = 12.dp, horizontal = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for (item in navItems) NavButton(item, active = item.tab == tab, Modifier.fillMaxWidth()) { onSelect(item.tab) }
    }
}

@Composable
private fun NavButton(item: NavItem, active: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val p = Palette.Current
    val color = when (p.look) {
        Look.AERO -> Color.White
        Look.GLASS -> if (active) Color.White else Color(0xB8FFFFFF)
        Look.LAUNCHER -> if (active) Color.White else p.textSecondary
        Look.STEAM -> if (active) Color(0xFF66C0F4) else Color(0xFFB8C6D3)
        Look.HUD -> if (active) Color(0xFFFFD27A) else Color(0xFFC27A12)
        else -> if (active) p.accent else p.textSecondary
    }
    val box = when {
        !active -> Modifier
        p.look == Look.AERO -> Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(Brush.verticalGradient(listOf(Color(0x66FFFFFF), Color(0x1AFFFFFF))))
            .border(1.dp, Color(0x8CFFFFFF), RoundedCornerShape(4.dp))
        p.look == Look.GLASS -> Modifier.clip(RoundedCornerShape(50)).background(Color(0x2EFFFFFF)).border(1.dp, GlassRim, RoundedCornerShape(50))
        p.look == Look.LAUNCHER -> Modifier.drawBehind { drawRect(Color(0xFF3C8527), Offset.Zero, Size(size.width, 3.dp.toPx())) }
        p.look == Look.CLASSIC -> Modifier.background(p.select)
        else -> Modifier
    }
    Column(
        modifier
            .heightIn(min = 56.dp)
            .then(box)
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(item.icon, contentDescription = null, tint = color, modifier = Modifier.size(24.dp))
        Spacer(Modifier.height(3.dp))
        // a long word in a wide typeface (Amber's Ubuntu, «НАЛАШТУВАННЯ») shrinks a little instead of being cut
        var labelSize by remember(item.label, p.font) { mutableStateOf(12f) }
        Text(
            if (p.look == Look.HUD) item.label.uppercase() else item.label,
            color = color,
            fontSize = labelSize.sp,
            onTextLayout = { if (it.hasVisualOverflow && labelSize > 8.5f) labelSize -= 0.5f },
            fontWeight = FontWeight.SemiBold,
            letterSpacing = if (p.look == Look.HUD) 0.6.sp else 0.sp,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            style = if (p.look == Look.HUD && active) LocalTextStyle.current.copy(shadow = Shadow(Color(0xE6FFA000), blurRadius = 12f)) else LocalTextStyle.current,
        )
    }
}

// ------------------------------------------------------------------ "both devices?" question

@Composable
private fun SyncSheet(title: String, text: String, onChoice: (both: Boolean, keep: Boolean) -> Unit, onDismiss: () -> Unit) {
    val p = Palette.Current
    var keep by remember { mutableStateOf(false) }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0x8C000000))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
        contentAlignment = Alignment.BottomCenter,
    ) {
        val shape = if (p.radius == 0.dp) RectangleShape else RoundedCornerShape(topStart = p.radius + 8.dp, topEnd = p.radius + 8.dp)
        Column(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(if (p.surface.alpha < 1f) (if (p.look == Look.GLASS) Color(0xF01A1D2A) else Color(0xF0161008)) else p.surface)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Heading(title, size = 20.sp)
            Text(
                text,
                color = p.textSecondary, fontSize = 14.sp, lineHeight = 20.sp,
            )
            PrimaryButton(tr("На обох"), onClick = { onChoice(true, keep) }, modifier = Modifier.fillMaxWidth())
            SecondaryButton(tr("Лише на телефоні"), onClick = { onChoice(false, keep) }, modifier = Modifier.fillMaxWidth())
            Row(
                Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable { keep = !keep },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(
                    checked = keep,
                    onCheckedChange = { keep = it },
                    colors = CheckboxDefaults.colors(checkedColor = p.accent, uncheckedColor = p.textSecondary, checkmarkColor = p.onAccent),
                )
                Text(tr("Запам'ятати вибір (для теми й мови)"), color = p.textSecondary, fontSize = 14.sp)
            }
        }
    }
}

// ------------------------------------------------------------------ shared pieces

/** The app's own update, in the colours of the current theme. */
@Composable
fun UpdateCard(state: UpdateState, onAction: () -> Unit, onLater: () -> Unit) {
    val title: String
    val text: String?
    val action: String?
    when (state) {
        is UpdateState.Available -> {
            title = if (state.release.isMajor) tr("Велике оновлення — {0}", state.release.display) else tr("Оновлення {0}", state.release.display)
            text = Updates.pretty(state.release.notes).ifBlank { null }
            action = tr("Оновити")
        }
        is UpdateState.Downloading -> {
            title = tr("Завантажую {0}…", state.release.display)
            text = null
            action = null
        }
        is UpdateState.Ready -> {
            title = tr("{0} завантажено", state.release.display)
            text = tr("Android попросить підтвердити встановлення. Трансляція зупиниться на кілька секунд.")
            action = tr("Встановити")
        }
        is UpdateState.Failed -> {
            title = tr("Оновлення не вдалося")
            text = state.message
            action = tr("Спробувати ще")
        }
        UpdateState.UpToDate -> {
            title = tr("У тебе найновіша версія")
            text = "MicBridge ${Updates.current}"
            action = null
        }
        UpdateState.Checking -> {
            title = tr("Шукаю оновлення…")
            text = null
            action = null
        }
        is UpdateState.Updated -> {
            title = tr("MicBridge оновлено — {0}", Updates.current)
            text = Updates.pretty(state.notes).ifBlank { null }
            action = null
        }
        UpdateState.None -> return
    }
    val p = Palette.Current
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.SystemUpdate, contentDescription = null, tint = p.accent, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Text(title, color = p.textPrimary, fontWeight = FontWeight.SemiBold)
        }
        if (text != null) {
            Spacer(Modifier.height(6.dp))
            Text(text, color = p.textSecondary, fontSize = 13.sp, lineHeight = 18.sp, maxLines = 8, overflow = TextOverflow.Ellipsis)
        }
        if (state is UpdateState.Downloading) {
            Spacer(Modifier.height(12.dp))
            LinearProgressIndicator(
                progress = { state.progress },
                modifier = Modifier.fillMaxWidth(),
                color = p.accent,
                trackColor = p.surfaceHigh,
            )
        }
        if (state !is UpdateState.Downloading && state !is UpdateState.Checking) {
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (action != null) PrimaryButton(action, onClick = onAction, height = 44.dp, fontSize = 15.sp)
                TextButton(onClick = onLater) {
                    Text(if (action == null) tr("Добре") else tr("Пізніше"), color = p.textSecondary)
                }
            }
        }
    }
}

/** Fallback when the camera can't be used: type the 16-letter code shown under the QR on the PC. */
@Composable
fun CodeDialog(onDismiss: () -> Unit, onConfirm: (String) -> String?) {
    var code by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Код сполучення")) },
        text = {
            Column {
                Text(tr("Введи код, що показано під QR-кодом у MicBridge на ПК."), color = Palette.TextSecondary, fontSize = 14.sp)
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
        confirmButton = { TextButton(onClick = { error = onConfirm(code) }) { Text(tr("Сполучити")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Скасувати")) } },
    )
}
