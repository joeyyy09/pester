package com.harshith.nag.ui.takeover

import android.content.Context
import android.app.NotificationManager
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.harshith.nag.data.Store
import com.harshith.nag.engine.Alerts
import com.harshith.nag.engine.Engine
import com.harshith.nag.ui.theme.NagTheme

/**
 * The takeover. Shown over the lock screen (showWhenLocked/turnScreenOn in the manifest)
 * via the full-screen notification, or started directly over other apps when
 * "Display over other apps" is allowed.
 */
class TakeoverActivity : ComponentActivity() {
    private var mode by mutableStateOf(MODE_NAG)

    /** A call starting while the takeover is up silences it at once (API 31+). */
    private val modeListener: Any? = if (Build.VERSION.SDK_INT >= 31) {
        AudioManager.OnModeChangedListener { m -> if (m in Alerts.CALL_MODES) Sounder.stop() }
    } else null

    override fun onStart() {
        super.onStart()
        if (Build.VERSION.SDK_INT >= 31) {
            val l = modeListener as? AudioManager.OnModeChangedListener ?: return
            runCatching { getSystemService(AudioManager::class.java)?.addOnModeChangedListener(mainExecutor, l) }
        }
    }

    override fun onStop() {
        super.onStop()
        if (Build.VERSION.SDK_INT >= 31) {
            val l = modeListener as? AudioManager.OnModeChangedListener ?: return
            runCatching { getSystemService(AudioManager::class.java)?.removeOnModeChangedListener(l) }
        }
    }

    override fun onResume() {
        super.onResume()
        // Below 31 there is no mode listener: catch a call on the way back in.
        if (Build.VERSION.SDK_INT < 31 && Alerts.inCall(this)) Sounder.stop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        Store.init(applicationContext)
        handle(intent)
        setContent {
            NagTheme {
                TakeoverRoot(
                    mode = mode,
                    onFinish = { finishTakeover() },
                    onMinimise = {
                        Engine.minimise(this)
                        finishTakeover()
                    },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(i: Intent?) {
        val m = i?.getStringExtra(EXTRA_MODE) ?: MODE_NAG
        if (m == MODE_NAG_ALL) Engine.bringBack()
        // A nag arriving while the sweep is open takes priority; the sweep comes back after.
        // (TakeoverRoot always shows showing nags first, so keeping MODE_SWEEP is enough.)
        val next = if (m == MODE_NAG_ALL) MODE_NAG else m
        mode = if (next == MODE_NAG && mode == MODE_SWEEP) MODE_SWEEP else next
    }

    private fun finishTakeover() {
        Sounder.stop()
        Alerts.cancelTakeover(this)
        finish()
    }

    override fun onDestroy() {
        super.onDestroy()
        if (!isChangingConfigurations) Sounder.stop()
    }
    // Leaving with Home or for a call is treated as ignoring: the nag's comeback time is
    // already set, so it simply returns then. (No onStop handling — lock-screen launches
    // can emit spurious stop/start pairs on some phones.)

    /** Home / Recents (a deliberate user exit, never a lock-screen glitch): silence at once. */
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        Sounder.stop()
    }

    companion object {
        const val EXTRA_MODE = "mode"
        const val MODE_NAG = "nag"
        const val MODE_NAG_ALL = "nag_all"
        const val MODE_SWEEP = "sweep"
        const val MODE_TEST = "test"
    }
}

/**
 * Sound + vibration per escalation level. Alarm stream, stops after a minute or on answer.
 * Reminders 1-2 follow the phone's silent/vibrate mode and Do Not Disturb; levels 3-4 always ring.
 */
object Sounder {
    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var playingLevel = 0
    private var generation = 0
    private val handler by lazy { Handler(Looper.getMainLooper()) }

    private const val RAMP_STEP_MS = 500L

    /** Ringer on silent, or Do Not Disturb filtering anything. Unknown filter counts as not silenced. */
    fun isSilenced(ctx: Context): Boolean {
        val am = ctx.getSystemService(AudioManager::class.java)
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val filter = nm?.currentInterruptionFilter ?: NotificationManager.INTERRUPTION_FILTER_UNKNOWN
        return am?.ringerMode == AudioManager.RINGER_MODE_SILENT ||
            (filter != NotificationManager.INTERRUPTION_FILTER_ALL && filter != NotificationManager.INTERRUPTION_FILTER_UNKNOWN)
    }

    private fun isVibrateOnly(ctx: Context): Boolean =
        ctx.getSystemService(AudioManager::class.java)?.ringerMode == AudioManager.RINGER_MODE_VIBRATE

    fun play(ctx: Context, level: Int, isFinal: Boolean) {
        val lvl = if (isFinal) 4 else level
        if (lvl == playingLevel && (player != null || vibrator != null)) return
        stop()
        playingLevel = lvl
        val app = ctx.applicationContext
        // In a call: one short buzz, no sound, whatever the level. playingLevel stays set so a
        // repeat play() at this level is deduped instead of buzzing again.
        if (Alerts.inCall(app)) {
            val v = app.getSystemService(Vibrator::class.java)
            vibrator = v
            runCatching { v?.vibrate(VibrationEffect.createOneShot(200, VibrationEffect.DEFAULT_AMPLITUDE)) }
            return
        }
        val early = lvl <= 2
        if (early && isSilenced(app)) return
        val vibrateOnly = early && isVibrateOnly(app)
        // Stop after a minute no matter what started (sound, vibration or both). L4's vibration
        // repeats forever on its own, so this must not depend on the player having started.
        val gen = ++generation
        handler.postDelayed({ if (generation == gen) stop() }, 60_000)
        if (!vibrateOnly) {
            val uri = when (lvl) {
                1, 2 -> RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                else -> RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            }
            val vol = when (lvl) { 1 -> 0.35f; 2 -> 0.55f; 3 -> 0.8f; else -> 1f }
            // The looping alarm (L3/L4) starts at 30% and swells to full over a few seconds.
            val crescendo = lvl >= 3
            val startVol = if (crescendo) vol * 0.3f else vol
            if (uri != null) {
                player = runCatching {
                    MediaPlayer().apply {
                        setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_ALARM)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                .build(),
                        )
                        setDataSource(app, uri)
                        isLooping = lvl >= 3
                        setVolume(startVol, startVol)
                        prepare()
                        start()
                    }
                }.getOrNull()
                if (crescendo) rampUp(gen, startVol, vol, if (lvl == 3) 6_000L else 4_000L)
            }
        }
        if (lvl >= 2 || vibrateOnly) {
            val v = app.getSystemService(Vibrator::class.java)
            vibrator = v
            val pattern = when (lvl) {
                1 -> longArrayOf(0, 250)
                2 -> longArrayOf(0, 400, 300, 400)
                3 -> longArrayOf(0, 600, 300, 600, 300, 600)
                else -> longArrayOf(0, 800, 250, 800, 250, 800, 1200)
            }
            runCatching { v?.vibrate(VibrationEffect.createWaveform(pattern, if (lvl >= 4) 0 else -1)) }
        }
    }

    /** Linear volume ramp in 500ms steps. Ends on its own once stop()/play() replaces the player. */
    private fun rampUp(gen: Int, from: Float, to: Float, totalMs: Long) {
        val p = player ?: return
        val steps = (totalMs / RAMP_STEP_MS).toInt()
        for (i in 1..steps) {
            val v = from + (to - from) * i / steps
            handler.postDelayed({
                if (player === p && generation == gen) runCatching { p.setVolume(v, v) }
            }, i * RAMP_STEP_MS)
        }
    }

    fun stop() {
        runCatching { player?.stop() }
        runCatching { player?.release() }
        player = null
        runCatching { vibrator?.cancel() }
        vibrator = null
        playingLevel = 0
    }
}
