package com.harshith.nag.ui.screens

import android.os.Build
import android.view.HapticFeedbackConstants
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.harshith.nag.data.AppState
import com.harshith.nag.data.Profile
import com.harshith.nag.data.RepeatKind
import com.harshith.nag.data.Store
import com.harshith.nag.data.Task
import com.harshith.nag.data.TaskType
import com.harshith.nag.data.occKey
import com.harshith.nag.engine.Clock
import com.harshith.nag.engine.Engine
import com.harshith.nag.engine.QuietOutcome
import com.harshith.nag.engine.Rules
import com.harshith.nag.ui.Card
import com.harshith.nag.ui.ChoiceChip
import com.harshith.nag.ui.GhostButton
import com.harshith.nag.ui.Nav
import com.harshith.nag.ui.PrimaryButton
import com.harshith.nag.ui.Screen
import com.harshith.nag.ui.SectionLabel
import com.harshith.nag.ui.TopBar
import com.harshith.nag.ui.theme.C
import com.harshith.nag.ui.theme.T
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import java.util.UUID

private const val DAY_MS = 86_400_000L

/** Saves the weekday set across rotation / process death. */
private val DaysSaver = Saver<Set<Int>, IntArray>(save = { it.toIntArray() }, restore = { it.toSet() })

/**
 * The form's starting values as a draft task (id "" and createdAt 0): what [EditScreen] compares
 * against to know whether anything changed. New tasks start blank with no time picked (-1).
 */
private fun initialDraft(existing: Task?, copySrc: Task?, today: Long): Task {
    val blank = Task(id = "", title = "", minuteOfDay = -1, startDay = today, createdAt = 0L)
    return when {
        existing != null -> {
            // A one-off from an earlier day ("Remind me again"): never start on a past day.
            val start = if (existing.type == TaskType.ONE_OFF && existing.startDay < today) {
                if (existing.minuteOfDay > Clock.minuteNow()) today else today + 1
            } else existing.startDay
            existing.copy(id = "", createdAt = 0L, archived = false, startDay = start)
        }
        copySrc != null -> copySrc.copy(
            id = "", createdAt = 0L, archived = false,
            startDay = if (copySrc.type == TaskType.ONE_OFF) maxOf(copySrc.startDay, today) else today,
            endDay = if (copySrc.type == TaskType.HABIT) copySrc.endDay else null,
        )
        else -> blank
    }
}

private const val FIVE_MIN_MS = 5 * 60_000L

/** A one-tap time for a one-off: sets [day] and [minute] on the form, nothing else. */
private data class QuickTime(val label: String, val day: Long, val minute: Int)

/**
 * Quick-time presets for a one-off, relative to [now]: "In 30 min / 1 hour / 2 hours" (rounded up to the
 * next 5 minutes, at most tomorrow), "Tonight" (until 7:30 PM) and "Tomorrow" morning. Anything inside
 * quiet hours is left out, since it would never nag.
 */
private fun quickTimes(now: Long, quietStart: Int, quietEnd: Int): List<QuickTime> {
    val today = Clock.today(now)
    val out = mutableListOf<QuickTime>()
    listOf(30 to "In 30 min", 60 to "In 1 hour", 120 to "In 2 hours").forEach { (mins, label) ->
        val raw = now + mins * 60_000L
        val target = Math.floorDiv(raw + FIVE_MIN_MS - 1, FIVE_MIN_MS) * FIVE_MIN_MS
        val day = Clock.today(target)
        if (day <= today + 1) out += QuickTime(label, day, Clock.minuteNow(target))
    }
    val tonight = 20 * 60
    if (Clock.minuteNow(now) < 19 * 60 + 30) out += QuickTime("Tonight · ${Clock.time(tonight)}", today, tonight)
    val morning = 9 * 60
    val m = if (Clock.inQuiet(morning, quietStart, quietEnd)) quietEnd else morning
    out += QuickTime("Tomorrow · ${Clock.time(m)}", today + 1, m)
    return out.filterNot { Clock.inQuiet(it.minute, quietStart, quietEnd) }.distinctBy { it.day to it.minute }
}

/** "x", "x and y", "x, y and z". */
private fun joinAnd(items: List<String>): String = when (items.size) {
    0 -> ""
    1 -> items[0]
    else -> items.dropLast(1).joinToString(", ") + " and " + items.last()
}

/** Short "when" for the save toast: when the saved task will next nag, or null if not within ~two months. */
private fun nextNagLabel(t: Task): String? {
    val st = Store.get()
    val now = System.currentTimeMillis()
    val today = Clock.today(now)
    if (st.nags.values.any { it.taskId == t.id && it.day == today && !it.quiet && it.nextAt <= now + 60_000L }) {
        return "right away"
    }
    for (d in today..today + 60) {
        val occ = Rules.occurrences(st, d).firstOrNull {
            it.task.id == t.id && st.records[it.key] == null && Clock.at(d, it.minuteOfDay) > now
        } ?: continue
        val time = Clock.time(occ.minuteOfDay)
        return when (d) {
            today -> "today at $time"
            today + 1 -> "tomorrow at $time"
            else -> "${Clock.shortDay(d)} at $time"
        }
    }
    return null
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EditScreen(s: AppState, id: String?, nav: Nav, copyOf: String? = null) {
    val ctx = LocalContext.current
    val view = LocalView.current
    val focusManager = LocalFocusManager.current
    val existing = s.tasks.firstOrNull { it.id == id }
    val copySrc = if (existing == null && copyOf != null) s.tasks.firstOrNull { it.id == copyOf } else null
    val now = System.currentTimeMillis()
    val today = Clock.today(now)
    val initial = remember(id, copyOf) { initialDraft(existing, copySrc, today) }
    val initialMonthly = initial.type == TaskType.HABIT && initial.monthDay != null

    var title by rememberSaveable(id, copyOf) { mutableStateOf(initial.title) }
    var type by rememberSaveable(id, copyOf) { mutableStateOf(initial.type) }
    var minute by rememberSaveable(id, copyOf) { mutableIntStateOf(initial.minuteOfDay) }
    var repeat by rememberSaveable(id, copyOf) { mutableStateOf(initial.repeat) }
    var days by rememberSaveable(id, copyOf, stateSaver = DaysSaver) { mutableStateOf(initial.days) }
    var everyN by rememberSaveable(id, copyOf) { mutableIntStateOf(initial.everyN) }
    var perWeek by rememberSaveable(id, copyOf) { mutableIntStateOf(initial.perWeek) }
    var profile by rememberSaveable(id, copyOf) { mutableStateOf(initial.profile) }
    var startDay by rememberSaveable(id, copyOf) { mutableLongStateOf(initial.startDay) }
    var monthly by rememberSaveable(id, copyOf) { mutableStateOf(initialMonthly) }
    var monthDay by rememberSaveable(id, copyOf) {
        mutableIntStateOf(initial.monthDay ?: LocalDate.ofEpochDay(today).dayOfMonth)
    }
    var endDay by rememberSaveable(id, copyOf) { mutableStateOf(initial.endDay) }
    var pickTime by rememberSaveable(id, copyOf) { mutableStateOf(false) }
    var pickDate by rememberSaveable(id, copyOf) { mutableStateOf(false) }
    /** Which date [pickDate] edits: false = start / one-off day, true = the habit's end date. */
    var pickEnd by rememberSaveable(id, copyOf) { mutableStateOf(false) }
    var confirmDelete by rememberSaveable(id, copyOf) { mutableStateOf(false) }
    var confirmDiscard by rememberSaveable(id, copyOf) { mutableStateOf(false) }
    var confirmArchive by rememberSaveable(id, copyOf) { mutableStateOf(false) }

    val isHabit = type == TaskType.HABIT
    val isMonthly = isHabit && monthly
    val noun = if (isHabit) "habit" else "reminder"

    /** The form as a task (id "" and createdAt 0), with the monthly / end-date encoding applied. */
    val draft = Task(
        id = "", title = title.trim(), type = type,
        repeat = if (isMonthly) RepeatKind.DAYS else repeat,
        days = if (isMonthly) emptySet() else days,
        everyN = everyN, perWeek = perWeek, minuteOfDay = minute, profile = profile, startDay = startDay,
        createdAt = 0L,
        monthDay = if (isMonthly) monthDay else null,
        endDay = if (isHabit) endDay?.let { maxOf(it, startDay) } else null,
    )
    val dirty = draft != initial
    val leave: () -> Unit = { if (dirty) { confirmDiscard = true } else { nav.back() } }
    BackHandler(enabled = dirty) { confirmDiscard = true }

    val missing = listOfNotNull(
        if (title.isBlank()) "a title" else null,
        if (minute < 0) "a time" else null,
        if (isHabit && !monthly && repeat == RepeatKind.DAYS && days.isEmpty()) "at least one day" else null,
    )
    val valid = title.isNotBlank() && minute >= 0 && !(isHabit && repeat == RepeatKind.DAYS && !isMonthly && days.isEmpty())
    val inQuiet = minute >= 0 && Clock.inQuiet(minute, s.settings.quietStart, s.settings.quietEnd)
    // Only a hint, never a block: the engine re-arms a one-off once its day or time changes.
    val alreadyAnswered = !inQuiet && minute >= 0 && existing != null && type == TaskType.ONE_OFF &&
        s.records[occKey(existing.id, startDay, minute)] != null
    // Only a hint, never a block: the engine already handles a passed time. Quiet-hours note wins.
    val passedToday = !inQuiet && minute >= 0 && startDay == today && minute <= Clock.minuteNow()
    val oneOffPassed = passedToday && type == TaskType.ONE_OFF && !alreadyAnswered
    val habitPassed = passedToday && isHabit && existing == null && Rules.isScheduled(draft, today)

    val quiet = s.settings.quietStart to s.settings.quietEnd
    val presets = remember(now / FIVE_MIN_MS, quiet) { quickTimes(now, quiet.first, quiet.second) }

    val isNew = existing == null && copySrc == null
    val titleFocus = remember { FocusRequester() }
    if (isNew) {
        LaunchedEffect(Unit) { runCatching { titleFocus.requestFocus() } }
    }

    /** Archive / unarchive the saved task as it is (unsaved edits are dropped), then leave. */
    val doArchive: () -> Unit = {
        if (existing != null) {
            val archiving = !existing.archived
            Engine.archive(ctx, existing.id, archiving)
            Toast.makeText(ctx, "${if (archiving) "Archived" else "Unarchived"} · ${existing.title}", Toast.LENGTH_SHORT).show()
            nav.back()
        }
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val heading = when {
                existing != null -> "Edit"
                copySrc != null -> "Copy of $noun"
                else -> "New $noun"
            }
            TopBar(heading, onBack = leave)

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
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                modifier = Modifier.fillMaxWidth().focusRequester(titleFocus),
            )

            // A copy keeps its source's type.
            if (isNew) {
                Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                    val qs = s.settings.quietStart
                    val qe = s.settings.quietEnd
                    // Quiet hours that wrap past midnight swallow the rest of the day: the nag can't start before it's missed.
                    val lost = Clock.quietOutcome(minute, qs, qe) == QuietOutcome.LOST
                    Text(
                        if (lost) "Inside quiet hours that run past midnight. It won't nag and will count as missed. Pick another time or edit quiet hours."
                        else "Inside quiet hours (${Clock.time(qs)}–${Clock.time(qe)}). It waits until ${Clock.time(qe)} to nag.",
                        style = T.small.copy(color = C.Ember),
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                AnimatedVisibility(alreadyAnswered) {
                    Text(
                        "Already answered at this time. Pick a new time or day to be reminded again.",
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

            if (type == TaskType.ONE_OFF && presets.isNotEmpty()) {
                FlowRow(
                    Modifier.selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    presets.forEach { q ->
                        ChoiceChip(q.label, minute == q.minute && startDay == q.day) {
                            minute = q.minute; startDay = q.day
                        }
                    }
                }
            }

            if (type == TaskType.ONE_OFF) {
                Card(onClick = { pickEnd = false; pickDate = true }) {
                    Row {
                        Text("Day", style = T.body, modifier = Modifier.weight(1f))
                        Text(if (startDay == today) "Today" else Clock.shortDay(startDay), style = T.h3.copy(color = C.Ember))
                    }
                }
            } else {
                SectionLabel("Repeat")
                Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoiceChip("Daily", repeat == RepeatKind.DAILY && !monthly, Modifier.weight(1f)) {
                        repeat = RepeatKind.DAILY; monthly = false
                    }
                    ChoiceChip("Monthly", monthly, Modifier.weight(1f)) { monthly = true }
                    ChoiceChip("Specific days", repeat == RepeatKind.DAYS && !monthly, Modifier.weight(1.5f)) {
                        repeat = RepeatKind.DAYS; monthly = false
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoiceChip("Every N days", repeat == RepeatKind.EVERY_N && !monthly, Modifier.weight(1f)) {
                        repeat = RepeatKind.EVERY_N; monthly = false
                    }
                    ChoiceChip("X times a week", repeat == RepeatKind.X_PER_WEEK && !monthly, Modifier.weight(1f)) {
                        repeat = RepeatKind.X_PER_WEEK; monthly = false
                    }
                }
                }
                if (monthly) {
                    Stepper("On day", monthDay, 1..31, "") { monthDay = it }
                    if (monthDay > 28) Text("Months without that day use their last day.", style = T.small)
                } else when (repeat) {
                    RepeatKind.DAYS -> Column {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            (1..7).forEach { d ->
                                val on = d in days
                                val dayName = DayOfWeek.of(d).getDisplayName(TextStyle.FULL, Locale.getDefault())
                                Box(
                                    Modifier.weight(1f).size(44.dp).clip(CircleShape)
                                        .background(if (on) C.Ember else C.S1)
                                        .toggleable(value = on, role = Role.Checkbox, onValueChange = {
                                            days = if (on) days - d else days + d
                                        })
                                        .semantics { contentDescription = dayName },
                                    contentAlignment = Alignment.Center,
                                ) { Text(Rules.dayLetter(d), style = T.button.copy(color = if (on) C.Bg else C.Text)) }
                            }
                        }
                        AnimatedVisibility(days.isEmpty()) {
                            Text(
                                "Pick at least one day",
                                style = T.small.copy(color = C.Ember),
                                modifier = Modifier.padding(top = 8.dp),
                            )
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
                Card(onClick = { pickEnd = false; pickDate = true }) {
                    Row {
                        Text("Starts", style = T.body, modifier = Modifier.weight(1f))
                        Text(if (startDay == today) "Today" else Clock.shortDay(startDay), style = T.body.copy(color = C.Muted))
                    }
                }
                val end = endDay
                Card(onClick = { pickEnd = true; pickDate = true }) {
                    Row {
                        Text("Ends", style = T.body, modifier = Modifier.weight(1f))
                        Text(
                            if (end == null) "Never" else Clock.shortDay(maxOf(end, startDay)),
                            style = T.body.copy(color = if (end == null) C.Muted else C.Ember),
                        )
                    }
                }
                if (end != null) {
                    Text("Last nag on ${Clock.shortDay(maxOf(end, startDay))}. It stays in your history after that.", style = T.small)
                }
            }

            SectionLabel("How hard should it nag?")
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Profile.entries.forEach { p ->
                    val on = p == profile
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                            .background(C.S1)
                            .border(2.dp, if (on) C.Ember else C.S1, RoundedCornerShape(16.dp))
                            .selectable(selected = on, role = Role.RadioButton, onClick = { profile = p })
                            .padding(16.dp),
                    ) {
                        Text(p.label, style = T.body.copy(fontWeight = FontWeight.SemiBold, color = if (on) C.Ember else C.Text))
                        Text(p.summary, style = T.small)
                    }
                }
            }

            if (existing != null) {
                Spacer(Modifier.height(4.dp))
                GhostButton("Duplicate", Modifier.fillMaxWidth()) { nav.go(Screen.Edit(null, copyOf = existing.id)) }
                SectionLabel("Danger zone")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GhostButton(if (existing.archived) "Unarchive" else "Archive", Modifier.weight(1f)) {
                        if (dirty) confirmArchive = true else doArchive()
                    }
                    GhostButton("Delete", Modifier.weight(1f), border = C.Red, fg = C.Red) { confirmDelete = true }
                }
                Text("Archive hides it and keeps its history. Delete removes it and its history for good.", style = T.small)
            }
            Spacer(Modifier.height(12.dp))
        }

        Column(Modifier.fillMaxWidth().background(C.Bg).navigationBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp)) {
            AnimatedVisibility(!valid && missing.isNotEmpty() && dirty) {
                Text(
                    "Add " + joinAnd(missing),
                    style = T.small.copy(color = C.Muted),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                )
            }
            PrimaryButton(if (existing == null) "Save" else "Save changes", enabled = valid) {
                val t = draft.copy(
                    id = existing?.id ?: UUID.randomUUID().toString(),
                    archived = existing?.archived ?: false,
                    createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                )
                Engine.save(ctx, t)
                val msg = if (t.archived) "Saved" else {
                    val first = if (existing == null) "First" else "Next"
                    nextNagLabel(t)?.let { "Saved. $first nag $it" } ?: "Saved. Nothing due in the next two months"
                }
                Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
                view.performHapticFeedback(
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM
                    else HapticFeedbackConstants.KEYBOARD_TAP,
                )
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
        val endMode = pickEnd && isHabit
        // One-offs can't be set on a past day; an end date can't come before the start.
        val minDay: Long? = when {
            endMode -> startDay
            type == TaskType.ONE_OFF -> today
            else -> null
        }
        val initialPick = if (endMode) maxOf(endDay ?: maxOf(startDay, today), startDay) else startDay
        val ds = rememberDatePickerState(
            initialSelectedDateMillis = initialPick * DAY_MS,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean =
                    minDay == null || Math.floorDiv(utcTimeMillis, DAY_MS) >= minDay
            },
        )
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                TextButton(onClick = {
                    ds.selectedDateMillis?.let { ms ->
                        val picked = Math.floorDiv(ms, DAY_MS)
                        if (endMode) {
                            endDay = maxOf(picked, startDay)
                        } else {
                            startDay = maxOf(picked, minDay ?: if (existing == null) today else Long.MIN_VALUE)
                            endDay?.let { if (it < startDay) endDay = startDay }
                        }
                    }
                    pickDate = false
                }) { Text("OK", color = C.Ember) }
            },
            dismissButton = {
                Row {
                    if (endMode && endDay != null) {
                        TextButton(onClick = { endDay = null; pickDate = false }) { Text("No end date", color = C.Text) }
                    }
                    TextButton(onClick = { pickDate = false }) { Text("Cancel", color = C.Muted) }
                }
            },
        ) { DatePicker(state = ds) }
    }

    if (confirmDelete && existing != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = C.S2,
            title = { Text("Delete “${existing.title}”?", style = T.h3) },
            text = {
                Text(
                    if (existing.type == TaskType.ONE_OFF) "This removes the reminder and its history. This can't be undone."
                    else "This removes the habit, its streak and all of its history. This can't be undone.",
                    style = T.small.copy(fontSize = 14.sp),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    val title = existing.title
                    Engine.delete(ctx, existing.id)
                    nav.popAfterDelete(existing.id)
                    Toast.makeText(ctx, "Deleted · $title", Toast.LENGTH_SHORT).show()
                }) {
                    Text("Delete forever", color = C.Red)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Keep it", color = C.Text) } },
        )
    }

    if (confirmArchive && existing != null) {
        val verb = if (existing.archived) "Unarchive" else "Archive"
        AlertDialog(
            onDismissRequest = { confirmArchive = false },
            containerColor = C.S2,
            title = { Text("$verb without saving?", style = T.h3) },
            text = { Text("Your edits won't be saved.", style = T.small.copy(fontSize = 14.sp)) },
            confirmButton = {
                TextButton(onClick = { confirmArchive = false; doArchive() }) { Text(verb, color = C.Ember) }
            },
            dismissButton = { TextButton(onClick = { confirmArchive = false }) { Text("Keep editing", color = C.Text) } },
        )
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            containerColor = C.S2,
            title = { Text("Discard changes?", style = T.h3) },
            text = { Text("Your edits to this $noun won't be saved.", style = T.small.copy(fontSize = 14.sp)) },
            confirmButton = {
                TextButton(onClick = { confirmDiscard = false; nav.back() }) { Text("Discard", color = C.Red) }
            },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("Keep editing", color = C.Text) } },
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
            textAlign = TextAlign.Center,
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
