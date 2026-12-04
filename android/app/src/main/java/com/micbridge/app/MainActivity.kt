package com.micbridge.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.micbridge.app.ui.MainScreen
import com.micbridge.app.ui.MicBridgeTheme

class MainActivity : ComponentActivity() {
    private lateinit var settings: AppSettings

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            when {
                hasPermission(Manifest.permission.RECORD_AUDIO) -> StreamService.start(this)
                !shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO) -> {
                    // "Don't ask again": the system won't show the dialog any more, so open the app's settings.
                    Toast.makeText(this, "Дозволь доступ до мікрофона в налаштуваннях застосунку", Toast.LENGTH_LONG).show()
                    startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)),
                    )
                }
                else -> Toast.makeText(this, "Без доступу до мікрофона трансляція неможлива", Toast.LENGTH_LONG).show()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        settings = AppSettings(this)
        setContent {
            var theme by remember { mutableStateOf(settings.theme) }
            val light = theme == AppTheme.LIGHT
            DisposableEffect(light) {
                // Dark status bar icons on the light theme, light icons otherwise.
                val transparent = android.graphics.Color.TRANSPARENT
                val style = if (light) SystemBarStyle.light(transparent, transparent) else SystemBarStyle.dark(transparent)
                this@MainActivity.enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose {}
            }
            MicBridgeTheme(theme) {
                MainScreen(
                    settings = settings,
                    theme = theme,
                    onThemeChange = {
                        theme = it
                        settings.theme = it
                    },
                    onStart = { startStreaming() },
                    onStop = { StreamService.stop(this@MainActivity) },
                )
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

    private fun hasPermission(permission: String) =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
}
