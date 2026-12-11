package com.harshith.nag.data

enum class TaskType { HABIT, ONE_OFF }

enum class RepeatKind { DAILY, DAYS, EVERY_N, X_PER_WEEK }

enum class Outcome { DONE, LATE, SKIPPED, MOVED, CLEARED, MISSED, REST }

/**
 * Escalation profile. Levels run 1..maxLevel. Every comeback is one level louder.
 * Ignoring brings the nag back after [ignoreMin]; snoozing uses the next step of [ladder].
 * Once at [maxLevel], the nag repeats every [topIntervalMin] up to [maxTopShows] showings, then goes quiet.
 */
enum class Profile(
    val label: String,
    val startLevel: Int,
    val maxLevel: Int,
    val ignoreMin: Int,
    val ladder: List<Int>,
    val topIntervalMin: Int,
    val maxTopShows: Int,
    val summary: String,
) {
    GENTLE("Gentle", 1, 2, 10, listOf(15), 10, 1, "Two reminders 10 min apart, then it lets go · snooze 15 min"),
    STANDARD("Standard", 1, 4, 10, listOf(15, 10, 5), 5, 3, "Louder every 10 min · snooze 15 → 10 → 5 · 3 final calls"),
    RELENTLESS("Relentless", 2, 4, 5, listOf(10, 5), 5, Int.MAX_VALUE, "Starts loud · every 5 min until you answer");
}

data class Task(
    val id: String,
    val title: String,
    val type: TaskType = TaskType.HABIT,
    val repeat: RepeatKind = RepeatKind.DAILY,
    /** ISO days 1 = Monday .. 7 = Sunday, for [RepeatKind.DAYS]. */
    val days: Set<Int> = emptySet(),
    val everyN: Int = 2,
    val perWeek: Int = 3,
    val minuteOfDay: Int,
    val profile: Profile = Profile.STANDARD,
    /** epochDay the habit starts (or the day of a one-off). */
    val startDay: Long,
    val archived: Boolean = false,
    val createdAt: Long,
    /**
     * Day of month 1..31 for monthly habits (months without that day use their last day).
     * Stored with [repeat] = [RepeatKind.DAYS] and empty [days], so older builds never schedule it.
     */
    val monthDay: Int? = null,
    /** Last epochDay the habit is due (inclusive). HABIT only; null = no end. */
    val endDay: Long? = null,
)

/** A one-time extra occurrence created by "Move to tomorrow" or "Later today". */
data class Extra(val taskId: String, val day: Long, val minuteOfDay: Int)

data class Record(val outcome: Outcome, val reason: String? = null, val at: Long)

/** Live escalation state of one occurrence. */
data class Nag(
    val key: String,
    val taskId: String,
    val day: Long,
    val minuteOfDay: Int,
    val scheduledAt: Long,
    /** Level of the current / last showing (0 = not shown yet). */
    val level: Int = 0,
    /** Level the next showing will use. */
    val nextLevel: Int,
    val nextAt: Long,
    val snoozesUsed: Int = 0,
    val topShows: Int = 0,
    val quiet: Boolean = false,
    /** True while the takeover for this nag is on screen / waiting to be answered. */
    val showing: Boolean = false,
)

data class Settings(
    val quietStart: Int = 23 * 60,
    val quietEnd: Int = 7 * 60,
    val sweepMinute: Int = 22 * 60 + 15,
    val weeklySkips: Int = 1,
    val autostartConfirmed: Boolean = false,
    /** Xiaomi-family only: user confirmed "Display pop-up windows while running in background" + "Show on Lock screen". */
    val popupsConfirmed: Boolean = false,
    val onboarded: Boolean = false,
)

data class AppState(
    val tasks: List<Task> = emptyList(),
    val extras: List<Extra> = emptyList(),
    /** Keyed by occurrence key "taskId|day|minute". */
    val records: Map<String, Record> = emptyMap(),
    val nags: Map<String, Nag> = emptyMap(),
    /** Occurrence keys that have already started nagging (so they never restart). */
    val started: Set<String> = emptySet(),
    val settings: Settings = Settings(),
    /** Last day whose unanswered occurrences were closed out as missed. */
    val closedThroughDay: Long = Long.MIN_VALUE,
    val sweepShownDay: Long = Long.MIN_VALUE,
    /** Set when a nag went quiet after the sweep already ran — triggers a late sweep. */
    val lateSweepPending: Boolean = false,
)

fun occKey(taskId: String, day: Long, minute: Int) = "$taskId|$day|$minute"

/** One concrete occurrence of a task on a day. */
data class Occurrence(val task: Task, val day: Long, val minuteOfDay: Int, val isExtra: Boolean) {
    val key get() = occKey(task.id, day, minuteOfDay)
}
