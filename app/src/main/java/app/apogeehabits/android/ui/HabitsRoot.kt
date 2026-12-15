package app.apogeehabits.android.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.apogeehabits.android.AppViewModel
import app.apogeehabits.android.QuickTask
import app.apogeehabits.android.Route
import app.apogeehabits.android.Tab
import app.apogeehabits.android.data.Prefs
import app.apogeehabits.core.Task
import kotlinx.coroutines.launch

/** Show a short message, optionally with Undo. */
typealias Notify = (message: String, undo: (() -> Unit)?) -> Unit

private val tabIcons = mapOf(
    Tab.TODAY to Icons24.TODAY, Tab.HABITS to Icons24.GRID, Tab.TASKS to Icons24.TASKS,
    Tab.INSIGHTS to Icons24.BARS, Tab.SETTINGS to Icons24.SLIDERS,
)

/** Whether the floating bar is open, driven by the scroll direction of whatever page is showing. */
private class NavState {
    var expanded by mutableStateOf(true)
    private var acc = 0f
    fun onScroll(dy: Float) {
        if (dy == 0f) return
        if ((acc > 0 && dy < 0) || (acc < 0 && dy > 0)) acc = 0f
        acc += dy
        if (acc < -90f && expanded) { expanded = false; acc = 0f } else if (acc > 50f && !expanded) { expanded = true; acc = 0f }
    }
}

@Composable
fun HabitsRoot(vm: AppViewModel) {
    val ready by vm.ready.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    if (!Prefs.welcomed) {
        WelcomeScreen(vm) {
            Prefs.setWelcomed(context, true)
            if (Build.VERSION.SDK_INT >= 33) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        return
    }
    if (!ready) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    MainScaffold(vm)
}

@Composable
private fun MainScaffold(vm: AppViewModel) {
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val notify: Notify = { msg, undo ->
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val r = snackbar.showSnackbar(msg, actionLabel = if (undo != null) "Undo" else null, duration = SnackbarDuration.Short)
            if (r == SnackbarResult.ActionPerformed) undo?.invoke()
        }
    }
    // the task editor can be opened from Today, Tasks, the + button and the "New task" shortcut
    var taskSheet by remember { mutableStateOf<Task?>(null) }
    var taskSheetOpen by remember { mutableStateOf(false) }
    val editTask: (Task?) -> Unit = { t -> taskSheet = t; taskSheetOpen = true }
    LaunchedEffect(QuickTask.pending) { if (QuickTask.pending) { QuickTask.pending = false; editTask(null) } }

    val nav = remember { NavState() }
    val scrollWatcher = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                nav.onScroll(consumed.y)
                return Offset.Zero
            }
        }
    }
    LaunchedEffect(vm.tab) { nav.expanded = true }
    BackHandler(enabled = vm.routes.isNotEmpty()) { vm.back() }
    BackHandler(enabled = vm.routes.isEmpty() && vm.tab != Tab.TODAY) { vm.tab = Tab.TODAY }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Box(Modifier.fillMaxSize().statusBarsPadding().nestedScroll(scrollWatcher)) {
            AnimatedContent(
                targetState = vm.tab,
                transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(100)) },
                label = "tab",
            ) { t ->
                when (t) {
                    Tab.TODAY -> TodayScreen(vm, notify, editTask)
                    Tab.HABITS -> HabitsScreen(vm, notify)
                    Tab.TASKS -> TasksScreen(vm, notify, editTask)
                    Tab.INSIGHTS -> InsightsScreen(vm)
                    Tab.SETTINGS -> SettingsScreen(vm, notify)
                }
            }
        }

        // floating toolbar (Material 3 Expressive): the tabs in a pill, the + button beside it
        val expanded = nav.expanded
        val showFab = vm.tab == Tab.TODAY || vm.tab == Tab.HABITS || vm.tab == Tab.TASKS
        Row(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AnimatedContent(
                targetState = expanded, modifier = Modifier.weight(1f),
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) }, label = "nav",
            ) { open ->
                if (open) {
                    Row(
                        Modifier.fillMaxWidth().height(64.dp).shadow(10.dp, RoundedCornerShape(32.dp))
                            .clip(RoundedCornerShape(32.dp)).background(sheetColor()).padding(6.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Tab.entries.forEach { t ->
                            val sel = t == vm.tab
                            val grow by animateFloatAsState(if (sel) 2.4f else 1f, label = "navWidth")
                            val fill by animateColorAsState(if (sel) MaterialTheme.colorScheme.primary else Color.Transparent, label = "navFill")
                            val fg = if (sel) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                            Row(
                                Modifier.weight(grow).fillMaxHeight().clip(RoundedCornerShape(26.dp)).background(fill).clickable { vm.tab = t },
                                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                            ) {
                                PathIcon(tabIcons.getValue(t), fg, 22.dp, 2f)
                                AnimatedVisibility(visible = sel) {
                                    Text(t.label, Modifier.padding(start = 6.dp), fontSize = 13.sp, color = fg, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }
                } else {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                        Box(
                            Modifier.size(58.dp).shadow(10.dp, CircleShape).clip(CircleShape).background(MaterialTheme.colorScheme.primary)
                                .clickable { nav.expanded = true },
                            contentAlignment = Alignment.Center,
                        ) { PathIcon(tabIcons.getValue(vm.tab), MaterialTheme.colorScheme.onPrimary, 24.dp, 1.9f) }
                    }
                }
            }
            if (showFab) {
                Spacer(Modifier.width(12.dp))
                FloatingActionButton(
                    onClick = { if (vm.tab == Tab.TASKS) editTask(null) else vm.open(Route.Templates) },
                    shape = RoundedCornerShape(20.dp),
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.size(64.dp),
                ) { PathIcon(Icons24.PLUS, MaterialTheme.colorScheme.onTertiaryContainer, 28.dp, 2.4f) }
            }
        }

        // pages that open over the tabs (habit details, the editor, templates)
        val top = vm.routes.lastOrNull()
        AnimatedContent(
            targetState = top,
            transitionSpec = {
                if (targetState != null && (initialState == null || vm.routes.size > 1)) {
                    (slideInHorizontally(tween(260)) { it / 3 } + fadeIn(tween(200))) togetherWith fadeOut(tween(120))
                } else {
                    fadeIn(tween(160)) togetherWith (slideOutHorizontally(tween(220)) { it / 3 } + fadeOut(tween(180)))
                }
            },
            label = "route",
        ) { r ->
            if (r != null) Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Box(Modifier.fillMaxSize().statusBarsPadding()) {
                    when (r) {
                        is Route.HabitPage -> HabitPage(vm, r.id, notify)
                        is Route.Edit -> EditHabitScreen(vm, r.id, r.template, notify)
                        Route.Templates -> TemplatesScreen(vm)
                        Route.Archived -> ArchivedScreen(vm, notify)
                    }
                }
            }
        }

        if (taskSheetOpen) TaskSheet(vm, taskSheet, notify) { taskSheetOpen = false }

        if (vm.celebrate) Confetti { vm.celebrate = false }

        val density = LocalDensity.current
        val imeHeight = with(density) { WindowInsets.ime.getBottom(density).toDp() }
        val navHeight = with(density) { WindowInsets.navigationBars.getBottom(density).toDp() }
        val tint = MaterialTheme.colorScheme.primary
        SnackbarHost(
            snackbar,
            if (imeHeight > 0.dp) Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(horizontal = 16.dp).padding(top = 8.dp)
            else Modifier.align(Alignment.BottomCenter).padding(horizontal = 16.dp).padding(bottom = navHeight + 92.dp),
        ) { data ->
            Snackbar(
                data, shape = RoundedCornerShape(18.dp), containerColor = lerp(sheetColor(), tint, 0.18f),
                contentColor = MaterialTheme.colorScheme.onSurface, actionColor = tint,
                dismissActionContentColor = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}
