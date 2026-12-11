package com.harshith.nag.engine

import com.harshith.nag.data.AppState
import com.harshith.nag.data.Outcome
import com.harshith.nag.data.Task

/**
 * Read-only habit patterns, computed on demand from records. Pure functions, no state.
 * Days are epochDays; ranges are inclusive.
 */
object Patterns {

    /** Fewer answers than this and the timing pattern is noise. */
    private const val MIN_SAMPLES = 5

    private data class Key(val day: Long, val minute: Int)

    /** Parse "taskId|day|minute" for [taskId]; null for other tasks or malformed keys. */
    private fun parse(key: String, taskId: String): Key? {
        val p = key.split('|')
        if (p.size != 3 || p[0] != taskId) return null
        val day = p[1].toLongOrNull() ?: return null
        val minute = p[2].toIntOrNull() ?: return null
        if (minute !in 0 until 24 * 60) return null
        return Key(day, minute)
    }

    /**
     * When [t] actually gets done relative to its nag time, over days [from]..[to].
     * Returns (median offset in minutes, sample count), or null with fewer than [MIN_SAMPLES] answers.
     * Positive = done after the nag. Offsets are measured on the real clock, so an answer
     * just after midnight counts as late, not as "23 hours early"; clamped to ±12 h.
     */
    fun timing(s: AppState, t: Task, from: Long, to: Long): Pair<Int, Int>? {
        val offsets = s.records.mapNotNull { (k, r) ->
            if (r.outcome != Outcome.DONE && r.outcome != Outcome.LATE) return@mapNotNull null
            val key = parse(k, t.id) ?: return@mapNotNull null
            if (key.day !in from..to) return@mapNotNull null
            ((r.at - Clock.at(key.day, key.minute)) / 60_000L).coerceIn(-720L, 720L).toInt()
        }.sorted()
        val n = offsets.size
        if (n < MIN_SAMPLES) return null
        val median = if (n % 2 == 1) offsets[n / 2] else (offsets[n / 2 - 1] + offsets[n / 2]) / 2
        return median to n
    }

    /**
     * Per ISO weekday (1 = Monday .. 7 = Sunday): (missed, answered) over [from]..[to].
     * Missed counts MISSED and CLEARED; answered counts every record except REST days.
     * Weekdays with no records are absent.
     */
    fun missByWeekday(s: AppState, t: Task, from: Long, to: Long): Map<Int, Pair<Int, Int>> {
        val out = HashMap<Int, Pair<Int, Int>>()
        s.records.forEach { (k, r) ->
            if (r.outcome == Outcome.REST) return@forEach
            val key = parse(k, t.id) ?: return@forEach
            if (key.day !in from..to) return@forEach
            val dow = Clock.dow(key.day)
            val (missed, total) = out[dow] ?: (0 to 0)
            val miss = r.outcome == Outcome.MISSED || r.outcome == Outcome.CLEARED
            out[dow] = (missed + if (miss) 1 else 0) to (total + 1)
        }
        return out
    }
}
