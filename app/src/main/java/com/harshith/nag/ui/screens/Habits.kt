package com.harshith.nag.ui.screens

import android.widget.Toast
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.harshith.nag.data.AppState
import com.harshith.nag.data.Outcome
import com.harshith.nag.data.Record
import com.harshith.nag.data.RepeatKind
import com.harshith.nag.data.Task
import com.harshith.nag.data.TaskType
import com.harshith.nag.data.occKey
import com.harshith.nag.engine.Clock
import com.harshith.nag.engine.Corrections
import com.harshith.nag.engine.Engine
import com.harshith.nag.engine.Patterns
import com.harshith.nag.engine.Rules
import com.harshith.nag.ui.Bar
import com.harshith.nag.ui.Card
import com.harshith.nag.ui.CellBox
import com.harshith.nag.ui.ChoiceChip
import com.harshith.nag.ui.DayDots
import com.harshith.nag.ui.Flame
import com.harshith.nag.ui.GhostButton
import com.harshith.nag.ui.Nav
import com.harshith.nag.ui.PrimaryButton
import com.harshith.nag.ui.Screen
import com.harshith.nag.ui.SectionLabel
import com.harshith.nag.ui.StatTile
import com.harshith.nag.ui.TopBar
import com.harshith.nag.ui.theme.C
import com.harshith.nag.ui.theme.T
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

// ---- Shared helpers ------------------------------------------------------------------------

private fun plural(n: Int, one: String, many: String) = "$n ${if (n == 1) one else many}"

/** A one-off still ahead: later than today, or today and its current time not answered yet (re-armed counts). */
private fun isUpcoming(s: AppState, t: Task, today: Long): Boolean =
    t.startDay > today || (t.startDay == today && s.records[occKey(t.id, t.startDay, t.minuteOfDay)] == null)

/** The most recent answer recorded for a task (by day, then time answered). */
private fun latestRecord(s: AppState, t: Task): Record? =
    s.records.entries.mapNotNull { (k, r) ->
        val p = k.split('|')
        if (p.size == 3 && p[0] == t.id) (p[1].toLongOrNull() ?: return@mapNotNull null) to r else null
    }.maxWithOrNull(compareBy<Pair<Long, Record>> { it.first }.thenBy { it.second.at })?.second

private fun outcomeLabel(o: Outcome): String = when (o) {
    Outcome.DONE -> "Done"
    Outcome.LATE -> "Done late"
    Outcome.MISSED -> "Missed"
    Outcome.MOVED -> "Moved"
    Outcome.CLEARED -> "Cleared"
    Outcome.SKIPPED -> "Skipped"
    Outcome.REST -> "Rest day"
}

private fun relDay(day: Long, today: Long): String = when (day) {
    today -> "Today"
    today + 1 -> "Tomorrow"
    else -> Clock.shortDay(day)
}

// ---- Habits list ---------------------------------------------------------------------------

@Composable
fun HabitsScreen(s: AppState, now: Long, nav: Nav) {
    val today = Clock.today(now)
    var showArchived by rememberSaveable { mutableStateOf(false) }
    var showPast by rememberSaveable { mutableStateOf(false) }
    val active = s.tasks.filter { !it.archived }
    val habits = active.filter { it.type == TaskType.HABIT }.sortedBy { it.minuteOfDay }
    val oneOffs = active.filter { it.type == TaskType.ONE_OFF }
    val (upcoming, past) = oneOffs.partition { isUpcoming(s, it, today) }
    val upcomingSorted = upcoming.sortedWith(compareBy<Task> { it.startDay }.thenBy { it.minuteOfDay })
    val pastSorted = past.sortedWith(compareByDescending<Task> { it.startDay }.thenByDescending { it.minuteOfDay })
    val archived = s.tasks.filter { it.archived }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 180.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "hdr") {
            Animated {
                Column {
                    Text("Habits", style = T.h1.copy(fontSize = 40.sp))
                    Text(
                        "${plural(habits.size, "habit", "habits")} · ${plural(oneOffs.size, "reminder", "reminders")}" +
                            if (archived.isNotEmpty()) " · ${archived.size} archived" else "",
                        style = T.small,
                    )
                }
            }
        }
        if (habits.isEmpty() && oneOffs.isEmpty()) {
            item(key = "empty") { Animated { EmptyState { nav.go(Screen.Edit(null)) } } }
        }
        habits.forEach { t -> item(key = t.id) { Animated { HabitRow(s, t, today) { nav.go(Screen.Detail(t.id)) } } } }
        if (upcomingSorted.isNotEmpty()) {
            item(key = "lbl-reminders") { Animated { SectionLabel("Reminders") } }
            upcomingSorted.forEach { t ->
                item(key = t.id) { Animated { ReminderRow(s, t, today, muted = false) { nav.go(Screen.Detail(t.id)) } } }
            }
        }
        if (pastSorted.isNotEmpty()) {
            item(key = "lbl-past") {
                Animated {
                    ToggleText(if (showPast) "Hide past reminders" else "Past reminders (${pastSorted.size})") { showPast = !showPast }
                }
            }
            if (showPast) pastSorted.forEach { t ->
                item(key = t.id) { Animated { ReminderRow(s, t, today, muted = true) { nav.go(Screen.Detail(t.id)) } } }
            }
        }
        if (archived.isNotEmpty()) {
            item(key = "lbl-archived") {
                Animated {
                    ToggleText(if (showArchived) "Hide archived" else "Show archived (${archived.size})") { showArchived = !showArchived }
                }
            }
            if (showArchived) archived.forEach { t ->
                item(key = t.id) {
                    Animated {
                        if (t.type == TaskType.ONE_OFF) ReminderRow(s, t, today, muted = true) { nav.go(Screen.Detail(t.id)) }
                        else HabitRow(s, t, today) { nav.go(Screen.Detail(t.id)) }
                    }
                }
            }
        }
    }
}

/** List item root that fades in/out and glides when rows move (archive, toggles, time changes). */
@Composable
private fun LazyItemScope.Animated(content: @Composable () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .animateItem(
                fadeInSpec = tween(220),
                placementSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow),
                fadeOutSpec = tween(160),
            ),
    ) { content() }
}

@Composable
private fun ToggleText(text: String, onClick: () -> Unit) {
    Text(
        text,
        style = T.small.copy(color = C.Ember, fontWeight = FontWeight.SemiBold),
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = onClick).padding(vertical = 12.dp),
    )
}

@Composable
private fun HabitRow(s: AppState, t: Task, today: Long, onClick: () -> Unit) {
    val streak = Rules.streak(s, t, today)
    Card(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(t.title, style = T.body.copy(color = if (t.archived) C.Muted else C.Text))
                val meta = "${Clock.time(t.minuteOfDay)} · ${Rules.repeatLabel(t)} · ${t.profile.label}"
                val quiet = !t.archived && Clock.inQuiet(t.minuteOfDay, s.settings.quietStart, s.settings.quietEnd)
                Text(
                    buildAnnotatedString {
                        append(meta)
                        // Its nags would be paused until quiet hours end: say so where it's set.
                        if (quiet) withStyle(SpanStyle(color = C.Ember)) { append(" · in quiet hours") }
                    },
                    style = T.small,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Flame(16.dp, if (streak > 0) C.Ember else C.Muted)
                Spacer(Modifier.width(4.dp))
                Text("$streak", style = T.h3.copy(fontSize = 18.sp))
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            DayDots((6 downTo 0).map { Rules.cell(s, t, today - it, today) })
            Spacer(Modifier.weight(1f))
            if (t.repeat == RepeatKind.X_PER_WEEK) {
                Text("${Rules.doneInWeek(s, t, today)} of ${t.perWeek} this week", style = T.small.copy(fontSize = 12.sp))
            } else {
                Text(Rules.streakUnit(t, streak), style = T.small.copy(fontSize = 12.sp))
            }
        }
    }
}

/** A one-off reminder: title and when. Past (muted) rows also say how it ended. */
@Composable
private fun ReminderRow(s: AppState, t: Task, today: Long, muted: Boolean, onClick: () -> Unit) {
    val whenText = "${relDay(t.startDay, today)} · ${Clock.time(t.minuteOfDay)}"
    val sub = if (muted) {
        val outcome = latestRecord(s, t)?.let { outcomeLabel(it.outcome) } ?: "No answer"
        "$outcome · $whenText"
    } else whenText
    Card(onClick = onClick) {
        Text(t.title, style = T.body.copy(color = if (muted) C.Muted else C.Text))
        Text(sub, style = T.small)
    }
}

// ---- Stats ---------------------------------------------------------------------------------

private enum class Range(val chip: String, val keptLabel: String, val doneLabel: String) {
    WEEK("Week", "Kept this week", "Done / due"),
    DAYS30("30 days", "Kept · 30 days", "Done / due · 30d"),
    ALL("All time", "Kept · all time", "Done / due · all");

    fun from(today: Long): Long = when (this) {
        WEEK -> Clock.weekStart(today)
        DAYS30 -> today - 29
        ALL -> Long.MIN_VALUE
    }

    fun keptLine(k: Int, d: Int): String = when (this) {
        WEEK -> if (d == 0) "Nothing due yet this week" else "$k of $d kept this week"
        DAYS30 -> if (d == 0) "Nothing due in the last 30 days" else "$k of $d kept in the last 30 days"
        ALL -> if (d == 0) "Nothing due yet" else "$k of $d kept all time"
    }
}

private val WEEK_LABEL = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)

@Composable
fun StatsScreen(s: AppState, now: Long, nav: Nav) {
    val today = Clock.today(now)
    var range by rememberSaveable { mutableStateOf(Range.WEEK) }
    val from = range.from(today)
    val (kept, due) = Rules.kept(s, from, today)
    val reasons = Rules.reasons(s)
    val total = reasons.sumOf { it.second }.coerceAtLeast(1)
    val habits = s.tasks.filter { !it.archived && it.type == TaskType.HABIT }
    val anyHabitRecords = s.records.keys.any { k ->
        val id = k.substringBefore('|')
        s.tasks.any { it.id == id && it.type == TaskType.HABIT }
    }
    if (habits.isEmpty() && !anyHabitRecords) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 140.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { Text("Stats", style = T.h1.copy(fontSize = 40.sp)) }
            item { StatsEmptyCard(nav) }
        }
        return
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 140.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { Text("Stats", style = T.h1.copy(fontSize = 40.sp)) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Range.entries.forEach { r -> ChoiceChip(r.chip, range == r, Modifier.weight(1f)) { range = r } }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatTile(if (due == 0) "—" else "${kept * 100 / due}%", range.keptLabel, Modifier.weight(1f))
                StatTile("${Rules.perfectDays(s, today)}", "Perfect days · all time", Modifier.weight(1f))
                StatTile("$kept/$due", range.doneLabel, Modifier.weight(1f))
            }
        }
        item { WeeksCard(s, today) }
        item {
            Card {
                Text("Why you skip · all time", style = T.body.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold))
                Spacer(Modifier.height(10.dp))
                if (reasons.isEmpty()) Text("No skip reasons yet. Good.", style = T.small)
                reasons.take(4).forEachIndexed { i, (label, n) ->
                    ReasonBar(label, n * 100 / total, listOf(C.Ember, C.EmberDeep, C.EmberDim, C.Line2)[i])
                }
            }
        }
        if (habits.isNotEmpty()) item { SectionLabel("Habits") }
        habits.forEach { t ->
            item(key = t.id) {
                val st = Rules.streak(s, t, today)
                val (k, d) = Rules.kept(s, from, today, t.id)
                Card(onClick = { nav.go(Screen.Detail(t.id)) }, padding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(t.title, style = T.body)
                            Text(range.keptLine(k, d), style = T.small)
                        }
                        Flame(16.dp, if (st > 0) C.Ember else C.Muted)
                        Spacer(Modifier.width(4.dp))
                        Text("$st", style = T.h3.copy(fontSize = 18.sp))
                    }
                }
            }
        }
    }
}

/** Nothing to chart yet: say what will show up here and offer the first step. */
@Composable
private fun StatsEmptyCard(nav: Nav) {
    Card(color = C.S2) {
        Flame(32.dp)
        Spacer(Modifier.height(10.dp))
        Text("No stats yet", style = T.h2)
        Spacer(Modifier.height(4.dp))
        Text(
            "Add a habit and answer a few nags. Streaks, kept % and weekly bars show up here.",
            style = T.small.copy(fontSize = 14.sp),
        )
        Spacer(Modifier.height(16.dp))
        PrimaryButton("Add a habit", Modifier.fillMaxWidth()) { nav.go(Screen.Edit(null)) }
    }
}

/** Kept % for each of the last 8 weeks, oldest first. Computed on demand from records. */
@Composable
private fun WeeksCard(s: AppState, today: Long) {
    val maxBar = 80.dp
    val thisWeek = Clock.weekStart(today)
    val weeks = (7 downTo 0).map { back ->
        val ws = thisWeek - back * 7
        val (k, d) = Rules.kept(s, ws, minOf(ws + 6, today))
        Triple(ws, k, d)
    }
    Card {
        Text("Last 8 weeks", style = T.body.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold))
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
            weeks.forEach { (ws, k, d) ->
                val pct = if (d == 0) -1 else k * 100 / d
                val label = LocalDate.ofEpochDay(ws).format(WEEK_LABEL)
                val color: Color = when {
                    pct < 0 -> C.Line2
                    ws == thisWeek -> C.Ember
                    else -> C.EmberDim
                }
                Column(
                    Modifier.weight(1f).semantics {
                        contentDescription = if (pct < 0) "Week of $label: nothing due" else "Week of $label: $pct% kept"
                    },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(if (pct < 0) "" else "$pct%", style = T.small.copy(fontSize = 10.sp), maxLines = 1)
                    Spacer(Modifier.height(4.dp))
                    Box(Modifier.height(maxBar).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                        val h = if (pct <= 0) 3.dp else maxBar * (pct / 100f)
                        Box(Modifier.fillMaxWidth().height(h).clip(RoundedCornerShape(4.dp)).background(color))
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(label, style = T.small.copy(fontSize = 10.sp), maxLines = 1, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

@Composable
private fun ReasonBar(label: String, pct: Int, color: Color) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = T.small.copy(color = C.Text), modifier = Modifier.width(118.dp), maxLines = 1)
        Box(Modifier.weight(1f)) { Bar(pct / 100f, color) }
        Text("$pct%", style = T.small, modifier = Modifier.padding(start = 10.dp).width(40.dp))
    }
}

// ---- Detail --------------------------------------------------------------------------------

@Composable
fun DetailScreen(s: AppState, now: Long, id: String, nav: Nav) {
    val t = s.tasks.firstOrNull { it.id == id }
    if (t == null) { LaunchedEffect(id) { nav.back() }; return }
    val today = Clock.today(now)
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 20.dp, end = 20.dp, top = 4.dp,
            bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 48.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            TopBar(onBack = { nav.back() }) {
                IconButton(onClick = { nav.go(Screen.Edit(t.id)) }, modifier = Modifier.clip(CircleShape).background(C.S2).size(44.dp)) {
                    Icon(Icons.Filled.Edit, contentDescription = "Edit", tint = C.Text)
                }
            }
        }
        if (t.archived) item(key = "archived") { ArchivedCard(t) }
        item {
            Text(t.title, style = T.h1.copy(fontSize = 32.sp))
            Text("${Rules.repeatLabel(t)} at ${Clock.time(t.minuteOfDay)} · ${t.profile.label}", style = T.small.copy(fontSize = 14.sp))
        }
        if (t.type == TaskType.ONE_OFF) {
            item { ReminderCard(s, t, today, nav) }
        } else {
            habitDetail(s, t, today)
        }
    }
}

/** Archived tasks never nag; history stays. One tap brings it back. */
@Composable
private fun ArchivedCard(t: Task) {
    val ctx = LocalContext.current
    Card(color = C.S2) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Archived", style = T.body.copy(fontWeight = FontWeight.SemiBold))
                Text("No nags. History is kept.", style = T.small)
            }
        }
        Spacer(Modifier.height(12.dp))
        GhostButton("Unarchive", Modifier.fillMaxWidth()) {
            Engine.archive(ctx, t.id, false)
            Toast.makeText(ctx, "Unarchived · ${t.title}", Toast.LENGTH_SHORT).show()
        }
    }
}

/** One-offs have no streak or heatmap: just when, how it went, and a quick way to set it again. */
@Composable
private fun ReminderCard(s: AppState, t: Task, today: Long, nav: Nav) {
    val upcoming = isUpcoming(s, t, today)
    val rec = latestRecord(s, t)
    val status = when {
        upcoming -> "Upcoming"
        rec != null -> outcomeLabel(rec.outcome)
        else -> "No answer"
    }
    Card {
        Text("${relDay(t.startDay, today)} · ${Clock.time(t.minuteOfDay)}", style = T.h3.copy(fontSize = 20.sp))
        Spacer(Modifier.height(4.dp))
        Text(status, style = T.body.copy(color = if (upcoming) C.Ember else C.Text))
        rec?.reason?.let {
            Spacer(Modifier.height(4.dp))
            Text("Reason: $it", style = T.small)
        }
        Spacer(Modifier.height(14.dp))
        GhostButton(if (upcoming) "Change time or day" else "Remind me again", Modifier.fillMaxWidth()) { nav.go(Screen.Edit(t.id)) }
    }
}

private fun LazyListScope.habitDetail(s: AppState, t: Task, today: Long) {
    item {
        val streak = Rules.streak(s, t, today)
        val best = maxOf(Rules.bestStreak(s, t), streak)
        Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Flame(40.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("$streak", style = T.h1.copy(fontSize = 48.sp))
                    Text(if (t.repeat == RepeatKind.X_PER_WEEK) "weeks in a row" else "in a row", style = T.small)
                }
                val isBest = streak == best && best >= 3
                Column(
                    horizontalAlignment = Alignment.End,
                    modifier = if (isBest) Modifier.semantics(mergeDescendants = true) {
                        contentDescription = "$best, best streak. Current streak is your best"
                    } else Modifier,
                ) {
                    Text("Best", style = T.small)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (isBest) {
                            Flame(12.dp, C.Ember)
                            Spacer(Modifier.width(4.dp))
                        }
                        Text("$best", style = T.h2.copy(fontSize = 24.sp))
                    }
                }
            }
        }
    }
    item {
        val (k, d) = Rules.kept(s, today - 29, today, t.id)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile(if (d == 0) "—" else "${k * 100 / d}%", "Kept · 30 days", Modifier.weight(1f))
            StatTile("${Rules.skipsLeft(s, t.id, today)}", "Skips left", Modifier.weight(1f))
            StatTile(
                if (t.repeat == RepeatKind.X_PER_WEEK) "${Rules.doneInWeek(s, t, today)}/${t.perWeek}" else Clock.hm(t.minuteOfDay),
                if (t.repeat == RepeatKind.X_PER_WEEK) "This week" else Clock.ampm(t.minuteOfDay).ifEmpty { "Daily time" },
                Modifier.weight(1f),
            )
        }
    }
    item { Heatmap(s, t, today) }
    patternsFor(s, t, today)?.let { p -> item(key = "patterns") { PatternsCard(t, p) } }
    item {
        val reasons = Rules.reasons(s, t.id)
        val total = reasons.sumOf { it.second }.coerceAtLeast(1)
        Card {
            Text("Why you skip it", style = T.body.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold))
            Spacer(Modifier.height(10.dp))
            if (reasons.isEmpty()) Text("Nothing yet.", style = T.small)
            reasons.take(4).forEachIndexed { i, (label, n) ->
                ReasonBar(label, n * 100 / total, listOf(C.Ember, C.EmberDeep, C.EmberDim, C.Line2)[i])
            }
        }
    }
}

// ---- Patterns -------------------------------------------------------------------------------

private const val PATTERN_DAYS = 60

/** What the last [PATTERN_DAYS] days say about a habit. Null fields = not enough signal. */
private data class HabitPatterns(
    /** Median minutes done after (+) / before (-) the nag. */
    val medianOffset: Int?,
    /** ISO weekday that slips most, with (missed, answered) on it. */
    val slipDay: Int?,
    val slipMissed: Int,
    val slipTotal: Int,
)

/** Null when neither the timing nor the weekday line has anything worth saying. */
private fun patternsFor(s: AppState, t: Task, today: Long): HabitPatterns? {
    if (t.type != TaskType.HABIT) return null
    val from = today - PATTERN_DAYS
    val to = today - 1
    val median = Patterns.timing(s, t, from, to)?.first
    var slip: Pair<Int, Pair<Int, Int>>? = null
    if (t.repeat != RepeatKind.X_PER_WEEK) {
        val byDay = Patterns.missByWeekday(s, t, from, to)
        val allMissed = byDay.values.sumOf { it.first }
        val allTotal = byDay.values.sumOf { it.second }
        if (allTotal > 0) {
            val overall = allMissed.toDouble() / allTotal
            slip = byDay.entries
                .filter { (_, kd) ->
                    val (k, d) = kd
                    val rate = k.toDouble() / d
                    d >= 3 && rate >= 0.4 && rate >= 2 * overall
                }
                .maxWithOrNull(compareBy<Map.Entry<Int, Pair<Int, Int>>> { it.value.first.toDouble() / it.value.second }.thenBy { it.value.first })
                ?.let { it.key to it.value }
        }
    }
    if (median == null && slip == null) return null
    return HabitPatterns(median, slip?.first, slip?.second?.first ?: 0, slip?.second?.second ?: 0)
}

private fun wrapMinute(m: Int): Int = ((m % 1440) + 1440) % 1440

@Composable
private fun PatternsCard(t: Task, p: HabitPatterns) {
    val ctx = LocalContext.current
    val emphasis = SpanStyle(color = C.Ember, fontWeight = FontWeight.SemiBold)
    Card {
        Text("Patterns · $PATTERN_DAYS days", style = T.body.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold))
        Spacer(Modifier.height(10.dp))
        p.medianOffset?.let { median ->
            val usual = Clock.time(wrapMinute(t.minuteOfDay + median))
            val line = when {
                abs(median) <= 5 -> buildAnnotatedString {
                    append("Usually done ")
                    withStyle(emphasis) { append("right on time") }
                }
                else -> buildAnnotatedString {
                    append("Usually done ")
                    withStyle(emphasis) { append(usual) }
                    append(" · ${abs(median)} min ${if (median > 0) "after" else "before"} the nag")
                }
            }
            Text(line, style = T.small)
            val target = (((t.minuteOfDay + median) / 5.0).roundToInt() * 5).coerceIn(0, 1435)
            if (median >= 20 && !t.archived && target != t.minuteOfDay) {
                val label = Clock.time(target)
                Spacer(Modifier.height(10.dp))
                GhostButton("Move to $label", Modifier.fillMaxWidth()) {
                    Engine.save(ctx, t.copy(minuteOfDay = target))
                    Toast.makeText(ctx, "Moved to $label", Toast.LENGTH_SHORT).show()
                }
            }
        }
        p.slipDay?.let { dow ->
            if (p.medianOffset != null) Spacer(Modifier.height(8.dp))
            val name = DayOfWeek.of(dow).getDisplayName(java.time.format.TextStyle.FULL, Locale.ENGLISH) + "s"
            Text(
                buildAnnotatedString {
                    append("Slips most on ")
                    withStyle(emphasis) { append(name) }
                    append(": ${p.slipMissed} of ${p.slipTotal} missed")
                },
                style = T.small,
            )
        }
    }
}

// ---- Heatmap + past-day fixes --------------------------------------------------------------

/** The record a fix on [day] would touch — same key choice as [Corrections.setRecord]. */
private fun recordForFix(s: AppState, t: Task, day: Long): Record? {
    val prefix = "${t.id}|$day|"
    val keys = s.records.keys.filter { it.startsWith(prefix) }
    val key = keys.firstOrNull { it.removePrefix(prefix).toIntOrNull() == t.minuteOfDay } ?: keys.firstOrNull()
    return key?.let { s.records[it] }
}

/** Spoken state of a heatmap cell. */
private fun cellLabel(c: Rules.Cell): String = when (c) {
    Rules.Cell.DONE -> "Done"
    Rules.Cell.LATE -> "Done late"
    Rules.Cell.SKIPPED -> "Skipped"
    Rules.Cell.MISSED -> "Missed"
    Rules.Cell.NONE -> "Not due"
    Rules.Cell.PENDING -> "Today"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Heatmap(s: AppState, t: Task, today: Long) {
    val weeks = 15
    val start = Clock.weekStart(today) - (weeks - 1) * 7
    val ctx = LocalContext.current
    var fixing by remember { mutableStateOf<Long?>(null) }
    val firstFixable = maxOf(t.startDay, Clock.today(t.createdAt))
    fun fixable(day: Long): Boolean =
        !t.archived && day < today && day >= firstFixable &&
            (Rules.isScheduled(t, day) || s.records.keys.any { it.startsWith("${t.id}|$day|") })
    val doneCount = s.records.count { (k, r) ->
        k.startsWith("${t.id}|") && (r.outcome == Outcome.DONE || r.outcome == Outcome.LATE)
    }
    Card {
        Row {
            Text("Last $weeks weeks", style = T.body.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold), modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(12.dp))
        Row {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(end = 6.dp)) {
                (1..7).forEach { dow ->
                    Box(Modifier.size(14.dp), contentAlignment = Alignment.Center) {
                        Text(if (dow % 2 == 1) Rules.dayLetter(dow) else "", style = T.small.copy(fontSize = 9.sp))
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                (0 until weeks).forEach { w ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        (0 until 7).forEach { i ->
                            val day = start + w * 7 + i
                            if (day > today) {
                                Box(Modifier.size(14.dp))
                            } else {
                                val cell = Rules.cell(s, t, day, today)
                                val description = "${Clock.shortDay(day)}: ${cellLabel(cell)}"
                                val base = Modifier.semantics { contentDescription = description }
                                Box(
                                    if (fixable(day)) {
                                        base
                                            .clip(RoundedCornerShape(4.dp))
                                            .clickable(onClickLabel = "Fix ${Clock.shortDay(day)}", role = Role.Button) { fixing = day }
                                    } else base,
                                ) { CellBox(cell, 14.dp, 4.dp) }
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Legend(Rules.Cell.DONE, "Done"); Legend(Rules.Cell.LATE, "Late"); Legend(Rules.Cell.SKIPPED, "Skip")
            Legend(Rules.Cell.MISSED, "Missed"); Legend(Rules.Cell.PENDING, "Today")
        }
        if (!t.archived) {
            Spacer(Modifier.height(8.dp))
            Text("Tap a past day to fix it", style = T.small)
        }
        Spacer(Modifier.height(8.dp))
        Text("Done ${plural(doneCount, "time", "times")} · since ${Clock.shortDay(t.startDay)}", style = T.small)
    }

    fixing?.let { day ->
        val current = recordForFix(s, t, day)
        val xWeek = t.repeat == RepeatKind.X_PER_WEEK
        val choices: List<Pair<String, Outcome?>> =
            if (xWeek) listOf("Done" to Outcome.DONE, "Done late" to Outcome.LATE, "Clear" to null)
            else listOf("Done" to Outcome.DONE, "Done late" to Outcome.LATE, "Skipped" to Outcome.SKIPPED, "Missed" to Outcome.MISSED)
        AlertDialog(
            onDismissRequest = { fixing = null },
            containerColor = C.S2,
            title = { Text(Clock.shortDay(day), style = T.body) },
            text = {
                Column {
                    Text(
                        "Now: " + (current?.let { outcomeLabel(it.outcome) } ?: if (xWeek) "Nothing (neutral)" else "Nothing recorded"),
                        style = T.small,
                    )
                    Spacer(Modifier.height(8.dp))
                    choices.forEach { (label, outcome) ->
                        val selected = if (outcome == null) current == null else current?.outcome == outcome
                        TextButton(
                            onClick = {
                                fixing = null
                                Corrections.setRecord(ctx, t.id, day, outcome)
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                label,
                                color = if (selected) C.Ember else C.Text,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { fixing = null }) { Text("Cancel", color = C.Muted) } },
        )
    }
}

@Composable
private fun Legend(c: Rules.Cell, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        CellBox(c, 10.dp, 3.dp)
        Spacer(Modifier.width(4.dp))
        Text(label, style = T.small.copy(fontSize = 11.sp))
    }
}
