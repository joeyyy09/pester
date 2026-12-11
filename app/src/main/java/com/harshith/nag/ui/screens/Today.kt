package com.harshith.nag.ui.screens

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.harshith.nag.data.AppState
import com.harshith.nag.data.Occurrence
import com.harshith.nag.data.Outcome
import com.harshith.nag.data.RepeatKind
import com.harshith.nag.data.TaskType
import com.harshith.nag.engine.Choice
import com.harshith.nag.engine.Clock
import com.harshith.nag.engine.Engine
import com.harshith.nag.engine.QuietOutcome
import com.harshith.nag.engine.Rules
import com.harshith.nag.ui.Bar
import com.harshith.nag.ui.Card
import com.harshith.nag.ui.Flame
import com.harshith.nag.ui.Nav
import com.harshith.nag.ui.Pill
import com.harshith.nag.ui.PrimaryButton
import com.harshith.nag.ui.RollingCount
import com.harshith.nag.ui.Screen
import com.harshith.nag.ui.SectionLabel
import com.harshith.nag.ui.takeover.NotTodaySheet
import com.harshith.nag.ui.theme.C
import com.harshith.nag.ui.theme.Grotesk
import com.harshith.nag.ui.theme.T
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import kotlinx.coroutines.launch

private enum class Status { NAGGING, QUIET, UPCOMING, DONE, ANSWERED }

private data class Item(val o: Occurrence, val status: Status, val outcome: Outcome?)

/** CONFIRM where available (API 30+), otherwise a light tap. Respects the system haptics setting. */
private fun View.confirmHaptic() {
    performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.KEYBOARD_TAP)
}

private fun View.rejectHaptic() {
    performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.CLOCK_TICK)
}

/** Item placement/fade animation shared by every Today row so the list reflows instead of jumping. */
private fun LazyItemScope.rowAnim(fadeIn: Boolean = true): Modifier = Modifier.animateItem(
    fadeInSpec = if (fadeIn) tween(220) else null,
    placementSpec = spring(0.85f, Spring.StiffnessMediumLow),
    fadeOutSpec = tween(160),
)

/** First unanswered occurrence in the next month (covers monthly habits), for the "Nothing due today" card. */
private fun nextOccurrence(s: AppState, today: Long): Occurrence? {
    for (d in today + 1..today + 31) {
        Rules.occurrences(s, d).firstOrNull { s.records[it.key] == null }?.let { return it }
    }
    return null
}

@Composable
fun TodayScreen(s: AppState, now: Long, nav: Nav) {
    val view = LocalView.current
    val ctx = LocalContext.current
    val today = Clock.today(now)
    val minute = Clock.minuteNow(now)
    val occ = Rules.occurrences(s, today)
    val rows = occ.map { o ->
        val r = s.records[o.key]
        val n = s.nags[o.key]
        val st = when {
            r != null && (r.outcome == Outcome.DONE || r.outcome == Outcome.LATE) -> Status.DONE
            r != null -> Status.ANSWERED
            n != null && n.quiet -> Status.QUIET
            n != null -> Status.NAGGING
            else -> Status.UPCOMING
        }
        Item(o, st, r?.outcome)
    }
    val doneCount = rows.count { it.status == Status.DONE }
    val (kept, due) = Rules.keptThisWeek(s, today)
    val perfect = Rules.perfectDays(s, today)
    val now_ = rows.filter { it.status == Status.NAGGING || it.status == Status.QUIET }
    val upcoming = rows.filter { it.status == Status.UPCOMING }
    // Upcoming rows whose time already passed: added after their time, so they never nag.
    val passed = upcoming.filter { it.o.minuteOfDay < minute }
    val upNext = upcoming.firstOrNull { it.o.minuteOfDay >= minute }
    val later = upcoming.filter { it != upNext && it.o.minuteOfDay >= minute }
    val finished = rows.filter { it.status == Status.DONE || it.status == Status.ANSWERED }
    val allClear = rows.isNotEmpty() && rows.all { it.status == Status.DONE || it.status == Status.ANSWERED }
    var showDone by rememberSaveable { mutableStateOf(false) }
    var sheetFor by remember { mutableStateOf<Item?>(null) }
    var sheetOpen by remember { mutableStateOf(false) }
    val openSheet: (Item) -> Unit = { sheetFor = it }
    var showComing by rememberSaveable { mutableStateOf(false) }
    // Next week's occurrences that can be answered ahead. X-a-week habits aren't pinned to a day.
    val comingUp = remember(s, today) {
        (today + 1..today + 7).map { d ->
            d to Rules.occurrences(s, d).filter {
                !(it.task.type == TaskType.HABIT && it.task.repeat == RepeatKind.X_PER_WEEK && !it.isExtra)
            }
        }.filter { it.second.isNotEmpty() }
    }
    // Last answer given on this screen (occurrence key to message), offered back for a few seconds.
    var undo by remember { mutableStateOf<Pair<String, String>?>(null) }
    LaunchedEffect(undo) {
        if (undo != null) { delay(4000); undo = null }
    }
    val onDone: (Occurrence) -> Unit = { o -> undo = o.key to "Done · ${o.task.title}" }
    // Taken back some other way (row's own tick or Undo): the bar would only undo nothing.
    val onUndone: (Occurrence) -> Unit = { o -> if (undo?.first == o.key) undo = null }
    // Read-only check of the permissions a takeover can't work without. Re-checked each tick.
    val broken = remember(now, s.settings.autostartConfirmed) {
        permissionRows(ctx, s.settings.autostartConfirmed).filter { it.critical && !it.granted }
    }

    // "All clear" haptic + entrance animation only when it happens live, never on first composition.
    var prevClear by remember { mutableStateOf(allClear) }
    val justCleared = allClear && !prevClear
    LaunchedEffect(allClear) {
        if (allClear && !prevClear) view.confirmHaptic()
        prevClear = allClear
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 180.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "hdr") {
                // Big font scale or a narrow screen: the pill drops its words so "Today" keeps its line.
                val compactPill = LocalDensity.current.fontScale > 1.3f || LocalConfiguration.current.screenWidthDp < 360
                Row(rowAnim(), verticalAlignment = Alignment.Bottom) {
                    Column(Modifier.weight(1f)) {
                        Text(Clock.dayLabel(today), style = T.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "Today", style = T.h1.copy(fontSize = 40.sp), maxLines = 1, softWrap = false,
                            modifier = Modifier.semantics { heading() },
                        )
                    }
                    // Pill's look, with the count rolling when a perfect day lands.
                    val pillStyle = T.small.copy(fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = C.Text)
                    Row(
                        Modifier.clip(CircleShape).background(C.S2).padding(horizontal = 12.dp, vertical = 6.dp)
                            .clearAndSetSemantics { contentDescription = if (perfect == 1) "1 perfect day" else "$perfect perfect days" },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Flame(16.dp)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RollingCount(perfect, pillStyle)
                            if (!compactPill) Text(if (perfect == 1) " perfect day" else " perfect days", style = pillStyle)
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    IconButton(
                        onClick = { nav.go(Screen.Settings) },
                        modifier = Modifier.clip(CircleShape).background(C.S2).size(44.dp),
                    ) { Icon(Icons.Filled.Settings, contentDescription = "Settings", tint = C.Text) }
                }
            }

            if (s.tasks.none { !it.archived }) {
                item(key = "empty") { Box(rowAnim()) { EmptyState { nav.go(Screen.Edit(null)) } } }
                return@LazyColumn
            }

            if (broken.isNotEmpty()) {
                item(key = "permBanner") {
                    Card(
                        modifier = rowAnim().semantics {
                            role = Role.Button
                            onClick(label = "Fix permissions") { nav.go(Screen.Permissions); true }
                        },
                        onClick = { nav.go(Screen.Permissions) },
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Warning, null, tint = C.Ember, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Nags can't take over", style = T.body.copy(fontWeight = FontWeight.SemiBold))
                                Text(broken.joinToString(" · ") { it.title } + " is off", style = T.small)
                            }
                            Icon(Icons.Filled.KeyboardArrowRight, null, tint = C.Muted)
                        }
                    }
                }
            }

            if (rows.isEmpty()) {
                item(key = "nothingDue") {
                    val next = nextOccurrence(s, today)
                    Card(rowAnim(), color = C.S2) {
                        Text("Nothing due today", style = T.h2)
                        Text(
                            if (next != null) "Next: ${next.task.title} · ${Clock.shortDay(next.day)} at ${Clock.time(next.minuteOfDay)}"
                            else "Nothing scheduled in the next month",
                            style = T.small.copy(fontSize = 14.sp),
                        )
                    }
                }
            } else {
                item(key = "progress") {
                    Card(rowAnim(), padding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)) {
                        Row(Modifier.fillMaxWidth()) {
                            Text("$doneCount of ${rows.size} done", style = T.body.copy(fontSize = 14.sp), modifier = Modifier.weight(1f))
                            Text(
                                if (due == 0) "This week · —" else "This week · ${kept * 100 / due}% kept",
                                style = T.small.copy(fontSize = 14.sp),
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        val frac by animateFloatAsState(doneCount / rows.size.toFloat(), spring(), label = "bar")
                        Bar(frac)
                    }
                }
            }

            if (allClear) {
                item(key = "allClear") {
                    val vis = remember { MutableTransitionState(!justCleared) }
                    vis.targetState = true
                    AnimatedVisibility(
                        visibleState = vis,
                        modifier = rowAnim(fadeIn = false),
                        enter = fadeIn() + scaleIn(spring(dampingRatio = 0.6f), initialScale = 0.92f),
                    ) {
                        Card(color = C.S2) {
                            Text("All clear for today", style = T.h2)
                            Text(
                                if (Rules.isPerfect(s, today)) "Perfect day · $perfect in total. Enjoy it."
                                else "Nothing left to nag you about. Enjoy it.",
                                style = T.small.copy(fontSize = 14.sp),
                            )
                        }
                    }
                }
            }

            if (now_.isNotEmpty() || upNext != null) {
                item(key = "lbl-now") { Box(rowAnim()) { SectionLabel("Now / up next") } }
                now_.forEach { r ->
                    item(key = r.o.key) {
                        Box(rowAnim()) { NaggingRow(s, r, now, onLongPress = { openSheet(r) }, onDone = { onDone(r.o) }) { nav.go(Screen.Detail(r.o.task.id)) } }
                    }
                }
                if (upNext != null) item(key = upNext.o.key) {
                    Box(rowAnim()) {
                        UpNextCard(s, upNext, now, onNotToday = { openSheet(upNext) }, onDone = { onDone(upNext.o) }) { nav.go(Screen.Detail(upNext.o.task.id)) }
                    }
                }
            }
            if (passed.isNotEmpty()) {
                item(key = "lbl-earlier") { Box(rowAnim()) { SectionLabel("Earlier · not nagged") } }
                passed.forEach { r ->
                    item(key = r.o.key) {
                        Box(rowAnim()) {
                            TaskRow(
                                s, r, today,
                                metaOverride = "${Clock.time(r.o.minuteOfDay)} · added after its time — tick it if you did it",
                                onLongPress = { openSheet(r) },
                                onDone = { onDone(r.o) },
                                onUndone = { onUndone(r.o) },
                            ) { nav.go(Screen.Detail(r.o.task.id)) }
                        }
                    }
                }
            }
            if (later.isNotEmpty()) {
                item(key = "lbl-later") { Box(rowAnim()) { SectionLabel("Later today") } }
                later.forEach { r ->
                    item(key = r.o.key) {
                        Box(rowAnim()) { TaskRow(s, r, today, onLongPress = { openSheet(r) }, onDone = { onDone(r.o) }, onUndone = { onUndone(r.o) }) { nav.go(Screen.Detail(r.o.task.id)) } }
                    }
                }
            }
            if (finished.isNotEmpty()) {
                item(key = "lbl-done-toggle") {
                    ToggleText("Done · ${finished.size}", showDone, rowAnim()) { showDone = !showDone }
                }
                if (showDone) finished.forEach { r ->
                    item(key = r.o.key) {
                        Box(rowAnim()) {
                            TaskRow(s, r, today, onDone = { onDone(r.o) }, onUndone = { onUndone(r.o) }) { nav.go(Screen.Detail(r.o.task.id)) }
                        }
                    }
                }
            }

            item(key = "lbl-coming") {
                ToggleText("Coming up", showComing, rowAnim()) { showComing = !showComing }
            }
            if (showComing) {
                if (comingUp.isEmpty()) {
                    item(key = "lbl-coming-empty") { Text("Nothing scheduled this week", style = T.small, modifier = rowAnim()) }
                }
                comingUp.forEach { (d, list) ->
                    item(key = "lbl-day-$d") {
                        Text(
                            if (d == today + 1) "Tomorrow" else Clock.shortDay(d),
                            style = T.small.copy(letterSpacing = 0.3.sp),
                            modifier = rowAnim().padding(top = 4.dp),
                        )
                    }
                    list.forEach { o ->
                        item(key = "c-" + o.key) {
                            Box(rowAnim()) {
                                ComingRow(
                                    o = o, outcome = s.records[o.key]?.outcome,
                                    onOpen = { nav.go(Screen.Detail(o.task.id)) },
                                    onNotThatDay = { openSheet(Item(o, Status.UPCOMING, null)) },
                                    onUndone = { onUndone(o) },
                                )
                            }
                        }
                    }
                }
            }
        }

        sheetFor?.let { target ->
            NotTodayDialog(
                s = s, item = target, now = now, open = sheetOpen,
                onOpened = { sheetOpen = true },
                onClose = { sheetOpen = false },
                onClosed = { sheetFor = null },
                onAnswered = { choice ->
                    val o = target.o
                    val future = o.day > today
                    val what = when (choice) {
                        Choice.Rest -> "Rest day"
                        is Choice.Later -> if (future) "Later that day" else "Later today"
                        Choice.Tomorrow -> if (future) "Moved to next day" else "Moved to tomorrow"
                        Choice.Skip -> "Skipped"
                        Choice.Clear -> "Cleared"
                        Choice.Forgot -> null
                    }
                    if (what != null) undo = o.key to "$what · ${o.task.title}"
                },
            )
        }

        UndoBar(
            undo = undo,
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                // Clears the add button: its 96.dp bottom offset + 60.dp height + 12.dp gap.
                .padding(start = 20.dp, end = 20.dp, bottom = 168.dp),
        ) { key ->
            view.rejectHaptic()
            Engine.undo(ctx, key)
            undo = null
        }
    }
}

/** Section toggle: a muted label with a Show/Hide link, the whole row tappable. */
@Composable
private fun ToggleText(label: String, expanded: Boolean, modifier: Modifier = Modifier, onToggle: () -> Unit) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .clickable(onClickLabel = if (expanded) "Hide" else "Show", onClick = onToggle).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = T.small, modifier = Modifier.weight(1f))
        Text(if (expanded) "Hide" else "Show", style = T.small.copy(color = C.Ember, fontWeight = FontWeight.SemiBold))
    }
}

/** A compact "Coming up" row: answer a later occurrence ahead of time, or take that answer back. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ComingRow(o: Occurrence, outcome: Outcome?, onOpen: () -> Unit, onNotThatDay: () -> Unit, onUndone: () -> Unit) {
    val ctx = LocalContext.current
    val view = LocalView.current
    val answered = outcome != null
    val label = when (outcome) {
        null -> null
        Outcome.SKIPPED -> "Skipped ahead"
        Outcome.MOVED -> "Moved"
        Outcome.CLEARED -> "Cleared"
        Outcome.REST -> "Rest"
        Outcome.DONE, Outcome.LATE -> "Done"
        Outcome.MISSED -> "Missed"
    }
    val click = if (answered) Modifier.clickable(onClick = onOpen)
    else Modifier.combinedClickable(onLongClickLabel = "Not that day", onLongClick = onNotThatDay, onClick = onOpen)
    val actionStyle = T.small.copy(color = C.Ember, fontWeight = FontWeight.SemiBold)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(14.dp)).then(click).padding(vertical = 4.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(o.task.title, style = T.body.copy(color = if (answered) C.Muted else C.Text), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(Clock.time(o.minuteOfDay) + if (label != null) " · $label" else "", style = T.small)
        }
        Spacer(Modifier.width(8.dp))
        Box(
            Modifier.heightIn(min = 44.dp).widthIn(min = 44.dp).clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.Button) {
                    if (answered) {
                        view.rejectHaptic()
                        Engine.undo(ctx, o.key)
                        onUndone()
                        Toast.makeText(ctx, "Undone — ${o.task.title} is back on ${Clock.shortDay(o.day)}", Toast.LENGTH_SHORT).show()
                    } else onNotThatDay()
                }
                .padding(horizontal = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(if (answered) "Undo" else "Not that day", style = actionStyle)
        }
    }
}

/**
 * Snackbar-style "Undo" offered after a tick-off or a Not-today answer. Holds the last message
 * while it animates out so the text doesn't vanish mid-fade.
 */
@Composable
private fun UndoBar(undo: Pair<String, String>?, modifier: Modifier = Modifier, onUndo: (String) -> Unit) {
    var last by remember { mutableStateOf(undo) }
    if (undo != null) last = undo
    AnimatedVisibility(
        visible = undo != null,
        modifier = modifier,
        enter = fadeIn() + slideInVertically { it / 2 },
        exit = fadeOut(),
    ) {
        val shown = last ?: return@AnimatedVisibility
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(C.S3)
                .semantics { liveRegion = LiveRegionMode.Polite }
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                shown.second, style = T.small.copy(color = C.Text), maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Box(
                Modifier.heightIn(min = 44.dp).widthIn(min = 44.dp).clip(RoundedCornerShape(12.dp))
                    .clickable(role = Role.Button, onClickLabel = "Undo") { onUndo(shown.first) },
                contentAlignment = Alignment.Center,
            ) {
                Text("Undo", style = T.small.copy(color = C.Ember, fontWeight = FontWeight.SemiBold))
            }
        }
    }
}

/**
 * Hosts the takeover's Not-today sheet over the whole window (above the bottom bar and the
 * add button, which MainActivity draws on top of every tab). The dialog stays composed while
 * the sheet animates out, then [onClosed] drops it.
 */
@Composable
private fun NotTodayDialog(
    s: AppState, item: Item, now: Long, open: Boolean,
    onOpened: () -> Unit, onClose: () -> Unit, onClosed: () -> Unit, onAnswered: (Choice) -> Unit,
) {
    val ctx = LocalContext.current
    val o = item.o
    LaunchedEffect(o.key) { onOpened() }
    var wasOpen by remember(o.key) { mutableStateOf(false) }
    LaunchedEffect(open) {
        if (open) wasOpen = true
        else if (wasOpen) { delay(260); onClosed() }
    }
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        // The sheet draws its own scrim; drop the platform dialog dim so it isn't doubled.
        val dialogView = LocalView.current
        LaunchedEffect(Unit) { (dialogView.parent as? DialogWindowProvider)?.window?.setDimAmount(0f) }
        Box(Modifier.fillMaxSize()) {
            NotTodaySheet(
                visible = open, s = s, t = o.task, key = o.key, day = o.day, minuteOfDay = o.minuteOfDay, now = now,
                onCancel = onClose,
                onChoose = { choice, reason ->
                    Engine.notToday(ctx, o.key, choice, reason)
                    onAnswered(choice)
                    onClose()
                },
            )
        }
    }
}

@Composable
private fun UpNextCard(s: AppState, r: Item, now: Long, onNotToday: () -> Unit, onDone: () -> Unit, onOpen: () -> Unit) {
    val ctx = LocalContext.current
    val view = LocalView.current
    val mins = ((Clock.at(r.o.day, r.o.minuteOfDay) - now) / 60_000).coerceAtLeast(0)
    val takeoverText = when (Clock.quietOutcome(r.o.minuteOfDay, s.settings.quietStart, s.settings.quietEnd)) {
        QuietOutcome.WAITS -> "Quiet hours · nags at ${Clock.time(s.settings.quietEnd)}"
        QuietOutcome.LOST -> "Quiet hours · won't take over"
        QuietOutcome.NONE ->
            if (mins == 0L) "Takes over your screen in under a minute"
            else "Takes over your screen in ${Clock.duration(mins)}"
    }
    val streak = Rules.streak(s, r.o.task, r.o.day)
    Card(
        color = C.Ember, radius = 24.dp, onClick = onOpen, onLongClick = onNotToday, onLongClickLabel = "Not today",
        padding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
    ) {
        Text("UP NEXT · ${Clock.time(r.o.minuteOfDay)}", style = T.label.copy(color = C.Bg))
        Spacer(Modifier.height(4.dp))
        Text(r.o.task.title, style = T.h2.copy(color = C.Bg))
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(takeoverText, style = T.body.copy(color = C.Bg, fontSize = 14.sp), modifier = Modifier.weight(1f))
            if (streak > 0) Pill(Rules.streakUnit(r.o.task, streak), bg = C.Bg, fg = C.Ember)
        }
        Spacer(Modifier.height(10.dp))
        val linkStyle = T.small.copy(color = C.Bg, fontWeight = FontWeight.SemiBold, textDecoration = TextDecoration.Underline)
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Done early? Tick it off",
                style = linkStyle,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) {
                    view.confirmHaptic()
                    Engine.markDone(ctx, r.o)
                    onDone()
                }.padding(vertical = 6.dp),
            )
            Text(
                "Not today",
                style = linkStyle,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = onNotToday).padding(vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun NaggingRow(s: AppState, r: Item, now: Long, onLongPress: () -> Unit, onDone: () -> Unit, onOpen: () -> Unit) {
    val ctx = LocalContext.current
    val n = s.nags[r.o.key]
    val late = ((now - Clock.at(r.o.day, r.o.minuteOfDay)) / 60_000).coerceAtLeast(0)
    val time = Clock.time(r.o.minuteOfDay)
    // Live nag held back by quiet hours: it resumes when they end, or is lost if they run past midnight.
    val paused = n != null && !n.quiet &&
        Clock.inQuiet(Clock.minuteNow(now), s.settings.quietStart, s.settings.quietEnd)
    val meta = when {
        paused && n != null && Clock.today(n.nextAt) == Clock.today(now) -> "$time · back at ${Clock.timeOf(n.nextAt)}"
        paused -> "$time · quiet hours run past midnight"
        n != null && n.level == 0 -> time
        else -> "$time · ${Clock.duration(late)} late"
    }
    Card(color = C.S2, onClick = onOpen, onLongClick = onLongPress, onLongClickLabel = "Not today") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CheckCircle(false) { Engine.markDone(ctx, r.o); onDone() }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(r.o.task.title, style = T.body)
                Text(meta, style = T.small)
            }
            if (r.status == Status.QUIET) Pill("Unanswered", bg = C.S3, fg = C.Muted)
            else if (paused) Pill("Paused", bg = C.S3, fg = C.Muted)
            else Pill("${Rules.ordinal(maxOf(n?.level ?: 1, 1))} reminder", bg = C.Ember, fg = C.Bg)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TaskRow(
    s: AppState,
    r: Item,
    today: Long,
    metaOverride: String? = null,
    onLongPress: (() -> Unit)? = null,
    onDone: () -> Unit = {},
    onUndone: () -> Unit = {},
    onOpen: () -> Unit,
) {
    val ctx = LocalContext.current
    val view = LocalView.current
    val done = r.status == Status.DONE
    val answered = r.status == Status.ANSWERED
    val t = r.o.task
    val streak = Rules.streak(s, t, today)
    val meta = metaOverride ?: buildString {
        append(Clock.time(r.o.minuteOfDay)); append(" · ")
        if (r.o.isExtra) append("Moved") else append(Rules.repeatLabel(t))
        if (t.repeat == RepeatKind.X_PER_WEEK && !r.o.isExtra) append(" · ${Rules.doneInWeek(s, t, today)} of ${t.perWeek} this week")
        when (r.outcome) {
            Outcome.SKIPPED -> append(" · Skipped")
            Outcome.MOVED -> append(" · Moved")
            Outcome.CLEARED -> append(" · Cleared")
            Outcome.REST -> append(" · Rest day")
            Outcome.LATE -> append(" · Done late")
            else -> {}
        }
    }
    val click = if (onLongPress != null && r.status == Status.UPCOMING) {
        Modifier.combinedClickable(onLongClickLabel = "Not today", onLongClick = onLongPress, onClick = onOpen)
    } else Modifier.clickable(onClick = onOpen)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(14.dp)).then(click).padding(vertical = 6.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (answered) {
            Box(
                Modifier.heightIn(min = 44.dp).widthIn(min = 44.dp).clip(RoundedCornerShape(12.dp))
                    .clickable(role = Role.Button, onClickLabel = "Undo") {
                        view.rejectHaptic()
                        Engine.undo(ctx, r.o.key)
                        onUndone()
                        Toast.makeText(ctx, "Undone — ${t.title} is open again", Toast.LENGTH_SHORT).show()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text("Undo", style = T.small.copy(color = C.Ember, fontWeight = FontWeight.SemiBold))
            }
        } else {
            CheckCircle(done) {
                if (done) {
                    Engine.undo(ctx, r.o.key)
                    onUndone()
                } else {
                    Engine.markDone(ctx, r.o)
                    onDone()
                }
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f).animateContentSize()) {
            Text(
                t.title,
                style = T.body.copy(
                    color = if (done || answered) C.Muted else C.Text,
                    textDecoration = if (done) TextDecoration.LineThrough else TextDecoration.None,
                ),
            )
            Text(meta, style = T.small)
        }
        if (streak > 0) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Flame(13.dp, C.Muted)
                Spacer(Modifier.width(3.dp))
                RollingCount(streak, T.small)
            }
        }
    }
}

@Composable
fun CheckCircle(checked: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    val view = LocalView.current
    val sc by animateFloatAsState(if (checked) 1f else 0.6f, spring(dampingRatio = 0.45f), label = "check")
    // Burst of dots when the circle is ticked while on screen (never on first composition).
    val burst = remember { Animatable(1f) }
    var prev by remember { mutableStateOf(checked) }
    LaunchedEffect(checked) {
        val fire = checked && !prev
        prev = checked
        if (fire) {
            burst.snapTo(0f)
            burst.animateTo(1f, tween(450, easing = FastOutSlowInEasing))
        }
    }
    Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val b = burst.value
            if (b < 1f) {
                val r = (14 + 12 * b).dp.toPx()
                val alpha = (1f - b).coerceIn(0f, 1f)
                for (i in 0 until 8) {
                    val a = (i / 8f) * 6.2832f
                    drawCircle(C.Ember.copy(alpha = alpha), radius = 2.5.dp.toPx(), center = center + Offset(cos(a) * r, sin(a) * r))
                }
            }
        }
        Box(
            Modifier.matchParentSize().clip(CircleShape).clickable(
                enabled = enabled, role = Role.Checkbox, onClickLabel = if (checked) "Undo" else "Mark done",
            ) {
                if (checked) view.rejectHaptic() else view.confirmHaptic()
                onClick()
            },
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                Box(Modifier.size(28.dp).scale(sc).clip(CircleShape).background(C.Ember), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Check, contentDescription = "Done", tint = C.Bg, modifier = Modifier.size(16.dp))
                }
            } else {
                Box(Modifier.size(28.dp).border(2.dp, if (enabled) C.Line2 else Color.Transparent, CircleShape))
            }
        }
    }
}

@Composable
fun EmptyState(onAdd: () -> Unit) {
    // One-time entrance: the flame circle springs up while the whole block fades in.
    val circleScale = remember { Animatable(0.85f) }
    val alpha = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        launch { circleScale.animateTo(1f, spring(dampingRatio = 0.6f)) }
        alpha.animateTo(1f, tween(220))
    }
    Column(
        Modifier.fillMaxWidth().padding(top = 80.dp).graphicsLayer { this.alpha = alpha.value },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(96.dp).graphicsLayer { scaleX = circleScale.value; scaleY = circleScale.value }
                .clip(CircleShape).background(C.S1),
            contentAlignment = Alignment.Center,
        ) { Flame(44.dp) }
        Text("Nothing to nag you about yet", style = T.h2.copy(fontFamily = Grotesk), textAlign = TextAlign.Center)
        Text(
            "Add a habit and pick a time. When it's due, Pester takes over your screen until you answer.",
            style = T.small.copy(fontSize = 14.sp), textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 8.dp),
        )
        Spacer(Modifier.height(8.dp))
        PrimaryButton("Add your first habit", onClick = onAdd)
    }
}
