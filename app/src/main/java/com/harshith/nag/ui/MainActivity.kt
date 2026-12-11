package com.harshith.nag.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.harshith.nag.data.Store
import com.harshith.nag.engine.Engine
import com.harshith.nag.ui.screens.DetailScreen
import com.harshith.nag.ui.screens.EditScreen
import com.harshith.nag.ui.screens.HabitsScreen
import com.harshith.nag.ui.screens.PermissionsScreen
import com.harshith.nag.ui.screens.SettingsScreen
import com.harshith.nag.ui.screens.StatsScreen
import com.harshith.nag.ui.screens.TodayScreen
import com.harshith.nag.ui.theme.C
import com.harshith.nag.ui.theme.NagTheme
import com.harshith.nag.ui.theme.T
import kotlinx.coroutines.delay

sealed class Screen {
    data object Today : Screen()
    data object Habits : Screen()
    data object Stats : Screen()
    data class Detail(val id: String) : Screen()
    data class Edit(val id: String?, val copyOf: String? = null) : Screen()
    data object Settings : Screen()
    data object Permissions : Screen()
}

/** How the last navigation happened; drives the direction of the screen transition. */
enum class NavOp { PUSH, POP, TAB }

class Nav(start: Screen) {
    val stack = mutableStateListOf(start)
    val current get() = stack.last()

    /** Not saved: a restored stack starts with a plain fade ([NavOp.TAB]). */
    var lastOp by mutableStateOf(NavOp.TAB)
        private set

    fun go(s: Screen) { lastOp = NavOp.PUSH; stack.add(s) }
    fun tab(s: Screen) { lastOp = NavOp.TAB; stack.clear(); stack.add(s) }
    fun back(): Boolean = if (stack.size > 1) {
        lastOp = NavOp.POP
        stack.removeAt(stack.lastIndex)
        true
    } else false

    /** Drops every screen showing the deleted task and returns to whatever was underneath. */
    fun popAfterDelete(id: String) {
        lastOp = NavOp.POP
        stack.removeAll { it == Screen.Detail(id) || (it is Screen.Edit && (it.id == id || it.copyOf == id)) }
        if (stack.isEmpty()) stack.add(Screen.Today)
    }

    /** Rebuilds a saved stack (never empty: [screens] must have at least one entry). */
    constructor(screens: List<Screen>) : this(screens.first()) {
        stack.addAll(screens.drop(1))
    }

    companion object {
        private fun encode(s: Screen): String = when (s) {
            Screen.Today -> "today"
            Screen.Habits -> "habits"
            Screen.Stats -> "stats"
            Screen.Settings -> "settings"
            Screen.Permissions -> "perms"
            is Screen.Detail -> "detail:${s.id}"
            is Screen.Edit -> "edit:${s.id.orEmpty()}|${s.copyOf.orEmpty()}"
        }

        private fun decode(v: String): Screen? = when {
            v == "today" -> Screen.Today
            v == "habits" -> Screen.Habits
            v == "stats" -> Screen.Stats
            v == "settings" -> Screen.Settings
            v == "perms" -> Screen.Permissions
            v.startsWith("detail:") -> v.removePrefix("detail:").takeIf { it.isNotEmpty() }?.let { Screen.Detail(it) }
            v.startsWith("edit:") -> {
                val p = v.removePrefix("edit:").split('|')
                if (p.size != 2) null else Screen.Edit(p[0].ifEmpty { null }, p[1].ifEmpty { null })
            }
            else -> null
        }

        /** Saves the back stack as strings so it survives rotation and process death. */
        fun saver(fallback: () -> Screen): Saver<Nav, ArrayList<String>> = Saver(
            save = { nav -> ArrayList(nav.stack.map(::encode)) },
            restore = { saved ->
                val screens = saved.mapNotNull(::decode)
                if (screens.isEmpty()) Nav(fallback()) else Nav(screens)
            },
        )
    }
}

class MainActivity : ComponentActivity() {
    /** Bumped on every resume so permission rows re-check themselves. */
    private var resumes by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Store.init(applicationContext)
        setContent { NagTheme { App(resumes) } }
    }

    override fun onResume() {
        super.onResume()
        resumes++
        Engine.tick(this)
    }
}

@Composable
private fun App(resumes: Int) {
    val s by Store.state.collectAsState()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) { delay(30_000); now = System.currentTimeMillis() }
    }
    LaunchedEffect(resumes) { now = System.currentTimeMillis() }

    val start = { if (s.settings.onboarded) Screen.Today else Screen.Permissions }
    val nav = rememberSaveable(saver = Nav.saver(start)) { Nav(start()) }
    val cur = nav.current
    val isTab = cur == Screen.Today || cur == Screen.Habits || cur == Screen.Stats
    // Back on Habits/Stats goes to Today first; back on Today leaves the app.
    BackHandler(enabled = nav.stack.size > 1 || cur == Screen.Habits || cur == Screen.Stats) {
        if (!nav.back()) nav.tab(Screen.Today)
    }
    val dir = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1

    Box(Modifier.fillMaxSize().background(C.Bg)) {
        AnimatedContent(
            targetState = cur,
            transitionSpec = { screenTransition(nav.lastOp, dir) },
            label = "screen",
            modifier = Modifier.fillMaxSize().statusBarsPadding()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
        ) { screen ->
            when (screen) {
                Screen.Today -> TodayScreen(s, now, nav)
                Screen.Habits -> HabitsScreen(s, now, nav)
                Screen.Stats -> StatsScreen(s, now, nav)
                is Screen.Detail -> DetailScreen(s, now, screen.id, nav)
                is Screen.Edit -> EditScreen(s, screen.id, nav, copyOf = screen.copyOf)
                Screen.Settings -> SettingsScreen(s, resumes, nav)
                Screen.Permissions -> PermissionsScreen(s, resumes, nav)
            }
        }
        if (isTab) {
            if (cur != Screen.Stats) {
                FloatingActionButton(
                    onClick = { nav.go(Screen.Edit(null)) },
                    containerColor = C.Ember,
                    contentColor = C.Bg,
                    shape = CircleShape,
                    modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().windowInsetsPadding(cutoutH).padding(end = 20.dp, bottom = 96.dp).size(60.dp),
                ) { Icon(Icons.Filled.Add, contentDescription = "Add task") }
            }
            BottomBar(cur, nav, Modifier.align(Alignment.BottomCenter))
        }
    }

    // Shown once when the data file couldn't be read at start-up.
    var recovery by remember { mutableStateOf(Store.recoveryNote) }
    recovery?.let { note ->
        val dismiss = { Store.clearRecoveryNote(); recovery = null }
        AlertDialog(
            onDismissRequest = dismiss,
            containerColor = C.S2,
            title = { Text("Data recovered") },
            text = { Text(note, style = T.small) },
            confirmButton = { TextButton(onClick = dismiss) { Text("OK", color = C.Ember) } },
        )
    }
}

/** Horizontal display-cutout inset for views that already pad for navigation bars (avoids double-counting). */
private val cutoutH: WindowInsets
    @Composable get() = WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)

/** Tabs cross-fade; pushes slide in from the end, pops slide back from the start (mirrored in RTL). */
private fun screenTransition(op: NavOp, dir: Int): ContentTransform = when (op) {
    NavOp.TAB -> fadeIn(tween(220)) togetherWith fadeOut(tween(160))
    NavOp.PUSH -> (
        (slideInHorizontally(tween(260, easing = FastOutSlowInEasing)) { dir * it / 6 } + fadeIn(tween(220))) togetherWith
            (slideOutHorizontally(tween(260)) { -dir * it / 12 } + fadeOut(tween(160)))
        ).apply { targetContentZIndex = 1f }
    NavOp.POP -> (
        (slideInHorizontally(tween(260, easing = FastOutSlowInEasing)) { -dir * it / 12 } + fadeIn(tween(220))) togetherWith
            (slideOutHorizontally(tween(260)) { dir * it / 6 } + fadeOut(tween(160)))
        ).apply { targetContentZIndex = -1f }
}

@Composable
private fun BottomBar(cur: Screen, nav: Nav, modifier: Modifier) {
    Column(modifier.fillMaxWidth().background(C.Bg)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(C.S3))
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().windowInsetsPadding(cutoutH).heightIn(min = 72.dp).selectableGroup(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Tab("Today", Icons.Filled.Home, cur == Screen.Today) { nav.tab(Screen.Today) }
            Tab("Habits", Icons.Filled.List, cur == Screen.Habits) { nav.tab(Screen.Habits) }
            Tab("Stats", Icons.Filled.DateRange, cur == Screen.Stats) { nav.tab(Screen.Stats) }
        }
    }
}

@Composable
private fun Tab(label: String, icon: ImageVector, selected: Boolean, onClick: () -> Unit) {
    val color = if (selected) C.Ember else C.Muted
    Column(
        Modifier.clip(CircleShape).selectable(selected = selected, role = Role.Tab, onClick = onClick).widthIn(min = 72.dp).padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = null, tint = color)
        Text(label, style = T.small.copy(color = color, fontSize = 12.sp))
    }
}
