package com.harshith.nag.engine

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.KeyguardManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.RingtoneManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import com.harshith.nag.R
import com.harshith.nag.data.AppState
import com.harshith.nag.ui.takeover.TakeoverActivity

/** Notifications + launching the takeover. */
object Alerts {
    const val CH_NAG = "nag_takeover"
    const val CH_NAG_BANNER = "nag_banner"
    const val CH_STATUS = "nag_status"
    private const val ID_TAKEOVER = 1
    private const val ID_STATUS = 2
    private const val ID_SWEEP = 3

    fun createChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_NAG, "Takeovers", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Full-screen nags. Sound and vibration are played by the takeover itself."
                setSound(null, null)
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_NAG_BANNER, "Takeovers · phone in use", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Nags shown as a banner while you use the phone and Pester can't draw over other apps."
                setSound(
                    RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 400, 300, 400)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_STATUS, "Unanswered", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Tasks waiting for an answer"
                setShowBadge(true)
            },
        )
    }

    /** App-level notifications on, and (13+) the runtime permission granted. */
    fun canNotify(ctx: Context): Boolean {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        return nm.areNotificationsEnabled() && (
            Build.VERSION.SDK_INT < 33 ||
                ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            )
    }

    /** The Takeovers channel still pops on screen (the user can turn it down in system settings). */
    fun takeoverChannelOk(ctx: Context): Boolean {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val importance = nm.getNotificationChannel(CH_NAG)?.importance ?: 0
        return importance >= NotificationManager.IMPORTANCE_HIGH
    }

    fun takeoverIntent(ctx: Context, mode: String): Intent =
        Intent(ctx, TakeoverActivity::class.java)
            .putExtra(TakeoverActivity.EXTRA_MODE, mode)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION)

    private fun pi(ctx: Context, mode: String, code: Int) = PendingIntent.getActivity(
        ctx, code, takeoverIntent(ctx, mode),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    fun render(ctx: Context, s: AppState, showTakeover: Boolean, showSweep: Boolean) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val showing = s.nags.values.filter { it.showing && !it.quiet }

        if (showing.isEmpty()) nm.cancel(ID_TAKEOVER)
        if (showTakeover && showing.isNotEmpty()) {
            val first = showing.minBy { it.scheduledAt }
            val title = s.tasks.firstOrNull { it.id == first.taskId }?.title ?: "Pester"
            val more = if (showing.size > 1) " · +${showing.size - 1} more" else ""
            fullScreen(ctx, ID_TAKEOVER, TakeoverActivity.MODE_NAG, title,
                "${Rules.ordinal(first.level)} reminder · ${Clock.time(first.minuteOfDay)}$more", 10)
        }

        if (showSweep) {
            val n = Rules.sweepItems(s).size
            fullScreen(ctx, ID_SWEEP, TakeoverActivity.MODE_SWEEP, "Evening sweep",
                "$n ${if (n == 1) "thing" else "things"} you didn't answer today", 11)
        } else if (Rules.sweepItems(s).isEmpty()) {
            nm.cancel(ID_SWEEP)
        }

        // Quiet summary of anything still open today.
        val open = s.nags.values.filter { s.records[it.key] == null && !it.showing }
        if (open.isEmpty() || !canNotify(ctx)) {
            nm.cancel(ID_STATUS)
        } else {
            val names = open.sortedBy { it.scheduledAt }
                .mapNotNull { n -> s.tasks.firstOrNull { it.id == n.taskId }?.title }
            val list = names.joinToString(", ")
            // Only a comeback still on the nag's own day is promised; one paused past midnight
            // just needs an answer before the day closes.
            val nextBack = open.filter { !it.quiet && Clock.today(it.nextAt) == it.day }.minOfOrNull { it.nextAt }
            val pausedPastMidnight = nextBack == null && open.any { !it.quiet }
            val text = when {
                nextBack != null -> "Back at ${Clock.timeOf(nextBack)} · $list"
                pausedPastMidnight -> "Answer before midnight · $list"
                else -> list
            }
            val mode = when {
                nextBack != null -> TakeoverActivity.MODE_NAG_ALL
                pausedPastMidnight && open.none { it.quiet } -> TakeoverActivity.MODE_NAG_ALL
                else -> TakeoverActivity.MODE_SWEEP
            }
            val n = Notification.Builder(ctx, CH_STATUS)
                .setSmallIcon(R.drawable.ic_flame)
                .setContentTitle("${open.size} unanswered")
                .setContentText(text)
                .setOngoing(true)
                .setColor(0xFFFF6B2C.toInt())
                .setContentIntent(pi(ctx, mode, 12))
                .build()
            nm.notify(ID_STATUS, n)
        }
    }

    private fun fullScreen(ctx: Context, id: Int, mode: String, title: String, text: String, code: Int) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val p = pi(ctx, mode, code)
        val callBlocks = (mode == TakeoverActivity.MODE_NAG || mode == TakeoverActivity.MODE_SWEEP) && inCall(ctx)
        // Phone unlocked and in use, with "Display over other apps": open the takeover directly
        // and post no notification, so no heads-up banner sits on top of the takeover. Locked or
        // screen off, the full-screen notification below is what wakes the phone.
        if (!callBlocks && Settings.canDrawOverlays(ctx) && inUse(ctx)) {
            if (runCatching { ctx.startActivity(takeoverIntent(ctx, mode)) }.isSuccess) {
                nm.cancel(id)
                return
            }
        }
        if (canNotify(ctx)) {
            val n = Notification.Builder(ctx, channelFor(ctx, mode))
                .setSmallIcon(R.drawable.ic_flame)
                .setContentTitle(title)
                .setContentText(text)
                .setCategory(Notification.CATEGORY_ALARM)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setColor(0xFFFF6B2C.toInt())
                .setOngoing(true)
                .setAutoCancel(false)
                .setContentIntent(p)
                .setFullScreenIntent(p, true)
                .apply { if (mode != TakeoverActivity.MODE_TEST) setDeleteIntent(dismissIntent(ctx)) }
                .build()
            // An update to a notification that is already posted does not launch its
            // full-screen intent again, so each escalation (screen off, phone locked) would
            // stay silent. Re-post it so every comeback really takes over.
            nm.cancel(id)
            nm.notify(id, n)
        }
        // With "Display over other apps", we may start the takeover directly even while
        // the phone is in use — a real takeover instead of a heads-up banner.
        // Never during a call: the notification alone waits, and the nag returns at its next time.
        if (!callBlocks && Settings.canDrawOverlays(ctx)) {
            runCatching { ctx.startActivity(takeoverIntent(ctx, mode)) }
        }
    }

    /**
     * Phone in use without "Display over other apps": the full-screen intent only shows a
     * heads-up banner and the takeover (which plays its own sound) never opens, so post on the
     * audible channel. Otherwise the takeover opens and plays the sound itself: stay silent here.
     */
    private fun inUse(ctx: Context): Boolean =
        ctx.getSystemService(PowerManager::class.java)?.isInteractive == true &&
            ctx.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == false

    private fun channelFor(ctx: Context, mode: String): String {
        if (mode != TakeoverActivity.MODE_NAG && mode != TakeoverActivity.MODE_SWEEP) return CH_NAG
        // In a call: the silent channel, so nothing rings over the conversation.
        if (inCall(ctx)) return CH_NAG
        if (Settings.canDrawOverlays(ctx)) return CH_NAG
        val interactive = ctx.getSystemService(PowerManager::class.java)?.isInteractive == true
        val locked = ctx.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked != false
        return if (interactive && !locked) CH_NAG_BANNER else CH_NAG
    }

    /** Audio modes of a ringing or active phone/VoIP call (4-6: call screening and redirects, API 31+/33+). */
    val CALL_MODES = setOf(
        AudioManager.MODE_RINGTONE, AudioManager.MODE_IN_CALL, AudioManager.MODE_IN_COMMUNICATION, 4, 5, 6,
    )

    /** A phone or VoIP call is ringing or in progress. */
    fun inCall(ctx: Context): Boolean =
        runCatching { ctx.getSystemService(AudioManager::class.java)?.mode in CALL_MODES }.getOrDefault(false)

    /** Swiping the takeover notification away counts as ignoring it, like Back on the takeover. */
    private fun dismissIntent(ctx: Context): PendingIntent = PendingIntent.getBroadcast(
        ctx, 14, Intent(ctx, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_DISMISS),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun showTest(ctx: Context) {
        fullScreen(ctx, ID_TAKEOVER, TakeoverActivity.MODE_TEST, "Test nag", "This is what a takeover looks like", 13)
    }

    fun cancelTakeover(ctx: Context) {
        ctx.getSystemService(NotificationManager::class.java).cancel(ID_TAKEOVER)
    }

    fun cancelSweep(ctx: Context) {
        ctx.getSystemService(NotificationManager::class.java).cancel(ID_SWEEP)
    }
}
