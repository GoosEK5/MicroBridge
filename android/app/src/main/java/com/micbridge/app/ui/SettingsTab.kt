package com.micbridge.app.ui

import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.annotation.DrawableRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Palette as PaletteIcon
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.micbridge.app.AppSettings
import com.micbridge.app.AppState
import com.micbridge.app.AppTheme
import com.micbridge.app.MicSource
import com.micbridge.app.MicTileService
import com.micbridge.app.R
import com.micbridge.app.Updates
import com.micbridge.app.Lang
import com.micbridge.app.tr
import com.micbridge.app.ATTRIBUTION

@Composable
fun SettingsTab(
    settings: AppSettings,
    theme: AppTheme,
    onOpen: (Sub) -> Unit,
    onCheckUpdates: () -> Unit,
    onUpdateAction: () -> Unit,
    onPostponeUpdate: () -> Unit,
) {
    val p = Palette.Current
    val update by AppState.update.collectAsState()
    var noiseSuppression by remember { mutableStateOf(settings.noiseSuppression) }
    var autoGain by remember { mutableStateOf(settings.autoGain) }
    var autoBlack by remember { mutableStateOf(settings.autoBlackScreen) }
    var warnPcLost by remember { mutableStateOf(settings.warnWhenPcLost) }
    var resumeAfterCall by remember { mutableStateOf(settings.resumeAfterCall) }
    var askUninstall by remember { mutableStateOf(false) }
    var tileMessage by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    if (askUninstall) UninstallDialog(onDismiss = { askUninstall = false })

    ScreenColumn {
        Heading(tr("Налаштування"))
        UpdateCard(update, onUpdateAction, onPostponeUpdate)

        Group(tr("Звук")) {
            ListRow(tr("Режим мікрофона"), Icons.Rounded.Mic, onClick = { onOpen(Sub.MIC_MODE) }) { Value(settings.micSource.title) }
            RowDivider()
            ListRow(
                tr("Шумозаглушення телефона"),
                Icons.Rounded.GraphicEq,
                subtitle = tr("Поки шум прибирає ПК (MicBridge 4.0 і новіший), телефонне відпочиває: так голос чистіший"),
            ) {
                ThemedToggle(noiseSuppression) {
                    noiseSuppression = it
                    settings.noiseSuppression = it
                    AppState.bumpAudioConfig()
                }
            }
            RowDivider()
            ListRow(tr("Автопідсилення"), Icons.Rounded.Tune) {
                ThemedToggle(autoGain) {
                    autoGain = it
                    settings.autoGain = it
                    AppState.bumpAudioConfig()
                }
            }
        }
        Group(tr("Екран")) {
            ListRow(tr("Чорний екран сам через 5 с"), Icons.Rounded.DarkMode, subtitle = tr("Економить батарею; за 10 хвилин телефон сам вимкне екран, а звук іде далі. Двічі торкнись, щоб вийти")) {
                ThemedToggle(autoBlack) {
                    autoBlack = it
                    settings.autoBlackScreen = it
                }
            }
        }
        Group(tr("Зв'язок")) {
            ListRow(
                tr("Вібрувати, якщо ПК зник"),
                Icons.Rounded.Vibration,
                subtitle = tr("Двічі — зв'язок обірвався, раз — знову є. Під час дзвінків мікрофон сам стає на паузу"),
            ) {
                ThemedToggle(warnPcLost) {
                    warnPcLost = it
                    settings.warnWhenPcLost = it
                }
            }
            RowDivider()
            ListRow(
                tr("Після дзвінка вмикати звук сам"),
                Icons.Rounded.Call,
                subtitle = tr("Вимкни, щоб після дзвінка мікрофон чекав, доки ти його увімкнеш"),
            ) {
                ThemedToggle(resumeAfterCall) {
                    resumeAfterCall = it
                    settings.resumeAfterCall = it
                }
            }
        }
        Group(tr("Вигляд")) {
            ListRow(tr("Тема"), Icons.Rounded.PaletteIcon, onClick = { onOpen(Sub.THEMES) }) { Value(theme.title) }
            RowDivider()
            ListRow(tr("Мова"), Icons.Rounded.Language, onClick = { onOpen(Sub.LANGUAGE) }) { Value(Lang.nameOf(Lang.chosen(LocalContext.current))) }
        }
        Group(tr("Програма")) {
            ListRow(
                tr("Плитка в шторці"),
                Icons.Rounded.Widgets,
                onClick = { tileMessage = addQuickTile(context) { tileMessage = it } },
                subtitle = tileMessage ?: tr("Вмикай мікрофон зі шторки, не відкриваючи застосунок"),
            ) { Value(tr("Додати")) }
            RowDivider()
            ListRow(tr("Оновлення"), Icons.Rounded.SystemUpdate, onClick = onCheckUpdates) { Value(tr("Перевірити")) }
            RowDivider()
            ListRow(tr("Допомога й питання"), Icons.AutoMirrored.Rounded.HelpOutline, onClick = { onOpen(Sub.HELP) }) { Value("") }
            RowDivider()
            ListRow(tr("Видалити MicBridge"), Icons.Rounded.DeleteOutline, onClick = { askUninstall = true }, titleColor = p.danger)
        }
        Text(
            tr("Підсилення, шумовий поріг і фільтр гулу — у програмі на ПК."),
            color = p.textSecondary, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(horizontal = 4.dp),
        )
        Text(
            "MicBridge ${Updates.current}\n$ATTRIBUTION",
            color = p.textMuted, fontSize = 12.sp, lineHeight = 18.sp, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        // GPL-3.0: who holds the copyright, that it's free and without warranty; a tap opens the licence
        Text(
            tr("© 2026 GoosEK5 · вільна програма за GNU GPL 3.0, без жодних гарантій"),
            color = p.textMuted, fontSize = 12.sp, lineHeight = 18.sp, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
                .clickable(onClickLabel = tr("Текст ліцензії")) {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(LICENCE_URL)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }
                .padding(bottom = 8.dp),
        )
        PeekingArthur(
            "settings", AppTheme.LIGHT, width = 54.dp, angle = 160f, clip = false,
            modifier = Modifier.fillMaxWidth().height(40.dp),
        ) { s -> Offset(s.width - 44.dp.toPx(), 52.dp.toPx()) }
    }
}

private const val LICENCE_URL = "https://github.com/GoosEK5/MicroBridge/blob/main/LICENSE"

@Composable
private fun Group(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionLabel(title, Modifier.padding(start = 4.dp, top = 4.dp))
        Card(padding = 0.dp) {
            Column(Modifier.padding(vertical = 4.dp)) { content() }
        }
    }
}

@Composable
private fun Value(text: String, arrow: Boolean = true) {
    val p = Palette.Current
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (text.isNotEmpty()) Text(text, color = p.textSecondary, fontSize = 14.sp)
        if (arrow) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = p.textSecondary, modifier = Modifier.size(20.dp))
    }
}

/** Title row of a sub-screen with a way back. */
@Composable
fun SubHeader(title: String, onBack: () -> Unit) {
    Row(
        Modifier
            .heightIn(min = 44.dp)
            .clickable(role = Role.Button, onClick = onBack)
            .padding(end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = tr("Назад"), tint = linkColor(), modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(6.dp))
        Text(tr("Налаштування"), color = linkColor(), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
    Heading(title)
}

// ------------------------------------------------------------------ quick settings tile

/**
 * Android 13+ asks "Add the MicBridge tile?" right away; older versions need it added by hand.
 * Returns the text to show at once; [onResult] may update it after the user answers.
 */
private fun addQuickTile(context: Context, onResult: (String) -> Unit): String {
    val how = tr("Потягни шторку вниз двічі, натисни олівець і перетягни «MicBridge» до плиток.")
    if (Build.VERSION.SDK_INT < 33) return how
    return try {
        val bar = context.getSystemService(StatusBarManager::class.java)
        bar.requestAddTileService(
            ComponentName(context, MicTileService::class.java),
            "MicBridge",
            Icon.createWithResource(context, R.drawable.ic_tile_mic),
            context.mainExecutor,
        ) { result ->
            onResult(
                when (result) {
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> tr("Готово: плитка «MicBridge» уже в шторці")
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> tr("Плитка вже є в шторці")
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED -> tr("Не додано. {0}", how)
                    else -> how
                },
            )
        }
        tr("Підтверди на екрані, що з'явиться")
    } catch (e: Exception) {
        how
    }
}

// ------------------------------------------------------------------ uninstall

/**
 * Removing the app: Android asks to confirm and deletes everything MicBridge keeps (settings,
 * pairing keys, downloaded updates). USB debugging is a phone setting, so we only point to it.
 */
@Composable
private fun UninstallDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val usbDebugging = remember {
        try {
            Settings.Global.getInt(context.contentResolver, Settings.Global.ADB_ENABLED, 0) == 1
        } catch (e: Exception) {
            false
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Видалити MicBridge?")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    tr("Телефон попросить підтвердити. Разом з програмою зникнуть налаштування, сполучені комп'ютери й завантажені оновлення."),
                    color = Palette.TextSecondary, fontSize = 14.sp, lineHeight = 20.sp,
                )
                Text(
                    tr("На ПК MicBridge видаляється окремо: Програма → Видалити MicBridge."),
                    color = Palette.TextSecondary, fontSize = 14.sp, lineHeight = 20.sp,
                )
                if (usbDebugging) {
                    Text(
                        tr("«Налагодження по USB» зараз увімкнене. Якщо вмикав його лише для MicBridge — краще вимкни."),
                        color = Palette.TextSecondary, fontSize = 14.sp, lineHeight = 20.sp,
                    )
                    TextButton(onClick = { openDeveloperSettings(context) }) { Text(tr("Відкрити «Для розробників»")) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                uninstallSelf(context)
            }) { Text(tr("Видалити"), color = Palette.Current.danger) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Скасувати")) } },
    )
}

private fun uninstallSelf(context: Context) {
    val pkg = Uri.fromParts("package", context.packageName, null)
    try {
        context.startActivity(Intent(Intent.ACTION_DELETE, pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Exception) {
        // no uninstall screen on this phone: the app page has the button
        try {
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
        }
    }
}

private fun openDeveloperSettings(context: Context) {
    try {
        context.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Exception) {
        try {
            context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
        }
    }
}

// ------------------------------------------------------------------ themes

@Composable
fun ThemesScreen(
    current: AppTheme,
    animationsOff: Boolean,
    onAnimationsOff: (Boolean) -> Unit,
    onBack: () -> Unit,
    onPick: (AppTheme) -> Unit,
) {
    ScreenColumn {
        SubHeader(tr("Тема"), onBack)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val columns = if (maxWidth >= 520.dp) 4 else if (maxWidth >= 330.dp) 3 else 2
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                AppTheme.entries.chunked(columns).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { t -> ThemeCard(t, t == current, Modifier.weight(1f)) { onPick(t) } }
                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
        Card(padding = 0.dp) {
            ListRow(
                tr("Вимкнути анімації"),
                Icons.Rounded.Animation,
                subtitle = tr("Переходи, сніг і вогонь у каміні завмирають — так само, як коли анімації вимкнено в самому телефоні."),
            ) {
                ThemedToggle(animationsOff, onAnimationsOff)
            }
        }
    }
}

@Composable
private fun ThemeCard(theme: AppTheme, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val p = Palette.Current
    val t = paletteFor(theme)
    val shape = if (p.radius == 0.dp) RectangleShape else RoundedCornerShape(p.radius.coerceAtMost(16.dp))
    val previewBg = when (t.look) {
        Look.GLASS -> Brush.linearGradient(listOf(Color(0xFF2B5CFF), Color(0xFF8E44EC), Color(0xFFFF6A3D)))
        Look.STEAM -> Brush.verticalGradient(listOf(Color(0xFF2A475E), Color(0xFF1B2838)))
        Look.AERO -> Brush.verticalGradient(listOf(Color(0xFFB2CDE8), Color(0xFFFFFFFF)))
        Look.HUD -> Brush.radialGradient(listOf(Color(0xFF2B1B05), Color.Black), center = Offset(0f, 0f), radius = 300f)
        Look.LAUNCHER -> Brush.verticalGradient(listOf(Color(0xFF5E9BE6), Color(0xFF5DA130), Color(0xFF6B4A2E)))
        else -> Brush.linearGradient(listOf(t.bg, t.bg))
    }
    Column(
        modifier
            .clip(shape)
            .background(if (p.surface.alpha < 1f) Color(0x33000000) else p.surface)
            .border(2.dp, if (selected) linkColor() else p.outline, shape)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(8.dp),
    ) {
        Box(Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(6.dp)).background(previewBg).padding(8.dp)) {
            Box(Modifier.width(36.dp).height(5.dp).background(t.textPrimary.copy(alpha = 0.85f)).align(Alignment.TopStart))
            Row(Modifier.align(Alignment.BottomStart).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(18.dp).clip(if (t.radius == 0.dp) RectangleShape else CircleShape).background(t.accent))
                Spacer(Modifier.width(6.dp))
                Box(Modifier.weight(1f).height(5.dp).background(t.live))
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(theme.title, color = p.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Text(theme.tag, color = p.textSecondary, fontSize = 11.sp, maxLines = 1)
    }
}

// ------------------------------------------------------------------ microphone mode

@Composable
fun MicModeScreen(settings: AppSettings, onBack: () -> Unit) {
    val p = Palette.Current
    var micSource by remember { mutableStateOf(settings.micSource) }
    ScreenColumn {
        SubHeader(tr("Режим мікрофона"), onBack)
        Card(padding = 0.dp) {
            Column(Modifier.padding(vertical = 4.dp)) {
                MicSource.entries.forEachIndexed { i, source ->
                    if (i > 0) RowDivider()
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable(role = Role.RadioButton) {
                                micSource = source
                                settings.micSource = source
                                AppState.bumpAudioConfig()
                            }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = source == micSource,
                            onClick = null,
                            colors = RadioButtonDefaults.colors(selectedColor = linkColor(), unselectedColor = p.textSecondary),
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(source.title, color = p.textPrimary, fontWeight = FontWeight.Medium)
                            Text(source.subtitle, color = p.textSecondary, fontSize = 13.sp, lineHeight = 18.sp)
                        }
                    }
                }
            }
        }
        Text(
            tr("Якщо голос тихий, спробуй «Голос». Якщо звучить як у робота — «Стандартний» і вимкни шумозаглушення тут: на ПК воно краще."),
            color = p.textSecondary, fontSize = 13.sp, lineHeight = 19.sp, modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
}

// ------------------------------------------------------------------ language

/** The languages, each in its own name; "as in the system" first. */
@Composable
fun LanguageScreen(chosen: String, onPick: (String) -> Unit, onBack: () -> Unit) {
    val p = Palette.Current
    ScreenColumn {
        SubHeader(tr("Мова"), onBack)
        Card(padding = 0.dp) {
            Column(Modifier.padding(vertical = 4.dp)) {
                (listOf(Lang.SYSTEM) + Lang.all.map { it.first }).forEachIndexed { i, choice ->
                    if (i > 0) RowDivider()
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable(role = Role.RadioButton) { onPick(choice) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = choice == chosen,
                            onClick = null,
                            colors = RadioButtonDefaults.colors(selectedColor = linkColor(), unselectedColor = p.textSecondary),
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(Lang.nameOf(choice), color = p.textPrimary, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
        Text(
            tr("Переклад зроблено з української. Якщо щось звучить дивно, напиши про це на GitHub — виправимо."),
            color = p.textSecondary, fontSize = 13.sp, lineHeight = 19.sp, modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
}

// ------------------------------------------------------------------ help

/** One step of a help answer; [picture] shows it on a real phone (screenshots by GoosEK5, Motorola). */
class FaqStep(
    val text: String,
    @DrawableRes val picture: Int? = null,
    /** The same screen on Xiaomi, Redmi and POCO (screenshots from a POCO). */
    @DrawableRes val xiaomiPicture: Int? = null,
    /** Shown only on Xiaomi, Redmi and POCO. */
    val onlyXiaomi: Boolean = false,
)

/** A help question: an optional line before the steps, the steps, an optional small note after them. */
class FaqEntry(val question: String, val steps: List<FaqStep>, val intro: String? = null, val note: String? = null)

/** Short answers; the Windows app shows the same ones (without the pictures). */
val Faq: List<FaqEntry> get() = listOf(
    FaqEntry(
        tr("Як під'єднати телефон уперше"),
        listOf(
            FaqStep(tr("Відкрий MicBridge на ПК — на головній буде QR-код.")),
            FaqStep(tr("На телефоні натисни «Сканувати QR-код» і наведи камеру.")),
            FaqStep(tr("Готово: далі телефон знаходить ПК сам.")),
        ),
    ),
    FaqEntry(
        tr("Мене не чути в Discord, Zoom чи Telegram"),
        listOf(
            FaqStep(tr("У програмі, де тебе не чути, відкрий налаштування голосу.")),
            FaqStep(tr("Вибери мікрофон «CABLE Output (VB-Audio Virtual Cable)».")),
            FaqStep(tr("Або натисни в MicBridge на ПК «Зробити мікрофоном за замовчуванням».")),
        ),
    ),
    FaqEntry(
        tr("Голос тихий або звучить як у робота"),
        listOf(
            FaqStep(tr("У MicBridge на ПК → Звук натисни «Скинути налаштування звуку».")),
            FaqStep(tr("У Discord вимкни його власне шумозаглушення — MicBridge уже прибирає шум.")),
            FaqStep(tr("Говори в навушниках, щоб телефон не чув динаміків.")),
            FaqStep(tr("Голос «здалеку» чи «під водою»: на ПК у «Звук» увімкни «Голос ближче» і зменш «Силу» шумозаглушення. Говори в нижній край телефона з 20–30 см.")),
        ),
    ),
    FaqEntry(
        tr("Як під'єднати по USB-кабелю"),
        listOf(
            FaqStep(
                tr("Увімкни режим розробника: у «Про телефон» сім разів натисни «Номер збірки». На Motorola це «Ідентифікатори пристрою» → «Номер складання», на Xiaomi і POCO — «Версія ОС» («Версія системи»)."),
                R.drawable.help_usb_build, R.drawable.help_poco_build,
            ),
            FaqStep(tr("У «Параметрах розробника» увімкни «Налагодження USB»."), R.drawable.help_usb_debugging, R.drawable.help_poco_debugging),
            FaqStep(
                tr("Xiaomi покаже «Загроза» — це звичайне попередження про режим розробника. Постав галочку й натисни OK: MicBridge користується налагодженням лише для звуку по кабелю."),
                xiaomiPicture = R.drawable.help_poco_warning, onlyXiaomi = true,
            ),
            FaqStep(tr("Під'єднай кабель. MicBridge на ПК сам завантажить ADB, якщо його ще немає.")),
            FaqStep(tr("Постав «Завжди дозволяти з цього комп'ютера» і натисни «Дозволити»."), R.drawable.help_usb_allow),
            FaqStep(tr("У шторці з'явиться сповіщення про налагодження USB. Тепер натисни мікрофон."), R.drawable.help_usb_connected, R.drawable.help_poco_connected),
        ),
        intro = tr("Найпростіше — майстер: «Комп'ютери» → «USB-кабель». Він проведе тими самими кроками й сам відкриє потрібні екрани."),
        note = tr("Знімки з Motorola і POCO. На інших телефонах екрани трохи інші, але назви ті самі або схожі."),
    ),
    FaqEntry(
        tr("Велика затримка"),
        listOf(
            FaqStep(tr("По кабелю затримка найменша.")),
            FaqStep(tr("У Wi‑Fi стань ближче до роутера або під'єднай ПК до роутера кабелем.")),
        ),
    ),
    FaqEntry(
        tr("Телефон не бачить комп'ютер у Wi‑Fi"),
        listOf(
            FaqStep(tr("Телефон і ПК мають бути в одній мережі (не гостьовій).")),
            FaqStep(tr("У MicBridge на ПК → Під'єднання перевір, що брандмауер пропускає програму.")),
            FaqStep(tr("Або введи адресу ПК вручну у «Комп'ютерах».")),
        ),
    ),
    FaqEntry(
        tr("Немає спільного Wi‑Fi"),
        listOf(
            FaqStep(tr("Найпростіше — кабель: по USB мережа не потрібна зовсім (див. «Як під'єднати по USB-кабелю»).")),
            FaqStep(tr("ПК під'єднаний до роутера кабелем, а телефон у Wi‑Fi того самого роутера — це одна мережа, усе працює. Гостьова Wi‑Fi не підходить: вона відгороджує пристрої один від одного.")),
            FaqStep(tr("Роздача Wi‑Fi з телефона теж спрацює, але тоді весь інтернет ПК (Discord, Steam, ігри) піде через мобільний. Краще кабель.")),
        ),
    ),
    FaqEntry(
        tr("Як увімкнути мікрофон, не відкриваючи застосунок"),
        listOf(
            FaqStep(tr("У Налаштуваннях натисни «Плитка в шторці» → «Додати» (або додай плитку «MicBridge» у шторку вручну).")),
            FaqStep(tr("Потягни шторку й натисни «MicBridge» — мікрофон увімкнеться для останнього ПК."), R.drawable.help_tile),
            FaqStep(tr("Ще один дотик вимикає; довге натискання відкриває застосунок.")),
        ),
        note = tr("Знімки з Motorola. На інших телефонах екрани трохи інші, але назви ті самі або схожі."),
    ),
    FaqEntry(
        tr("Що буде, якщо мені подзвонять"),
        listOf(
            FaqStep(tr("Поки телефон дзвонить і поки триває розмова (звичайна чи в Telegram), MicBridge ставить мікрофон на паузу: на комп'ютері тиша, мелодію й розмову там не чути.")),
            FaqStep(tr("Комп'ютер показує «Дзвінок на телефоні».")),
            FaqStep(tr("Після дзвінка звук повертається сам, нічого натискати не треба.")),
            FaqStep(tr("Якщо телефон не помітив, що розмова скінчилась, натисни «Дзвінок закінчився» у сповіщенні MicBridge.")),
            FaqStep(tr("Хочеш, щоб після дзвінка мікрофон чекав, доки ти його увімкнеш? Вимкни «Після дзвінка вмикати звук сам» у налаштуваннях.")),
        ),
    ),
    FaqEntry(
        tr("Як змінити тему одразу на обох"),
        listOf(
            FaqStep(tr("Під'єднай телефон до ПК і вибери тему на будь-якому з них.")),
            FaqStep(tr("MicBridge запитає «На обох?» — натисни «На обох».")),
            FaqStep(tr("Галочка «Запам'ятати вибір» прибирає це питання надалі.")),
        ),
    ),
    FaqEntry(
        tr("Як вимкнути анімації"),
        listOf(
            FaqStep(tr("У MicBridge: Налаштування → Тема → внизу «Вимкнути анімації».")),
            FaqStep(tr("Після цього програма не рухається зовсім — ні переходи, ні сніг, ні кольори фону.")),
            FaqStep(tr("На ПК: «Вигляд» → внизу «Вимкнути анімації».")),
            FaqStep(tr("MicBridge слухається й системного вимкнення анімацій — у телефоні та у Windows.")),
        ),
    ),
)

/** Screenshot test: this help question starts open. */
internal val LocalHelpOpen = staticCompositionLocalOf { -1 }

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HelpScreen(onBack: () -> Unit) {
    val p = Palette.Current
    val initial = LocalHelpOpen.current
    var open by remember { mutableIntStateOf(initial) }
    ScreenColumn {
        SubHeader(tr("Допомога"), onBack)
        Text(tr("Короткі відповіді. Натисни питання, щоб розгорнути."), color = p.textSecondary, fontSize = 14.sp)
        Faq.forEachIndexed { i, entry ->
            // an opened answer scrolls into view, pictures and all
            val requester = remember { BringIntoViewRequester() }
            LaunchedEffect(open == i) {
                if (open == i) {
                    withFrameNanos { } // once the answer is laid out
                    requester.bringIntoView()
                }
            }
            Card(Modifier.bringIntoViewRequester(requester), padding = 0.dp) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clickable(role = Role.Button) { open = if (open == i) -1 else i }
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(entry.question, color = p.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Icon(if (open == i) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = null, tint = p.textSecondary)
                }
                if (open == i) {
                    Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        entry.intro?.let { Text(it, color = p.textSecondary, fontSize = 14.sp, lineHeight = 20.sp) }
                        // this phone's own screens where we have them (Xiaomi family: a POCO's)
                        val xiaomi = isXiaomi()
                        val steps = entry.steps.filter { !it.onlyXiaomi || xiaomi }
                        Steps(steps.map { it.text to null }, pictures = steps.map { if (xiaomi) it.xiaomiPicture ?: it.picture else it.picture })
                        entry.note?.let { Text(it, color = p.textMuted, fontSize = 12.sp, lineHeight = 17.sp) }
                        if (i == Faq.lastIndex) {
                            PeekingArthur(
                                "help", AppTheme.INDIGO, width = 44.dp, angle = 90f, clip = false,
                                modifier = Modifier.fillMaxWidth().height(44.dp),
                            ) { s -> Offset(s.width + 3.dp.toPx(), s.height / 2) }
                        }
                    }
                }
            }
        }
    }
}
