package com.harshith.nag.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.harshith.nag.data.AppState
import com.harshith.nag.data.Occurrence
import com.harshith.nag.data.Outcome
import com.harshith.nag.data.RepeatKind
import com.harshith.nag.engine.Clock
import com.harshith.nag.engine.Engine
import com.harshith.nag.engine.Rules
import com.harshith.nag.ui.Bar
import com.harshith.nag.ui.Card
import com.harshith.nag.ui.Flame
import com.harshith.nag.ui.Nav
import com.harshith.nag.ui.Pill
import com.harshith.nag.ui.PrimaryButton
import com.harshith.nag.ui.Screen
import com.harshith.nag.ui.SectionLabel
import com.harshith.nag.ui.theme.C
import com.harshith.nag.ui.theme.Grotesk
import com.harshith.nag.ui.theme.T

private enum class Status { NAGGING, QUIET, UPCOMING, DONE, ANSWERED }

private data class Item(val o: Occurrence, val status: Status, val outcome: Outcome?)

@Composable
fun TodayScreen(s: AppState, now: Long, nav: Nav) {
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
    val upNext = upcoming.firstOrNull { it.o.minuteOfDay >= minute }
    val later = upcoming.filter { it != upNext }
    val finished = rows.filter { it.status == Status.DONE || it.status == Status.ANSWERED }
    var showDone by remember { mutableStateOf(false) }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 180.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Text(Clock.dayLabel(today), style = T.small)
                    Text("Today", style = T.h1.copy(fontSize = 40.sp))
                }
                Pill(
                    if (perfect == 1) "1 perfect day" else "$perfect perfect days",
                    icon = { Flame(16.dp) },
                )
                Spacer(Modifier.width(8.dp))
                IconButton(
                    onClick = { nav.go(Screen.Settings) },
                    modifier = Modifier.clip(CircleShape).background(C.S2).size(44.dp),
                ) { Icon(Icons.Filled.Settings, contentDescription = "Settings", tint = C.Text) }
            }
        }

        if (s.tasks.none { !it.archived }) {
            item { EmptyState { nav.go(Screen.Edit(null)) } }
            return@LazyColumn
        }

        item {
            Card(padding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)) {
                Row(Modifier.fillMaxWidth()) {
                    Text("$doneCount of ${rows.size} done", style = T.body.copy(fontSize = 14.sp), modifier = Modifier.weight(1f))
                    Text(
                        if (due == 0) "This week · —" else "This week · ${kept * 100 / due}% kept",
                        style = T.small.copy(fontSize = 14.sp),
                    )
                }
                Spacer(Modifier.height(10.dp))
                val frac by animateFloatAsState(if (rows.isEmpty()) 0f else doneCount / rows.size.toFloat(), spring(), label = "bar")
                Bar(frac)
            }
        }

        if (rows.isNotEmpty() && rows.all { it.status == Status.DONE || it.status == Status.ANSWERED }) {
            item {
                Card(color = C.S2) {
                    Text("All clear for today", style = T.h2)
                    Text("Nothing left to nag you about. Enjoy it.", style = T.small.copy(fontSize = 14.sp))
                }
            }
        }

        if (now_.isNotEmpty() || upNext != null) {
            item { SectionLabel("Now / up next") }
            now_.forEach { r -> item(key = r.o.key) { NaggingRow(s, r, now) { nav.go(Screen.Detail(r.o.task.id)) } } }
            if (upNext != null) item(key = upNext.o.key) { UpNextCard(s, upNext, now) { nav.go(Screen.Detail(upNext.o.task.id)) } }
        }
        if (later.isNotEmpty()) {
            item { SectionLabel("Later today") }
            later.forEach { r -> item(key = r.o.key) { TaskRow(s, r, today) { nav.go(Screen.Detail(r.o.task.id)) } } }
        }
        if (finished.isNotEmpty()) {
            item {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { showDone = !showDone }.padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Done · ${finished.size}", style = T.small, modifier = Modifier.weight(1f))
                    Text(if (showDone) "Hide" else "Show", style = T.small.copy(color = C.Ember, fontWeight = FontWeight.SemiBold))
                }
            }
            if (showDone) finished.forEach { r -> item(key = r.o.key) { TaskRow(s, r, today) { nav.go(Screen.Detail(r.o.task.id)) } } }
        }
    }
}

@Composable
private fun UpNextCard(s: AppState, r: Item, now: Long, onOpen: () -> Unit) {
    val ctx = LocalContext.current
    val mins = ((Clock.at(r.o.day, r.o.minuteOfDay) - now) / 60_000).coerceAtLeast(0)
    val inText = if (mins >= 60) "${mins / 60}h ${mins % 60}m" else "${mins}m"
    val streak = Rules.streak(s, r.o.task, r.o.day)
    Card(color = C.Ember, radius = 24.dp, onClick = onOpen, padding = PaddingValues(horizontal = 20.dp, vertical = 18.dp)) {
        Text("UP NEXT · ${Clock.time(r.o.minuteOfDay)}", style = T.label.copy(color = C.Bg))
        Spacer(Modifier.height(4.dp))
        Text(r.o.task.title, style = T.h2.copy(color = C.Bg))
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Takes over your screen in $inText", style = T.body.copy(color = C.Bg, fontSize = 14.sp), modifier = Modifier.weight(1f))
            if (streak > 0) Pill(Rules.streakUnit(r.o.task, streak), bg = C.Bg, fg = C.Ember)
        }
        Spacer(Modifier.height(10.dp))
        Text(
            "Done early? Tick it off",
            style = T.small.copy(color = C.Bg, fontWeight = FontWeight.SemiBold, textDecoration = TextDecoration.Underline),
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { Engine.markDone(ctx, r.o) }.padding(vertical = 6.dp),
        )
    }
}

@Composable
private fun NaggingRow(s: AppState, r: Item, now: Long, onOpen: () -> Unit) {
    val ctx = LocalContext.current
    val n = s.nags[r.o.key]
    val late = ((now - Clock.at(r.o.day, r.o.minuteOfDay)) / 60_000).coerceAtLeast(0)
    Card(color = C.S2, onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CheckCircle(false) { Engine.markDone(ctx, r.o) }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(r.o.task.title, style = T.body)
                Text("${Clock.time(r.o.minuteOfDay)} · $late min late", style = T.small)
            }
            if (r.status == Status.QUIET) Pill("Unanswered", bg = C.S3, fg = C.Muted)
            else Pill("${Rules.ordinal(maxOf(n?.level ?: 1, 1))} reminder", bg = C.Ember, fg = C.Bg)
        }
    }
}

@Composable
private fun TaskRow(s: AppState, r: Item, today: Long, onOpen: () -> Unit) {
    val ctx = LocalContext.current
    val done = r.status == Status.DONE
    val t = r.o.task
    val streak = Rules.streak(s, t, today)
    val meta = buildString {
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
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(14.dp)).clickable(onClick = onOpen).padding(vertical = 6.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CheckCircle(done, enabled = r.status != Status.ANSWERED) {
            if (done) Engine.undo(ctx, r.o.key) else Engine.markDone(ctx, r.o)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f).animateContentSize()) {
            Text(
                t.title,
                style = T.body.copy(
                    color = if (done || r.status == Status.ANSWERED) C.Muted else C.Text,
                    textDecoration = if (done) TextDecoration.LineThrough else TextDecoration.None,
                ),
            )
            Text(meta, style = T.small)
        }
        if (streak > 0) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Flame(13.dp, C.Muted)
                Spacer(Modifier.width(3.dp))
                Text("$streak", style = T.small)
            }
        }
    }
}

@Composable
fun CheckCircle(checked: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    val sc by animateFloatAsState(if (checked) 1f else 0.6f, spring(dampingRatio = 0.45f), label = "check")
    Box(
        Modifier.size(44.dp).clip(CircleShape).clickable(enabled = enabled, role = Role.Checkbox, onClickLabel = if (checked) "Undo" else "Mark done", onClick = onClick),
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

@Composable
fun EmptyState(onAdd: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(top = 80.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(96.dp).clip(CircleShape).background(C.S1), contentAlignment = Alignment.Center) { Flame(44.dp) }
        Text("Nothing to nag you about yet", style = T.h2.copy(fontFamily = Grotesk))
        Text("Add a habit and pick a time. When it's due, Pester takes over your screen until you answer.", style = T.small.copy(fontSize = 14.sp))
        Spacer(Modifier.height(8.dp))
        PrimaryButton("Add your first habit", onClick = onAdd)
    }
}
