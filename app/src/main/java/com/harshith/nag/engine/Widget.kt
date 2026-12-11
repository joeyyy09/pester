package com.harshith.nag.engine

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.View
import android.widget.RemoteViews
import com.harshith.nag.R
import com.harshith.nag.data.AppState
import com.harshith.nag.data.Occurrence
import com.harshith.nag.data.Outcome
import com.harshith.nag.data.Store
import com.harshith.nag.ui.MainActivity

/**
 * Home-screen widget: today's count and what's still open. It never updates on its own
 * (updatePeriodMillis = 0); [Engine.tick] pushes a fresh copy whenever anything changes,
 * including the midnight housekeeping alarm, so it costs no extra wake-ups.
 */
class NagWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        Store.init(context.applicationContext)
        render(context, Store.get(), manager, ids)
    }

    companion object {
        private val ITEMS = intArrayOf(R.id.w_item1, R.id.w_item2, R.id.w_item3, R.id.w_item4)
        private const val EMBER = 0xFFFF6B2C.toInt() // C.Ember

        /** [text] with only its first character tinted ember (the nagging dot / the check). */
        private fun emberLead(text: String): CharSequence = SpannableString(text).apply {
            setSpan(ForegroundColorSpan(EMBER), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }

        fun update(ctx: Context, s: AppState) {
            val manager = AppWidgetManager.getInstance(ctx) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(ctx, NagWidget::class.java))
            if (ids.isNotEmpty()) render(ctx, s, manager, ids)
        }

        private fun render(ctx: Context, s: AppState, manager: AppWidgetManager, ids: IntArray) {
            val now = System.currentTimeMillis()
            val today = Clock.today(now)
            // During quiet hours nothing takes over, so no item gets the "nagging now" dot.
            val quietNow = Clock.inQuiet(Clock.minuteNow(now), s.settings.quietStart, s.settings.quietEnd)
            val occ = Rules.occurrences(s, today)
            val done = occ.count { s.records[it.key]?.outcome.let { o -> o == Outcome.DONE || o == Outcome.LATE } }
            // Open = not answered yet. Ones nagging right now first, then by time.
            val open = occ.filter { s.records[it.key] == null }
                .sortedWith(compareBy<Occurrence>({ s.nags[it.key]?.let { n -> if (n.quiet) 1 else 0 } ?: 2 }, { it.minuteOfDay }))

            val v = RemoteViews(ctx.packageName, R.layout.widget_today)
            v.setTextViewText(R.id.w_count, if (occ.isEmpty()) "" else "$done of ${occ.size} done")
            v.setViewVisibility(R.id.w_progress, if (occ.isEmpty()) View.GONE else View.VISIBLE)
            v.setProgressBar(R.id.w_progress, occ.size.coerceAtLeast(1), done, false)
            ITEMS.forEachIndexed { i, id ->
                val o = open.getOrNull(i)
                val text: CharSequence? = when {
                    o != null && i == ITEMS.lastIndex && open.size > ITEMS.size -> "+${open.size - i} more"
                    o != null -> {
                        val line = "${Clock.time(o.minuteOfDay)}  ${o.task.title}"
                        if (s.nags[o.key]?.quiet == false && !quietNow) emberLead("●  $line") else line
                    }
                    i == 0 -> if (occ.isEmpty()) "Nothing scheduled today" else emberLead("✓ All clear")
                    else -> null
                }
                v.setViewVisibility(id, if (text == null) View.GONE else View.VISIBLE)
                if (text != null) v.setTextViewText(id, text)
            }
            val open_ = PendingIntent.getActivity(
                ctx, 20, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            v.setOnClickPendingIntent(android.R.id.background, open_)
            manager.updateAppWidget(ids, v)
        }
    }
}
