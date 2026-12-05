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
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.micbridge.app.ui.MainScreen
import com.micbridge.app.ui.MicBridgeTheme
import com.micbridge.app.ui.Sub
import com.micbridge.app.ui.Tab
import com.micbridge.app.ui.motion
import com.micbridge.app.ui.paletteFor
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
    )

    private val shots = listOf(
        Shot("0-welcome", Tab.MIC, Sub.NONE, paired = false, live = false),
        Shot("1-mic", Tab.MIC, Sub.NONE, paired = true, live = true),
        Shot("2-computers", Tab.COMPUTERS, Sub.NONE, paired = true, live = true),
        Shot("3-settings", Tab.SETTINGS, Sub.NONE, paired = true, live = false),
        Shot("4-themes", Tab.SETTINGS, Sub.THEMES, paired = true, live = false),
        Shot("5-help", Tab.SETTINGS, Sub.HELP, paired = true, live = false),
        Shot("6-ask", Tab.MIC, Sub.NONE, paired = true, live = true, ask = true),
        Shot("7-call", Tab.MIC, Sub.NONE, paired = true, live = true, call = true),
    )

    @Test
    @Config(qualifiers = "w393dp-h852dp-xxhdpi")
    fun phone() = drawAll("phone", AppTheme.entries)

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
            drawAll(
                "lang",
                listOf(AppTheme.DARK),
                languages = listOf("en", "es", "zh"),
                only = setOf("0-welcome", "1-mic", "2-computers", "3-settings", "5-help", "6-ask"),
            )
        } finally {
            Lang.forTest("uk")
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
                    )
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
                }
            }
        }
    }

    private fun prepare(settings: AppSettings, s: Shot) {
        if (s.paired) {
            val pc = PairedPc("0123456789abcdef", "Ігровий ПК", "ABCDEFGHJKLMNPQR", listOf("192.168.0.10"))
            settings.savePaired(pc)
            settings.selectedPcId = pc.id
        } else {
            settings.pairedPcs.forEach { settings.forgetPaired(it.id) }
        }
        AppState.bumpPairing()
        AppState.updateLink {
            if (s.live) LinkState(streaming = true, status = LinkStatus.CONNECTED, pcName = "Ігровий ПК", target = "192.168.0.10", pingMs = 7, inCall = s.call)
            else LinkState()
        }
        AppState.level.value = if (s.live) 0.62f else 0f
    }
}
