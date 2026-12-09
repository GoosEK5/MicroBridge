package com.micbridge.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.micbridge.app.net.Discovery
import com.micbridge.app.net.PairingInfo
import com.micbridge.app.ui.BlackScreen
import com.micbridge.app.ui.MainScreen
import com.micbridge.app.ui.MicBridgeTheme
import com.micbridge.app.ui.paletteFor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : ComponentActivity() {
    private lateinit var settings: AppSettings

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            when {
                hasPermission(Manifest.permission.RECORD_AUDIO) -> StreamService.start(this)
                !shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO) -> {
                    // "Don't ask again": the system won't show the dialog any more, so open the app's settings.
                    Toast.makeText(this, tr("Дозволь доступ до мікрофона в налаштуваннях застосунку"), Toast.LENGTH_LONG).show()
                    startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)),
                    )
                }
                else -> Toast.makeText(this, tr("Без доступу до мікрофона трансляція неможлива"), Toast.LENGTH_LONG).show()
            }
        }

    private val scanLauncher = registerForActivityResult(ScanContract()) { result ->
        result.contents?.let { onQrScanned(it) }
    }

    /** A language picked in the system settings (Android 13+) arrives here, without restarting the screen. */
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        Lang.refresh(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        settings = AppSettings(this)
        Lang.refresh(this)
        // An update that was already installed (or abandoned) leaves its APK behind; clear it.
        if (AppState.update.value !is UpdateState.Ready) File(cacheDir, "update").deleteRecursively()
        if (settings.lastVersionCode != BuildConfig.VERSION_CODE) {
            if (settings.lastVersionCode in 1 until BuildConfig.VERSION_CODE) AppState.update.value = UpdateState.Updated(settings.updateNotes)
            settings.lastVersionCode = BuildConfig.VERSION_CODE
            settings.updateNotes = ""
        }
        setContent {
            var theme by remember { mutableStateOf(settings.theme) }
            var black by remember { mutableStateOf(false) }
            val link by AppState.link.collectAsState()
            val muted by AppState.muted.collectAsState()
            val visible by AppState.uiVisible.collectAsState()
            val connected = link.status == LinkStatus.CONNECTED

            // Look for an update when the app is opened, at most every 6 hours.
            LaunchedEffect(visible) {
                if (visible && System.currentTimeMillis() - settings.lastUpdateCheck > 6 * 3600_000L) checkUpdates(manual = false)
            }

            // A theme chosen on the PC with "both": change it here too, without asking again.
            val incoming by AppState.incomingPref.collectAsState()
            LaunchedEffect(incoming) {
                val pref = incoming ?: return@LaunchedEffect
                if (pref.key == "lang") Lang.choose(this@MainActivity, pref.value)
                if (pref.key == "theme") {
                    AppTheme.fromId(pref.value)?.let {
                        theme = it
                        settings.theme = it
                    }
                }
            }

            val light = paletteFor(theme).isLight
            DisposableEffect(light) {
                // Dark status bar icons on the light theme, light icons otherwise.
                val transparent = android.graphics.Color.TRANSPARENT
                val style = if (light) SystemBarStyle.light(transparent, transparent) else SystemBarStyle.dark(transparent)
                this@MainActivity.enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose {}
            }

            // Black screen: leave it when streaming stops; turn it on by itself if asked to.
            LaunchedEffect(link.streaming) { if (!link.streaming) black = false }
            LaunchedEffect(connected) {
                if (connected && settings.autoBlackScreen) {
                    delay(5000)
                    if (AppState.link.value.status == LinkStatus.CONNECTED && AppState.uiVisible.value) black = true
                }
            }
            DisposableEffect(black) {
                applyBlackWindow(black)
                onDispose {}
            }
            BackHandler(enabled = black) { black = false }

            MicBridgeTheme(theme) {
                // The black screen is there to save battery, so nothing is drawn underneath it.
                if (black) {
                    BlackOverlay(link, muted) { black = false }
                } else {
                    MainScreen(
                        settings = settings,
                        theme = theme,
                        onThemeChange = { newTheme, sendToPc ->
                            theme = newTheme
                            settings.theme = newTheme
                            if (sendToPc) AppState.sendPref("theme", newTheme.id)
                        },
                        onStart = { startStreaming() },
                        onStop = { StreamService.stop(this@MainActivity) },
                        onBlackScreen = { black = true },
                        onScanQr = { scanQr() },
                        onCheckUpdates = { checkUpdates(manual = true) },
                        onUpdateAction = { onUpdateAction() },
                        onPostponeUpdate = { postponeUpdate() },
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        AppState.uiVisible.value = true
    }

    override fun onStop() {
        AppState.uiVisible.value = false
        super.onStop()
    }

    private fun startStreaming() {
        val needed = mutableListOf<String>()
        if (!hasPermission(Manifest.permission.RECORD_AUDIO)) needed.add(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= 33 && !hasPermission(Manifest.permission.POST_NOTIFICATIONS)) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (needed.isEmpty()) StreamService.start(this) else permissionLauncher.launch(needed.toTypedArray())
    }

    private fun scanQr() {
        val options = ScanOptions().apply {
            setDesiredBarcodeFormats(ScanOptions.QR_CODE)
            setPrompt(tr("Наведи камеру на QR-код у програмі MicBridge на ПК"))
            setBeepEnabled(false)
            setOrientationLocked(false)
        }
        scanLauncher.launch(options)
    }

    private fun onQrScanned(text: String) {
        val info = PairingInfo.parse(text)
        if (info == null) {
            Toast.makeText(this, tr("Це не QR-код MicBridge"), Toast.LENGTH_LONG).show()
            return
        }
        settings.savePaired(PairedPc(info.key.pcIdHex, info.pcName, info.key.code, info.hosts))
        settings.selectedPcId = info.key.pcIdHex
        // Of the PC's addresses, take the one in the phone's own network; the search corrects it later.
        Discovery.pickReachable(info.hosts)?.let { settings.host = it }
        AppState.bumpPairing()
        AppState.bumpConnection()
        Toast.makeText(this, tr("Готово: телефон сполучено з {0}", info.pcName), Toast.LENGTH_LONG).show()
    }

    // ------------------------------------------------------------------ updates

    private fun checkUpdates(manual: Boolean) {
        val now = AppState.update.value
        if (now is UpdateState.Downloading || now is UpdateState.Checking) return
        if (manual) AppState.update.value = UpdateState.Checking
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { Updates.check() } }
            settings.lastUpdateCheck = System.currentTimeMillis()
            result.onSuccess { release ->
                AppState.update.value = when {
                    release == null -> if (manual) UpdateState.UpToDate else UpdateState.None
                    !manual && release.version == settings.postponedUpdate -> UpdateState.None
                    else -> UpdateState.Available(release)
                }
            }.onFailure { e ->
                AppState.update.value =
                    if (manual) UpdateState.Failed(null, tr("Не вдалося перевірити оновлення: {0}", e.message)) else UpdateState.None
            }
        }
    }

    private fun downloadUpdate(release: Updates.Release) {
        AppState.update.value = UpdateState.Downloading(release, 0f)
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    Updates.download(applicationContext, release) { p -> AppState.update.value = UpdateState.Downloading(release, p) }
                }
            }
            result.onSuccess { file ->
                settings.updateNotes = release.notes
                AppState.update.value = UpdateState.Ready(release, file)
                installUpdate(file)
            }.onFailure { e ->
                AppState.update.value = UpdateState.Failed(release, tr("Не вдалося завантажити: {0}", e.message))
            }
        }
    }

    private fun installUpdate(file: File) {
        if (!packageManager.canRequestPackageInstalls()) {
            Toast.makeText(this, tr("Дозволь MicBridge встановлювати оновлення, потім натисни «Встановити» ще раз"), Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
            return
        }
        val uri = FileProvider.getUriForFile(this, "$packageName.files", file)
        startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
        )
    }

    private fun onUpdateAction() {
        when (val s = AppState.update.value) {
            is UpdateState.Available -> downloadUpdate(s.release)
            is UpdateState.Ready -> installUpdate(s.file)
            is UpdateState.Failed -> s.release?.let { downloadUpdate(it) } ?: checkUpdates(manual = true)
            else -> {}
        }
    }

    private fun postponeUpdate() {
        val release = when (val s = AppState.update.value) {
            is UpdateState.Available -> s.release
            is UpdateState.Ready -> s.release
            is UpdateState.Failed -> s.release
            else -> null
        }
        if (release != null) settings.postponedUpdate = release.version
        AppState.update.value = UpdateState.None
    }

    /** The black screen keeps the phone awake for 10 minutes; then the phone may turn the screen off as usual (the sound goes on). */
    private val letScreenSleep = Runnable { window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }

    private fun applyBlackWindow(on: Boolean) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        val attrs = window.attributes
        window.decorView.removeCallbacks(letScreenSleep)
        if (on) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            window.decorView.postDelayed(letScreenSleep, 10 * 60_000L)
            attrs.screenBrightness = 0.01f
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            attrs.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
        window.attributes = attrs
    }

    private fun hasPermission(permission: String) =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
}

/** The black screen with the level read here, so only this small part redraws with the voice. */
@Composable
private fun BlackOverlay(link: LinkState, muted: Boolean, onExit: () -> Unit) {
    val level by AppState.level.collectAsState()
    BlackScreen(link, muted, level, onExit)
}
