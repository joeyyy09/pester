package com.harshith.nag.ui.screens

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.stateDescription
import com.harshith.nag.ui.Bar
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.harshith.nag.data.AppState
import com.harshith.nag.data.Profile
import com.harshith.nag.data.Store
import com.harshith.nag.data.Task
import com.harshith.nag.data.TaskType
import com.harshith.nag.engine.Alerts
import com.harshith.nag.engine.Clock
import com.harshith.nag.engine.Engine
import com.harshith.nag.ui.Card
import com.harshith.nag.ui.Flame
import com.harshith.nag.ui.Nav
import com.harshith.nag.ui.PrimaryButton
import com.harshith.nag.ui.Screen
import com.harshith.nag.ui.SectionLabel
import com.harshith.nag.ui.TopBar
import com.harshith.nag.ui.theme.C
import com.harshith.nag.ui.theme.T
import com.harshith.nag.ui.takeover.Sounder
import java.time.LocalDate

private enum class TimeField { QUIET_START, QUIET_END, SWEEP }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(s: AppState, resumes: Int, nav: Nav) {
    val ctx = LocalContext.current
    val perms = remember(resumes, s.settings.autostartConfirmed, s.settings.popupsConfirmed) {
        permissionRows(ctx, s.settings.autostartConfirmed, s.settings.popupsConfirmed)
    }
    val ok = perms.count { it.granted }
    var editing by remember { mutableStateOf<TimeField?>(null) }
    var pendingImport by remember { mutableStateOf<Uri?>(null) }
    var showLicenses by rememberSaveable { mutableStateOf(false) }
    val set = s.settings
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) pendingImport = uri
    }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val saved = runCatching {
            ctx.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(Store.exportJson().toByteArray()) }
        }
        Toast.makeText(
            ctx,
            if (saved.isSuccess) "Backup saved" else "Couldn't save the backup",
            Toast.LENGTH_SHORT,
        ).show()
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 20.dp, end = 20.dp, top = 4.dp,
            bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 48.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { TopBar("Settings", onBack = { nav.back() }) }

        item {
            Card(onClick = { nav.go(Screen.Permissions) }, color = if (ok == perms.size) C.S1 else C.S2) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        if (ok == perms.size) Icons.Filled.Check else Icons.Filled.Warning, null,
                        tint = C.Ember, modifier = Modifier.size(22.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Permissions health", style = T.body)
                        Text("$ok of ${perms.size} OK" + if (ok < perms.size) " · nags may not take over" else "", style = T.small)
                    }
                    Icon(Icons.Filled.KeyboardArrowRight, null, tint = C.Muted)
                }
            }
        }

        item { SectionLabel("Escalation profiles · set per habit") }
        Profile.entries.forEach { p ->
            item {
                val n = s.tasks.count { !it.archived && it.type != TaskType.ONE_OFF && it.profile == p }
                Card {
                    Row {
                        Text(p.label, style = T.body.copy(fontWeight = FontWeight.SemiBold), modifier = Modifier.weight(1f))
                        Text("$n ${if (n == 1) "habit" else "habits"}", style = T.small)
                    }
                    Text(p.summary, style = T.small)
                }
            }
        }

        item { SectionLabel("Timing") }
        item {
            Card(padding = PaddingValues(0.dp)) {
                val quietOff = set.quietStart == set.quietEnd
                SettingRow("Quiet hours start", if (quietOff) "Off" else Clock.time(set.quietStart)) { editing = TimeField.QUIET_START }
                SettingRow("Quiet hours end", if (quietOff) "Off" else Clock.time(set.quietEnd)) { editing = TimeField.QUIET_END }
                val sweepAt = Engine.sweepMinute(set)
                SettingRow(
                    "Evening sweep",
                    if (sweepAt == set.sweepMinute) Clock.time(set.sweepMinute)
                    else "${Clock.time(set.sweepMinute)} · runs ${Clock.time(sweepAt)} (quiet hours)",
                ) { editing = TimeField.SWEEP }
            }
        }
        if (set.quietStart == set.quietEnd) {
            item {
                Text(
                    "Quiet hours are off. Set different start and end times to turn them on.",
                    style = T.small, modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
        item {
            Text(
                "Reminders 1–2 follow silent mode and Do Not Disturb. Final calls always ring. Nags stay quiet during calls and come back after.",
                style = T.small, modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
        item {
            Stepper("", set.weeklySkips, 0..3, if (set.weeklySkips == 1) "skip per habit per week" else "skips per habit per week") { v ->
                Engine.updateSettings(ctx) { it.copy(weeklySkips = v) }
            }
        }

        item { SectionLabel("Try it") }
        item {
            PrimaryButton("Send a test nag in 10 s") {
                Engine.scheduleTest(ctx, 10)
                Toast.makeText(ctx, testNagMessage(ctx), Toast.LENGTH_LONG).show()
            }
        }
        item { SectionLabel("Your data") }
        item {
            Card(padding = PaddingValues(0.dp)) {
                SettingRow("Export backup", "Save file") {
                    exportLauncher.launch("pester-backup-${LocalDate.now()}.json")
                }
                SettingRow("Share backup", "Send JSON") {
                    val send = Intent(Intent.ACTION_SEND).setType("application/json")
                        .putExtra(Intent.EXTRA_SUBJECT, "Pester backup")
                        .putExtra(Intent.EXTRA_TEXT, Store.exportJson())
                    ctx.startActivity(Intent.createChooser(send, "Save Pester backup"))
                }
                SettingRow("Import backup", "Replace from JSON") {
                    importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
                }
            }
        }
        item {
            Text(
                "Save a file now and then. Import reads that file back.",
                style = T.small, modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
        item {
            Text(
                "Pester runs nothing in the background. Each reminder is a single system alarm, so battery use between nags is effectively zero.",
                style = T.small, modifier = Modifier.padding(top = 8.dp),
            )
        }

        item { SectionLabel("About") }
        item { AboutCard(onLicenses = { showLicenses = true }) }
        item {
            Text(
                "Offline. No accounts. No tracking.",
                style = T.small, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
        }
    }

    if (showLicenses) LicensesDialog(onDismiss = { showLicenses = false })

    editing?.let { field ->
        val initial = when (field) { TimeField.QUIET_START -> set.quietStart; TimeField.QUIET_END -> set.quietEnd; TimeField.SWEEP -> set.sweepMinute }
        val st = rememberTimePickerState(initial / 60, initial % 60, android.text.format.DateFormat.is24HourFormat(ctx))
        AlertDialog(
            onDismissRequest = { editing = null },
            containerColor = C.S2,
            confirmButton = {
                TextButton(onClick = {
                    val m = st.hour * 60 + st.minute
                    Engine.updateSettings(ctx) {
                        when (field) {
                            TimeField.QUIET_START -> it.copy(quietStart = m)
                            TimeField.QUIET_END -> it.copy(quietEnd = m)
                            TimeField.SWEEP -> it.copy(sweepMinute = m)
                        }
                    }
                    if (field != TimeField.SWEEP) {
                        val qs = if (field == TimeField.QUIET_START) m else set.quietStart
                        val qe = if (field == TimeField.QUIET_END) m else set.quietEnd
                        quietOverlapMessage(s.tasks.filter { !it.archived && Clock.inQuiet(it.minuteOfDay, qs, qe) })
                            ?.let { Toast.makeText(ctx, it, Toast.LENGTH_LONG).show() }
                    }
                    editing = null
                }) { Text("OK", color = C.Ember) }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancel", color = C.Muted) } },
            title = {
                Text(
                    when (field) {
                        TimeField.QUIET_START -> "Quiet hours start"
                        TimeField.QUIET_END -> "Quiet hours end"
                        TimeField.SWEEP -> "Evening sweep"
                    },
                    style = T.body.copy(fontWeight = FontWeight.SemiBold),
                )
            },
            text = { TimePicker(state = st, colors = pickerColors()) },
        )
    }

    pendingImport?.let { uri ->
        AlertDialog(
            onDismissRequest = { pendingImport = null },
            containerColor = C.S2,
            title = { Text("Replace all data?", style = T.body) },
            text = { Text("Your habits, history and settings will be replaced by the backup. Export first if you want to keep what's here.", style = T.small) },
            confirmButton = {
                TextButton(onClick = {
                    pendingImport = null
                    val ok = runCatching {
                        val text = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() }
                        Store.importJson(text, Clock.today())
                        Engine.tick(ctx)
                    }
                    Toast.makeText(
                        ctx,
                        if (ok.isSuccess) "Backup restored" else "Couldn't read that file as a Pester backup",
                        Toast.LENGTH_LONG,
                    ).show()
                }) { Text("Replace", color = C.Ember) }
            },
            dismissButton = { TextButton(onClick = { pendingImport = null }) { Text("Cancel", color = C.Muted) } },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SettingRow(label: String, value: String, onLongClick: (() -> Unit)? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .combinedClickable(onLongClick = onLongClick, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = T.body, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        Text(value, style = T.body.copy(color = C.Ember))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun pickerColors() = TimePickerDefaults.colors(
    clockDialColor = C.S1, selectorColor = C.Ember, timeSelectorSelectedContainerColor = C.Ember,
    timeSelectorSelectedContentColor = C.Bg, timeSelectorUnselectedContainerColor = C.S1,
    timeSelectorUnselectedContentColor = C.Text, periodSelectorSelectedContainerColor = C.Ember,
    periodSelectorSelectedContentColor = C.Bg, periodSelectorUnselectedContentColor = C.Muted,
    clockDialSelectedContentColor = C.Bg, clockDialUnselectedContentColor = C.Text,
    periodSelectorBorderColor = C.Line2,
)

/** "2 habits now fall inside quiet hours: Read, Walk +1 more", or null when nothing overlaps. */
private fun quietOverlapMessage(hit: List<Task>): String? {
    val n = hit.size
    if (n == 0) return null
    val noun = when {
        hit.all { it.type == TaskType.HABIT } -> if (n == 1) "habit" else "habits"
        hit.all { it.type == TaskType.ONE_OFF } -> if (n == 1) "reminder" else "reminders"
        else -> "tasks"
    }
    val names = hit.take(2).joinToString(", ") { it.title } + if (n > 2) " +${n - 2} more" else ""
    return "$n $noun now ${if (n == 1) "falls" else "fall"} inside quiet hours: $names"
}

private fun testNagMessage(ctx: Context): String {
    // With "Display over other apps" the takeover opens over whatever is on screen. Without it,
    // Android only shows a full-screen takeover on the lock screen (in use, it's just a banner).
    val base = if (android.provider.Settings.canDrawOverlays(ctx)) {
        "Test nag in 10 seconds — it takes over whatever is on screen, so stay here or lock your phone"
    } else {
        "Lock your phone — the test nag arrives in 10 seconds. Without \"Display over other apps\", it can only take over the lock screen"
    }
    return if (Sounder.isSilenced(ctx)) "$base. Your phone is silenced, so it will be silent too." else base
}

// ---------------- about ----------------

private const val REPO_URL = "https://github.com/joeyyy09/pester"

private fun openUrl(ctx: Context, url: String) {
    runCatching {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.onFailure { Toast.makeText(ctx, "No browser found", Toast.LENGTH_SHORT).show() }
}

private fun versionText(ctx: Context): String = runCatching {
    val info = if (Build.VERSION.SDK_INT >= 33) {
        ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.PackageInfoFlags.of(0))
    } else {
        @Suppress("DEPRECATION") ctx.packageManager.getPackageInfo(ctx.packageName, 0)
    }
    "${info.versionName} (${info.longVersionCode})"
}.getOrDefault("—")

@Composable
private fun AboutCard(onLicenses: () -> Unit) {
    val ctx = LocalContext.current
    val version = remember { versionText(ctx) }
    Card(padding = PaddingValues(0.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Flame(22.dp)
            Spacer(Modifier.width(12.dp))
            Column {
                Text("Pester", style = T.h2)
                Text("Reminders that don't let you forget.", style = T.small)
            }
        }
        SettingRow(
            "Version", version,
            onLongClick = {
                ctx.getSystemService(ClipboardManager::class.java)
                    ?.setPrimaryClip(ClipData.newPlainText("Pester version", version))
                Toast.makeText(ctx, "Version copied", Toast.LENGTH_SHORT).show()
            },
        ) { }
        SettingRow("Source code", "github.com/joeyyy09/pester") { openUrl(ctx, REPO_URL) }
        SettingRow("Report a problem", "Opens GitHub issues") { openUrl(ctx, "$REPO_URL/issues") }
        SettingRow("Open-source licenses", "Inter, Space Grotesk · OFL", onClick = onLicenses)
    }
}

@Composable
private fun LicensesDialog(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = C.S2,
        title = { Text("Open-source licenses", style = T.body.copy(fontWeight = FontWeight.SemiBold)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Pester uses two typefaces, both under the SIL Open Font License 1.1:", style = T.small)
                Text("• Inter — © The Inter Project Authors", style = T.small)
                Text("• Space Grotesk — © The Space Grotesk Project Authors", style = T.small)
                Text(
                    "Read the full license texts",
                    style = T.small.copy(color = C.Ember, fontWeight = FontWeight.SemiBold),
                    modifier = Modifier.clip(RoundedCornerShape(8.dp))
                        .clickable { openUrl(ctx, "$REPO_URL/tree/main/licenses") }
                        .heightIn(min = 44.dp).padding(vertical = 12.dp),
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close", color = C.Ember) } },
    )
}

// ---------------- permissions ----------------

data class PermRow(
    val title: String,
    val why: String,
    val granted: Boolean,
    val confirmedOnly: Boolean = false,
    val action: (Context) -> Unit,
    val helpText: String? = null,
    val helpLabel: String? = null,
    val helpAction: ((Context) -> Unit)? = null,
    /** Missing this one means nags can't take over at all; Today shows a banner for it. */
    val critical: Boolean = false,
    /** Shown instead of "Granted"/"Confirmed" when the row is satisfied without user action. */
    val grantedLabel: String? = null,
    /** For [confirmedOnly] rows: stores the user's "I've checked this" (true) or "Undo confirmation" (false). */
    val onConfirm: ((Boolean) -> Unit)? = null,
)

/** Xiaomi / Redmi / Poco ROMs (MIUI, HyperOS) gate pop-ups and lock-screen display behind their own switches. */
private val MIUI_MAKERS = setOf("xiaomi", "redmi", "poco")

/** Opens MIUI's per-app "Other permissions" editor, falling back to App info. */
private fun openMiuiPermissionEditor(ctx: Context) {
    val opened = listOf(
        "com.miui.permcenter.permissions.PermissionsEditorActivity",
        "com.miui.permcenter.permissions.AppPermissionsEditorActivity",
    ).any { cls ->
        runCatching {
            ctx.startActivity(
                Intent("miui.intent.action.APP_PERM_EDITOR")
                    .setClassName("com.miui.securitycenter", cls)
                    .putExtra("extra_pkgname", ctx.packageName)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }.isSuccess
    }
    if (!opened) {
        runCatching {
            ctx.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }
}

/** Phone makers whose ROMs block apps from starting after reboot unless the user allows it. */
private val AUTOSTART_RESTRICTED = setOf(
    "xiaomi", "redmi", "poco", "oppo", "realme", "oneplus", "vivo", "iqoo",
    "huawei", "honor", "samsung", "asus", "letv", "meizu",
)

/** OEM autostart / background-start screens, tried in order. Most only exist on one ROM family. */
private val AUTOSTART_SCREENS = listOf(
    "com.miui.securitycenter" to "com.miui.permcenter.autostart.AutoStartManagementActivity",
    "com.coloros.safecenter" to "com.coloros.safecenter.permission.startup.StartupAppListActivity",
    "com.coloros.safecenter" to "com.coloros.safecenter.startupapp.StartupAppListActivity",
    "com.oplus.safecenter" to "com.oplus.safecenter.permission.startup.StartupAppListActivity",
    "com.oneplus.security" to "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity",
    "com.vivo.permissionmanager" to "com.vivo.permissionmanager.activity.BgStartUpManagerActivity",
    "com.iqoo.secure" to "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity",
    "com.huawei.systemmanager" to "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
    "com.samsung.android.lool" to "com.samsung.android.sm.battery.ui.BatteryActivity",
)

private fun autostartWhy(maker: String): String = when (maker) {
    "xiaomi", "redmi", "poco" -> "On Xiaomi: Autostart → turn on Pester"
    "oppo", "realme" -> "On Oppo / Realme: Startup manager → allow Pester to auto-launch"
    "oneplus" -> "On OnePlus: Auto-launch → turn on Pester"
    "vivo", "iqoo" -> "On Vivo: Background startup → allow Pester"
    "huawei", "honor" -> "On Huawei / Honor: App launch → set Pester to Manage manually, all on"
    "samsung" -> "On Samsung: Battery → Never sleeping apps → add Pester"
    else -> "Your phone may block apps after reboot. Allow Pester to start on its own in its battery or autostart settings."
}

private fun openAutostartSettings(ctx: Context) {
    val opened = AUTOSTART_SCREENS.any { (pkg, cls) ->
        runCatching {
            ctx.startActivity(Intent().setComponent(ComponentName(pkg, cls)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess
    }
    if (!opened) {
        runCatching {
            ctx.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }
}

fun permissionRows(ctx: Context, autostartConfirmed: Boolean, popupsConfirmed: Boolean = false): List<PermRow> {
    val pkg = Uri.parse("package:${ctx.packageName}")
    val am = ctx.getSystemService(AlarmManager::class.java)
    val nm = ctx.getSystemService(NotificationManager::class.java)
    val pm = ctx.getSystemService(PowerManager::class.java)
    fun open(i: Intent): (Context) -> Unit = { c ->
        runCatching { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure {
            c.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
    val rows = mutableListOf<PermRow>()
    val canNotify = Alerts.canNotify(ctx)
    val channelOk = Alerts.takeoverChannelOk(ctx)
    rows += PermRow(
        "Notifications",
        if (canNotify && !channelOk) "The Takeovers channel is turned down. Set it to make sound and pop on screen."
        else "Needed to show the takeover over your lock screen",
        canNotify && channelOk,
        critical = true,
        action = if (!canNotify) {
            open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName))
        } else {
            open(
                Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
                    .putExtra(Settings.EXTRA_CHANNEL_ID, Alerts.CH_NAG),
            )
        },
    )
    rows += PermRow(
        "Exact alarms", "So nags fire on the minute, even in Doze", Engine.canExact(am),
        critical = true,
        action = if (Build.VERSION.SDK_INT >= 31) open(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, pkg)) else { _: Context -> },
    )
    rows += PermRow(
        "Full-screen alerts", "Lets the nag wake the screen like a call",
        if (Build.VERSION.SDK_INT >= 34) nm.canUseFullScreenIntent() else true,
        critical = true,
        action = if (Build.VERSION.SDK_INT >= 34) open(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, pkg)) else { _: Context -> },
    )
    val overlay = Settings.canDrawOverlays(ctx)
    // Sideloaded apps on Android 13+ get "restricted settings": the switch stays greyed out until
    // the user allows it from App info. Apps can't detect this, so it's a static hint.
    val restrictedHint = Build.VERSION.SDK_INT >= 33 && !overlay
    rows += PermRow(
        "Display over other apps", "Takes over even while you're using your phone",
        overlay, action = open(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pkg)),
        helpText = if (restrictedHint) "Switch greyed out? Open App info, tap ⋮ at the top right, choose Allow restricted settings, then come back and tap Allow again." else null,
        helpLabel = if (restrictedHint) "Open App info" else null,
        helpAction = if (restrictedHint) open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg)) else null,
    )
    val maker = Build.MANUFACTURER.orEmpty().lowercase()
    if (maker in MIUI_MAKERS) {
        rows += PermRow(
            "Pop-ups & lock screen",
            "On Xiaomi: Other permissions → turn on Display pop-up windows while running in background and Show on Lock screen",
            granted = popupsConfirmed, confirmedOnly = true, critical = false,
            action = ::openMiuiPermissionEditor,
            onConfirm = { v -> Engine.updateSettings(ctx) { it.copy(popupsConfirmed = v) } },
        )
    }
    rows += PermRow(
        "Battery optimisation off", "Stops the system from delaying nags",
        pm.isIgnoringBatteryOptimizations(ctx.packageName),
        action = open(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkg)),
    )
    rows += if (maker in AUTOSTART_RESTRICTED) {
        PermRow(
            "Autostart", autostartWhy(maker),
            autostartConfirmed, confirmedOnly = true,
            action = ::openAutostartSettings,
            onConfirm = { v -> Engine.updateSettings(ctx) { it.copy(autostartConfirmed = v) } },
        )
    } else {
        PermRow(
            "Autostart", "Stock Android lets Pester restart its alarms after a reboot on its own.",
            granted = true, grantedLabel = "Not needed on this phone",
            action = { _: Context -> },
        )
    }
    return rows
}

@Composable
fun PermissionsScreen(s: AppState, resumes: Int, nav: Nav) {
    val ctx = LocalContext.current
    var bump by remember { mutableStateOf(0) }
    val rows = remember(resumes, bump, s.settings.autostartConfirmed, s.settings.popupsConfirmed) {
        permissionRows(ctx, s.settings.autostartConfirmed, s.settings.popupsConfirmed)
    }
    // One confirm tick when a switch flips to granted (never on first composition).
    val view = LocalView.current
    val grantedNow = rows.map { it.title to it.granted }
    var grantedSeen by remember { mutableStateOf<List<Pair<String, Boolean>>?>(null) }
    LaunchedEffect(grantedNow) {
        val before = grantedSeen?.toMap()
        if (before != null && grantedNow.any { (t, g) -> g && before[t] == false }) {
            view.performHapticFeedback(
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM
                else HapticFeedbackConstants.KEYBOARD_TAP,
            )
        }
        grantedSeen = grantedNow
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        // Denied for good ("Don't ask again" or denied twice): the dialog won't show any more,
        // so send the user to the app's notification settings instead.
        if (!granted && Build.VERSION.SDK_INT >= 33 &&
            (ctx as? Activity)?.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS) == false
        ) {
            rows.firstOrNull { it.title == "Notifications" }?.action?.invoke(ctx)
        }
        bump++
    }
    val first = !s.settings.onboarded

    Column(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                if (first) {
                    Spacer(Modifier.height(24.dp))
                    Text("Let Pester pester you", style = T.h1, modifier = Modifier.semantics { heading() })
                    val k = rows.count { it.granted }
                    val n = rows.size
                    val left = n - k
                    Text(
                        when (left) {
                            0 -> "All set. Send yourself a test nag to see it work."
                            1 -> "1 switch left to make the takeover work. You only do this once."
                            else -> "$left switches left to make the takeover work. You only do this once."
                        },
                        style = T.small.copy(fontSize = 15.sp), modifier = Modifier.padding(top = 6.dp, bottom = 8.dp),
                    )
                    Text("$k of $n ready", style = T.small.copy(color = C.Text, fontWeight = FontWeight.SemiBold))
                    Spacer(Modifier.height(6.dp))
                    val progress by animateFloatAsState(if (n == 0) 1f else k / n.toFloat(), spring(), label = "permProgress")
                    Bar(
                        progress,
                        modifier = Modifier.padding(bottom = 8.dp).semantics {
                            progressBarRangeInfo = ProgressBarRangeInfo(if (n == 0) 1f else k / n.toFloat(), 0f..1f)
                            stateDescription = "$k of $n done"
                        },
                    )
                } else TopBar("Permissions", onBack = { nav.back() })
            }
            rows.forEach { r ->
                item {
                    Card {
                        // TalkBack reads "<title>, <why>, Granted" as one stop. Granted rows have no
                        // button, so the whole row merges; otherwise only the text does and Allow
                        // stays its own stop. (A merged Column inside a merged Row would split it.)
                        Row(
                            if (r.granted) Modifier.semantics(mergeDescendants = true) {} else Modifier,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                Modifier.weight(1f)
                                    .then(if (r.granted) Modifier else Modifier.semantics(mergeDescendants = true) {}),
                            ) {
                                Text(r.title, style = T.body.copy(fontWeight = FontWeight.SemiBold))
                                Text(r.why, style = T.small)
                            }
                            Spacer(Modifier.width(10.dp))
                            AnimatedContent(
                                targetState = r.granted,
                                transitionSpec = {
                                    (fadeIn(tween(180)) + scaleIn(spring(dampingRatio = 0.5f), initialScale = 0.6f))
                                        .togetherWith(fadeOut(tween(120)))
                                },
                                label = "permState",
                            ) { granted ->
                                if (granted) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Filled.Check, null, tint = C.Ember, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(r.grantedLabel ?: if (r.confirmedOnly) "Confirmed" else "Granted", style = T.small.copy(color = C.Ember, fontWeight = FontWeight.SemiBold))
                                    }
                                } else {
                                    Box(
                                        Modifier.clip(CircleShape).background(C.Ember).clickable(role = Role.Button) {
                                            if (r.title == "Notifications" && Build.VERSION.SDK_INT >= 33 &&
                                                ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                                            ) {
                                                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                            } else r.action(ctx)
                                        }.heightIn(min = 44.dp).padding(horizontal = 18.dp, vertical = 12.dp),
                                        contentAlignment = Alignment.Center,
                                    ) { Text("Allow", style = T.button.copy(color = C.Bg, fontSize = 14.sp)) }
                                }
                            }
                        }
                        if (!r.granted && r.helpText != null) {
                            Spacer(Modifier.height(8.dp))
                            Text(r.helpText, style = T.small)
                            val help = r.helpAction
                            if (r.helpLabel != null && help != null) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    r.helpLabel,
                                    style = T.small.copy(color = C.Ember, fontWeight = FontWeight.SemiBold),
                                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { help(ctx) }
                                        .heightIn(min = 44.dp).padding(vertical = 12.dp),
                                )
                            }
                        }
                        if (r.confirmedOnly && r.grantedLabel == null) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                if (r.granted) "Undo confirmation" else "I've checked this",
                                style = T.small.copy(color = C.Ember, fontWeight = FontWeight.SemiBold),
                                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) {
                                    r.onConfirm?.invoke(!r.granted)
                                }.heightIn(min = 44.dp).padding(vertical = 12.dp),
                            )
                        }
                    }
                }
            }
            item {
                Text(
                    "Statuses re-check every time you come back here. Autostart can't be detected by apps, so you confirm it yourself.",
                    style = T.small, modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PrimaryButton("Send a test nag in 10 s") {
                Engine.scheduleTest(ctx, 10)
                Toast.makeText(ctx, testNagMessage(ctx), Toast.LENGTH_LONG).show()
            }
            if (first) {
                val finish: () -> Unit = {
                    Engine.updateSettings(ctx) { it.copy(onboarded = true) }
                    nav.tab(Screen.Today)
                }
                AnimatedContent(
                    targetState = rows.none { it.critical && !it.granted },
                    transitionSpec = { fadeIn(tween(180)).togetherWith(fadeOut(tween(120))) },
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxWidth(),
                    label = "continue",
                ) { ready ->
                    if (ready) {
                        PrimaryButton("Continue to Pester", modifier = Modifier.fillMaxWidth(), onClick = finish)
                    } else {
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Text(
                                "Continue anyway",
                                style = T.button.copy(color = C.Muted),
                                textAlign = TextAlign.Center,
                                modifier = Modifier.clip(RoundedCornerShape(12.dp))
                                    .clickable(role = Role.Button, onClick = finish)
                                    .heightIn(min = 48.dp).padding(12.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
