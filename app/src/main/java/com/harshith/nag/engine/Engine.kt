package com.harshith.nag.engine

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.harshith.nag.data.AppState
import com.harshith.nag.data.Extra
import com.harshith.nag.data.Nag
import com.harshith.nag.data.Occurrence
import com.harshith.nag.data.Outcome
import com.harshith.nag.data.Record
import com.harshith.nag.data.RepeatKind
import com.harshith.nag.data.Store
import com.harshith.nag.data.Task
import com.harshith.nag.data.TaskType
import com.harshith.nag.data.occKey
import com.harshith.nag.ui.MainActivity

/** What the user chose on "Not today" (or in the evening sweep). */
sealed class Choice {
    data object Tomorrow : Choice()
    data class Later(val minuteOfDay: Int) : Choice()
    data object Skip : Choice()
    data object Clear : Choice()
    data object Rest : Choice()
    data object Forgot : Choice()
}

/**
 * The escalation engine. Nothing runs in the background: every change (an alarm firing,
 * an answer, an edit) calls [tick], which advances the state machine, shows whatever is
 * due, and arms ONE exact alarm for the next thing that needs to happen.
 */
object Engine {
    private const val MIN = 60_000L
    private const val TOO_LATE_TO_NAG = 2 * 60 * MIN

    private data class Effects(var showTakeover: Boolean = false, var showSweep: Boolean = false)

    /**
     * Advances the state machine and re-arms the alarm. Never throws: a bug or a bad file must
     * not kill the process or, worse, leave no alarm armed. [repost] re-shows any takeover that
     * was on screen (after a reboot the full-screen notification is gone).
     */
    fun tick(ctx: Context, now: Long = System.currentTimeMillis(), repost: Boolean = false) {
        val fx = Effects()
        var s = Store.get()
        var advanced = false
        try {
            s = Store.update { advance(it, now, fx) }
            advanced = true
            if (repost && s.nags.values.any { it.showing && !it.quiet && s.records[it.key] == null }) fx.showTakeover = true
        } catch (e: Exception) {
            // Keep the last good state; the alarm below makes sure we try again.
        }
        runCatching { Alerts.render(ctx, s, fx.showTakeover, fx.showSweep) }
        try {
            // advance() failed: the old state may still hold nags that are due, and arming
            // "now + 1 s" for them would loop. Back off instead.
            schedule(ctx, s, now, backoff = !advanced)
        } catch (e: Exception) {
            // Whatever went wrong, never end up with nothing armed: retry in 5 minutes.
            runCatching {
                ctx.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP, now + 5 * MIN, pending(ctx, AlarmReceiver.ACTION_TICK, 1),
                )
            }
        }
        runCatching { Widgets.updateAll(ctx, s) }
    }

    private fun advance(input: AppState, now: Long, fx: Effects): AppState {
        var s = input
        val today = Clock.today(now)
        val minute = Clock.minuteNow(now)
        val set = s.settings

        // 0. The clock jumped forward and came back (wrong network time, a manual change): days
        // that were closed "in the future" would block today forever. Undo what that jump did.
        if (s.closedThroughDay != Long.MIN_VALUE && s.closedThroughDay > today) {
            s = recoverFromClockJump(s, now, today)
        }

        // 1. Close out past days: anything unanswered is missed (X-a-week days stay neutral).
        if (s.closedThroughDay == Long.MIN_VALUE) {
            s = s.copy(closedThroughDay = today - 1)
        } else if (s.closedThroughDay < today - 1) {
            val recs = s.records.toMutableMap()
            val from = maxOf(s.closedThroughDay + 1, today - 14)
            for (d in from until today) {
                for (o in Rules.occurrences(s, d)) {
                    if (recs[o.key] != null) continue
                    // Habits created after their time that day don't count; a one-off still does.
                    if (o.task.type == TaskType.HABIT && Clock.at(d, o.minuteOfDay) < o.task.createdAt) continue
                    if (o.task.repeat == RepeatKind.X_PER_WEEK && o.task.type == TaskType.HABIT && !o.isExtra) continue
                    recs[o.key] = Record(Outcome.MISSED, null, now)
                }
            }
            s = s.copy(records = recs, closedThroughDay = today - 1)
        }
        // Drop stale live state.
        s = s.copy(
            nags = s.nags.filterValues { it.day >= today },
            extras = s.extras.filter { it.day >= today },
            started = s.started.filter { (it.split('|').getOrNull(1)?.toLongOrNull() ?: 0) >= today - 1 }.toSet(),
        )
        // Drop live nags whose occurrence no longer exists today (an X-a-week target met by a
        // correction, a one-off moved to another day, ...). Answered ones are left alone.
        val valid = Rules.occurrences(s, today).map { it.key }.toSet()
        s = s.copy(nags = s.nags.filter { (k, _) -> k in valid || s.records[k] != null })

        // 2. Start nags for occurrences whose time has come.
        val nags = s.nags.toMutableMap()
        val started = s.started.toMutableSet()
        for (o in Rules.occurrences(s, today)) {
            if (o.minuteOfDay > minute || o.key in started || s.records[o.key] != null) continue
            started += o.key
            val at = Clock.at(today, o.minuteOfDay)
            // A habit created after its time today starts tomorrow. A one-off whose time already
            // passed still reminds: now if recent enough, otherwise quietly (the sweep lists it).
            if (o.task.type == TaskType.HABIT && at < o.task.createdAt && !o.isExtra) continue
            // Too late to bother is quiet for the day. Inside quiet hours it is only paused (step 3).
            val quiet = now - at > TOO_LATE_TO_NAG
            nags[o.key] = Nag(
                key = o.key, taskId = o.task.id, day = today, minuteOfDay = o.minuteOfDay, scheduledAt = at,
                nextLevel = o.task.profile.startLevel, nextAt = at, quiet = quiet,
            )
        }

        // 3. Quiet hours pause open nags: nothing is shown, and each one comes back when
        // quiet hours end (unless midnight closes the day first — then it is missed).
        val inQuiet = Clock.inQuiet(minute, set.quietStart, set.quietEnd)
        var wentQuiet = false
        if (inQuiet) {
            val resume = quietEndAt(set, now)
            val resumeDay = Clock.today(resume)
            for ((k, n) in nags.toMap()) {
                if (n.quiet) continue
                nags[k] = if (resumeDay > n.day && n.level > 0) {
                    // Quiet hours run past midnight: it can't come back today, so it goes quiet
                    // (the sweep / Today list still has it) instead of promising a time tomorrow.
                    n.copy(quiet = true, showing = false)
                } else {
                    // Never shown yet (level 0) keeps the pause, so answering it still counts as on time.
                    n.copy(showing = false, nextAt = maxOf(n.nextAt, resume))
                }
            }
        } else {
            // 4. Escalate everything that is due.
            for ((k, n) in nags.toMap()) {
                if (n.quiet || n.nextAt > now) continue
                val task = s.tasks.firstOrNull { it.id == n.taskId }
                if (task == null) { nags.remove(k); continue }
                val p = task.profile
                if (n.nextLevel >= p.maxLevel && n.topShows >= p.maxTopShows) {
                    nags[k] = n.copy(quiet = true, showing = false)
                    wentQuiet = true
                    continue
                }
                val level = n.nextLevel
                val atTop = level >= p.maxLevel
                nags[k] = n.copy(
                    level = level,
                    topShows = if (atTop) n.topShows + 1 else n.topShows,
                    nextLevel = minOf(level + 1, p.maxLevel),
                    nextAt = now + (if (atTop) p.topIntervalMin else p.ignoreMin) * MIN,
                    showing = true,
                )
                fx.showTakeover = true
            }

            // 5. Evening sweep: lists only nags that already went quiet. Relentless ones stop here.
            var sweepDay = s.sweepShownDay
            if (minute >= sweepMinute(set) && sweepDay != today) {
                for ((k, n) in nags.toMap()) {
                    val t = s.tasks.firstOrNull { it.id == n.taskId }
                    if (!n.quiet && t?.profile == com.harshith.nag.data.Profile.RELENTLESS) {
                        nags[k] = n.copy(quiet = true, showing = false)
                    }
                }
                sweepDay = today
                if (Rules.sweepItems(s.copy(nags = nags)).isNotEmpty()) fx.showSweep = true
            } else if (wentQuiet && sweepDay == today && Rules.sweepItems(s.copy(nags = nags)).isNotEmpty()) {
                fx.showSweep = true // late sweep card
            }
            s = s.copy(sweepShownDay = sweepDay)
        }
        return s.copy(nags = nags, started = started)
    }

    /**
     * Rolls back the effects of a clock that ran ahead: auto-missed records stamped in the
     * future, live nags and "started" marks for days that haven't happened, and tasks created
     * "in the future". Real answers (and anything with a reason) are kept. Skipped when today is
     * before every task's creation day — then the clock is more likely wrong now than before.
     */
    private fun recoverFromClockJump(s: AppState, now: Long, today: Long): AppState {
        val earliest = s.tasks.minOfOrNull { Clock.today(it.createdAt) }
        if (earliest != null && today < earliest) return s
        val keyDay = { k: String -> k.split('|').getOrNull(1)?.toLongOrNull() }
        val records = s.records.filter { (k, r) ->
            val day = keyDay(k) ?: return@filter true
            !(r.outcome == Outcome.MISSED && r.reason == null && r.at > now && day >= today)
        }
        val started = s.started.filter { k ->
            val day = keyDay(k) ?: return@filter true
            day <= today || records[k] != null
        }.toSet()
        return s.copy(
            records = records,
            nags = s.nags.filterValues { it.day <= today },
            started = started,
            tasks = s.tasks.map { if (it.createdAt > now + MIN) it.copy(createdAt = now) else it },
            closedThroughDay = today - 1,
        )
    }

    // ---------------- alarms ----------------

    /**
     * [backoff]: the state couldn't be advanced, so anything "due" stays due. Retry in no less
     * than 5 minutes, on a plain exact alarm (no status-bar alarm icon flapping).
     */
    private fun schedule(ctx: Context, s: AppState, now: Long, backoff: Boolean = false) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val today = Clock.today(now)

        var next = Long.MAX_VALUE
        s.nags.values.filter { !it.quiet }.forEach { next = minOf(next, it.nextAt) }
        for (d in today..today + 8) {
            val first = Rules.occurrences(s, d).firstOrNull {
                it.key !in s.started && s.records[it.key] == null && Clock.at(d, it.minuteOfDay) > now
            }
            if (first != null) { next = minOf(next, Clock.at(d, first.minuteOfDay)); break }
        }
        val sweepToday = Clock.at(today, sweepMinute(s.settings))
        val sweepNext = if (s.sweepShownDay != today && sweepToday > now) sweepToday else Clock.at(today + 1, sweepMinute(s.settings))
        // Only real nags get the alarm-clock (status-bar icon); the sweep check is a plain exact alarm.
        val nagNext = next
        next = maxOf(minOf(next, sweepNext), now + if (backoff) 5 * MIN else 1_000)

        val op = pending(ctx, AlarmReceiver.ACTION_TICK, 1)
        val show = PendingIntent.getActivity(
            ctx, 2, Intent(ctx, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        if (backoff) {
            if (canExact(am)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, op)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, op)
        } else if (canExact(am) && nagNext <= next) {
            am.setAlarmClock(AlarmManager.AlarmClockInfo(next, show), op)
        } else if (canExact(am)) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, op)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, op)
        }

        // Housekeeping just after midnight (closes the day). Doesn't need to be exact.
        val midnight = Clock.at(today + 1, 0) + 30_000
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, midnight, pending(ctx, AlarmReceiver.ACTION_MIDNIGHT, 3))
    }

    /** Next time quiet hours end, after [now]. */
    private fun quietEndAt(set: com.harshith.nag.data.Settings, now: Long): Long {
        val today = Clock.today(now)
        val end = Clock.at(today, set.quietEnd)
        return if (end > now) end else Clock.at(today + 1, set.quietEnd)
    }

    /**
     * When the sweep actually runs. A sweep time inside quiet hours would never show, so it
     * moves to the last minute before quiet hours start (same evening).
     */
    fun sweepMinute(set: com.harshith.nag.data.Settings): Int {
        if (!Clock.inQuiet(set.sweepMinute, set.quietStart, set.quietEnd)) return set.sweepMinute
        val before = set.quietStart - 1
        // Quiet hours starting at midnight leave no slot before them that day: use quiet end.
        return if (before >= 0) before else set.quietEnd
    }

    fun canExact(am: AlarmManager): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()

    private fun pending(ctx: Context, action: String, code: Int): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, code, Intent(ctx, AlarmReceiver::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    /** Fires a demo takeover in [seconds] so the user can see what a nag looks like. */
    fun scheduleTest(ctx: Context, seconds: Int = 10) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val at = System.currentTimeMillis() + seconds * 1000L
        val op = pending(ctx, AlarmReceiver.ACTION_TEST, 4)
        if (canExact(am)) {
            val show = PendingIntent.getActivity(
                ctx, 5, Intent(ctx, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            am.setAlarmClock(AlarmManager.AlarmClockInfo(at, show), op)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, op)
        }
    }

    // ---------------- answers ----------------

    fun done(ctx: Context, key: String) {
        val now = System.currentTimeMillis()
        Store.update { s ->
            val n = s.nags[key]
            // "Late" = answered after its first showing. Relentless starts at L2, so compare
            // against the profile's start level, not 1.
            val startLevel = n?.let { nn -> s.tasks.firstOrNull { it.id == nn.taskId }?.profile?.startLevel } ?: 1
            val late = n != null && (n.level > startLevel || n.snoozesUsed > 0 || n.quiet)
            s.copy(
                records = s.records + (key to Record(if (late) Outcome.LATE else Outcome.DONE, null, now)),
                nags = s.nags - key,
                started = s.started + key,
            )
        }
        tick(ctx)
    }

    fun canSnooze(s: AppState, n: Nag): Boolean {
        val p = s.tasks.firstOrNull { it.id == n.taskId }?.profile ?: return false
        return n.level < p.maxLevel && n.snoozesUsed < p.ladder.size
    }

    fun snoozeMinutes(s: AppState, n: Nag): Int? {
        val p = s.tasks.firstOrNull { it.id == n.taskId }?.profile ?: return null
        return p.ladder.getOrNull(n.snoozesUsed)
    }

    fun snooze(ctx: Context, key: String) {
        val now = System.currentTimeMillis()
        Store.update { s ->
            val n = s.nags[key] ?: return@update s
            val mins = snoozeMinutes(s, n) ?: return@update s
            if (!canSnooze(s, n)) return@update s
            s.copy(nags = s.nags + (key to n.copy(nextAt = now + mins * MIN, snoozesUsed = n.snoozesUsed + 1, showing = false)))
        }
        tick(ctx)
    }

    /** Back / minimise: counts as ignoring — the nag returns at its next comeback time. */
    fun minimise(ctx: Context) {
        Store.update { s -> s.copy(nags = s.nags.mapValues { (_, n) -> n.copy(showing = false) }) }
        tick(ctx)
    }

    /** Opened from the "unanswered" notification: bring open nags back on screen now. */
    fun bringBack() {
        Store.update { s ->
            s.copy(nags = s.nags.mapValues { (_, n) ->
                if (!n.quiet && s.records[n.key] == null) n.copy(showing = true, level = maxOf(n.level, 1)) else n
            })
        }
    }

    fun notToday(ctx: Context, key: String, choice: Choice, reason: String?) {
        val now = System.currentTimeMillis()
        Store.update { s ->
            val parts = key.split('|')
            val taskId = parts[0]
            val day = parts[1].toLong()
            val minute = parts[2].toInt()
            val rec: Outcome
            var extras = s.extras
            when (choice) {
                Choice.Tomorrow -> { rec = Outcome.MOVED; extras = extras + Extra(taskId, day + 1, minute) }
                is Choice.Later -> { rec = Outcome.MOVED; extras = extras + Extra(taskId, day, choice.minuteOfDay) }
                Choice.Skip -> {
                    if (Rules.skipsLeft(s, taskId, day) <= 0) return@update s
                    rec = Outcome.SKIPPED
                }
                Choice.Clear -> rec = Outcome.CLEARED
                Choice.Rest -> rec = Outcome.REST
                Choice.Forgot -> rec = Outcome.MISSED
            }
            val why = if (choice == Choice.Forgot) "Forgot" else reason
            s.copy(
                records = s.records + (key to Record(rec, why, now)),
                nags = s.nags - key,
                started = s.started + key,
                extras = extras.distinct(),
            )
        }
        tick(ctx)
    }

    /** Tick-off from the Today list (before or after its nag). */
    fun markDone(ctx: Context, o: Occurrence) = done(ctx, o.key)

    /**
     * Takes back an answer (a tick-off, "Not today", or a sweep answer). A "Move" also takes
     * back the extra it created, unless that extra was already answered. The occurrence then
     * goes back to what it would be without the answer: waiting for its time if that is still
     * ahead, unanswered (quiet, so it is in the sweep) if it already passed today.
     */
    fun undo(ctx: Context, key: String) {
        val now = System.currentTimeMillis()
        Store.update { s ->
            val parts = key.split('|')
            val taskId = parts.getOrNull(0)
            val day = parts.getOrNull(1)?.toLongOrNull()
            val minute = parts.getOrNull(2)?.toIntOrNull()
            if (taskId == null || day == null || minute == null) return@update s.copy(records = s.records - key)

            val old = s.records[key]
            val records = s.records - key
            var extras = s.extras
            var nags = s.nags
            var started = s.started

            if (old?.outcome == Outcome.MOVED) {
                val tomorrow = Extra(taskId, day + 1, minute)
                val made = if (tomorrow in extras) tomorrow else extras
                    .filter { e ->
                        val k = occKey(e.taskId, e.day, e.minuteOfDay)
                        val n = nags[k]
                        e.taskId == taskId && e.day == day && e.minuteOfDay > minute &&
                            records[k] == null && (n == null || n.quiet || !n.showing)
                    }
                    .minByOrNull { it.minuteOfDay }
                if (made != null) {
                    val ek = occKey(made.taskId, made.day, made.minuteOfDay)
                    if (records[ek] == null) { // already answered: keep it
                        extras = extras - made
                        nags = nags - ek
                        started = started - ek
                    }
                }
            }

            val at = Clock.at(day, minute)
            val today = Clock.today(now)
            when {
                at > now -> {
                    // Still ahead: step 2 of advance() starts it normally at its time.
                    started = started - key
                    nags = nags - key
                }
                day == today -> {
                    started = started + key
                    val task = s.tasks.firstOrNull { it.id == taskId }
                    if (task != null && !task.archived) {
                        nags = nags + (key to Nag(
                            key = key, taskId = taskId, day = day, minuteOfDay = minute, scheduledAt = at,
                            level = 0, nextLevel = task.profile.startLevel, nextAt = now, quiet = true,
                        ))
                    }
                }
                else -> started = started + key
            }
            s.copy(records = records, extras = extras, nags = nags, started = started)
        }
        tick(ctx)
    }

    // ---------------- tasks ----------------

    fun save(ctx: Context, t: Task) {
        Store.update { s ->
            val old = s.tasks.firstOrNull { it.id == t.id }
            val today = Clock.today()
            // Editing keeps history and the streak; today's live nag is reset if the time changed.
            // Only today's regular occurrence moves — "Later today" extras keep their own nags.
            var nags = s.nags
            var started = s.started
            var records = s.records
            if (old != null && old.minuteOfDay != t.minuteOfDay) {
                val oldKey = occKey(t.id, today, old.minuteOfDay)
                val newKey = occKey(t.id, today, t.minuteOfDay)
                val isExtraAtOld = s.extras.any { it.taskId == t.id && it.day == today && it.minuteOfDay == old.minuteOfDay }
                if (!isExtraAtOld) {
                    nags = nags - oldKey
                    started = started - oldKey
                    // A habit already answered today: carry the answer over so the new time doesn't
                    // nag again. A one-off keeps its answer at the old time as history; the new time
                    // is a fresh reminder that step 2 of advance() starts at its time.
                    val rec = records[oldKey]
                    if (t.type == TaskType.HABIT && rec != null && records[newKey] == null) {
                        records = records - oldKey + (newKey to rec)
                        started = started + newKey
                    }
                }
            }
            // A one-off moved off today: today's live nag goes (its answer, if any, stays as history).
            if (old != null && t.type == TaskType.ONE_OFF && old.startDay != t.startDay && old.startDay == today) {
                val oldKey = occKey(t.id, today, old.minuteOfDay)
                val isExtraAtOld = s.extras.any { it.taskId == t.id && it.day == today && it.minuteOfDay == old.minuteOfDay }
                if (!isExtraAtOld) {
                    nags = nags - oldKey
                    started = started - oldKey
                }
            }
            if (old != null) {
                val newKey = occKey(t.id, today, t.minuteOfDay)
                val isExtraAt = { m: Int -> s.extras.any { it.taskId == t.id && it.day == today && it.minuteOfDay == m } }
                // No longer due today (e.g. days changed): drop today's live nag for it.
                if (!Rules.isScheduled(t, today) && !isExtraAt(t.minuteOfDay) && records[newKey] == null) {
                    nags = nags - newKey
                    started = started - newKey
                    if (old.minuteOfDay != t.minuteOfDay) {
                        val oldKey = occKey(t.id, today, old.minuteOfDay)
                        if (!isExtraAt(old.minuteOfDay) && records[oldKey] == null) {
                            nags = nags - oldKey
                            started = started - oldKey
                        }
                    }
                }
                // Profile changed mid-nag: keep the nag, but within the new profile's levels.
                val n = nags[newKey]
                if (old.profile != t.profile && n != null) {
                    val p = t.profile
                    nags = nags + (newKey to n.copy(
                        nextLevel = n.nextLevel.coerceIn(p.startLevel, p.maxLevel),
                        level = minOf(n.level, p.maxLevel),
                        snoozesUsed = minOf(n.snoozesUsed, p.ladder.size),
                        topShows = 0,
                    ))
                }
            }
            s.copy(
                tasks = if (old != null) s.tasks.map { if (it.id == t.id) t else it } else s.tasks + t,
                nags = nags, started = started, records = records,
            )
        }
        tick(ctx)
    }

    fun archive(ctx: Context, id: String, archived: Boolean) {
        Store.update { s ->
            // Archiving forgets that today's unanswered occurrences started, so unarchiving
            // the same day restarts them (quietly if their time is long past).
            val todayPrefix = "$id|${Clock.today()}|"
            s.copy(
                tasks = s.tasks.map { if (it.id == id) it.copy(archived = archived) else it },
                nags = if (archived) s.nags.filterValues { it.taskId != id } else s.nags,
                started = if (archived) {
                    s.started.filter { !(it.startsWith(todayPrefix) && s.records[it] == null) }.toSet()
                } else s.started,
            )
        }
        tick(ctx)
    }

    fun delete(ctx: Context, id: String) {
        Store.update { s ->
            s.copy(
                tasks = s.tasks.filter { it.id != id },
                records = s.records.filterKeys { !it.startsWith("$id|") },
                nags = s.nags.filterValues { it.taskId != id },
                extras = s.extras.filter { it.taskId != id },
                started = s.started.filter { !it.startsWith("$id|") }.toSet(),
            )
        }
        tick(ctx)
    }

    fun updateSettings(ctx: Context, block: (com.harshith.nag.data.Settings) -> com.harshith.nag.data.Settings) {
        Store.update { it.copy(settings = block(it.settings)) }
        tick(ctx)
    }
}
