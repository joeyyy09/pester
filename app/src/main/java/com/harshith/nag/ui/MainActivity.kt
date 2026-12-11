package com.harshith.nag.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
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
    data class Edit(val id: String?) : Screen()
    data object Settings : Screen()
    data object Permissions : Screen()
}

class Nav(start: Screen) {
    val stack = mutableStateListOf(start)
    val current get() = stack.last()
    fun go(s: Screen) { stack.add(s) }
    fun tab(s: Screen) { stack.clear(); stack.add(s) }
    fun back(): Boolean = if (stack.size > 1) { stack.removeAt(stack.lastIndex); true } else false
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

    val nav = remember { Nav(if (s.settings.onboarded) Screen.Today else Screen.Permissions) }
    BackHandler(enabled = nav.stack.size > 1) { nav.back() }

    val cur = nav.current
    val isTab = cur == Screen.Today || cur == Screen.Habits || cur == Screen.Stats

    Box(Modifier.fillMaxSize().background(C.Bg)) {
        AnimatedContent(
            targetState = cur,
            transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) },
            label = "screen",
            modifier = Modifier.fillMaxSize().statusBarsPadding(),
        ) { screen ->
            when (screen) {
                Screen.Today -> TodayScreen(s, now, nav)
                Screen.Habits -> HabitsScreen(s, now, nav)
                Screen.Stats -> StatsScreen(s, now, nav)
                is Screen.Detail -> DetailScreen(s, now, screen.id, nav)
                is Screen.Edit -> EditScreen(s, screen.id, nav)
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
                    modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = 20.dp, bottom = 96.dp).size(60.dp),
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

@Composable
private fun BottomBar(cur: Screen, nav: Nav, modifier: Modifier) {
    Column(modifier.fillMaxWidth().background(C.Bg)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(C.S3))
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().height(72.dp),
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
        Modifier.clip(CircleShape).clickable(role = Role.Tab, onClick = onClick).widthIn(min = 72.dp).padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = null, tint = color)
        Text(label, style = T.small.copy(color = color, fontSize = 12.sp))
    }
}
