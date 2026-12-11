package com.harshith.nag.engine

import android.content.Context
import com.harshith.nag.data.AppState
import com.harshith.nag.data.Occurrence
import com.harshith.nag.data.Outcome
import com.harshith.nag.data.RepeatKind
import com.harshith.nag.data.Task
import com.harshith.nag.data.TaskType
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Time helpers. All scheduling is in the phone's current time zone. */
object Clock {
    fun zone(): ZoneId = ZoneId.systemDefault()
    fun today(now: Long = System.currentTimeMillis()): Long =
        Instant.ofEpochMilli(now).atZone(zone()).toLocalDate().toEpochDay()

    fun minuteNow(now: Long = System.currentTimeMillis()): Int {
        val t = Instant.ofEpochMilli(now).atZone(zone()).toLocalTime()
        return t.hour * 60 + t.minute
    }

    fun at(day: Long, minute: Int): Long =
        LocalDateTime.of(LocalDate.ofEpochDay(day), LocalTime.of(minute / 60, minute % 60))
            .atZone(zone()).toInstant().toEpochMilli()

    fun dow(day: Long): Int = LocalDate.ofEpochDay(day).dayOfWeek.value // 1 = Mon
    fun weekStart(day: Long): Long = day - (dow(day) - 1)

    private var app: Context? = null

    /** Called once from [com.harshith.nag.NagApp.onCreate] so times follow the phone's 12/24-hour setting. */
    fun init(ctx: Context) { app = ctx.applicationContext }

    /** Read live, so flipping the system setting applies on the next render / tick. */
    val use24: Boolean get() = app?.let { android.text.format.DateFormat.is24HourFormat(it) } ?: false

    private val hm12 = DateTimeFormatter.ofPattern("h:mm", Locale.getDefault())
    private val hm24 = DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())
    private val ampm = DateTimeFormatter.ofPattern("a", Locale.ENGLISH)

    fun hm(minute: Int): String = LocalTime.of(minute / 60, minute % 60).format(if (use24) hm24 else hm12)
    fun ampm(minute: Int): String = if (use24) "" else LocalTime.of(minute / 60, minute % 60).format(ampm).uppercase()
    fun time(minute: Int): String = if (use24) hm(minute) else "${hm(minute)} ${ampm(minute)}"
    fun timeOf(millis: Long): String {
        val t = Instant.ofEpochMilli(millis).atZone(zone()).toLocalTime()
        return time(t.hour * 60 + t.minute)
    }

    fun dayLabel(day: Long): String =
        LocalDate.ofEpochDay(day).format(DateTimeFormatter.ofPattern("EEEE · d MMM", Locale.ENGLISH))

    fun shortDay(day: Long): String =
        LocalDate.ofEpochDay(day).format(DateTimeFormatter.ofPattern("EEE, d MMM", Locale.ENGLISH))

    fun inQuiet(minute: Int, start: Int, end: Int): Boolean =
        if (start == end) false else if (start < end) minute in start until end else minute >= start || minute < end

    /**
     * What quiet hours do to something due at [minute]: nothing, hold it until the window ends,
     * or (evening part of a window running past midnight) lose it — the paused nag can't come
     * back the same day and is closed as missed at midnight.
     */
    fun quietOutcome(minute: Int, qs: Int, qe: Int): QuietOutcome =
        if (!inQuiet(minute, qs, qe)) QuietOutcome.NONE
        else if (qs > qe && minute >= qs) QuietOutcome.LOST
        else QuietOutcome.WAITS

    /** Compact duration: "<1 min", "45 min", "2h", "1h 5m". */
    fun duration(min: Long): String {
        if (min <= 0) return "<1 min"
        if (min < 60) return "$min min"
        val h = min / 60
        val m = min % 60
        return if (m == 0L) "${h}h" else "${h}h ${m}m"
    }

    /** Duration for screen readers: "less than a minute", "5 minutes", "1 hour 1 minute". */
    fun durationSpoken(min: Long): String {
        if (min <= 0) return "less than a minute"
        if (min < 60) return if (min == 1L) "1 minute" else "$min minutes"
        val h = min / 60
        val m = min % 60
        val hours = if (h == 1L) "1 hour" else "$h hours"
        return if (m == 0L) hours else "$hours " + if (m == 1L) "1 minute" else "$m minutes"
    }
}

enum class QuietOutcome { NONE, WAITS, LOST }

private val DAY_LETTERS = listOf("M", "T", "W", "T", "F", "S", "S")
private val DAY_SHORT = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

object Rules {

    /** Is the task's regular schedule due on [day]? (X-per-week tasks are "eligible" every day.) */
    fun isScheduled(t: Task, day: Long): Boolean {
        if (t.archived) return false
        if (t.type == TaskType.ONE_OFF) return day == t.startDay
        if (day < t.startDay) return false
        if (t.endDay != null && day > t.endDay) return false
        t.monthDay?.let { dom ->
            val d = LocalDate.ofEpochDay(day)
            return d.dayOfMonth == minOf(dom, d.lengthOfMonth())
        }
        return when (t.repeat) {
            RepeatKind.DAILY -> true
            RepeatKind.DAYS -> Clock.dow(day) in t.days
            RepeatKind.EVERY_N -> (day - t.startDay) % t.everyN.coerceAtLeast(1) == 0L
            RepeatKind.X_PER_WEEK -> true
        }
    }

    fun doneInWeek(s: AppState, t: Task, anyDayInWeek: Long, excludeDay: Long? = null): Int {
        val ws = Clock.weekStart(anyDayInWeek)
        return s.records.count { (k, r) ->
            if (r.outcome != Outcome.DONE && r.outcome != Outcome.LATE) return@count false
            val p = k.split('|')
            if (p.size != 3 || p[0] != t.id) return@count false
            val d = p[1].toLongOrNull() ?: return@count false
            d in ws until ws + 7 && d != excludeDay
        }
    }

    /** All occurrences on [day]: regular ones plus moved/"later" extras. Sorted by time. */
    fun occurrences(s: AppState, day: Long): List<Occurrence> {
        val out = mutableListOf<Occurrence>()
        for (t in s.tasks) {
            if (!isScheduled(t, day)) continue
            if (t.repeat == RepeatKind.X_PER_WEEK && t.type == TaskType.HABIT) {
                val k = com.harshith.nag.data.occKey(t.id, day, t.minuteOfDay)
                val doneHere = s.records[k]?.outcome.let { it == Outcome.DONE || it == Outcome.LATE }
                if (!doneHere && doneInWeek(s, t, day, excludeDay = day) >= t.perWeek) continue
            }
            out += Occurrence(t, day, t.minuteOfDay, false)
        }
        for (e in s.extras) {
            if (e.day != day) continue
            val t = s.tasks.firstOrNull { it.id == e.taskId && !it.archived } ?: continue
            out += Occurrence(t, day, e.minuteOfDay, true)
        }
        return out.distinctBy { it.key }.sortedBy { it.minuteOfDay }
    }

    /** Nags that went quiet without an answer — what the evening sweep lists. X-a-week days are never swept. */
    fun sweepItems(s: AppState): List<com.harshith.nag.data.Nag> = s.nags.values.filter { n ->
        n.quiet && s.records[n.key] == null && s.tasks.any { t ->
            t.id == n.taskId && !(t.type == TaskType.HABIT && t.repeat == RepeatKind.X_PER_WEEK && n.minuteOfDay == t.minuteOfDay)
        }
    }.sortedBy { it.scheduledAt }

    fun skipsUsedThisWeek(s: AppState, taskId: String, day: Long): Int {
        val ws = Clock.weekStart(day)
        return s.records.count { (k, r) ->
            r.outcome == Outcome.SKIPPED && k.startsWith("$taskId|") &&
                (k.split('|').getOrNull(1)?.toLongOrNull() ?: -1) in ws until ws + 7
        }
    }

    fun skipsLeft(s: AppState, taskId: String, day: Long) =
        (s.settings.weeklySkips - skipsUsedThisWeek(s, taskId, day)).coerceAtLeast(0)

    /** Would the task regularly occur tomorrow? (Decides "Move to tomorrow" vs "Later today".) */
    fun dueTomorrow(t: Task, day: Long) = t.type == TaskType.HABIT && t.repeat != RepeatKind.X_PER_WEEK &&
        isScheduled(t, day + 1)

    enum class Cell { DONE, LATE, SKIPPED, MISSED, NONE, PENDING }

    /** Per-day outcome of a task, for dots and heatmaps. */
    fun cell(s: AppState, t: Task, day: Long, today: Long): Cell {
        val recs = s.records.filterKeys { it.startsWith("${t.id}|$day|") }.values.map { it.outcome }
        return when {
            Outcome.DONE in recs -> Cell.DONE
            Outcome.LATE in recs -> Cell.LATE
            Outcome.MISSED in recs || Outcome.CLEARED in recs -> Cell.MISSED
            Outcome.SKIPPED in recs || Outcome.MOVED in recs -> Cell.SKIPPED
            day == today && occurrences(s, day).any { it.task.id == t.id } -> Cell.PENDING
            else -> Cell.NONE
        }
    }

    /**
     * Streak: occurrences in a row kept. DONE/LATE +1, SKIPPED/MOVED/REST neutral,
     * MISSED/CLEARED break. Today's unanswered occurrence is ignored.
     * X-per-week habits count weeks in a row with at least X done.
     */
    fun streak(s: AppState, t: Task, today: Long): Int {
        if (t.repeat == RepeatKind.X_PER_WEEK && t.type == TaskType.HABIT) {
            var weeks = 0
            var ws = Clock.weekStart(today)
            if (doneInWeek(s, t, ws) >= t.perWeek) weeks++
            ws -= 7
            while (ws + 6 >= t.startDay && weeks < 520) {
                if (doneInWeek(s, t, ws) >= t.perWeek) weeks++ else break
                ws -= 7
            }
            return weeks
        }
        // Collect this task's records by day, newest first.
        val byDay = s.records.entries.mapNotNull { (k, r) ->
            val p = k.split('|')
            if (p.size == 3 && p[0] == t.id) (p[1].toLongOrNull() ?: return@mapNotNull null) to r else null
        }.sortedWith(compareByDescending<Pair<Long, com.harshith.nag.data.Record>> { it.first }.thenByDescending { it.second.at })
        var count = 0
        for ((_, r) in byDay) {
            when (r.outcome) {
                Outcome.DONE, Outcome.LATE -> count++
                Outcome.MISSED, Outcome.CLEARED -> return count
                else -> {}
            }
        }
        return count
    }

    fun bestStreak(s: AppState, t: Task): Int {
        if (t.repeat == RepeatKind.X_PER_WEEK) return streak(s, t, Clock.today())
        val recs = s.records.entries.mapNotNull { (k, r) ->
            val p = k.split('|')
            if (p.size == 3 && p[0] == t.id) (p[1].toLongOrNull() ?: return@mapNotNull null) to r else null
        }.sortedWith(compareBy<Pair<Long, com.harshith.nag.data.Record>> { it.first }.thenBy { it.second.at })
        var best = 0; var cur = 0
        for ((_, r) in recs) when (r.outcome) {
            Outcome.DONE, Outcome.LATE -> { cur++; best = maxOf(best, cur) }
            Outcome.MISSED, Outcome.CLEARED -> cur = 0
            else -> {}
        }
        return best
    }

    /**
     * Best of the *finished* runs: like [bestStreak] but the trailing still-open run is not counted.
     * Used before marking done to tell whether this answer beats the old record. 0 for one-offs and X-a-week.
     */
    fun priorBest(s: AppState, t: Task): Int {
        if (t.type == TaskType.ONE_OFF || t.repeat == RepeatKind.X_PER_WEEK) return 0
        val recs = s.records.entries.mapNotNull { (k, r) ->
            val p = k.split('|')
            if (p.size == 3 && p[0] == t.id) (p[1].toLongOrNull() ?: return@mapNotNull null) to r else null
        }.sortedWith(compareBy<Pair<Long, com.harshith.nag.data.Record>> { it.first }.thenBy { it.second.at })
        var best = 0; var cur = 0
        for ((_, r) in recs) when (r.outcome) {
            Outcome.DONE, Outcome.LATE -> cur++
            Outcome.MISSED, Outcome.CLEARED -> { best = maxOf(best, cur); cur = 0 }
            else -> {}
        }
        return best
    }

    /** Kept % = done ÷ due so far this week (pending excluded; skips/moves count as not kept). */
    fun keptThisWeek(s: AppState, today: Long, taskId: String? = null): Pair<Int, Int> =
        kept(s, Clock.weekStart(today), today, taskId)

    /**
     * Done ÷ due over the days [from]..[to] (inclusive), counted from answered records only.
     * REST is excluded; DONE/LATE are kept; every other outcome counts as due but not kept.
     */
    fun kept(s: AppState, from: Long, to: Long, taskId: String? = null): Pair<Int, Int> {
        var done = 0; var due = 0
        s.records.forEach { (k, r) ->
            val p = k.split('|'); if (p.size != 3) return@forEach
            if (taskId != null && p[0] != taskId) return@forEach
            val d = p[1].toLongOrNull() ?: return@forEach
            if (d !in from..to) return@forEach
            if (r.outcome == Outcome.REST) return@forEach
            due++
            if (r.outcome == Outcome.DONE || r.outcome == Outcome.LATE) done++
        }
        return done to due
    }

    /** A perfect day: every occurrence was done, skipped or moved (at least one occurrence). */
    fun isPerfect(s: AppState, day: Long): Boolean {
        val recs = s.records.filterKeys { it.split('|').getOrNull(1) == day.toString() }.values
        if (recs.isEmpty()) return false
        return recs.none { it.outcome == Outcome.MISSED || it.outcome == Outcome.CLEARED }
    }

    fun perfectDays(s: AppState, today: Long): Int {
        var d = today - 1
        var n = 0
        // Today counts once everything due so far is answered and nothing was missed.
        val todayOcc = occurrences(s, today)
        if (todayOcc.isNotEmpty() && todayOcc.all { s.records[it.key] != null } && isPerfect(s, today)) n++
        val earliest = s.tasks.minOfOrNull { minOf(it.startDay, Clock.today(it.createdAt)) } ?: today
        while (d >= earliest && today - d < 3650) {
            val hasRecords = s.records.keys.any { it.split('|').getOrNull(1) == d.toString() }
            if (!hasRecords) { d--; continue } // nothing was due that day: neutral
            if (!isPerfect(s, d)) break
            n++; d--
        }
        return n
    }

    fun reasons(s: AppState, taskId: String? = null): List<Pair<String, Int>> =
        s.records.filter { (k, r) -> r.reason != null && (taskId == null || k.startsWith("$taskId|")) }
            .values.groupingBy { it.reason!! }.eachCount().toList().sortedByDescending { it.second }

    fun repeatLabel(t: Task): String {
        val base = baseRepeatLabel(t)
        val end = t.endDay
        if (t.type != TaskType.HABIT || end == null) return base
        return if (Clock.today() <= end) "$base · until ${Clock.shortDay(end)}" else "$base · ended ${Clock.shortDay(end)}"
    }

    private fun baseRepeatLabel(t: Task): String = when {
        t.type == TaskType.ONE_OFF -> "One-off · ${Clock.shortDay(t.startDay)}"
        t.monthDay != null -> "Monthly · ${if (t.monthDay == 31) "last day" else ordinal(t.monthDay)}"
        t.repeat == RepeatKind.DAILY -> "Daily"
        t.repeat == RepeatKind.DAYS -> when {
            t.days == setOf(1, 2, 3, 4, 5) -> "Mon–Fri"
            t.days.size == 7 -> "Daily"
            else -> t.days.sorted().joinToString(" · ") { DAY_SHORT[it - 1] }
        }
        t.repeat == RepeatKind.EVERY_N -> "Every ${t.everyN} days"
        else -> "${t.perWeek}× a week"
    }

    fun dayLetter(isoDow: Int) = DAY_LETTERS[isoDow - 1]

    fun streakUnit(t: Task, n: Int) =
        if (t.repeat == RepeatKind.X_PER_WEEK) "$n ${if (n == 1) "week" else "weeks"} in a row" else "$n in a row"

    fun ordinal(n: Int): String = when {
        n % 100 in 11..13 -> "${n}th"
        n % 10 == 1 -> "${n}st"
        n % 10 == 2 -> "${n}nd"
        n % 10 == 3 -> "${n}rd"
        else -> "${n}th"
    }
}

@Suppress("unused")
private fun DayOfWeek.iso() = value
