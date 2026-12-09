package com.micbridge.app.ui

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.micbridge.app.LinkState
import com.micbridge.app.LinkStatus
import com.micbridge.app.tr
import kotlinx.coroutines.delay

/**
 * What the phone has done so far for the cable: developer mode, USB debugging, a USB cable.
 * Android lets any app read these two switches (Settings.Global) and the charger type.
 */
data class UsbSetupState(val developer: Boolean, val debugging: Boolean, val cable: Boolean)

/** Screenshot tests only: the wizard shows this state instead of the phone's own. */
internal val LocalUsbSetupPreview = staticCompositionLocalOf<UsbSetupState?> { null }

fun readUsbSetup(context: Context): UsbSetupState {
    val cr = context.contentResolver
    fun on(name: String) = runCatching { Settings.Global.getInt(cr, name, 0) == 1 }.getOrDefault(false)
    // the sticky battery broadcast says what powers the phone: USB means a computer (or a USB charger)
    val battery = runCatching { context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) }.getOrNull()
    val cable = battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) == BatteryManager.BATTERY_PLUGGED_USB
    val debugging = on(Settings.Global.ADB_ENABLED)
    return UsbSetupState(developer = debugging || on(Settings.Global.DEVELOPMENT_SETTINGS_ENABLED), debugging = debugging, cable = cable)
}

/** Read again every second: the ticks appear as soon as the person comes back from the system settings. */
@Composable
fun rememberUsbSetup(): UsbSetupState {
    val preview = LocalUsbSetupPreview.current
    val context = LocalContext.current
    var state by remember { mutableStateOf(readUsbSetup(context)) }
    LaunchedEffect(preview) {
        if (preview != null) return@LaunchedEffect
        while (true) {
            state = readUsbSetup(context)
            delay(1000)
        }
    }
    return preview ?: state
}

/** Xiaomi, Redmi and POCO: their own menus, names and a scary warning. */
internal fun isXiaomi() = Build.MANUFACTURER.lowercase() in setOf("xiaomi", "redmi", "poco")

/** Where "Build number" hides on this phone's maker. */
private fun buildNumberHint(): String = when (Build.MANUFACTURER.lowercase()) {
    "samsung" -> tr("Відкрий «Про телефон» → «Відомості про ПЗ» і сім разів натисни «Номер збірки».")
    "xiaomi", "redmi", "poco" -> tr("Відкрий «Про телефон» і сім разів натисни «Версія ОС» (на POCO — «Версія системи», на старіших — «Версія MIUI»).")
    "motorola" -> tr("Відкрий «Про телефон» → «Ідентифікатори пристрою» і сім разів натисни «Номер складання».")
    "oneplus", "oppo", "realme" -> tr("Відкрий «Про пристрій» → «Версія» і сім разів натисни «Номер збірки».")
    else -> tr("Відкрий «Про телефон» і сім разів натисни «Номер збірки».")
}

private fun open(context: Context, action: String) {
    runCatching { context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .recoverCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

private enum class Step { DONE, NOW, LATER }

/** The three things the cable needs, with a tick for each one already done. */
@Composable
fun UsbWizard(link: LinkState, setup: UsbSetupState) {
    val p = Palette.Current
    val context = LocalContext.current
    val working = link.viaUsb && link.status == LinkStatus.CONNECTED

    val first = if (setup.developer) Step.DONE else Step.NOW
    val second = when {
        setup.debugging -> Step.DONE
        first == Step.DONE -> Step.NOW
        else -> Step.LATER
    }
    val third = when {
        working -> Step.DONE
        second == Step.DONE -> Step.NOW
        else -> Step.LATER
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        WizardStep(1, if (first == Step.DONE) tr("Режим розробника увімкнено") else tr("Увімкни режим розробника"), first) {
            Hint(buildNumberHint())
            Hint(tr("Телефон може попросити PIN-код — це нормально. Потім повернись сюди: галочка з'явиться сама."))
            Spacer(Modifier.height(4.dp))
            PrimaryButton(tr("Відкрити «Про телефон»"), onClick = { open(context, Settings.ACTION_DEVICE_INFO_SETTINGS) }, modifier = Modifier.fillMaxWidth())
        }
        WizardStep(2, if (second == Step.DONE) tr("Налагодження по USB увімкнено") else tr("Увімкни налагодження по USB"), second) {
            Hint(tr("Знайди перемикач «Налагодження USB» (або «Налагодження по USB»), ввімкни його й повернись сюди."))
            if (isXiaomi()) Hint(tr("Xiaomi покаже «Загроза» — це звичайне попередження про режим розробника. Постав галочку й натисни OK: MicBridge користується налагодженням лише для звуку по кабелю."))
            Spacer(Modifier.height(4.dp))
            PrimaryButton(
                tr("Відкрити меню розробника"),
                onClick = { open(context, Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        WizardStep(3, if (third == Step.DONE) tr("Кабель працює") else tr("Підключи кабель і дозволь"), third) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Usb, contentDescription = null, tint = if (setup.cable) p.live else p.textMuted, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    if (setup.cable) tr("Кабель під'єднано") else tr("Під'єднай телефон кабелем до комп'ютера."),
                    color = if (setup.cable) p.live else p.textSecondary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                )
            }
            Hint(tr("MicBridge на ПК сам завантажить ADB, якщо його ще немає — це кілька секунд."))
            Hint(tr("Коли телефон спитає про налагодження, постав «Завжди дозволяти з цього комп'ютера» і натисни «Дозволити»."))
            Hint(tr("Потім натисни мікрофон."))
        }

        // honest about what the switch means, so it doesn't feel like a hack
        Row(
            Modifier.fillMaxWidth().clip(themeShape())
                .background(if (p.surfaceHigh.alpha < 1f) Color(0x1FFFFFFF) else p.surfaceHigh)
                .padding(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(Icons.Rounded.Shield, contentDescription = null, tint = p.textSecondary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Text(
                tr("Це безпечно: доступ отримає лише комп'ютер, якому ти сам натиснеш «Дозволити». На чужих ПК і зарядках у публічних місцях не дозволяй. Вимкнути можна будь-коли тим самим перемикачем."),
                color = p.textSecondary, fontSize = 13.sp, lineHeight = 18.sp,
            )
        }
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, color = Palette.Current.textSecondary, fontSize = 13.sp, lineHeight = 18.sp)
}

@Composable
private fun WizardStep(number: Int, title: String, step: Step, content: @Composable ColumnScope.() -> Unit) {
    val p = Palette.Current
    val shape = if (p.radius == 0.dp) RectangleShape else CircleShape
    Row(verticalAlignment = Alignment.Top) {
        Box(
            Modifier.size(28.dp).clip(shape).background(
                when (step) {
                    Step.DONE -> p.live
                    Step.NOW -> p.accent
                    Step.LATER -> if (p.surfaceHigh.alpha < 1f) Color(0x33FFFFFF) else p.surfaceHigh
                },
            ),
            contentAlignment = Alignment.Center,
        ) {
            if (step == Step.DONE) {
                Icon(Icons.Rounded.Check, contentDescription = tr("Готово"), tint = Color.White, modifier = Modifier.size(18.dp))
            } else {
                Text(
                    "$number",
                    color = if (step == Step.NOW) p.onAccent else p.textMuted,
                    fontSize = 14.sp, fontWeight = FontWeight.Bold,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.padding(top = 3.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                title,
                color = when (step) {
                    Step.DONE -> p.textSecondary
                    Step.NOW -> p.textPrimary
                    Step.LATER -> p.textMuted
                },
                fontSize = 15.sp, fontWeight = FontWeight.SemiBold, lineHeight = 21.sp,
            )
            if (step == Step.NOW) content()
        }
    }
}
