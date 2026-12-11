package com.harshith.nag.ui.takeover

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.harshith.nag.data.AppState
import com.harshith.nag.data.RepeatKind
import com.harshith.nag.data.Task
import com.harshith.nag.data.TaskType
import com.harshith.nag.engine.Choice
import com.harshith.nag.engine.Clock
import com.harshith.nag.engine.Rules
import com.harshith.nag.ui.ChoiceChip
import com.harshith.nag.ui.PrimaryButton
import com.harshith.nag.ui.theme.C
import com.harshith.nag.ui.theme.T

private data class Option(val id: String, val title: String, val sub: String, val enabled: Boolean, val cta: String)

/**
 * "Not today?" bottom sheet. Used by the takeover and, in advance, from the Today list.
 * [key], [day] and [minuteOfDay] identify the occurrence being answered.
 */
@Composable
internal fun NotTodaySheet(
    visible: Boolean, s: AppState, t: Task, key: String, day: Long, minuteOfDay: Int, now: Long,
    onCancel: () -> Unit, onChoose: (Choice, String?) -> Unit,
) {
    val minuteNow = Clock.minuteNow(now)
    val isX = t.type == TaskType.HABIT && t.repeat == RepeatKind.X_PER_WEEK
    // Answered for a later day (from "Coming up" on Today): the wording talks about that day.
    val future = day > Clock.today(now)
    val header = if (future) "Not on ${Clock.shortDay(day)}?" else "Not today?"
    // Answered ahead of time, "later" means later than the occurrence itself, not than now.
    // On a later day the current time is irrelevant.
    val base = if (future) minuteOfDay else maxOf(minuteNow, minuteOfDay)
    val laterChips = remember(key, minuteOfDay, future, if (future) 0 else minuteNow / 15) {
        listOf(base + 60 to "+1h", base + 120 to "+2h", 20 * 60 to "Tonight · ${Clock.time(20 * 60)}")
            .map { (m, l) -> (((m + 4) / 5) * 5) to l }
            .filter { (m, _) -> m > base + 10 && m < 24 * 60 && !Clock.inQuiet(m, s.settings.quietStart, s.settings.quietEnd) }
            .distinctBy { it.first }
    }
    val options = buildList {
        if (isX) {
            val rest = if (future) "Rest that day" else "Rest today"
            add(Option("rest", rest, "Doesn't count for or against this week", true, rest))
        } else {
            if (Rules.dueTomorrow(t, day)) {
                if (laterChips.isNotEmpty()) add(Option("later", if (future) "Later that day" else "Later today", "Pick a time · streak paused, not broken", true, "Remind me later"))
            } else {
                val move = if (future) "Move to next day" else "Move to tomorrow"
                add(Option("tomorrow", move, "${Clock.shortDay(day + 1)} at ${Clock.time(minuteOfDay)} · streak paused", true, move))
            }
            if (t.type == TaskType.HABIT) {
                val left = Rules.skipsLeft(s, t.id, day)
                add(
                    Option(
                        "skip", "Use a skip",
                        if (left > 0) "$left ${if (left == 1) "skip" else "skips"} left this week · streak survives" else "No skips left this week",
                        left > 0, "Use my skip",
                    ),
                )
            }
            // Clearing a habit ahead of time would reset its streak right now, so only offer it on the day.
            if (t.type != TaskType.HABIT) {
                add(Option("clear", "Clear it", "Remove this reminder", true, "Clear it"))
            } else if (!future) {
                add(Option("clear", "Clear it", "Gone for today · streak resets", true, "Clear it"))
            }
        }
    }
    var selected by remember(key, visible) { mutableStateOf(options.firstOrNull { it.enabled }?.id) }
    var laterMin by remember(key, visible) { mutableIntStateOf(laterChips.firstOrNull()?.first ?: -1) }
    var reason by remember(key, visible) { mutableStateOf<String?>(null) }

    AnimatedVisibility(visible, enter = fadeIn(tween(200)), exit = fadeOut(tween(200))) {
        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onCancel),
        )
    }
    AnimatedVisibility(
        visible,
        enter = slideInVertically(tween(300, easing = FastOutSlowInEasing)) { it },
        exit = slideOutVertically(tween(220)) { it },
        modifier = Modifier.fillMaxSize(),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            Column(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                    .background(C.S1)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 24.dp)
                    .semantics { paneTitle = header },
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(Modifier.align(Alignment.CenterHorizontally).size(40.dp, 5.dp).clip(CircleShape).background(C.Line2))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(header, style = T.h2)
                        val st = Rules.streak(s, t, day)
                        Text(t.title + if (st > 0) " · ${Rules.streakUnit(t, st)}" else "", style = T.small.copy(fontSize = 14.sp))
                    }
                    IconButton(onClick = onCancel, modifier = Modifier.clip(CircleShape).background(C.S3).size(44.dp)) {
                        Icon(Icons.Filled.Close, contentDescription = "Cancel", tint = C.Text)
                    }
                }
                Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    options.forEach { o ->
                        val on = o.id == selected
                        Column(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(C.S3)
                                .border(2.dp, if (on) C.Ember else Color.Transparent, RoundedCornerShape(16.dp))
                                .selectable(selected = on, enabled = o.enabled, role = Role.RadioButton) { selected = o.id }
                                .padding(16.dp),
                        ) {
                            Text(o.title, style = T.body.copy(fontWeight = FontWeight.SemiBold, color = if (o.enabled) C.Text else C.Muted))
                            Text(o.sub, style = T.small)
                            if (o.id == "later" && on) {
                                Spacer(Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    laterChips.forEach { (m, l) ->
                                        ChoiceChip(if (l.startsWith("+")) "$l · ${Clock.time(m)}" else l, laterMin == m, Modifier.weight(1f)) { laterMin = m }
                                    }
                                }
                            }
                        }
                    }
                }
                if (!isX) {
                    Text("What got in the way? (optional)", style = T.small)
                    val reasons = listOf("No time", "No energy", "Didn't want to", "Something came up")
                    reasons.chunked(2).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { r -> ChoiceChip(r, reason == r, Modifier.weight(1f)) { reason = if (reason == r) null else r } }
                        }
                    }
                }
                val opt = options.firstOrNull { it.id == selected }
                PrimaryButton(
                    when {
                        opt?.id == "later" && laterMin >= 0 -> "Remind me at ${Clock.time(laterMin)}"
                        opt != null -> opt.cta
                        else -> "Choose an option"
                    },
                    enabled = opt != null && (opt.id != "later" || laterMin >= 0),
                ) {
                    val choice = when (opt?.id) {
                        "tomorrow" -> Choice.Tomorrow
                        "later" -> Choice.Later(laterMin)
                        "skip" -> Choice.Skip
                        "rest" -> Choice.Rest
                        else -> Choice.Clear
                    }
                    onChoose(choice, if (isX) null else reason)
                }
            }
        }
    }
}
