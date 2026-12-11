package com.harshith.nag.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.harshith.nag.data.AppState
import com.harshith.nag.data.RepeatKind
import com.harshith.nag.data.Task
import com.harshith.nag.engine.Clock
import com.harshith.nag.engine.Rules
import com.harshith.nag.ui.Bar
import com.harshith.nag.ui.Card
import com.harshith.nag.ui.CellBox
import com.harshith.nag.ui.DayDots
import com.harshith.nag.ui.Flame
import com.harshith.nag.ui.Nav
import com.harshith.nag.ui.Screen
import com.harshith.nag.ui.SectionLabel
import com.harshith.nag.ui.StatTile
import com.harshith.nag.ui.TopBar
import com.harshith.nag.ui.theme.C
import com.harshith.nag.ui.theme.T

@Composable
fun HabitsScreen(s: AppState, now: Long, nav: Nav) {
    val today = Clock.today(now)
    var showArchived by remember { mutableStateOf(false) }
    val active = s.tasks.filter { !it.archived }.sortedBy { it.minuteOfDay }
    val archived = s.tasks.filter { it.archived }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 180.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Text("Habits", style = T.h1.copy(fontSize = 40.sp))
            Text(
                "${active.size} active" + if (archived.isNotEmpty()) " · ${archived.size} archived" else "",
                style = T.small,
            )
        }
        if (active.isEmpty()) {
            item { EmptyState { nav.go(Screen.Edit(null)) } }
        }
        active.forEach { t -> item(key = t.id) { HabitRow(s, t, today) { nav.go(Screen.Detail(t.id)) } } }
        if (archived.isNotEmpty()) {
            item {
                Text(
                    if (showArchived) "Hide archived" else "Show archived (${archived.size})",
                    style = T.small.copy(color = C.Ember, fontWeight = FontWeight.SemiBold),
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { showArchived = !showArchived }.padding(vertical = 12.dp),
                )
            }
            if (showArchived) archived.forEach { t -> item(key = t.id) { HabitRow(s, t, today) { nav.go(Screen.Detail(t.id)) } } }
        }
    }
}

@Composable
private fun HabitRow(s: AppState, t: Task, today: Long, onClick: () -> Unit) {
    val streak = Rules.streak(s, t, today)
    Card(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(t.title, style = T.body.copy(color = if (t.archived) C.Muted else C.Text))
                Text("${Clock.time(t.minuteOfDay)} · ${Rules.repeatLabel(t)} · ${t.profile.label}", style = T.small)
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

@Composable
fun StatsScreen(s: AppState, now: Long, nav: Nav) {
    val today = Clock.today(now)
    val (kept, due) = Rules.keptThisWeek(s, today)
    val reasons = Rules.reasons(s)
    val total = reasons.sumOf { it.second }.coerceAtLeast(1)
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 140.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { Text("Stats", style = T.h1.copy(fontSize = 40.sp)) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatTile(if (due == 0) "—" else "${kept * 100 / due}%", "Kept this week", Modifier.weight(1f))
                StatTile("${Rules.perfectDays(s, today)}", "Perfect days", Modifier.weight(1f))
                StatTile("$kept/$due", "Done / due", Modifier.weight(1f))
            }
        }
        item {
            Card {
                Text("Why you skip", style = T.body.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold))
                Spacer(Modifier.height(10.dp))
                if (reasons.isEmpty()) Text("No skip reasons yet. Good.", style = T.small)
                reasons.take(4).forEachIndexed { i, (label, n) ->
                    ReasonBar(label, n * 100 / total, listOf(C.Ember, C.EmberDeep, C.EmberDim, C.Line2)[i])
                }
            }
        }
        item { SectionLabel("Habits") }
        s.tasks.filter { !it.archived }.forEach { t ->
            item(key = t.id) {
                val st = Rules.streak(s, t, today)
                val (k, d) = Rules.keptThisWeek(s, today, t.id)
                Card(onClick = { nav.go(Screen.Detail(t.id)) }, padding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(t.title, style = T.body)
                            Text(if (d == 0) "Nothing due yet this week" else "$k of $d kept this week", style = T.small)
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

@Composable
private fun ReasonBar(label: String, pct: Int, color: androidx.compose.ui.graphics.Color) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = T.small.copy(color = C.Text), modifier = Modifier.width(118.dp), maxLines = 1)
        Box(Modifier.weight(1f)) { Bar(pct / 100f, color) }
        Text("$pct%", style = T.small, modifier = Modifier.padding(start = 10.dp).width(40.dp))
    }
}

@Composable
fun DetailScreen(s: AppState, now: Long, id: String, nav: Nav) {
    val t = s.tasks.firstOrNull { it.id == id }
    if (t == null) { LaunchedEffect(id) { nav.back() }; return }
    val today = Clock.today(now)
    val streak = Rules.streak(s, t, today)
    val best = maxOf(Rules.bestStreak(s, t), streak)
    val (k, d) = Rules.keptThisWeek(s, today, t.id)
    val reasons = Rules.reasons(s, t.id)
    val total = reasons.sumOf { it.second }.coerceAtLeast(1)
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            TopBar(onBack = { nav.back() }) {
                IconButton(onClick = { nav.go(Screen.Edit(t.id)) }, modifier = Modifier.clip(CircleShape).background(C.S2).size(44.dp)) {
                    Icon(Icons.Filled.Edit, contentDescription = "Edit", tint = C.Text)
                }
            }
        }
        item {
            Text(t.title, style = T.h1.copy(fontSize = 32.sp))
            Text("${Rules.repeatLabel(t)} at ${Clock.time(t.minuteOfDay)} · ${t.profile.label}", style = T.small.copy(fontSize = 14.sp))
        }
        item {
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Flame(40.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("$streak", style = T.h1.copy(fontSize = 48.sp))
                        Text(if (t.repeat == RepeatKind.X_PER_WEEK) "weeks in a row" else "in a row", style = T.small)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("Best", style = T.small)
                        Text("$best", style = T.h2.copy(fontSize = 24.sp))
                    }
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatTile(if (d == 0) "—" else "${k * 100 / d}%", "Kept this week", Modifier.weight(1f))
                StatTile("${Rules.skipsLeft(s, t.id, today)}", "Skips left", Modifier.weight(1f))
                StatTile(
                    if (t.repeat == RepeatKind.X_PER_WEEK) "${Rules.doneInWeek(s, t, today)}/${t.perWeek}" else Clock.hm(t.minuteOfDay),
                    if (t.repeat == RepeatKind.X_PER_WEEK) "This week" else Clock.ampm(t.minuteOfDay),
                    Modifier.weight(1f),
                )
            }
        }
        item { Heatmap(s, t, today) }
        item {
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
}

@Composable
private fun Heatmap(s: AppState, t: Task, today: Long) {
    val weeks = 15
    val start = Clock.weekStart(today) - (weeks - 1) * 7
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
                            if (day > today) Box(Modifier.size(14.dp))
                            else CellBox(Rules.cell(s, t, day, today), 14.dp, 4.dp)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Legend(Rules.Cell.DONE, "Done"); Legend(Rules.Cell.LATE, "Late"); Legend(Rules.Cell.SKIPPED, "Skip")
            Legend(Rules.Cell.MISSED, "Missed"); Legend(Rules.Cell.PENDING, "Today")
        }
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
