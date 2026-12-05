package com.micbridge.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.micbridge.app.AppSettings
import com.micbridge.app.AppState
import com.micbridge.app.ConnectionMode
import com.micbridge.app.LinkStatus
import com.micbridge.app.PairedPc
import com.micbridge.app.net.FoundPc
import kotlinx.coroutines.delay
import com.micbridge.app.tr

@Composable
fun ComputersTab(
    settings: AppSettings,
    paired: List<PairedPc>,
    found: List<FoundPc>,
    mode: ConnectionMode,
    onModeChange: (ConnectionMode) -> Unit,
    onSelect: (PairedPc, String?) -> Unit,
    onPairFound: (FoundPc) -> Unit,
    onScanQr: () -> Unit,
    onEnterCode: () -> Unit,
    onForget: (PairedPc) -> Unit,
    onManualHost: (String) -> Unit,
    onHelp: () -> Unit,
) {
    val link by AppState.link.collectAsState()
    val p = Palette.Current
    val targetId = settings.targetPc()?.id
    var manual by remember { mutableStateOf("") }
    var showManual by remember { mutableStateOf(false) }
    // After a few seconds with nothing found, say what to check instead of spinning forever.
    var searchingLong by remember { mutableStateOf(false) }
    LaunchedEffect(found.isEmpty(), mode) {
        searchingLong = false
        if (found.isEmpty() && mode == ConnectionMode.WIFI) {
            delay(6000)
            searchingLong = true
        }
    }
    val unpaired = found.filter { f -> paired.none { it.id == f.pcId } }

    ScreenColumn {
        Heading(tr("Комп'ютери"))
        SectionLabel(tr("Мої комп'ютери"))
        Card(padding = 0.dp) {
            Column(Modifier.padding(vertical = 6.dp)) {
                for (pc in paired) {
                    val here = found.firstOrNull { it.pcId == pc.id }
                    val selected = pc.id == targetId
                    val (sub, subColor) = when {
                        selected && link.status == LinkStatus.CONNECTED -> tr("Під'єднано · {0}", if (link.viaUsb) "USB" else "Wi‑Fi") to p.live
                        here != null -> tr("У мережі · {0}", here.host) to p.textSecondary
                        else -> tr("Не в мережі зараз") to p.textMuted
                    }
                    PcRow(pc.name, sub, subColor, selected, onClick = { onSelect(pc, here?.host) }) {
                        IconButton(onClick = { onForget(pc) }) {
                            Icon(Icons.Rounded.Close, contentDescription = tr("Забути {0}", pc.name), tint = p.textMuted)
                        }
                    }
                }
                for (f in unpaired) {
                    PcRow(f.name, tr("{0} · не сполучено", f.host), p.textSecondary, false, onClick = { onPairFound(f) }) {
                        TextButton(onClick = { onPairFound(f) }) { Text(tr("Сполучити"), color = linkColor()) }
                    }
                }
                if (paired.isNotEmpty() || unpaired.isNotEmpty()) RowDivider()
                ListRow(tr("Додати комп'ютер"), Icons.Rounded.Add, onClick = onScanQr, subtitle = tr("Сканувати QR-код"))
                ListRow(tr("Ввести код вручну"), Icons.Rounded.Computer, onClick = onEnterCode)
            }
        }
        if (mode == ConnectionMode.WIFI && found.isEmpty()) {
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = p.accent)
                    Spacer(Modifier.width(12.dp))
                    Text(tr("Шукаю комп'ютери з MicBridge у цій мережі…"), color = p.textSecondary, fontSize = 14.sp)
                }
                if (searchingLong) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        tr("Поки не бачу ПК. Перевір, що MicBridge відкрито на комп'ютері, а телефон і ПК в одній мережі Wi‑Fi. Можна й ввести адресу ПК вручну."),
                        color = p.textSecondary, fontSize = 13.sp, lineHeight = 19.sp,
                    )
                }
            }
        }

        SectionLabel(tr("Як під'єднуватися"), Modifier.padding(top = 6.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .clip(themeShape())
                .background(if (p.surfaceHigh.alpha < 1f) Color(0x29FFFFFF) else p.surfaceHigh)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            ModeTab("Wi‑Fi", Icons.Rounded.Wifi, mode == ConnectionMode.WIFI, Modifier.weight(1f)) { onModeChange(ConnectionMode.WIFI) }
            ModeTab(tr("USB-кабель"), Icons.Rounded.Usb, mode == ConnectionMode.USB, Modifier.weight(1f)) { onModeChange(ConnectionMode.USB) }
        }
        Card {
            if (mode == ConnectionMode.WIFI) {
                Text(
                    tr("Телефон і комп'ютер в одній мережі Wi‑Fi. Нічого налаштовувати не треба — телефон сам знайде комп'ютер."),
                    color = p.textSecondary, fontSize = 14.sp, lineHeight = 20.sp,
                )
                if (targetId != null) {
                    TextButton(onClick = { showManual = !showManual }, modifier = Modifier.padding(top = 4.dp)) {
                        Text(if (showManual) tr("Сховати") else tr("Ввести адресу ПК вручну"), color = linkColor())
                    }
                    if (showManual) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = manual,
                                onValueChange = { manual = it.trim() },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                placeholder = { Text("192.168.1.20") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                            )
                            Spacer(Modifier.width(10.dp))
                            PrimaryButton("OK", onClick = {
                                if (manual.isNotBlank()) {
                                    onManualHost(manual)
                                    manual = ""
                                    showManual = false
                                }
                            }, height = 56.dp)
                        }
                    }
                }
            } else {
                Text(tr("Найменша затримка. Один раз потрібне «Налагодження по USB» на телефоні."), color = p.textSecondary, fontSize = 14.sp, lineHeight = 20.sp)
                Spacer(Modifier.height(10.dp))
                val ok = link.viaUsb && link.status == LinkStatus.CONNECTED
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.Warning, contentDescription = null, tint = if (ok) p.live else p.warn, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        when {
                            ok -> tr("Кабель працює")
                            !link.streaming -> tr("Натисни мікрофон, і телефон спробує кабель")
                            else -> link.hint ?: tr("Кабель ще не працює")
                        },
                        color = if (ok) p.live else p.warn, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                    )
                }
                Spacer(Modifier.height(10.dp))
                Steps(
                    listOf(
                        tr("Увімкни «Налагодження по USB»") to tr("Налаштування → Про телефон → 7 разів торкнись «Номер збірки», потім «Для розробників»."),
                        tr("На ПК натисни «Завантажити ADB»") to tr("Розділ «Під'єднання» в MicBridge, лише перший раз."),
                        tr("Під'єднай кабель і дозволь") to tr("Постав «Завжди дозволяти» й натисни «Дозволити»."),
                    ),
                )
                TextButton(onClick = onHelp) { Text(tr("Детальніше в «Допомозі»"), color = linkColor()) }
            }
        }
    }
}

@Composable
fun linkColor(): Color {
    val p = Palette.Current
    return when (p.look) {
        Look.GLASS -> Color.White
        Look.STEAM -> Color(0xFF66C0F4)
        Look.LAUNCHER -> Color(0xFF6CC349)
        Look.AERO -> Color(0xFF0066CC)
        else -> p.accent
    }
}

@Composable
private fun PcRow(
    name: String,
    subtitle: String,
    subtitleColor: Color,
    selected: Boolean,
    onClick: () -> Unit,
    trailing: @Composable () -> Unit,
) {
    val p = Palette.Current
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconTile(Icons.Rounded.Computer, 40.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(name, color = p.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, color = subtitleColor, fontSize = 13.sp)
        }
        if (selected) Icon(Icons.Rounded.CheckCircle, contentDescription = tr("Вибрано"), tint = linkColor(), modifier = Modifier.size(22.dp))
        trailing()
    }
}

@Composable
private fun ModeTab(label: String, icon: ImageVector, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val p = Palette.Current
    val bg by animateColorAsState(
        when {
            !selected -> Color.Transparent
            p.look == Look.GLASS -> Color(0x33FFFFFF)
            p.look == Look.CLASSIC -> p.select
            p.surface.alpha < 1f -> Color(0x40000000)
            else -> p.surface
        },
        label = "modeTab",
    )
    val shape = if (p.radius == 0.dp) RectangleShape else RoundedCornerShape((p.radius - 4.dp).coerceAtLeast(2.dp))
    Row(
        modifier
            .clip(shape)
            .background(bg)
            .clickable(role = Role.Tab, onClick = onClick)
            .heightIn(min = 46.dp)
            .padding(horizontal = 6.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = if (selected) p.textPrimary else p.textSecondary, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, color = if (selected) p.textPrimary else p.textSecondary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1)
    }
}
