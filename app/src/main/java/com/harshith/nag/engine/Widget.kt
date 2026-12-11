package com.harshith.nag.engine

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import com.harshith.nag.R
import com.harshith.nag.data.AppState
import com.harshith.nag.data.Outcome
import com.harshith.nag.data.Store
import com.harshith.nag.data.TaskType
import com.harshith.nag.ui.MainActivity
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Home-screen widgets: Today (scrolling list you can tick off), Up next (ember card) and
 * Streak (perfect days + this week). None of them update on their own (updatePeriodMillis = 0):
 * [Engine.tick] pushes fresh copies whenever anything changes, including the midnight
 * housekeeping alarm, so they cost no extra wake-ups.
 */
object Widgets {
    private const val EMBER = 0xFFFF6B2C.toInt()
    private const val TEXT = 0xFFF5F2EE.toInt()
    private const val MUTED = 0xFF8A8680.toInt()
    private const val FAINT = 0xFF5A5752.toInt()

    fun updateAll(ctx: Context, s: AppState) {
        val m = AppWidgetManager.getInstance(ctx) ?: return
        ids(ctx, m, NagWidget::class.java).takeIf { it.isNotEmpty() }?.let { renderToday(ctx, s, m, it) }
        ids(ctx, m, NextWidget::class.java).takeIf { it.isNotEmpty() }?.let { renderNext(ctx, s, m, it) }
        ids(ctx, m, StreakWidget::class.java).takeIf { it.isNotEmpty() }?.let { renderStreak(ctx, s, m, it) }
    }

    private fun ids(ctx: Context, m: AppWidgetManager, c: Class<*>) = m.getAppWidgetIds(ComponentName(ctx, c))

    private fun openApp(ctx: Context, code: Int): PendingIntent = PendingIntent.getActivity(
        ctx, code, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    // ---------------- shared model ----------------

    enum class State { NOW, OPEN, WAITING, DONE, ANSWERED }

    data class Row(val key: String, val title: String, val meta: String, val minute: Int, val state: State)

    private fun isDone(o: Outcome?) = o == Outcome.DONE || o == Outcome.LATE

    /** Today's occurrences as widget rows: nagging now first, then open by time, then answered. */
    fun todayRows(s: AppState, now: Long = System.currentTimeMillis()): List<Row> {
        val today = Clock.today(now)
        val minute = Clock.minuteNow(now)
        val quietNow = Clock.inQuiet(minute, s.settings.quietStart, s.settings.quietEnd)
        return Rules.occurrences(s, today).map { o ->
            val rec = s.records[o.key]
            val nag = s.nags[o.key]
            val time = Clock.time(o.minuteOfDay)
            val state = when {
                isDone(rec?.outcome) -> State.DONE
                rec != null -> State.ANSWERED
                nag != null && !nag.quiet && !quietNow -> State.NOW
                nag != null || o.minuteOfDay <= minute -> State.WAITING
                else -> State.OPEN
            }
            val streak = if (o.task.type == TaskType.HABIT) Rules.streak(s, o.task, today) else 0
            val meta = when (state) {
                State.DONE -> "${if (rec?.outcome == Outcome.LATE) "Done late" else "Done"} · $time"
                State.ANSWERED -> "${outcomeLabel(rec!!.outcome)} · $time"
                State.NOW -> "$time · nagging now"
                State.WAITING -> "$time · waiting for an answer"
                State.OPEN -> when {
                    o.task.type == TaskType.ONE_OFF -> "$time · reminder"
                    streak > 0 -> "$time · ${Rules.streakUnit(o.task, streak)}"
                    else -> time
                }
            }
            Row(o.key, o.task.title, meta, o.minuteOfDay, state)
        }.sortedWith(compareBy({ it.state.ordinal.let { r -> if (r <= State.WAITING.ordinal) 0 else 1 } }, { if (it.state == State.NOW) 0 else 1 }, { it.minute }))
    }

    private fun outcomeLabel(o: Outcome) = when (o) {
        Outcome.SKIPPED -> "Skipped"
        Outcome.MOVED -> "Moved"
        Outcome.CLEARED -> "Cleared"
        Outcome.MISSED -> "Missed"
        Outcome.REST -> "Rest day"
        Outcome.DONE -> "Done"
        Outcome.LATE -> "Done late"
    }

    // ---------------- Today ----------------

    private fun renderToday(ctx: Context, s: AppState, m: AppWidgetManager, ids: IntArray) {
        val now = System.currentTimeMillis()
        val today = Clock.today(now)
        val rows = todayRows(s, now)
        val done = rows.count { it.state == State.DONE }
        val anyOpen = rows.any { it.state == State.NOW || it.state == State.OPEN || it.state == State.WAITING }

        for (id in ids) {
            val v = RemoteViews(ctx.packageName, R.layout.widget_today)
            v.setTextViewText(R.id.w_date, LocalDate.ofEpochDay(today)
                .format(DateTimeFormatter.ofPattern("EEE · d MMM", Locale.ENGLISH)).uppercase(Locale.ENGLISH))
            if (rows.isEmpty()) {
                v.setTextViewText(R.id.w_count, "")
                v.setViewVisibility(R.id.w_progress, View.INVISIBLE)
            } else {
                v.setTextViewText(R.id.w_count, SpannableStringBuilder().apply {
                    append("$done")
                    val start = length
                    append("/${rows.size}")
                    setSpan(ForegroundColorSpan(FAINT), start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                })
                v.setViewVisibility(R.id.w_progress, View.VISIBLE)
                v.setProgressBar(R.id.w_progress, rows.size, done, false)
            }
            v.setContentDescription(R.id.w_count, "$done of ${rows.size} done")

            // Empty state doubles as the "all clear" moment.
            when {
                rows.isEmpty() -> {
                    v.setTextViewText(R.id.w_empty_title, "Nothing today")
                    v.setTextViewText(R.id.w_empty_sub, "Tap to add a habit")
                }
                !anyOpen -> {
                    v.setTextViewText(R.id.w_empty_title, "All clear")
                    v.setTextViewText(R.id.w_empty_sub,
                        if (Rules.isPerfect(s, today)) "Perfect day · ${Rules.perfectDays(s, today)} so far" else "Nothing left today")
                }
            }
            v.setViewVisibility(R.id.w_list, if (anyOpen) View.VISIBLE else View.GONE)
            v.setViewVisibility(R.id.w_empty, if (anyOpen) View.GONE else View.VISIBLE)

            val svc = Intent(ctx, TodayWidgetService::class.java)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            svc.data = Uri.parse(svc.toUri(Intent.URI_INTENT_SCHEME))
            @Suppress("DEPRECATION")
            v.setRemoteAdapter(R.id.w_list, svc)
            v.setPendingIntentTemplate(R.id.w_list, PendingIntent.getBroadcast(
                ctx, 30, Intent(ctx, NagWidget::class.java).setAction(NagWidget.ACTION_ROW),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            ))
            v.setOnClickPendingIntent(R.id.w_header, openApp(ctx, 31))
            v.setOnClickPendingIntent(R.id.w_empty, openApp(ctx, 31))
            m.updateAppWidget(id, v)
        }
        @Suppress("DEPRECATION")
        m.notifyAppWidgetViewDataChanged(ids, R.id.w_list)
    }

    /** One list row. Tapping an open row marks it done; tapping a done row takes it back. */
    fun rowView(ctx: Context, r: Row): RemoteViews {
        val v = RemoteViews(ctx.packageName, R.layout.widget_today_row)
        v.setTextViewText(R.id.r_title, r.title)
        v.setTextViewText(R.id.r_meta, r.meta)
        val check = when (r.state) {
            State.NOW -> R.drawable.widget_check_now
            State.DONE -> R.drawable.widget_check_done
            State.ANSWERED -> R.drawable.widget_check_answered
            else -> R.drawable.widget_check_open
        }
        v.setImageViewResource(R.id.r_check, check)
        val answered = r.state == State.DONE || r.state == State.ANSWERED
        v.setTextColor(R.id.r_title, if (answered) MUTED else TEXT)
        v.setTextColor(R.id.r_meta, when (r.state) {
            State.NOW, State.WAITING -> EMBER
            State.DONE, State.ANSWERED -> FAINT
            else -> MUTED
        })
        v.setViewVisibility(R.id.r_pill, if (r.state == State.NOW) View.VISIBLE else View.GONE)
        v.setInt(R.id.r_root, "setBackgroundResource", if (r.state == State.NOW) R.drawable.widget_row_now else 0)
        // The highlighted NOW row needs room so its check sits inside the outline.
        val dp = ctx.resources.displayMetrics.density
        v.setViewPadding(R.id.r_root, if (r.state == State.NOW) (12 * dp).toInt() else 0, (6 * dp).toInt(), (10 * dp).toInt(), (6 * dp).toInt())
        val op = when (r.state) {
            State.DONE -> NagWidget.OP_UNDO
            State.ANSWERED -> null
            else -> NagWidget.OP_DONE
        }
        v.setContentDescription(R.id.r_check, when (op) {
            NagWidget.OP_DONE -> "Mark ${r.title} done"
            NagWidget.OP_UNDO -> "Undo ${r.title}"
            else -> null
        })
        if (op != null) {
            v.setOnClickFillInIntent(R.id.r_root, Intent().putExtra(NagWidget.EXTRA_KEY, r.key).putExtra(NagWidget.EXTRA_OP, op))
        }
        return v
    }

    // ---------------- Up next ----------------

    private fun renderNext(ctx: Context, s: AppState, m: AppWidgetManager, ids: IntArray) {
        val now = System.currentTimeMillis()
        val today = Clock.today(now)
        val rows = todayRows(s, now)
        val open = rows.filter { it.state == State.NOW || it.state == State.OPEN || it.state == State.WAITING }
        val pick = open.firstOrNull { it.state == State.NOW }
            ?: open.firstOrNull { it.state == State.OPEN }
            ?: open.firstOrNull()

        val v = RemoteViews(ctx.packageName, R.layout.widget_next)
        var taskId: String? = null
        if (pick != null) {
            taskId = pick.key.substringBefore('|')
            val time = Clock.time(pick.minute)
            v.setTextViewText(R.id.n_label, when (pick.state) {
                State.NOW -> {
                    val lvl = s.nags[pick.key]?.level ?: 0
                    if (lvl > 1) "${Rules.ordinal(lvl).uppercase(Locale.ENGLISH)} REMINDER · $time" else "NOW · $time"
                }
                State.WAITING -> "STILL OPEN · $time"
                else -> "UP NEXT · $time"
            })
            v.setTextViewText(R.id.n_title, pick.title)
            val rest = open.size - 1
            v.setTextViewText(R.id.n_more, if (rest > 0) "+$rest" else "")
            v.setContentDescription(R.id.n_more, if (rest > 0) "$rest more today" else null)
        } else {
            // Nothing open today: show the first thing coming up in the next week.
            var found = false
            for (d in today + 1..today + 7) {
                val o = Rules.occurrences(s, d).firstOrNull { s.records[it.key] == null } ?: continue
                val day = if (d == today + 1) "TOMORROW" else LocalDate.ofEpochDay(d)
                    .format(DateTimeFormatter.ofPattern("EEE", Locale.ENGLISH)).uppercase(Locale.ENGLISH)
                v.setTextViewText(R.id.n_label, "$day · ${Clock.time(o.minuteOfDay)}")
                v.setTextViewText(R.id.n_title, o.task.title)
                v.setTextViewText(R.id.n_more, if (rows.isNotEmpty()) "✓" else "")
                taskId = o.task.id
                found = true
                break
            }
            if (!found) {
                v.setTextViewText(R.id.n_label, "ALL CLEAR")
                v.setTextViewText(R.id.n_title, if (s.tasks.isEmpty()) "Add your first habit" else "Nothing coming up")
                v.setTextViewText(R.id.n_more, "")
            }
        }
        val task = s.tasks.firstOrNull { it.id == taskId }
        val streak = task?.takeIf { it.type == TaskType.HABIT }?.let { Rules.streak(s, it, today) } ?: 0
        if (task != null && streak > 0) {
            v.setViewVisibility(R.id.n_pill, View.VISIBLE)
            v.setTextViewText(R.id.n_pill_text, Rules.streakUnit(task, streak))
        } else {
            val perfect = Rules.perfectDays(s, today)
            v.setViewVisibility(R.id.n_pill, if (perfect > 0) View.VISIBLE else View.GONE)
            v.setTextViewText(R.id.n_pill_text, if (perfect == 1) "1 perfect day" else "$perfect perfect days")
        }
        v.setOnClickPendingIntent(android.R.id.background, openApp(ctx, 32))
        m.updateAppWidget(ids, v)
    }

    // ---------------- Streak ----------------

    private val DOTS = intArrayOf(R.id.s_dot1, R.id.s_dot2, R.id.s_dot3, R.id.s_dot4, R.id.s_dot5, R.id.s_dot6, R.id.s_dot7)
    private val DAYS = intArrayOf(R.id.s_day1, R.id.s_day2, R.id.s_day3, R.id.s_day4, R.id.s_day5, R.id.s_day6, R.id.s_day7)

    private fun renderStreak(ctx: Context, s: AppState, m: AppWidgetManager, ids: IntArray) {
        val today = Clock.today()
        val perfect = Rules.perfectDays(s, today)
        val v = RemoteViews(ctx.packageName, R.layout.widget_streak)
        v.setTextViewText(R.id.s_num, "$perfect")
        v.setTextViewText(R.id.s_label, if (perfect == 1) "perfect day" else "perfect days")
        val ws = Clock.weekStart(today)
        for (i in 0 until 7) {
            val d = ws + i
            val dot = when {
                d > today -> R.drawable.widget_dot_future
                Rules.isPerfect(s, d) -> R.drawable.widget_dot_full
                d == today -> R.drawable.widget_dot_today
                Rules.occurrences(s, d).isEmpty() -> R.drawable.widget_dot_future
                else -> R.drawable.widget_dot_missed
            }
            v.setImageViewResource(DOTS[i], dot)
            v.setTextColor(DAYS[i], if (d == today) EMBER else FAINT)
        }
        val (kept, due) = Rules.keptThisWeek(s, today)
        v.setTextViewText(R.id.s_kept, if (due > 0) "This week · ${kept * 100 / due}% kept" else "This week · nothing due yet")
        v.setContentDescription(R.id.s_week, "This week: ${(0 until 7).count { ws + it <= today && Rules.isPerfect(s, ws + it) }} perfect days")
        v.setOnClickPendingIntent(android.R.id.background, openApp(ctx, 33))
        m.updateAppWidget(ids, v)
    }
}

/** Today list widget. (Class name kept so widgets placed by older versions keep working.) */
class NagWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        Store.init(context.applicationContext)
        Widgets.updateAll(context, Store.get())
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_ROW) {
            Store.init(context.applicationContext)
            val key = intent.getStringExtra(EXTRA_KEY) ?: return
            when (intent.getStringExtra(EXTRA_OP)) {
                OP_DONE -> if (Store.get().records[key] == null) Engine.done(context, key)
                OP_UNDO -> if (Store.get().records[key] != null) Engine.undo(context, key)
            }
            return
        }
        super.onReceive(context, intent)
    }

    companion object {
        const val ACTION_ROW = "com.harshith.nag.WIDGET_ROW"
        const val EXTRA_KEY = "key"
        const val EXTRA_OP = "op"
        const val OP_DONE = "done"
        const val OP_UNDO = "undo"
    }
}

class NextWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        Store.init(context.applicationContext)
        Widgets.updateAll(context, Store.get())
    }
}

class StreakWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        Store.init(context.applicationContext)
        Widgets.updateAll(context, Store.get())
    }
}

/** Feeds the Today widget's list. Bound only while the launcher draws it; nothing runs in between. */
class TodayWidgetService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory = object : RemoteViewsFactory {
        private var rows: List<Widgets.Row> = emptyList()
        override fun onCreate() { Store.init(applicationContext) }
        override fun onDataSetChanged() {
            val all = Widgets.todayRows(Store.get())
            // Only listed while something is still open; otherwise the widget shows "All clear".
            rows = if (all.any { it.state != Widgets.State.DONE && it.state != Widgets.State.ANSWERED }) all else emptyList()
        }
        override fun onDestroy() {}
        override fun getCount() = rows.size
        override fun getViewAt(position: Int): RemoteViews =
            rows.getOrNull(position)?.let { Widgets.rowView(applicationContext, it) }
                ?: RemoteViews(packageName, R.layout.widget_today_row)
        override fun getLoadingView(): RemoteViews? = null
        override fun getViewTypeCount() = 1
        override fun getItemId(position: Int) = rows.getOrNull(position)?.key?.hashCode()?.toLong() ?: position.toLong()
        override fun hasStableIds() = true
    }
}
