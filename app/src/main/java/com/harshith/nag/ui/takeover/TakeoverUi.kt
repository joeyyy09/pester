package com.harshith.nag.ui.takeover

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.view.View
import android.view.accessibility.AccessibilityManager
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.harshith.nag.data.AppState
import com.harshith.nag.data.Nag
import com.harshith.nag.data.RepeatKind
import com.harshith.nag.data.Store
import com.harshith.nag.data.Task
import com.harshith.nag.data.TaskType
import com.harshith.nag.engine.Choice
import com.harshith.nag.engine.Clock
import com.harshith.nag.engine.Engine
import com.harshith.nag.engine.Rules
import com.harshith.nag.ui.ChoiceChip
import com.harshith.nag.ui.Flame
import com.harshith.nag.ui.GhostButton
import com.harshith.nag.ui.Pill
import com.harshith.nag.ui.PrimaryButton
import com.harshith.nag.ui.theme.C
import com.harshith.nag.ui.theme.Grotesk
import com.harshith.nag.ui.theme.T
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private data class Celebration(
    val title: String,
    val from: Int,
    val to: Int,
    val unit: String,
    val next: String?,
    /** Streak value just reached, when it is one worth marking (3, 7, 14, …). */
    val milestone: Int? = null,
    /** Total perfect days, when this answer just completed a perfect day. */
    val perfectDay: Int? = null,
    val isOneOff: Boolean = false,
    /** Streak counts weeks (X-a-week habit) rather than occurrences. */
    val weekly: Boolean = false,
    /** The old best (finished runs) this answer just beat by one, when it was worth beating (3+). */
    val newBest: Int? = null,
) {
    val special get() = milestone != null || perfectDay != null || newBest != null
}

private val MILESTONES = setOf(3, 7, 14, 30, 50, 100, 365)

/**
 * Runs hold-to-finish motion at real speed. With the system animator scale at 0 a plain tween
 * finishes instantly, which would turn a tap into "done"; the hold must always take its full time.
 */
private object HoldMotion : MotionDurationScale {
    override val scaleFactor = 1f
}

/** CONFIRM where available (API 30+), a light tap before that. */
private fun confirmHaptic(view: View) {
    view.performHapticFeedback(
        if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.KEYBOARD_TAP,
    )
}

/** How long a self-dismissing screen should stay up, stretched by the user's accessibility timeout. */
private fun readableTimeout(ctx: Context, baseMs: Int): Long {
    val am = ctx.getSystemService(AccessibilityManager::class.java) ?: return baseMs.toLong()
    return am.getRecommendedTimeoutMillis(baseMs, AccessibilityManager.FLAG_CONTENT_TEXT).toLong()
}

@Composable
fun TakeoverRoot(mode: String, onFinish: () -> Unit, onMinimise: () -> Unit) {
    val s by Store.state.collectAsState()
    val ctx = LocalContext.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(15_000); now = System.currentTimeMillis() } }
    var celebrate by remember { mutableStateOf<Celebration?>(null) }
    // Set once the sweep has been on screen, so clearing it ends on a closing moment instead of vanishing.
    var sawSweep by remember { mutableStateOf(false) }

    if (mode == TakeoverActivity.MODE_TEST) {
        TestNag(onFinish)
        return
    }

    val showing = s.nags.values
        .filter { it.showing && !it.quiet && s.records[it.key] == null }
        .sortedBy { it.scheduledAt }
    val sweepItems = Rules.sweepItems(s)

    val screen: String = when {
        celebrate != null -> "done"
        showing.isNotEmpty() -> "nag:" + showing.first().key
        mode == TakeoverActivity.MODE_SWEEP && sweepItems.isNotEmpty() -> "sweep"
        mode == TakeoverActivity.MODE_SWEEP && sawSweep -> "swept"
        else -> "close"
    }
    LaunchedEffect(screen) { if (screen == "sweep") sawSweep = true }

    Box(Modifier.fillMaxSize().background(C.Bg)) {
        AnimatedContent(
            targetState = screen,
            transitionSpec = {
                (fadeIn(tween(350, easing = FastOutSlowInEasing)) + scaleIn(tween(350, easing = FastOutSlowInEasing), initialScale = 0.96f))
                    .togetherWith(fadeOut(tween(200)))
            },
            label = "takeover",
        ) { target ->
            when {
                target == "done" -> celebrate?.let { c ->
                    DoneScreen(c) { celebrate = null }
                } ?: Box(Modifier.fillMaxSize())
                target.startsWith("nag:") -> {
                    val n = s.nags[target.removePrefix("nag:")]
                    val t = n?.let { nn -> s.tasks.firstOrNull { it.id == nn.taskId } }
                    if (n != null && t != null) {
                        NagScreen(
                            s, n, t, more = showing.size - 1, now = now,
                            onDone = {
                                val today = Clock.today()
                                val before = Rules.streak(s, t, today)
                                val prior = Rules.priorBest(s, t)
                                val nextOcc = Rules.occurrences(s, today).firstOrNull {
                                    it.key != n.key && s.records[it.key] == null && Clock.at(today, it.minuteOfDay) > System.currentTimeMillis()
                                }
                                Sounder.stop()
                                Engine.done(ctx, n.key)
                                val after = Store.get()
                                val weekly = t.repeat == RepeatKind.X_PER_WEEK
                                val to = if (weekly) Rules.streak(after, t, today) else before + 1
                                val dayComplete = Rules.occurrences(after, today).all { after.records[it.key] != null }
                                celebrate = Celebration(
                                    t.title, before, to,
                                    if (weekly) "weeks in a row" else "in a row",
                                    nextOcc?.let { "Next: ${it.task.title} · ${Clock.time(it.minuteOfDay)}" },
                                    milestone = to.takeIf { t.type != TaskType.ONE_OFF && it in MILESTONES && it > before },
                                    perfectDay = if (dayComplete && Rules.isPerfect(after, today)) Rules.perfectDays(after, today) else null,
                                    isOneOff = t.type == TaskType.ONE_OFF,
                                    weekly = weekly,
                                    newBest = prior.takeIf {
                                        t.type == TaskType.HABIT && !weekly && it >= 3 && to == it + 1
                                    },
                                )
                            },
                            onMinimise = onMinimise,
                        )
                    } else Box(Modifier.fillMaxSize())
                }
                target == "sweep" -> SweepScreen(s, onClose = onFinish)
                target == "swept" -> SweptScreen(s, onFinish)
                else -> {
                    LaunchedEffect(Unit) { delay(150); onFinish() }
                    Box(Modifier.fillMaxSize())
                }
            }
        }
    }
}

// ---------------------------------------------------------------- nag

/**
 * Horizontal display-cutout insets for content only (landscape notches/punch-holes).
 * Applied after navigationBarsPadding, which already consumes the nav bar's sides, so the
 * two never stack: the cutout only adds whatever the nav bar didn't already cover.
 */
private val HorizontalCutout: WindowInsets
    @Composable get() = WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)

/** Compact lateness for display: "<1 min", "12 min", "2h", "1h 5m". */
private fun lateText(min: Int): String {
    if (min < 1) return "<1 min"
    if (min < 60) return "$min min"
    val h = min / 60
    val m = min % 60
    return if (m == 0) "${h}h" else "${h}h ${m}m"
}

/** Lateness for screen readers: "1 minute", "2 hours 5 minutes". */
private fun lateSpoken(min: Int): String {
    fun unit(n: Int, one: String) = if (n == 1) "1 $one" else "$n ${one}s"
    if (min < 1) return "less than a minute"
    if (min < 60) return unit(min, "minute")
    val h = min / 60
    val m = min % 60
    return if (m == 0) unit(h, "hour") else "${unit(h, "hour")} ${unit(m, "minute")}"
}

@Composable
private fun NagScreen(s: AppState, n: Nag, t: Task, more: Int, now: Long, onDone: () -> Unit, onMinimise: () -> Unit) {
    val ctx = LocalContext.current
    val p = t.profile
    val isFinal = n.level >= p.maxLevel
    val style = if (isFinal) 4 else n.level.coerceIn(1, 3)
    val lateMin = ((now - n.scheduledAt) / 60_000).coerceAtLeast(0).toInt()
    val streak = Rules.streak(s, t, Clock.today(now))
    val canSnooze = Engine.canSnooze(s, n)
    val snoozeMin = Engine.snoozeMinutes(s, n)
    var sheet by remember(n.key) { mutableStateOf(false) }
    var a11yConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(n.key, n.level) { Sounder.play(ctx, n.level, isFinal) }
    BackHandler { if (sheet) sheet = false else onMinimise() }

    val fg = if (style == 4) C.Bg else C.Text
    val muted = if (style == 4) C.Bg.copy(alpha = 0.75f) else C.Muted
    val nowText = Clock.timeOf(now)
    val lastCall = isFinal && n.topShows >= p.maxTopShows
    val align = if (style == 4) Alignment.Start else Alignment.CenterHorizontally
    val textAlign = if (style == 4) TextAlign.Start else TextAlign.Center

    BoxWithConstraints(
        Modifier.fillMaxSize().background(if (style == 4) C.Ember else C.Bg).semantics { paneTitle = "Reminder: ${t.title}" },
    ) {
        // Short screens, landscape and large font scales get smaller type and a scrollable layout.
        val largeFont = LocalDensity.current.fontScale > 1.15f
        val compact = maxHeight < 640.dp || largeFont
        val landscape = maxWidth > maxHeight
        val ringSize = when {
            !compact -> 208.dp
            maxHeight < 420.dp -> 120.dp
            else -> 160.dp
        }
        val timeSize = when {
            !compact -> if (style == 4) 56.sp else 80.sp
            style == 4 -> 48.sp
            else -> 56.sp
        }
        val titleSize = if (compact) 32.sp else if (style == 4) 52.sp else 40.sp
        val titleLine = if (compact) 34.sp else if (style == 4) 50.sp else 44.sp

        val headerDescription = buildString {
            append("Reminder ${n.level} of ${p.maxLevel}, due ${Clock.time(n.minuteOfDay)}")
            if (lateMin > 0) append(", ${lateSpoken(lateMin)} late")
            if (more > 0) append(", $more more waiting")
        }
        val header: @Composable () -> Unit = {
            Column(
                horizontalAlignment = align,
                modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = headerDescription },
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    when {
                        style == 1 -> Text("REMINDER 1 OF ${p.maxLevel}", style = T.label.copy(color = muted, letterSpacing = 1.6.sp))
                        style < 4 -> Pill("${Rules.ordinal(n.level)} reminder · ${lateText(lateMin)} late", bg = C.Ember, fg = C.Bg)
                        else -> Text("REMINDER ${n.level} OF ${p.maxLevel}", style = T.label.copy(color = fg, fontWeight = FontWeight.Bold))
                    }
                    if (more > 0) Pill("+$more more", bg = if (style == 4) C.Bg else C.S3, fg = if (style == 4) C.Ember else C.Text)
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        Clock.hm(n.minuteOfDay),
                        style = T.h1.copy(
                            fontFamily = Grotesk, fontWeight = FontWeight.Medium, fontSize = timeSize,
                            letterSpacing = (-3).sp, color = fg, lineHeight = timeSize,
                        ),
                    )
                    val ampm = Clock.ampm(n.minuteOfDay)
                    if (ampm.isNotEmpty()) {
                        Text(ampm, style = T.h3.copy(color = muted, fontSize = 22.sp), modifier = Modifier.padding(start = 6.dp, bottom = 10.dp))
                    }
                }
                if (n.level >= 2) {
                    Text("Now $nowText", style = T.small.copy(color = muted, fontSize = 14.sp))
                }
            }
        }

        val title: @Composable () -> Unit = {
            Column(horizontalAlignment = align) {
                Text(
                    if (style == 4) t.title.uppercase() else t.title,
                    style = T.h1.copy(
                        color = fg, fontSize = titleSize, lineHeight = titleLine,
                        letterSpacing = if (style == 4) (-1.5).sp else (-0.5).sp,
                    ),
                    textAlign = textAlign,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() },
                )
                Spacer(Modifier.height(10.dp))
                val sub = when (style) {
                    3 -> "Still not done. ${lateText(lateMin)} late."
                    4 -> "You said ${Clock.time(n.minuteOfDay)}. It's $nowText.\nDo it or say why."
                    else -> when {
                        streak > 0 -> "${Rules.streakUnit(t, streak)} on the line"
                        t.type == TaskType.ONE_OFF -> "One-off reminder"
                        else -> "Start a streak today"
                    }
                }
                Text(
                    sub,
                    style = T.body.copy(color = if (style == 4) fg else muted, fontSize = if (style == 4) 18.sp else 16.sp),
                    textAlign = textAlign,
                )
            }
        }

        val ring: @Composable () -> Unit = {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                HoldRing(
                    size = ringSize,
                    durationMs = if (isFinal) 1500 else 1200,
                    fill = if (style == 4) C.Bg else Color(0xFF121214),
                    track = C.Line,
                    progress = C.Ember,
                    content = C.Text,
                    shake = style == 4,
                    hardShadow = style == 4,
                    onComplete = onDone,
                    onA11y = { a11yConfirm = true },
                )
            }
        }

        val actions: @Composable () -> Unit = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (style == 4) {
                    PrimaryButton("Not today", bg = C.Bg, fg = C.Ember) { sheet = true }
                    Text(
                        if (lastCall) "Back minimises · this is the last call" else "Back minimises · returns in ${p.topIntervalMin} min",
                        style = T.small.copy(color = fg, fontWeight = FontWeight.SemiBold),
                    )
                } else {
                    if (largeFont) {
                        // Large fonts: full-width buttons stacked so labels never squeeze or clip.
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (canSnooze && snoozeMin != null) {
                                GhostButton("Snooze $snoozeMin min", Modifier.fillMaxWidth(), border = C.S3, bg = C.S3) { Engine.snooze(ctx, n.key) }
                            }
                            GhostButton("Not today", Modifier.fillMaxWidth()) { sheet = true }
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (canSnooze && snoozeMin != null) {
                                GhostButton("Snooze $snoozeMin min", Modifier.weight(1f), border = C.S3, bg = C.S3) { Engine.snooze(ctx, n.key) }
                            }
                            GhostButton("Not today", Modifier.weight(1f)) { sheet = true }
                        }
                    }
                    Text(
                        if (n.level < p.maxLevel) "Ignore it and it comes back louder in ${p.ignoreMin} min"
                        else "Ignore it and it comes back in ${p.topIntervalMin} min",
                        style = T.small,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    )
                }
            }
        }

        if (style < 4) Atmosphere(style)
        Column(Modifier.fillMaxSize()) {
            if (style == 4) {
                val showCount = !(p.maxTopShows == Int.MAX_VALUE || p.maxTopShows <= 1)
                Row(
                    Modifier.fillMaxWidth().background(C.Bg).statusBarsPadding()
                        .windowInsetsPadding(WindowInsets.displayCutout.union(WindowInsets.navigationBars).only(WindowInsetsSides.Horizontal))
                        .padding(horizontal = 24.dp, vertical = 14.dp)
                        .semantics(mergeDescendants = true) {
                            contentDescription = (if (showCount) "Final call, ${n.topShows} of ${p.maxTopShows}" else "Final call") +
                                ", ${lateSpoken(lateMin)} late"
                        },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (showCount) "FINAL CALL · ${n.topShows} OF ${p.maxTopShows}" else "FINAL CALL",
                        style = T.label.copy(color = C.Ember, fontWeight = FontWeight.Bold, fontSize = 13.sp), modifier = Modifier.weight(1f),
                    )
                    Text("${lateText(lateMin).uppercase()} LATE", style = T.label.copy(color = C.Ember, fontWeight = FontWeight.Bold, fontSize = 13.sp))
                }
            }
            // navigationBarsPadding already covers the nav bar's horizontal sides (3-button nav in
            // landscape); the cutout padding after it only adds what the nav bar didn't cover.
            val insets = Modifier.then(if (style < 4) Modifier.statusBarsPadding() else Modifier).navigationBarsPadding()
                .windowInsetsPadding(HorizontalCutout)
            when {
                landscape -> Row(
                    Modifier.weight(1f).fillMaxWidth().then(insets).padding(horizontal = 24.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // Scroll is only a fallback for extreme font scales; normally both halves fit.
                    Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = if (style == 4) Alignment.CenterStart else Alignment.Center) {
                        Column(
                            Modifier.verticalScroll(rememberScrollState()),
                            horizontalAlignment = align,
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) { header(); title() }
                    }
                    Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                        Column(
                            Modifier.verticalScroll(rememberScrollState()),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) { ring(); actions() }
                    }
                }
                compact -> Column(
                    Modifier.weight(1f).fillMaxWidth().then(insets)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 24.dp, vertical = 20.dp),
                    horizontalAlignment = align,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) { header(); title(); ring(); actions() }
                else -> Column(
                    Modifier.weight(1f).fillMaxWidth().then(insets).padding(horizontal = 24.dp, vertical = 20.dp),
                    horizontalAlignment = align,
                    verticalArrangement = Arrangement.SpaceBetween,
                ) { header(); title(); ring(); actions() }
            }
        }

        NotTodaySheet(
            visible = sheet, s = s, t = t, key = n.key, day = n.day, minuteOfDay = n.minuteOfDay, now = now,
            onCancel = { sheet = false },
            onChoose = { choice, reason -> sheet = false; Engine.notToday(ctx, n.key, choice, reason) },
        )
    }

    if (a11yConfirm) {
        AlertDialog(
            onDismissRequest = { a11yConfirm = false },
            containerColor = C.S2,
            title = { Text("Mark “${t.title}” done?", style = T.h3) },
            confirmButton = { TextButton(onClick = { a11yConfirm = false; onDone() }) { Text("Mark done", color = C.Ember) } },
            dismissButton = { TextButton(onClick = { a11yConfirm = false }) { Text("Cancel", color = C.Text) } },
        )
    }
}

/** Breathing glow (L1–L3) and a red pulsing vignette (L3). */
@Composable
private fun Atmosphere(style: Int) {
    val inf = rememberInfiniteTransition(label = "atmo")
    val breathe by inf.animateFloat(
        0f, 1f, infiniteRepeatable(tween(2000, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breathe",
    )
    val pulse by inf.animateFloat(
        0f, 1f, infiniteRepeatable(tween(600, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "pulse",
    )
    val glowAlpha = (if (style == 1) 0.22f else 0.36f) + 0.10f * breathe
    Box(
        Modifier.fillMaxSize().drawBehind {
            val c = Offset(size.width / 2, size.height * 0.66f)
            val r = size.width * (0.75f + 0.08f * breathe)
            drawCircle(Brush.radialGradient(listOf(C.Ember.copy(alpha = glowAlpha), Color.Transparent), c, r), r, c)
            if (style == 3) {
                val edge = 0.18f + 0.30f * pulse
                drawRect(
                    Brush.radialGradient(
                        0.55f to Color.Transparent, 1f to C.Red.copy(alpha = edge),
                        center = Offset(size.width / 2, size.height / 2), radius = size.height * 0.62f,
                    ),
                )
            }
        },
    )
}

@Composable
fun HoldRing(
    size: Dp,
    durationMs: Int,
    fill: Color,
    track: Color,
    progress: Color,
    content: Color,
    shake: Boolean,
    hardShadow: Boolean,
    onComplete: () -> Unit,
    onA11y: () -> Unit,
) {
    val prog = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val complete by rememberUpdatedState(onComplete)
    val holdMs by rememberUpdatedState(durationMs)
    val view = LocalView.current
    var pressed by remember { mutableStateOf(false) }
    // A short tap shows how long to hold instead of silently resetting.
    var hint by remember { mutableStateOf(false) }
    var hintJob by remember { mutableStateOf<Job?>(null) }
    val nudge = remember { Animatable(0f) }
    val pressScale by animateFloatAsState(if (pressed) 0.95f else 1f, spring(dampingRatio = 0.6f), label = "press")

    LaunchedEffect(Unit) {
        snapshotFlow { (prog.value * 4).toInt() }.collect { q ->
            if (q in 1..3) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
    }
    val dx = if (shake) {
        val inf = rememberInfiniteTransition(label = "shake")
        val v by inf.animateFloat(
            0f, 0f,
            infiniteRepeatable(
                keyframes {
                    durationMillis = 2400
                    0f at 2100; -8f at 2160; 8f at 2220; -5f at 2280; 5f at 2340; 0f at 2400
                },
            ),
            label = "shakeX",
        )
        v
    } else 0f

    Box(
        Modifier
            .size(size)
            .offset { IntOffset(((dx + nudge.value) * density).roundToInt(), 0) }
            .scale(pressScale)
            .semantics {
                contentDescription = "Hold to finish"
                role = Role.Button
                onClick(label = "Mark done") { onA11y(); true }
            }
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    pressed = true
                    hintJob?.cancel()
                    hint = false
                    val pressStart = SystemClock.uptimeMillis()
                    val job = scope.launch(HoldMotion) {
                        prog.animateTo(1f, tween(((1f - prog.value) * holdMs).toInt().coerceAtLeast(1), easing = LinearEasing))
                        view.performHapticFeedback(
                            if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS,
                        )
                        pressed = false
                        complete()
                        prog.snapTo(0f)
                    }
                    tryAwaitRelease()
                    pressed = false
                    if (!job.isCompleted && prog.value < 1f) {
                        job.cancel()
                        val shortPress = SystemClock.uptimeMillis() - pressStart < 350 || prog.value < 0.2f
                        scope.launch(HoldMotion) { prog.animateTo(0f, tween(250, easing = FastOutSlowInEasing)) }
                        if (shortPress) {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            hintJob = scope.launch(HoldMotion) {
                                hint = true
                                launch {
                                    nudge.animateTo(
                                        0f,
                                        keyframes {
                                            durationMillis = 300
                                            0f at 0; 6f at 75; -6f at 150; 3f at 225; 0f at 300
                                        },
                                    )
                                }
                                delay(1500)
                                hint = false
                            }
                        }
                    }
                })
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            // `size` alone would resolve to HoldRing's `size: Dp` parameter, not DrawScope.size.
            val area = this.size
            val stroke = 10.dp.toPx()
            if (hardShadow) drawCircle(Color(0xFF0B0B0C), radius = area.minDimension / 2, center = center + Offset(6.dp.toPx(), 6.dp.toPx()))
            drawCircle(fill, radius = area.minDimension / 2)
            val inset = stroke / 2 + 4.dp.toPx()
            val arcSize = androidx.compose.ui.geometry.Size(area.width - inset * 2, area.height - inset * 2)
            val tl = Offset(inset, inset)
            drawArc(track, 0f, 360f, false, tl, arcSize, style = Stroke(stroke))
            if (prog.value > 0f) drawArc(progress, -90f, 360f * prog.value, false, tl, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Filled.Check, contentDescription = null, tint = progress, modifier = Modifier.size(40.dp))
            Spacer(Modifier.height(6.dp))
            AnimatedContent(
                targetState = hint,
                transitionSpec = { fadeIn(tween(180)).togetherWith(fadeOut(tween(180))) },
                contentAlignment = Alignment.Center,
                label = "holdHint",
            ) { showHint ->
                Text(
                    if (showHint) "Keep holding · ${"%.1f".format(Locale.US, holdMs / 1000f)} s" else "Hold to finish",
                    style = T.button.copy(color = content, fontSize = 15.sp),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }
        }
    }
}

// ---------------------------------------------------------------- done

@Composable
private fun DoneScreen(c: Celebration, onDone: () -> Unit) {
    val burst = remember { Animatable(0f) }
    val burst2 = remember { Animatable(0f) }
    val pop = remember { Animatable(0.4f) }
    val view = LocalView.current
    val ctx = LocalContext.current
    var shown by remember { mutableIntStateOf(c.from) }
    LaunchedEffect(Unit) {
        if (c.special) {
            view.performHapticFeedback(
                if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS,
            )
        }
        launch { pop.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 300f)) }
        launch { burst.animateTo(1f, tween(600, easing = FastOutSlowInEasing)) }
        if (c.special) launch { delay(150); burst2.animateTo(1f, tween(700, easing = FastOutSlowInEasing)) }
        delay(450)
        val steps = (c.to - c.from).coerceAtLeast(0)
        if (steps > 0) repeat(steps) { delay((400 / steps).toLong()); shown++ } else shown = c.to
        delay(readableTimeout(ctx, if (c.special) 3500 else 2000))
        onDone()
    }
    val headline = when {
        c.perfectDay != null -> "Perfect day."
        c.newBest != null -> "New best."
        c.milestone != null -> if (c.weekly) "${c.milestone} weeks straight." else "${c.milestone} in a row."
        else -> "Done."
    }
    val milestoneLine = when (c.milestone) {
        null -> null
        7 -> "A full week."
        30 -> "A month of showing up."
        100 -> "Triple digits."
        365 -> "A whole year."
        else -> "Keep it going."
    }
    Box(
        Modifier.fillMaxSize().background(C.Bg).semantics { paneTitle = headline }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDone),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.statusBarsPadding().navigationBarsPadding().windowInsetsPadding(HorizontalCutout).verticalScroll(rememberScrollState()).padding(32.dp),
        ) {
            Box(Modifier.size(220.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val count = if (c.special) 24 else 14
                    val b = burst.value
                    for (i in 0 until count) {
                        val a = (i / count.toFloat()) * 6.2832f
                        val r = size.minDimension * (0.22f + 0.30f * b)
                        val pos = center + Offset(cos(a) * r, sin(a) * r)
                        drawCircle(C.Ember.copy(alpha = (1f - b).coerceIn(0f, 1f)), radius = (if (i % 2 == 0) 6.dp else 4.dp).toPx() * (1.2f - b * 0.5f), center = pos)
                    }
                    if (c.special && burst2.value > 0f) {
                        val b2 = burst2.value
                        for (i in 0 until count) {
                            // Offset half a step so the second ring falls between the first.
                            val a = ((i + 0.5f) / count) * 6.2832f
                            val r = size.minDimension * (0.18f + 0.32f * b2)
                            val pos = center + Offset(cos(a) * r, sin(a) * r)
                            val col = if (i % 2 == 0) C.Ember else C.Text
                            drawCircle(col.copy(alpha = (1f - b2).coerceIn(0f, 1f)), radius = 4.dp.toPx() * (1.2f - b2 * 0.5f), center = pos)
                        }
                    }
                }
                Box(
                    Modifier.size(120.dp).graphicsLayer { scaleX = pop.value; scaleY = pop.value }.clip(CircleShape).background(C.Ember),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Filled.Check, contentDescription = null, tint = C.Bg, modifier = Modifier.size(64.dp)) }
            }
            Spacer(Modifier.height(8.dp))
            Text(headline, style = T.h1.copy(fontSize = 44.sp), textAlign = TextAlign.Center)
            Text(c.title, style = T.body.copy(color = C.Muted), textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
            if (c.perfectDay != null) {
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Flame(18.dp)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (c.perfectDay == 1) "1 perfect day so far" else "${c.perfectDay} perfect days so far",
                        style = T.body.copy(fontWeight = FontWeight.SemiBold),
                    )
                }
            } else {
                // A new best with no milestone says what it beat; with a milestone the phrase carries it.
                val line = if (c.newBest != null && milestoneLine == null) "Beat your old best of ${c.newBest}." else milestoneLine
                if (line != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(line, style = T.body.copy(fontWeight = FontWeight.SemiBold))
                }
            }
            if (!c.isOneOff) {
                Spacer(Modifier.height(20.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Flame(28.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("$shown", style = T.h1.copy(fontSize = 40.sp))
                    Spacer(Modifier.width(8.dp))
                    Text(c.unit, style = T.body.copy(color = C.Muted))
                }
            }
            if (c.next != null) {
                Spacer(Modifier.height(24.dp))
                Pill(c.next, bg = C.S2)
            }
            Spacer(Modifier.height(16.dp))
            Text("Tap anywhere to close", style = T.small)
        }
    }
}

// ---------------------------------------------------------------- sweep

@Composable
private fun SweepScreen(s: AppState, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val view = LocalView.current
    val items = Rules.sweepItems(s)
    var total by remember { mutableIntStateOf(items.size) }
    if (items.size > total) total = items.size
    val answered = total - items.size
    BackHandler { onClose() }

    Column(
        Modifier.fillMaxSize().background(C.Bg).semantics { paneTitle = "Evening sweep" }
            .statusBarsPadding().navigationBarsPadding().windowInsetsPadding(HorizontalCutout)
            .verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("EVENING SWEEP", style = T.label)
                Text(
                    "${items.size} ${if (items.size == 1) "thing" else "things"} you didn't answer today",
                    style = T.h2,
                )
            }
            IconButton(onClick = onClose, modifier = Modifier.clip(CircleShape).background(C.S2).size(44.dp)) {
                Icon(Icons.Filled.Close, contentDescription = "Close sweep", tint = C.Text)
            }
        }
        if (total > 0) {
            Text("${minOf(answered + 1, total)} of $total", style = T.small)
            com.harshith.nag.ui.Bar(answered / total.toFloat())
        }
        Spacer(Modifier.height(8.dp))
        val n = items.firstOrNull()
        val t = n?.let { nn -> s.tasks.firstOrNull { it.id == nn.taskId } }
        if (n != null && t != null) AnimatedContent(n.key, label = "sweepCard", transitionSpec = {
            (slideInVertically(tween(300)) { it / 3 } + fadeIn(tween(300))).togetherWith(fadeOut(tween(150)))
        }) { _ ->
            val left = Rules.skipsLeft(s, t.id, n.day)
            val tomorrowOk = !Rules.dueTomorrow(t, n.day)
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(C.S1).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(t.title, style = T.h2.copy(fontSize = 28.sp), maxLines = 3, overflow = TextOverflow.Ellipsis)
                Text("Due ${Clock.time(n.minuteOfDay)} · went quiet after ${Rules.ordinal(maxOf(n.level, 1))} reminder", style = T.small.copy(fontSize = 14.sp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PrimaryButton("Did it", Modifier.weight(1f)) { confirmHaptic(view); Engine.done(ctx, n.key) }
                    GhostButton("Forgot", Modifier.weight(1f)) { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); Engine.notToday(ctx, n.key, Choice.Forgot, null) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GhostButton(if (tomorrowOk) "Tomorrow" else "Due tomorrow", Modifier.weight(1f), enabled = tomorrowOk) {
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        Engine.notToday(ctx, n.key, Choice.Tomorrow, null)
                    }
                    if (t.type == TaskType.HABIT) {
                        GhostButton(if (left > 0) "Skip · $left left" else "Skip · 0 left", Modifier.weight(1f), enabled = left > 0) {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        Engine.notToday(ctx, n.key, Choice.Skip, null)
                        }
                    } else {
                        GhostButton("Clear", Modifier.weight(1f)) { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); Engine.notToday(ctx, n.key, Choice.Clear, null) }
                    }
                }
            }
        }
    }
}

/** Closing moment after the last sweep item is answered. */
@Composable
private fun SweptScreen(s: AppState, onFinish: () -> Unit) {
    val ctx = LocalContext.current
    val view = LocalView.current
    val finish by rememberUpdatedState(onFinish)
    var finished by remember { mutableStateOf(false) }
    val close = { if (!finished) { finished = true; finish() } }
    val today = remember { Clock.today() }
    val sub = if (Rules.isPerfect(s, today)) "Perfect day · ${Rules.perfectDays(s, today)} in total." else "Clean slate tomorrow."
    val pop = remember { Animatable(0.6f) }
    BackHandler { close() }
    LaunchedEffect(Unit) {
        confirmHaptic(view)
        launch { pop.animateTo(1f, spring(dampingRatio = 0.5f)) }
        delay(readableTimeout(ctx, 1600))
        close()
    }
    Box(
        Modifier.fillMaxSize().background(C.Bg).semantics { paneTitle = "Day closed." }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = close),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.statusBarsPadding().navigationBarsPadding().windowInsetsPadding(HorizontalCutout).verticalScroll(rememberScrollState()).padding(32.dp),
        ) {
            Box(
                Modifier.size(96.dp).graphicsLayer { scaleX = pop.value; scaleY = pop.value }.clip(CircleShape).background(C.Ember),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.Check, contentDescription = null, tint = C.Bg, modifier = Modifier.size(52.dp)) }
            Spacer(Modifier.height(24.dp))
            Text("Day closed.", style = T.h1.copy(fontSize = 40.sp), textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(sub, style = T.body.copy(color = C.Muted), textAlign = TextAlign.Center)
        }
    }
}

// ---------------------------------------------------------------- test

@Composable
private fun TestNag(onFinish: () -> Unit) {
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { Sounder.play(ctx, 1, false) }
    BackHandler { onFinish() }
    BoxWithConstraints(Modifier.fillMaxSize().background(C.Bg).semantics { paneTitle = "Test nag" }) {
        val compact = maxHeight < 640.dp || LocalDensity.current.fontScale > 1.15f
        val ringSize = when {
            !compact -> 208.dp
            maxHeight < 420.dp -> 120.dp
            else -> 160.dp
        }
        Atmosphere(1)
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().windowInsetsPadding(HorizontalCutout)
                .then(if (compact) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = if (compact) Arrangement.spacedBy(16.dp) else Arrangement.SpaceBetween,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("TEST NAG", style = T.label)
                Text(Clock.timeOf(System.currentTimeMillis()), style = T.h1.copy(fontSize = 64.sp, fontWeight = FontWeight.Medium))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("It works.", style = T.h1.copy(fontSize = 40.sp))
                Text("This is what a takeover looks like.", style = T.body.copy(color = C.Muted))
            }
            HoldRing(ringSize, 1200, Color(0xFF121214), C.Line, C.Ember, C.Text, false, false, onComplete = onFinish, onA11y = onFinish)
            GhostButton("Close", Modifier.fillMaxWidth()) { onFinish() }
        }
    }
}
