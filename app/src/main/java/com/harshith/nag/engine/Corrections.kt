package com.harshith.nag.engine

import android.content.Context
import com.harshith.nag.data.Outcome
import com.harshith.nag.data.Record
import com.harshith.nag.data.Store
import com.harshith.nag.data.occKey

/**
 * Manual fixes to past days (from the habit heatmap). Only rewrites the record for that day;
 * streaks, perfect days and kept % are derived from records, so they follow automatically.
 * The weekly skip budget is deliberately ignored — this is a correction, not a skip.
 */
object Corrections {

    /** Set (or with [outcome] == null, clear) the record of [taskId] on past [day]. */
    fun setRecord(ctx: Context, taskId: String, day: Long, outcome: Outcome?) {
        val now = System.currentTimeMillis()
        if (day >= Clock.today(now)) return
        var changed = false
        Store.update { s ->
            val t = s.tasks.firstOrNull { it.id == taskId } ?: return@update s
            if (t.archived) return@update s
            val prefix = "$taskId|$day|"
            val existing = s.records.keys.filter { it.startsWith(prefix) }
            val key = existing.firstOrNull { it.removePrefix(prefix).toIntOrNull() == t.minuteOfDay }
                ?: existing.firstOrNull()
                ?: occKey(taskId, day, t.minuteOfDay)
            val old = s.records[key]
            val records = s.records.toMutableMap()
            if (outcome == null) {
                if (old == null) return@update s
                records.remove(key)
            } else {
                val reason = if (outcome == Outcome.SKIPPED || outcome == Outcome.MISSED) old?.reason else null
                records[key] = Record(outcome, reason = reason, at = now)
            }
            changed = true
            s.copy(records = records)
        }
        if (changed) Engine.tick(ctx)
    }
}
