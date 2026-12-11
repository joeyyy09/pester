package com.harshith.nag.ui.takeover

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Bundle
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

/** Sound + vibration per escalation level. Alarm stream, stops after a minute or on answer. */
object Sounder {
    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var playingLevel = 0
    private var generation = 0

    fun play(ctx: Context, level: Int, isFinal: Boolean) {
        val lvl = if (isFinal) 4 else level
        if (lvl == playingLevel && player != null) return
        stop()
        playingLevel = lvl
        val app = ctx.applicationContext
        val uri = when (lvl) {
            1, 2 -> RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            else -> RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        } ?: return
        val vol = when (lvl) { 1 -> 0.35f; 2 -> 0.55f; 3 -> 0.8f; else -> 1f }
        // Stop after a minute no matter what started (sound, vibration or both). L4's vibration
        // repeats forever on its own, so this must not depend on the player having started.
        val gen = ++generation
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ if (generation == gen) stop() }, 60_000)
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
                setVolume(vol, vol)
                prepare()
                start()
            }
        }.getOrNull()
        if (lvl >= 2) {
            val v = app.getSystemService(Vibrator::class.java)
            vibrator = v
            val pattern = when (lvl) {
                2 -> longArrayOf(0, 400, 300, 400)
                3 -> longArrayOf(0, 600, 300, 600, 300, 600)
                else -> longArrayOf(0, 800, 250, 800, 250, 800, 1200)
            }
            runCatching { v?.vibrate(VibrationEffect.createWaveform(pattern, if (lvl >= 4) 0 else -1)) }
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
