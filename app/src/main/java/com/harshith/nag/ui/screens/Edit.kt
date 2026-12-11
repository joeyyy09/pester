package com.harshith.nag.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.harshith.nag.data.AppState
import com.harshith.nag.data.Profile
import com.harshith.nag.data.RepeatKind
import com.harshith.nag.data.Task
import com.harshith.nag.data.TaskType
import com.harshith.nag.engine.Clock
import com.harshith.nag.engine.Engine
import com.harshith.nag.engine.Rules
import com.harshith.nag.ui.Card
import com.harshith.nag.ui.ChoiceChip
import com.harshith.nag.ui.GhostButton
import com.harshith.nag.ui.Nav
import com.harshith.nag.ui.PrimaryButton
import com.harshith.nag.ui.SectionLabel
import com.harshith.nag.ui.TopBar
import com.harshith.nag.ui.theme.C
import com.harshith.nag.ui.theme.T
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditScreen(s: AppState, id: String?, nav: Nav) {
    val ctx = LocalContext.current
    val existing = s.tasks.firstOrNull { it.id == id }
    val today = Clock.today()

    var title by remember { mutableStateOf(existing?.title ?: "") }
    var type by remember { mutableStateOf(existing?.type ?: TaskType.HABIT) }
    var minute by remember { mutableIntStateOf(existing?.minuteOfDay ?: -1) }
    var repeat by remember { mutableStateOf(existing?.repeat ?: RepeatKind.DAILY) }
    var days by remember { mutableStateOf(existing?.days ?: emptySet()) }
    var everyN by remember { mutableIntStateOf(existing?.everyN ?: 2) }
    var perWeek by remember { mutableIntStateOf(existing?.perWeek ?: 3) }
    var profile by remember { mutableStateOf(existing?.profile ?: Profile.STANDARD) }
    var startDay by remember { mutableLongStateOf(existing?.startDay ?: today) }
    var pickTime by remember { mutableStateOf(false) }
    var pickDate by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    val valid = title.isNotBlank() && minute >= 0 && !(type == TaskType.HABIT && repeat == RepeatKind.DAYS && days.isEmpty())
    val inQuiet = minute >= 0 && Clock.inQuiet(minute, s.settings.quietStart, s.settings.quietEnd)
    // Only a hint, never a block: the engine already handles a passed time. Quiet-hours note wins.
    val passedToday = !inQuiet && minute >= 0 && startDay == today && minute <= Clock.minuteNow()
    val oneOffPassed = passedToday && type == TaskType.ONE_OFF
    val habitPassed = passedToday && type == TaskType.HABIT && existing == null && Rules.isScheduled(
        Task(
            id = "", title = "", type = type, repeat = repeat, days = days, everyN = everyN, perWeek = perWeek,
            minuteOfDay = minute, startDay = startDay, createdAt = 0L,
        ),
        today,
    )

    Column(Modifier.fillMaxSize().imePadding()) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TopBar(if (existing == null) (if (type == TaskType.HABIT) "New habit" else "New reminder") else "Edit", onBack = { nav.back() })

            OutlinedTextField(
                value = title,
                onValueChange = { title = it.take(60) },
                label = { Text("What do you want to be nagged about?") },
                placeholder = { Text("e.g. Gym — push day") },
                singleLine = true,
                textStyle = T.body.copy(fontSize = 18.sp),
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = C.Ember, unfocusedBorderColor = C.Line2, cursorColor = C.Ember,
                    focusedLabelColor = C.Ember, unfocusedLabelColor = C.Muted,
                    focusedTextColor = C.Text, unfocusedTextColor = C.Text, focusedPlaceholderColor = C.Muted,
                    unfocusedPlaceholderColor = C.Muted,
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            if (existing == null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoiceChip("Habit", type == TaskType.HABIT, Modifier.weight(1f)) { type = TaskType.HABIT }
                    ChoiceChip("One-off", type == TaskType.ONE_OFF, Modifier.weight(1f)) { type = TaskType.ONE_OFF }
                }
            }

            Card(onClick = { pickTime = true }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Time", style = T.body, modifier = Modifier.weight(1f))
                    Text(if (minute < 0) "Pick a time" else Clock.time(minute), style = T.h3.copy(color = if (minute < 0) C.Muted else C.Ember))
                }
                AnimatedVisibility(inQuiet) {
                    Text(
                        "Inside quiet hours (${Clock.time(s.settings.quietStart)}–${Clock.time(s.settings.quietEnd)}) — this won't nag you. Pick another time or edit quiet hours.",
                        style = T.small.copy(color = C.Ember),
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                AnimatedVisibility(oneOffPassed) {
                    Text(
                        if (Clock.minuteNow() - minute < 120) "That time has already passed today, so it will remind you right away."
                        else "That time passed over two hours ago, so it won't nag. Tick it off from Today.",
                        style = T.small.copy(color = C.Ember),
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                AnimatedVisibility(habitPassed) {
                    Text(
                        "Already passed today. The first nag is the next time it's due.",
                        style = T.small.copy(color = C.Ember),
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }

            if (type == TaskType.ONE_OFF) {
                Card(onClick = { pickDate = true }) {
                    Row {
                        Text("Day", style = T.body, modifier = Modifier.weight(1f))
                        Text(if (startDay == today) "Today" else Clock.shortDay(startDay), style = T.h3.copy(color = C.Ember))
                    }
                }
            } else {
                SectionLabel("Repeat")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoiceChip("Daily", repeat == RepeatKind.DAILY, Modifier.weight(1f)) { repeat = RepeatKind.DAILY }
                    ChoiceChip("Specific days", repeat == RepeatKind.DAYS, Modifier.weight(1.4f)) { repeat = RepeatKind.DAYS }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoiceChip("Every N days", repeat == RepeatKind.EVERY_N, Modifier.weight(1f)) { repeat = RepeatKind.EVERY_N }
                    ChoiceChip("X times a week", repeat == RepeatKind.X_PER_WEEK, Modifier.weight(1f)) { repeat = RepeatKind.X_PER_WEEK }
                }
                when (repeat) {
                    RepeatKind.DAYS -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        (1..7).forEach { d ->
                            val on = d in days
                            Box(
                                Modifier.weight(1f).size(44.dp).clip(CircleShape)
                                    .background(if (on) C.Ember else C.S1)
                                    .clickable(role = Role.Checkbox) { days = if (on) days - d else days + d },
                                contentAlignment = Alignment.Center,
                            ) { Text(Rules.dayLetter(d), style = T.button.copy(color = if (on) C.Bg else C.Text)) }
                        }
                    }
                    RepeatKind.EVERY_N -> Stepper("Every", everyN, 2..30, "days") { everyN = it }
                    RepeatKind.X_PER_WEEK -> {
                        Stepper("", perWeek, 1..6, "times a week") { perWeek = it }
                        Text(
                            "Nags every day at this time until you've done it $perWeek× that week, then rests until Monday. Streak counts weeks.",
                            style = T.small,
                        )
                    }
                    RepeatKind.DAILY -> {}
                }
                Card(onClick = { pickDate = true }) {
                    Row {
                        Text("Starts", style = T.body, modifier = Modifier.weight(1f))
                        Text(if (startDay == today) "Today" else Clock.shortDay(startDay), style = T.body.copy(color = C.Muted))
                    }
                }
            }

            SectionLabel("How hard should it nag?")
            Profile.entries.forEach { p ->
                val on = p == profile
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                        .background(C.S1)
                        .border(2.dp, if (on) C.Ember else C.S1, RoundedCornerShape(16.dp))
                        .clickable(role = Role.RadioButton) { profile = p }
                        .padding(16.dp),
                ) {
                    Text(p.label, style = T.body.copy(fontWeight = FontWeight.SemiBold, color = if (on) C.Ember else C.Text))
                    Text(p.summary, style = T.small)
                }
            }

            if (existing != null) {
                SectionLabel("Danger zone")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GhostButton(if (existing.archived) "Unarchive" else "Archive", Modifier.weight(1f)) {
                        Engine.archive(ctx, existing.id, !existing.archived); nav.back()
                    }
                    GhostButton("Delete", Modifier.weight(1f), border = C.Red, fg = C.Red) { confirmDelete = true }
                }
                Text("Archive hides it and keeps its history. Delete removes it and its history for good.", style = T.small)
            }
            Spacer(Modifier.height(12.dp))
        }

        Box(Modifier.fillMaxWidth().background(C.Bg).navigationBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp)) {
            PrimaryButton(if (existing == null) "Save" else "Save changes", enabled = valid) {
                val t = Task(
                    id = existing?.id ?: UUID.randomUUID().toString(),
                    title = title.trim(),
                    type = type,
                    repeat = repeat,
                    days = days,
                    everyN = everyN,
                    perWeek = perWeek,
                    minuteOfDay = minute,
                    profile = profile,
                    startDay = startDay,
                    archived = existing?.archived ?: false,
                    createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                )
                Engine.save(ctx, t)
                nav.back()
            }
        }
    }

    if (pickTime) {
        val st = rememberTimePickerState(
            initialHour = if (minute >= 0) minute / 60 else 18,
            initialMinute = if (minute >= 0) minute % 60 else 30,
            is24Hour = android.text.format.DateFormat.is24HourFormat(ctx),
        )
        AlertDialog(
            onDismissRequest = { pickTime = false },
            containerColor = C.S2,
            confirmButton = { TextButton(onClick = { minute = st.hour * 60 + st.minute; pickTime = false }) { Text("OK", color = C.Ember) } },
            dismissButton = { TextButton(onClick = { pickTime = false }) { Text("Cancel", color = C.Muted) } },
            text = {
                TimePicker(
                    state = st,
                    colors = TimePickerDefaults.colors(
                        clockDialColor = C.S1, selectorColor = C.Ember, timeSelectorSelectedContainerColor = C.Ember,
                        timeSelectorSelectedContentColor = C.Bg, timeSelectorUnselectedContainerColor = C.S1,
                        timeSelectorUnselectedContentColor = C.Text, periodSelectorSelectedContainerColor = C.Ember,
                        periodSelectorSelectedContentColor = C.Bg, periodSelectorUnselectedContentColor = C.Muted,
                        clockDialSelectedContentColor = C.Bg, clockDialUnselectedContentColor = C.Text,
                        periodSelectorBorderColor = C.Line2,
                    ),
                )
            },
        )
    }

    if (pickDate) {
        val ds = rememberDatePickerState(initialSelectedDateMillis = startDay * 86_400_000L)
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                TextButton(onClick = {
                    ds.selectedDateMillis?.let { startDay = maxOf(it / 86_400_000L, if (existing == null) today else Long.MIN_VALUE) }
                    pickDate = false
                }) { Text("OK", color = C.Ember) }
            },
            dismissButton = { TextButton(onClick = { pickDate = false }) { Text("Cancel", color = C.Muted) } },
        ) { DatePicker(state = ds) }
    }

    if (confirmDelete && existing != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = C.S2,
            title = { Text("Delete “${existing.title}”?", style = T.h3) },
            text = { Text("This removes the habit, its streak and all of its history. This can't be undone.", style = T.small.copy(fontSize = 14.sp)) },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; Engine.delete(ctx, existing.id); nav.tab(com.harshith.nag.ui.Screen.Habits) }) {
                    Text("Delete forever", color = C.Red)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Keep it", color = C.Text) } },
        )
    }
}

@Composable
fun Stepper(prefix: String, value: Int, range: IntRange, suffix: String, onChange: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(C.S1).padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StepBtn("−", value > range.first) { onChange(value - 1) }
        Text(
            listOf(prefix, "$value", suffix).filter { it.isNotEmpty() }.joinToString(" "),
            style = T.body, modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        StepBtn("+", value < range.last) { onChange(value + 1) }
    }
}

@Composable
private fun StepBtn(label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(CircleShape).background(C.S3).clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(label, style = T.h3.copy(color = if (enabled) C.Text else C.Muted)) }
}
