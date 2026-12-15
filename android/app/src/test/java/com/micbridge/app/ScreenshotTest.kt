package com.micbridge.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.core.content.ContextCompat
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.micbridge.app.ui.LocalHelpOpen
import com.micbridge.app.ui.LocalStartAtEnd
import androidx.compose.runtime.CompositionLocalProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.micbridge.app.ui.LocalUsbSetupPreview
import com.micbridge.app.ui.UsbSetupState
import com.micbridge.app.net.FoundPc
import com.micbridge.app.ui.MainScreen
import com.micbridge.app.ui.MicBridgeTheme
import com.micbridge.app.ui.Sub
import com.micbridge.app.ui.Tab
import com.micbridge.app.ui.motion
import com.micbridge.app.ui.paletteFor
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Draws every screen in every theme into app/build/shots/ (run by the build on work branches),
 * so the layout can be checked without a phone. Fails if any screen throws while drawing.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class ScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

    private data class Shot(
        val name: String,
        val tab: Tab,
        val sub: Sub,
        val paired: Boolean,
        val live: Boolean,
        val ask: Boolean = false,
        val call: Boolean = false,
        val end: Boolean = false, // scrolled to the bottom (version, attribution, licence)
        val usb: UsbSetupState? = null, // cable mode, with the wizard showing this much done
        val stranger: Boolean = false, // the paired PC isn't around, an unpaired one is
        val helpOpen: Int = -1, // this help question opened
    )

    private val shots = listOf(
        Shot("0-welcome", Tab.MIC, Sub.NONE, paired = false, live = false),
        Shot("1-mic", Tab.MIC, Sub.NONE, paired = true, live = true),
        Shot("2-computers", Tab.COMPUTERS, Sub.NONE, paired = true, live = true),
        Shot("3-settings", Tab.SETTINGS, Sub.NONE, paired = true, live = false),
        Shot("3b-settings-end", Tab.SETTINGS, Sub.NONE, paired = true, live = false, end = true),
        Shot("4-themes", Tab.SETTINGS, Sub.THEMES, paired = true, live = false),
        Shot("5-help", Tab.SETTINGS, Sub.HELP, paired = true, live = false),
        Shot("5b-help-usb", Tab.SETTINGS, Sub.HELP, paired = true, live = false, helpOpen = 3),
        Shot("5c-help-last", Tab.SETTINGS, Sub.HELP, paired = true, live = false, helpOpen = 10),
        Shot("6-ask", Tab.MIC, Sub.NONE, paired = true, live = true, ask = true),
        Shot("7-call", Tab.MIC, Sub.NONE, paired = true, live = true, call = true),
        Shot("8-micmode", Tab.SETTINGS, Sub.MIC_MODE, paired = true, live = false),
        Shot("9-language", Tab.SETTINGS, Sub.LANGUAGE, paired = true, live = false),
        Shot("10-not-paired", Tab.MIC, Sub.NONE, paired = true, live = false, stranger = true),
        Shot("11-usb-start", Tab.COMPUTERS, Sub.NONE, paired = true, live = false, end = true, usb = UsbSetupState(false, false, false)),
        Shot("12-usb-debugging", Tab.COMPUTERS, Sub.NONE, paired = true, live = false, end = true, usb = UsbSetupState(true, false, false)),
        Shot("13-usb-cable", Tab.COMPUTERS, Sub.NONE, paired = true, live = false, end = true, usb = UsbSetupState(true, true, true)),
        Shot("14-usb-done", Tab.COMPUTERS, Sub.NONE, paired = true, live = true, end = true, usb = UsbSetupState(true, true, true)),
    )

    @Test
    @Config(qualifiers = "w393dp-h852dp-xxhdpi")
    fun phone() = drawAll("phone", AppTheme.entries)

    /** The USB help answer with its pictures, whole, on a tall screen. */
    @Test
    @Config(qualifiers = "w393dp-h1500dp-xxhdpi")
    fun helpPictures() = drawAll("help", listOf(AppTheme.DARK, AppTheme.LIGHT, AppTheme.CHRISTMAS, AppTheme.PIXEL), only = setOf("5b-help-usb"))

    /** The launcher icon as Android draws it (adaptive icon: background, foreground and the mask). */
    @Test
    @Config(qualifiers = "xxxhdpi")
    fun icon() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        for ((name, id) in listOf("icon" to R.mipmap.ic_launcher, "icon-round" to R.mipmap.ic_launcher_round)) {
            val drawable = ContextCompat.getDrawable(context, id)!!
            val bitmap = Bitmap.createBitmap(432, 432, Bitmap.Config.ARGB_8888)
            drawable.setBounds(0, 0, 432, 432)
            drawable.draw(Canvas(bitmap))
            bitmap.captureRoboImage("build/shots/$name.png")
        }
    }

    @Test
    @Config(qualifiers = "w900dp-h600dp-xhdpi")
    fun tablet() = drawAll("tablet", listOf(AppTheme.DARK, AppTheme.AMBER, AppTheme.PIXEL))

    /**
     * The moment the computer answers, caught a third of the way through, in every theme: the wave,
     * snowflakes, water rings, glint, scan line, blink, notice or blocks of each group.
     */
    @Test
    @Config(qualifiers = "w393dp-h852dp-xxhdpi")
    fun connecting() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val settings = AppSettings(context)
        var theme by mutableStateOf(AppTheme.DARK)
        var version by mutableIntStateOf(0)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MicBridgeTheme(theme) {
                key(version) {
                    MainScreen(
                        settings = settings,
                        theme = theme,
                        onThemeChange = { _, _ -> },
                        onStart = {},
                        onStop = {},
                        onBlackScreen = {},
                        onScanQr = {},
                        onCheckUpdates = {},
                        onUpdateAction = {},
                        onPostponeUpdate = {},
                    )
                }
            }
        }
        for (t in AppTheme.entries) {
            prepare(settings, shots[1])
            AppState.updateLink { it.copy(status = LinkStatus.CONNECTING, pingMs = null) }
            AppState.level.value = 0f
            theme = t
            version++
            compose.mainClock.advanceTimeBy(600)
            AppState.updateLink { it.copy(status = LinkStatus.CONNECTED, pingMs = 7) }
            AppState.level.value = 0.62f
            compose.mainClock.advanceTimeBy((paletteFor(t).motion.connectMs * 0.33f).toLong())
            compose.onRoot().captureRoboImage("build/shots/connect-${t.id}.png")
        }
    }

    /** 3.0: the app in English, Spanish and Chinese. */
    @Test
    @Config(qualifiers = "w393dp-h852dp-xxhdpi")
    fun languages() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Lang.refresh(context) // loads i18n/strings.json from the assets
        try {
            drawAll("lang", listOf(AppTheme.DARK), languages = listOf("en", "es", "zh"))
        } finally {
            Lang.forTest("uk")
        }
        // every text on every screen must be in the language shown (the list is published with the pictures)
        java.io.File("build/shots").mkdirs()
        java.io.File("build/shots/untranslated.txt").writeText(leftovers.joinToString("\n").ifEmpty { "none" } + "\n")
        assertTrue("Ukrainian left on screen:\n" + leftovers.joinToString("\n"), leftovers.isEmpty())
    }

    private val leftovers = mutableListOf<String>()

    /** Cyrillic text on screen, minus what stays Ukrainian on purpose. */
    private fun collectLeftovers(where: String) {
        val allowed = listOf(ATTRIBUTION, "Ігровий ПК", "Українська", "«${BuildConfig.CODENAME}»")
        val texts = mutableListOf<String>()
        fun walk(n: SemanticsNode) {
            n.config.getOrNull(SemanticsProperties.Text)?.forEach { texts += it.text }
            n.config.getOrNull(SemanticsProperties.ContentDescription)?.let { texts += it }
            n.config.getOrNull(SemanticsProperties.EditableText)?.let { texts += it.text }
            n.children.forEach { walk(it) }
        }
        walk(compose.onRoot(useUnmergedTree = true).fetchSemanticsNode())
        val cyrillic = Regex("[А-Яа-яІіЇїЄєҐґ]")
        for (t in texts.distinct()) {
            val rest = allowed.fold(t) { s, a -> s.replace(a, "") }
            if (cyrillic.containsMatchIn(rest)) leftovers += "$where: $t"
        }
    }

    private fun drawAll(prefix: String, themes: List<AppTheme>, languages: List<String> = listOf("uk"), only: Set<String>? = null) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val settings = AppSettings(context)
        var theme by mutableStateOf(AppTheme.DARK)
        var shot by mutableStateOf(shots.first())
        var version by mutableIntStateOf(0)

        compose.mainClock.autoAdvance = false // the glass, snow and summer backdrops never stop moving
        compose.setContent {
            MicBridgeTheme(theme) {
                key(version) {
                  CompositionLocalProvider(LocalStartAtEnd provides shot.end, LocalUsbSetupPreview provides shot.usb, LocalHelpOpen provides shot.helpOpen) {
                    MainScreen(
                        settings = settings,
                        theme = theme,
                        onThemeChange = { _, _ -> },
                        onStart = {},
                        onStop = {},
                        onBlackScreen = {},
                        onScanQr = {},
                        onCheckUpdates = {},
                        onUpdateAction = {},
                        onPostponeUpdate = {},
                        initialTab = shot.tab,
                        initialSub = shot.sub,
                        initialPendingTheme = if (shot.ask) AppTheme.SUMMER else null,
                        previewFound = if (shot.stranger) listOf(FoundPc("DESKTOP-7K2Q4LM", "192.168.1.23", 47820, "fedcba9876543210", 0L)) else emptyList(),
                    )
                  }
                }
            }
        }

        for (language in languages) {
            Lang.forTest(language)
            val tag = if (language == "uk") "" else "-$language"
            for (t in themes) {
                for (s in shots) {
                    if (only != null && s.name !in only) continue
                    prepare(settings, s)
                    theme = t
                    shot = s
                    version++
                    compose.mainClock.advanceTimeBy(1200)
                    compose.onRoot().captureRoboImage("build/shots/$prefix$tag-${t.id}-${s.name}.png")
                    if (language != "uk") collectLeftovers("$language ${s.name}")
                }
            }
        }
    }

    private fun prepare(settings: AppSettings, s: Shot) {
        settings.mode = if (s.usb != null) ConnectionMode.USB else ConnectionMode.WIFI
        if (s.paired) {
            val pc = PairedPc("0123456789abcdef", "Ігровий ПК", "ABCDEFGHJKLMNPQR", listOf("192.168.0.10"))
            settings.savePaired(pc)
            settings.selectedPcId = pc.id
        } else {
            settings.pairedPcs.forEach { settings.forgetPaired(it.id) }
        }
        AppState.bumpPairing()
        AppState.updateLink {
            if (s.live) LinkState(streaming = true, status = LinkStatus.CONNECTED, pcName = "Ігровий ПК", target = "192.168.0.10", pingMs = 7, inCall = s.call, viaUsb = s.usb != null)
            else if (s.stranger) LinkState(streaming = true, status = LinkStatus.CONNECTING, hint = tr("Шукаю {0} у мережі…", "Ігровий ПК"))
            else LinkState()
        }
        // the stranger shot has the mic hearing you: the level must still stay empty until connected
        AppState.level.value = if (s.live || s.stranger) 0.62f else 0f
    }
}
