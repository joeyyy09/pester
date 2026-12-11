package com.harshith.nag.ui.takeover

import android.os.Build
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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private data class Celebration(val title: String, val from: Int, val to: Int, val unit: String, val next: String?)

@Composable
fun TakeoverRoot(mode: String, onFinish: () -> Unit, onMinimise: () -> Unit) {
    val s by Store.state.collectAsState()
    val ctx = LocalContext.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(15_000); now = System.currentTimeMillis() } }
    var celebrate by remember { mutableStateOf<Celebration?>(null) }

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
        else -> "close"
    }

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
                                val nextOcc = Rules.occurrences(s, today).firstOrNull {
                                    it.key != n.key && s.records[it.key] == null && Clock.at(today, it.minuteOfDay) > System.currentTimeMillis()
                                }
                                Sounder.stop()
                                Engine.done(ctx, n.key)
                                celebrate = Celebration(
                                    t.title, before,
                                    if (t.repeat == RepeatKind.X_PER_WEEK) Rules.streak(Store.get(), t, today) else before + 1,
                                    if (t.repeat == RepeatKind.X_PER_WEEK) "weeks in a row" else "in a row",
                                    nextOcc?.let { "Next: ${it.task.title} · ${Clock.time(it.minuteOfDay)}" },
                                )
                            },
                            onMinimise = onMinimise,
                        )
                    } else Box(Modifier.fillMaxSize())
                }
                target == "sweep" -> SweepScreen(s, onClose = onFinish)
                else -> {
                    LaunchedEffect(Unit) { delay(150); onFinish() }
                    Box(Modifier.fillMaxSize())
                }
            }
        }
    }
}

// ---------------------------------------------------------------- nag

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

    Box(Modifier.fillMaxSize().background(if (style == 4) C.Ember else C.Bg)) {
        if (style < 4) Atmosphere(style)
        Column(Modifier.fillMaxSize()) {
            if (style == 4) {
                Row(
                    Modifier.fillMaxWidth().background(C.Bg).statusBarsPadding().padding(horizontal = 24.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (p.maxTopShows == Int.MAX_VALUE || p.maxTopShows <= 1) "FINAL CALL"
                        else "FINAL CALL · ${n.topShows} OF ${p.maxTopShows}",
                        style = T.label.copy(color = C.Ember, fontWeight = FontWeight.Bold, fontSize = 13.sp), modifier = Modifier.weight(1f),
                    )
                    Text("$lateMin MIN LATE", style = T.label.copy(color = C.Ember, fontWeight = FontWeight.Bold, fontSize = 13.sp))
                }
            }
            Column(
                Modifier.weight(1f).fillMaxWidth().then(if (style < 4) Modifier.statusBarsPadding() else Modifier)
                    .navigationBarsPadding().padding(horizontal = 24.dp, vertical = 20.dp),
                horizontalAlignment = if (style == 4) Alignment.Start else Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                // Header
                Column(horizontalAlignment = if (style == 4) Alignment.Start else Alignment.CenterHorizontally) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        when {
                            style == 1 -> Text("REMINDER 1 OF ${p.maxLevel}", style = T.label.copy(color = muted, letterSpacing = 1.6.sp))
                            style < 4 -> Pill("${Rules.ordinal(n.level)} reminder · $lateMin min late", bg = C.Ember, fg = C.Bg)
                            else -> Text("REMINDER ${n.level} OF ${p.maxLevel}", style = T.label.copy(color = fg, fontWeight = FontWeight.Bold))
                        }
                        if (more > 0) Pill("+$more more", bg = if (style == 4) C.Bg else C.S3, fg = if (style == 4) C.Ember else C.Text)
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            Clock.hm(n.minuteOfDay),
                            style = T.h1.copy(
                                fontFamily = Grotesk, fontWeight = FontWeight.Medium, fontSize = if (style == 4) 56.sp else 80.sp,
                                letterSpacing = (-3).sp, color = fg, lineHeight = if (style == 4) 56.sp else 80.sp,
                            ),
                        )
                        Text(Clock.ampm(n.minuteOfDay), style = T.h3.copy(color = muted, fontSize = 22.sp), modifier = Modifier.padding(start = 6.dp, bottom = 10.dp))
                    }
                    if (n.level >= 2) {
                        Text("Now $nowText", style = T.small.copy(color = muted, fontSize = 14.sp))
                    }
                }

                // Title
                Column(horizontalAlignment = if (style == 4) Alignment.Start else Alignment.CenterHorizontally) {
                    Text(
                        if (style == 4) t.title.uppercase() else t.title,
                        style = T.h1.copy(
                            color = fg, fontSize = if (style == 4) 52.sp else 40.sp, lineHeight = if (style == 4) 50.sp else 44.sp,
                            letterSpacing = if (style == 4) (-1.5).sp else (-0.5).sp,
                        ),
                        textAlign = if (style == 4) TextAlign.Start else TextAlign.Center,
                    )
                    Spacer(Modifier.height(10.dp))
                    val sub = when (style) {
                        3 -> "Still not done. $lateMin min late."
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
                        textAlign = if (style == 4) TextAlign.Start else TextAlign.Center,
                    )
                }

                // Ring
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    HoldRing(
                        size = 208.dp,
                        durationMs = if (isFinal) 1500 else 1200,
                        fill = if (style == 4) C.Bg else Color(0xFF121214),
                        track = if (style == 4) C.Line else C.Line,
                        progress = C.Ember,
                        content = C.Text,
                        shake = style == 4,
                        hardShadow = style == 4,
                        onComplete = onDone,
                        onA11y = { a11yConfirm = true },
                    )
                }

                // Actions
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (style == 4) {
                        PrimaryButton("Not today", bg = C.Bg, fg = C.Ember) { sheet = true }
                        Text(
                            if (lastCall) "Back minimises · this is the last call" else "Back minimises · returns in ${p.topIntervalMin} min",
                            style = T.small.copy(color = fg, fontWeight = FontWeight.SemiBold),
                        )
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (canSnooze && snoozeMin != null) {
                                GhostButton("Snooze $snoozeMin min", Modifier.weight(1f), border = C.S3, bg = C.S3) { Engine.snooze(ctx, n.key) }
                            }
                            GhostButton("Not today", Modifier.weight(1f)) { sheet = true }
                        }
                        Text(
                            if (n.level < p.maxLevel) "Ignore it and it comes back louder in ${p.ignoreMin} min"
                            else "Ignore it and it comes back in ${p.topIntervalMin} min",
                            style = T.small,
                            modifier = Modifier.align(Alignment.CenterHorizontally),
                        )
                    }
                }
            }
        }

        NotTodaySheet(
            visible = sheet, s = s, n = n, t = t, now = now,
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
            .offset { IntOffset((dx * density).roundToInt(), 0) }
            .scale(pressScale)
            .semantics {
                contentDescription = "Hold to finish"
                role = Role.Button
                onClick(label = "Mark done") { onA11y(); true }
            }
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    pressed = true
                    val job = scope.launch {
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
                    if (prog.value < 1f) {
                        job.cancel()
                        scope.launch { prog.animateTo(0f, tween(250, easing = FastOutSlowInEasing)) }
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
            Text("Hold to finish", style = T.button.copy(color = content, fontSize = 15.sp))
        }
    }
}

// ---------------------------------------------------------------- not today

private data class Option(val id: String, val title: String, val sub: String, val enabled: Boolean, val cta: String)

@Composable
private fun NotTodaySheet(
    visible: Boolean, s: AppState, n: Nag, t: Task, now: Long,
    onCancel: () -> Unit, onChoose: (Choice, String?) -> Unit,
) {
    val minuteNow = Clock.minuteNow(now)
    val isX = t.type == TaskType.HABIT && t.repeat == RepeatKind.X_PER_WEEK
    val laterChips = remember(n.key, minuteNow / 15) {
        listOf(minuteNow + 60 to "+1h", minuteNow + 120 to "+2h", 20 * 60 to "Tonight 8 PM")
            .map { (m, l) -> (((m + 4) / 5) * 5) to l }
            .filter { (m, _) -> m > minuteNow + 10 && m < 24 * 60 && !Clock.inQuiet(m, s.settings.quietStart, s.settings.quietEnd) }
            .distinctBy { it.first }
    }
    val options = buildList {
        if (isX) {
            add(Option("rest", "Rest today", "Doesn't count for or against this week", true, "Rest today"))
        } else {
            if (Rules.dueTomorrow(t, n.day)) {
                if (laterChips.isNotEmpty()) add(Option("later", "Later today", "Pick a time · streak paused, not broken", true, "Remind me later"))
            } else {
                add(Option("tomorrow", "Move to tomorrow", "${Clock.shortDay(n.day + 1)} at ${Clock.time(n.minuteOfDay)} · streak paused", true, "Move to tomorrow"))
            }
            if (t.type == TaskType.HABIT) {
                val left = Rules.skipsLeft(s, t.id, n.day)
                add(
                    Option(
                        "skip", "Use a skip",
                        if (left > 0) "$left ${if (left == 1) "skip" else "skips"} left this week · streak survives" else "No skips left this week",
                        left > 0, "Use my skip",
                    ),
                )
            }
            add(Option("clear", "Clear it", if (t.type == TaskType.HABIT) "Gone for today · streak resets" else "Remove this reminder", true, "Clear it"))
        }
    }
    var selected by remember(n.key, visible) { mutableStateOf(options.firstOrNull { it.enabled }?.id) }
    var laterMin by remember(n.key, visible) { mutableIntStateOf(laterChips.firstOrNull()?.first ?: -1) }
    var reason by remember(n.key, visible) { mutableStateOf<String?>(null) }

    AnimatedVisibility(visible, enter = fadeIn(tween(200)), exit = fadeOut(tween(200))) {
        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onCancel),
        )
    }
    AnimatedVisibility(
        visible,
        enter = slideInVertically(tween(300, easing = FastOutSlowInEasing)) { it },
        exit = slideOutVertically(tween(220)) { it },
        modifier = Modifier.fillMaxSize(),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            Column(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                    .background(C.S1)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(Modifier.align(Alignment.CenterHorizontally).size(40.dp, 5.dp).clip(CircleShape).background(C.Line2))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Not today?", style = T.h2)
                        val st = Rules.streak(s, t, n.day)
                        Text(t.title + if (st > 0) " · ${Rules.streakUnit(t, st)}" else "", style = T.small.copy(fontSize = 14.sp))
                    }
                    IconButton(onClick = onCancel, modifier = Modifier.clip(CircleShape).background(C.S3).size(44.dp)) {
                        Icon(Icons.Filled.Close, contentDescription = "Cancel", tint = C.Text)
                    }
                }
                options.forEach { o ->
                    val on = o.id == selected
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(C.S3)
                            .border(2.dp, if (on) C.Ember else Color.Transparent, RoundedCornerShape(16.dp))
                            .clickable(enabled = o.enabled, role = Role.RadioButton) { selected = o.id }
                            .padding(16.dp),
                    ) {
                        Text(o.title, style = T.body.copy(fontWeight = FontWeight.SemiBold, color = if (o.enabled) C.Text else C.Muted))
                        Text(o.sub, style = T.small)
                        if (o.id == "later" && on) {
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                laterChips.forEach { (m, l) ->
                                    ChoiceChip(if (l.startsWith("+")) "$l · ${Clock.time(m)}" else l, laterMin == m, Modifier.weight(1f)) { laterMin = m }
                                }
                            }
                        }
                    }
                }
                if (!isX) {
                    Text("What got in the way? (optional)", style = T.small)
                    val reasons = listOf("No time", "No energy", "Didn't want to", "Something came up")
                    reasons.chunked(2).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { r -> ChoiceChip(r, reason == r, Modifier.weight(1f)) { reason = if (reason == r) null else r } }
                        }
                    }
                }
                val opt = options.firstOrNull { it.id == selected }
                PrimaryButton(
                    when {
                        opt?.id == "later" && laterMin >= 0 -> "Remind me at ${Clock.time(laterMin)}"
                        opt != null -> opt.cta
                        else -> "Choose an option"
                    },
                    enabled = opt != null && (opt.id != "later" || laterMin >= 0),
                ) {
                    val choice = when (opt?.id) {
                        "tomorrow" -> Choice.Tomorrow
                        "later" -> Choice.Later(laterMin)
                        "skip" -> Choice.Skip
                        "rest" -> Choice.Rest
                        else -> Choice.Clear
                    }
                    onChoose(choice, if (isX) null else reason)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- done

@Composable
private fun DoneScreen(c: Celebration, onDone: () -> Unit) {
    val burst = remember { Animatable(0f) }
    val pop = remember { Animatable(0.4f) }
    var shown by remember { mutableIntStateOf(c.from) }
    LaunchedEffect(Unit) {
        launch { pop.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 300f)) }
        launch { burst.animateTo(1f, tween(600, easing = FastOutSlowInEasing)) }
        delay(450)
        val steps = (c.to - c.from).coerceAtLeast(0)
        if (steps > 0) repeat(steps) { delay((400 / steps).toLong()); shown++ } else shown = c.to
        delay(2000)
        onDone()
    }
    Box(
        Modifier.fillMaxSize().background(C.Bg).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDone),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(32.dp)) {
            Box(Modifier.size(220.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val b = burst.value
                    for (i in 0 until 14) {
                        val a = (i / 14f) * 6.2832f
                        val r = size.minDimension * (0.22f + 0.30f * b)
                        val pos = center + Offset(cos(a) * r, sin(a) * r)
                        drawCircle(C.Ember.copy(alpha = (1f - b).coerceIn(0f, 1f)), radius = (if (i % 2 == 0) 6.dp else 4.dp).toPx() * (1.2f - b * 0.5f), center = pos)
                    }
                }
                Box(
                    Modifier.size(120.dp).graphicsLayer { scaleX = pop.value; scaleY = pop.value }.clip(CircleShape).background(C.Ember),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Filled.Check, contentDescription = null, tint = C.Bg, modifier = Modifier.size(64.dp)) }
            }
            Spacer(Modifier.height(8.dp))
            Text("Done.", style = T.h1.copy(fontSize = 44.sp))
            Text(c.title, style = T.body.copy(color = C.Muted))
            Spacer(Modifier.height(20.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Flame(28.dp)
                Spacer(Modifier.width(8.dp))
                Text("$shown", style = T.h1.copy(fontSize = 40.sp))
                Spacer(Modifier.width(8.dp))
                Text(c.unit, style = T.body.copy(color = C.Muted))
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
    val items = Rules.sweepItems(s)
    var total by remember { mutableIntStateOf(items.size) }
    if (items.size > total) total = items.size
    val answered = total - items.size
    BackHandler { onClose() }

    Column(
        Modifier.fillMaxSize().background(C.Bg).statusBarsPadding().navigationBarsPadding().padding(24.dp),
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
                Text(t.title, style = T.h2.copy(fontSize = 28.sp))
                Text("Due ${Clock.time(n.minuteOfDay)} · went quiet after ${Rules.ordinal(maxOf(n.level, 1))} reminder", style = T.small.copy(fontSize = 14.sp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PrimaryButton("Did it", Modifier.weight(1f)) { Engine.done(ctx, n.key) }
                    GhostButton("Forgot", Modifier.weight(1f)) { Engine.notToday(ctx, n.key, Choice.Forgot, null) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GhostButton(if (tomorrowOk) "Tomorrow" else "Due tomorrow", Modifier.weight(1f), enabled = tomorrowOk) {
                        Engine.notToday(ctx, n.key, Choice.Tomorrow, null)
                    }
                    if (t.type == TaskType.HABIT) {
                        GhostButton(if (left > 0) "Skip · $left left" else "Skip · 0 left", Modifier.weight(1f), enabled = left > 0) {
                            Engine.notToday(ctx, n.key, Choice.Skip, null)
                        }
                    } else {
                        GhostButton("Clear", Modifier.weight(1f)) { Engine.notToday(ctx, n.key, Choice.Clear, null) }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- test

@Composable
private fun TestNag(onFinish: () -> Unit) {
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { Sounder.play(ctx, 1, false) }
    BackHandler { onFinish() }
    Box(Modifier.fillMaxSize().background(C.Bg)) {
        Atmosphere(1)
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("TEST NAG", style = T.label)
                Text(Clock.timeOf(System.currentTimeMillis()), style = T.h1.copy(fontSize = 64.sp, fontWeight = FontWeight.Medium))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("It works.", style = T.h1.copy(fontSize = 40.sp))
                Text("This is what a takeover looks like.", style = T.body.copy(color = C.Muted))
            }
            HoldRing(208.dp, 1200, Color(0xFF121214), C.Line, C.Ember, C.Text, false, false, onComplete = onFinish, onA11y = onFinish)
            GhostButton("Close", Modifier.fillMaxWidth()) { onFinish() }
        }
    }
}
