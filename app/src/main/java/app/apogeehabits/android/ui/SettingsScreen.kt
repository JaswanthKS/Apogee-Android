package app.apogeehabits.android.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import app.apogeehabits.android.AppViewModel
import app.apogeehabits.android.BuildConfig
import app.apogeehabits.android.Route
import app.apogeehabits.android.data.Auth
import app.apogeehabits.android.data.DriveBackup
import app.apogeehabits.android.data.FileBackup
import app.apogeehabits.android.data.Prefs
import app.apogeehabits.android.data.Reminders
import app.apogeehabits.android.data.Store
import app.apogeehabits.android.health.Health
import app.apogeehabits.android.widget.Widgets
import app.apogeehabits.core.Actions
import app.apogeehabits.core.AppData
import app.apogeehabits.core.Codec
import app.apogeehabits.core.Format
import app.apogeehabits.core.HealthSource
import java.time.DayOfWeek
import java.time.LocalDate
import kotlinx.coroutines.launch

/** Links that go in the Play listing too (pages live in the app-policies repo, served at apps.spacecuriosity.com). */
object Links {
    const val PRIVACY = "https://apps.spacecuriosity.com/apogee/privacy/"
    const val DELETE_ACCOUNT = "https://apps.spacecuriosity.com/apogee/delete-account/"
}

@Composable
private fun Group(title: String, content: @Composable () -> Unit) {
    if (title.isNotBlank()) Text(title, Modifier.padding(start = 6.dp, top = 14.dp, bottom = 8.dp), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
    else Spacer(Modifier.height(8.dp))
    AppCard(padding = 6.dp) { content() }
}

@Composable
private fun SettingRow(
    icon: String, title: String, sub: String? = null, tint: Color = MaterialTheme.colorScheme.primary,
    onClick: (() -> Unit)? = null, trailing: @Composable (() -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).clip(RoundedCornerShape(22.dp))
            .let { if (onClick != null) it.clickable(role = Role.Button, onClick = onClick) else it }.padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SettingIcon(icon, tint)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            if (sub != null) Text(sub, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (trailing != null) { Spacer(Modifier.width(8.dp)); trailing() }
    }
}

@Composable
private fun SwitchRow(icon: String, title: String, sub: String?, checked: Boolean, onChange: (Boolean) -> Unit) =
    SettingRow(icon, title, sub, onClick = { onChange(!checked) }) { Switch(checked, onChange) }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(vm: AppViewModel, notify: Notify) {
    val data by vm.data.collectAsStateWithLifecycle()
    val account by Auth.account.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = context as Activity
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf<String?>(null) }
    var found by remember { mutableStateOf<DriveBackup.Remote?>(null) }
    var conflict by remember { mutableStateOf(false) }
    var importText by remember { mutableStateOf<String?>(null) }
    var confirmErase by remember { mutableStateOf(false) }
    var confirmDeleteAccount by remember { mutableStateOf(false) }
    var editTime by remember { mutableStateOf<String?>(null) }
    var vacation by remember { mutableStateOf(0) }
    var vacationFrom by remember { mutableStateOf(LocalDate.now()) }
    var currency by remember { mutableStateOf(false) }
    var healthGranted by remember { mutableStateOf<Set<String>>(emptySet()) }
    var healthReport by remember { mutableStateOf<List<Health.Reading>>(emptyList()) }
    var healthAskedAt by remember { mutableLongStateOf(0L) }
    var widgetPick by remember { mutableStateOf(false) }
    var page by rememberSaveable { mutableStateOf("") }
    BackHandler(page != "") { page = "" }

    val fail: (Throwable) -> Unit = { t -> busy = null; notify(DriveBackup.describe(t), null) }
    val drive = rememberDriveRunner(fail)
    val healthPerms = rememberLauncherForActivityResult(Health.requestContract()) { granted ->
        if (granted.isNotEmpty()) { Prefs.setHealthOn(context, true); Health.schedule(context) }
        scope.launch {
            healthGranted = Health.granted(context)
            healthReport = Health.sync(context)
            // Android refuses without showing its page once the person said no twice: open the settings page instead
            val silent = SystemClock.elapsedRealtime() - healthAskedAt < 800
            if (silent && Health.missingPermissions(Store.data.value, healthGranted).isNotEmpty()) Health.openAccessSettings(context)
        }
    }
    val writeWaterPerm = rememberLauncherForActivityResult(Health.requestContract()) { granted ->
        scope.launch { healthGranted = Health.granted(context) }
        if (Health.writeWaterPermission() in granted) {
            Prefs.setHealthWriteWater(context, true)
            scope.launch { Health.pushWater(context) }
            notify("Water you log will go to Health Connect", null)
        } else notify("Health Connect didn't allow writing water", null)
    }
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val exportJson = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch { runCatching { FileBackup.write(context, uri, Codec.encode(Store.data.value)) }.onSuccess { notify("Exported", null) }.onFailure { notify("Couldn't save the file", null) } }
    }
    val exportCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch { runCatching { FileBackup.write(context, uri, Codec.csv(Store.data.value)) }.onSuccess { notify("Exported", null) }.onFailure { notify("Couldn't save the file", null) } }
    }
    val importJson = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            runCatching { FileBackup.read(context, uri).also { Codec.decode(it) } }
                .onSuccess { importText = it }.onFailure { notify("That file isn't an Apogee backup", null) }
        }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(Unit) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            healthGranted = Health.granted(context)
        }
    }
    // Read again when the health page opens, when coming back to it, and when a habit starts following something
    val followed = data.activeHabits.filter { it.isAuto }.map { it.id to it.health }
    LaunchedEffect(page, followed) {
        if (page == "devices") lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { healthReport = Health.sync(context) }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        if (page == "") Column(Modifier.padding(top = 12.dp)) {
            Text("Make it yours", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            PageTitle("Settings")
        } else Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(44.dp).clip(CircleShape).clickable(role = Role.Button) { page = "" },
                contentAlignment = Alignment.Center,
            ) { PathIcon(Icons24.BACK, MaterialTheme.colorScheme.onSurface, 24.dp, 2f) }
            Spacer(Modifier.width(8.dp))
            PageTitle(when (page) {
                "account" -> "Account & backup"
                "look" -> "Appearance"
                "habits" -> "Days & habits"
                "reminders" -> "Reminders"
                "devices" -> "Health & widgets"
                else -> "Privacy & about"
            })
        }

        // ---------- hub: one tidy list, each row opens its own page ----------
        if (page == "") {
            Spacer(Modifier.height(8.dp))
            AppCard(padding = 6.dp) {
                @Composable
                fun HubRow(id: String, icon: String, title: String, sub: String) =
                    SettingRow(icon, title, sub, onClick = { page = id }) { PathIcon(Icons24.CHEVRON, MaterialTheme.colorScheme.onSurfaceVariant, 20.dp, 2f) }
                HubRow("account", Icons24.CLOUD, "Account & backup", account?.email ?: "Sign in, back up to Drive, export")
                HubRow("look", Icons24.PALETTE, "Appearance", "${Appearance.mode.label} theme, colors")
                HubRow("habits", Icons24.CALENDAR, "Days & habits", "Week start, time, holiday mode, categories")
                HubRow("reminders", Icons24.BELL, "Reminders", if (Prefs.nudgeOn) "Evening check-in at ${Prefs.time(Prefs.nudgeAt)}" else "Quiet hours, evening check-in")
                HubRow("devices", Icons24.HEALTH, "Health & widgets", "Health Connect, home screen")
                HubRow("privacy", Icons24.SHIELD, "Privacy & about", "App lock, privacy policy, version")
            }
        }

        // ---------- account & backup ----------
        if (page == "account") Group("") {
            val a = account
            if (a != null) {
                Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(a.photo, a.name.firstOrNull() ?: 'H', 48.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(a.name, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                        Text(a.email, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                SettingRow(
                    Icons24.CLOUD, "Back up now",
                    when {
                        busy == "backup" -> "Backing up…"
                        Prefs.lastBackupProblem.isNotBlank() -> Prefs.lastBackupProblem
                        Prefs.lastBackupAt > 0 -> "Last backup ${backupDate(Prefs.lastBackupAt)}"
                        else -> "To a private folder in your Google Drive"
                    },
                    onClick = {
                        busy = "backup"
                        drive { token ->
                            try {
                                DriveBackup.backup(context, force = false, token = token)
                                notify("Backed up to Google Drive", null)
                            } catch (e: DriveBackup.NewerElsewhere) {
                                conflict = true
                            }
                            busy = null
                        }
                    },
                ) { if (busy == "backup") CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp) }
                SwitchRow(Icons24.CLOCK, "Back up automatically", "A little after changes, and once a day", Prefs.autoBackup) {
                    Prefs.setAutoBackup(context, it)
                    if (it) DriveBackup.markDirty(context)
                }
                SettingRow(Icons24.DOWNLOAD, "Restore from Google Drive", "Replace this phone's habits with your backup", onClick = {
                    busy = "restore"
                    drive { token ->
                        val r = DriveBackup.remote(context, token)
                        busy = null
                        if (r == null) notify("No backup in your Drive yet", null) else found = r
                    }
                }) { if (busy == "restore") CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp) }
            } else if (Auth.available(context)) {
                SettingRow(Icons24.CLOUD, "Sign in with Google", "Back up your habits to your own Google Drive and bring them to a new phone", onClick = {
                    scope.launch {
                        Auth.signIn(activity).onSuccess {
                            drive { token ->
                                val r = DriveBackup.remote(context, token)
                                if (r != null && r.habits > 0) { found = r } else { DriveBackup.backup(context, force = false, token = token) }
                            }
                        }.onFailure { t -> if (!Auth.cancelled(t)) notify(Auth.describeFailure(t).let { "${it.first} (${it.second})" }, null) }
                    }
                })
            } else {
                SettingRow(Icons24.CLOUD, "Google backup isn't set up in this build", "Export to a file below to keep a copy")
            }
            SettingRow(Icons24.UPLOAD, "Export to a file", "Everything, as a backup file you can keep anywhere", onClick = { AppLock.outForPicker = true; exportJson.launch(FileBackup.fileName("json")) })
            SettingRow(Icons24.DOWNLOAD, "Import from a file", "Bring back an exported backup", onClick = { AppLock.outForPicker = true; importJson.launch(arrayOf("application/json", "text/plain", "*/*")) })
            SettingRow(Icons24.GRID, "Export for spreadsheets (CSV)", "One row per day logged", onClick = { AppLock.outForPicker = true; exportCsv.launch(FileBackup.fileName("csv")) })
            SettingRow(Icons24.TRASH, "Erase everything on this phone", "Habits, history and tasks (your Drive backup stays)", tint = MaterialTheme.colorScheme.error, onClick = { confirmErase = true })
            if (account != null) {
                SettingRow(Icons24.LOGOUT, "Sign out", "Habits stay on this phone", onClick = { scope.launch { Auth.signOut(activity); notify("Signed out", null) } })
                SettingRow(Icons24.TRASH, "Delete account and backup", "Removes your sign-in and the backup in your Drive", tint = MaterialTheme.colorScheme.error, onClick = { confirmDeleteAccount = true })
            }
        }

        // ---------- appearance ----------
        if (page == "look") Group("") {
            Column(Modifier.padding(12.dp)) {
                ConnectedButtonGroup(ThemeMode.entries.map { it.label }, Appearance.mode.ordinal, { Appearance.set(context, mode = ThemeMode.entries[it]) }, fontSize = 13)
            }
            if (Appearance.dynamicAvailable) SwitchRow(Icons24.PALETTE, "Colors from your wallpaper", "Material You", Appearance.dynamic) { Appearance.set(context, dynamic = it) }
            if (!Appearance.dynamic) FlowRow(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Accent.entries.forEach { a ->
                    val sel = a == Appearance.accent
                    val c = if (isDarkAppearance()) a.dark else a.light
                    Box(
                        Modifier.size(44.dp).clip(CookieShape).background(c).border(if (sel) 3.dp else 0.dp, MaterialTheme.colorScheme.onSurface, CookieShape)
                            .clickable { Appearance.set(context, accent = a) },
                        contentAlignment = Alignment.Center,
                    ) { if (sel) PathIcon(Icons24.CHECK, onColorOf(c), 20.dp, 3f) }
                }
            }
        }

        // ---------- days & habits ----------
        if (page == "habits") Group("") {
            SettingRow(Icons24.CALENDAR, "Week starts on", null) {
                val opts = listOf(DayOfWeek.MONDAY, DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    opts.forEach { d ->
                        val sel = Prefs.weekStart == d
                        Text(
                            app.apogeehabits.core.Format.dayShort(d),
                            Modifier.clip(RoundedCornerShape(12.dp)).background(if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh)
                                .clickable { Prefs.setWeekStart(context, d) }.padding(horizontal = 10.dp, vertical = 8.dp),
                            color = if (sel) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
            SwitchRow(Icons24.CLOCK, "24-hour time", null, Prefs.use24h) { Prefs.setUse24h(context, it) }
            SettingRow(Icons24.TAG, "Currency for money saved", Prefs.currency, onClick = { currency = true })
            SwitchRow(Icons24.CHECK, "Hide finished habits on Today", "They move out of the way once done", Prefs.hideDone) { Prefs.setHideDone(context, it) }
            SwitchRow(Icons24.SPARK, "Celebrate a perfect day", "Confetti when every habit is done", Prefs.celebrate) { Prefs.setCelebrate(context, it) }
            SwitchRow(Icons24.HEALTH, "Vibrate on tap", null, Prefs.haptics) { Prefs.setHaptics(context, it) }
            SettingRow(Icons24.PAUSE, "Holiday mode", "Pause every habit for some days — streaks stay safe", onClick = { vacationFrom = LocalDate.now(); vacation = 1 })
            SettingRow(Icons24.ARCHIVE, "Archived habits", "${data.habits.count { it.archived }} archived", onClick = { vm.open(Route.Archived) })
            if (data.categories.isNotEmpty()) Column(Modifier.padding(12.dp)) {
                Text("Categories (tap to remove)", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    data.categories.forEach { c ->
                        Row(
                            Modifier.clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable {
                                val before = vm.snapshot()
                                vm.deleteCategory(c.id)
                                notify("Removed ${c.name}") { vm.undo(before) }
                            }.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(10.dp).clip(CircleShape).background(habitColor(c.color)))
                            Spacer(Modifier.width(6.dp))
                            Text(c.name, fontSize = 13.sp)
                            Spacer(Modifier.width(6.dp))
                            PathIcon(Icons24.CLOSE, MaterialTheme.colorScheme.onSurfaceVariant, 12.dp, 2f)
                        }
                    }
                }
            }
        }

        // ---------- reminders ----------
        if (page == "reminders") Group("") {
            if (!Reminders.canNotify(context) && Build.VERSION.SDK_INT >= 33) {
                SettingRow(Icons24.BELL, "Notifications are off", "Tap to allow reminders", tint = MaterialTheme.colorScheme.error, onClick = {
                    notifPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                })
            }
            SwitchRow(Icons24.MOON, "Quiet hours", "Reminders arrive silently ${Prefs.time(Prefs.quietFrom)}–${Prefs.time(Prefs.quietTo)}", Prefs.quietOn) { Prefs.setQuiet(context, on = it) }
            if (Prefs.quietOn) Row(Modifier.padding(start = 66.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { editTime = "quietFrom" }) { Text("From ${Prefs.time(Prefs.quietFrom)}") }
                TextButton(onClick = { editTime = "quietTo" }) { Text("To ${Prefs.time(Prefs.quietTo)}") }
            }
            SwitchRow(Icons24.BELL, "Evening check-in", "At ${Prefs.time(Prefs.nudgeAt)}, only if habits are still open", Prefs.nudgeOn) {
                Prefs.setNudge(context, on = it)
                Reminders.scheduleAll(context, Store.data.value)
            }
            if (Prefs.nudgeOn) TextButton(onClick = { editTime = "nudge" }, Modifier.padding(start = 66.dp)) { Text("Change time") }
            if (Build.VERSION.SDK_INT >= 31 && !Reminders.exactAllowed(context)) SettingRow(
                Icons24.CLOCK, "Exact reminder times", "Without this, reminders can be a few minutes late", onClick = {
                    runCatching { context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))) }
                },
            )
        }

        // ---------- health, widgets ----------
        if (page == "devices") Group("") {
            val status = remember { Health.status(context) }
            val connected = status == Health.Status.READY && healthGranted.isNotEmpty()
            val missing = Health.missingPermissions(data, healthGranted)
            fun askHealth() {
                healthAskedAt = SystemClock.elapsedRealtime()
                healthPerms.launch(Health.neededPermissions(data).ifEmpty { Health.allPermissions() })
            }
            fun openHealthSettings() { if (!Health.openAccessSettings(context)) notify("Open Health Connect from your phone's settings", null) }
            SettingRow(
                Icons24.HEALTH, "Health Connect",
                when (status) {
                    Health.Status.READY -> when {
                        !connected -> "Let habits fill in from your Pixel Watch, Fitbit and more"
                        missing.isNotEmpty() -> "Not finished: Apogee isn't allowed to read everything your habits need"
                        followed.isEmpty() -> "Allowed, but no habit follows it yet"
                        else -> "Allowed · ${followed.size} ${if (followed.size == 1) "habit follows" else "habits follow"} it"
                    }
                    Health.Status.NOT_INSTALLED -> "Install Health Connect to use your watch's steps and sleep"
                    Health.Status.NEEDS_UPDATE -> "Update Health Connect to connect"
                    Health.Status.UNSUPPORTED -> "Not available on this phone"
                },
                onClick = {
                    when (status) {
                        Health.Status.READY -> if (connected && missing.isEmpty()) openHealthSettings() else askHealth()
                        Health.Status.NOT_INSTALLED, Health.Status.NEEDS_UPDATE -> runCatching { context.startActivity(Health.installIntent()) }
                        Health.Status.UNSUPPORTED -> Unit
                    }
                },
            ) {
                if (status == Health.Status.READY) Text(
                    if (!connected) "Connect" else if (missing.isNotEmpty()) "Allow" else "Manage",
                    color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold,
                )
            }
            // What each habit got today, in plain words
            if (status == Health.Status.READY) healthReport.forEach { r ->
                val h = data.habit(r.habitId) ?: return@forEach
                SettingRow(
                    Icons24.HEALTH, h.name,
                    when (r.state) {
                        Health.Reading.State.FOUND -> "${r.source.label}: ${Format.number(r.value ?: 0.0)} ${r.source.unit} today"
                        Health.Reading.State.NO_DATA -> "${r.source.label}: nothing in Health Connect for today yet"
                        Health.Reading.State.NOT_ALLOWED -> "${r.source.label}: not allowed yet. Tap to allow"
                        Health.Reading.State.FAILED -> "${r.source.label}: couldn't be read. Tap Refresh now"
                    },
                    onClick = if (r.state == Health.Reading.State.NOT_ALLOWED) ({ askHealth() }) else null,
                )
            }
            if (status == Health.Status.READY) data.activeHabits.forEach { h ->
                if (Actions.stepGoalInName(h) != null) SettingRow(
                    Icons24.HEALTH, "Fill in “${h.name}”", "It's ticked by hand now. Tap to count your steps from Health Connect",
                    onClick = {
                        val linked = Actions.followSteps(data, h.id, System.currentTimeMillis())
                        vm.followSteps(h.id)
                        if (Health.missingPermissions(linked, healthGranted).isNotEmpty()) {
                            healthAskedAt = SystemClock.elapsedRealtime()
                            healthPerms.launch(Health.neededPermissions(linked))
                        }
                    },
                )
            }
            if (connected && healthReport.any { it.state == Health.Reading.State.NO_DATA }) SettingRow(
                Icons24.HEALTH, "Numbers not arriving?",
                "Your health app has to send them to Health Connect. In Google Health: Connections → Partner apps → Manage Health Connect.",
            )
            if (connected) SettingRow(Icons24.DOWNLOAD, "Refresh now", "Read today's numbers again", onClick = {
                scope.launch {
                    val r = Health.sync(context)
                    healthReport = r
                    val got = r.count { it.state == Health.Reading.State.FOUND }
                    notify(
                        when {
                            r.isEmpty() -> "No habit follows Health Connect yet"
                            got == 0 -> "Health Connect has nothing for today yet"
                            else -> "Updated $got of ${r.size} from Health Connect"
                        }, null,
                    )
                }
            })
            if (connected) SwitchRow(
                Icons24.HEALTH, "Send water to Health Connect", "Water you log here also shows in Google Health and other apps",
                Prefs.healthWriteWater,
            ) { on ->
                if (!on) Prefs.setHealthWriteWater(context, false)
                else scope.launch {
                    if (Health.writeWaterPermission() in Health.granted(context)) { Prefs.setHealthWriteWater(context, true); Health.pushWater(context) }
                    else writeWaterPerm.launch(setOf(Health.writeWaterPermission(), Health.permissionFor(HealthSource.WATER)!!))
                }
            }
            SettingRow(
                Icons24.WIDGET, "Home-screen widgets",
                "Today's list, one habit, a grid and this week. Long-press your home screen → Widgets → Apogee.",
            )
            SettingRow(
                Icons24.FLAME, "The “One habit” widget shows",
                data.habit(Prefs.widgetHabit)?.name ?: data.activeHabits.firstOrNull()?.name ?: "Your first habit",
                onClick = { widgetPick = true },
            )
        }

        // ---------- privacy & about ----------
        if (page == "privacy") Group("") {
            SwitchRow(Icons24.LOCK, "App lock", "Fingerprint, face or screen lock to open", AppLock.enabled) { on ->
                if (!on) AppLock.set(context, false)
                else if (AppLock.available(context)) AppLock.prompt(activity as androidx.fragment.app.FragmentActivity) { AppLock.set(context, true); AppLock.locked = false }
                else notify("Set up a screen lock on your phone first", null)
            }
            SettingRow(Icons24.SHIELD, "Privacy policy", "Your habits stay on your phone and in your own Drive", onClick = {
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Links.PRIVACY))) }
            })
            SettingRow(Icons24.INFO, "How to delete your data", "Account and backup deletion, with or without the app", onClick = {
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Links.DELETE_ACCOUNT))) }
            })
            SettingRow(Icons24.INFO, "Version ${BuildConfig.VERSION_NAME}", "Made with care. No ads, ever.")
        }
        BottomSpace()
    }

    // ---------- dialogs ----------
    found?.let { r ->
        RestoreDialog(r, replacing = !data.isEmpty, onRestore = {
            scope.launch {
                runCatching { DriveBackup.restore(context, r) }.onSuccess { notify("Restored ${r.habits} habits", null) }.onFailure(fail)
                found = null
            }
        }, onSkip = { found = null })
    }
    if (conflict) AlertDialog(
        onDismissRequest = { conflict = false },
        title = { Text("There's already a backup") },
        text = { Text("Your Google Drive has a backup that this phone didn't make (maybe from another phone). Replace it with this phone's habits, or restore it here instead?") },
        confirmButton = {
            TextButton(onClick = {
                conflict = false
                busy = "backup"
                drive { token -> DriveBackup.backup(context, force = true, token = token); busy = null; notify("Backed up to Google Drive", null) }
            }) { Text("Replace it") }
        },
        dismissButton = {
            TextButton(onClick = {
                conflict = false
                drive { token -> found = DriveBackup.remote(context, token) }
            }) { Text("Restore it") }
        },
    )
    importText?.let { text ->
        val peek = remember(text) { Codec.peek(text) }
        ConfirmDialog(
            "Import this backup?",
            "It has ${peek?.second ?: 0} habits${peek?.first?.takeIf { it > 0 }?.let { " and was saved ${backupDate(it)}" } ?: ""}. It replaces the habits and tasks on this phone.",
            "Import",
            onConfirm = {
                importText = null
                val before = vm.snapshot()
                scope.launch { runCatching { Store.replaceAll(Codec.decode(text)) }.onSuccess { notify("Imported") { vm.undo(before) } } }
            },
            onDismiss = { importText = null }, destructive = false,
        )
    }
    if (confirmErase) ConfirmDialog(
        "Erase everything?", "All habits, their history and your tasks are removed from this phone. Your Google Drive backup isn't touched.", "Erase",
        onConfirm = {
            confirmErase = false
            val before = vm.snapshot()
            scope.launch { Store.replaceAll(AppData(savedAt = System.currentTimeMillis())) }
            notify("Erased") { vm.undo(before) }
        },
        onDismiss = { confirmErase = false },
    )
    if (confirmDeleteAccount) ConfirmDialog(
        "Delete your account?", "Your sign-in and the backup in your Google Drive are deleted for good. Habits on this phone stay (erase them separately if you like).", "Delete",
        onConfirm = {
            confirmDeleteAccount = false
            scope.launch {
                Auth.deleteAccount(activity).onSuccess { notify("Account and backup deleted", null) }
                    .onFailure { t -> if (!Auth.cancelled(t)) notify("Couldn't delete the account. Try again.", null) }
            }
        },
        onDismiss = { confirmDeleteAccount = false },
    )
    editTime?.let { which ->
        val initial = when (which) { "quietFrom" -> Prefs.quietFrom; "quietTo" -> Prefs.quietTo; else -> Prefs.nudgeAt }
        TimeDialog(initial, { m ->
            when (which) {
                "quietFrom" -> Prefs.setQuiet(context, from = m)
                "quietTo" -> Prefs.setQuiet(context, to = m)
                else -> { Prefs.setNudge(context, at = m); Reminders.scheduleAll(context, Store.data.value) }
            }
            editTime = null
        }, { editTime = null })
    }
    if (vacation == 1) DateDialog(LocalDate.now(), { vacationFrom = it; vacation = 2 }, { vacation = 0 }, min = LocalDate.now())
    if (vacation == 2) DateDialog(vacationFrom.plusDays(6), { to ->
        vm.vacation(vacationFrom, to)
        vacation = 0
        notify("Every habit paused until ${app.apogeehabits.core.Format.date(to, LocalDate.now())}", null)
    }, { vacation = 0 }, min = vacationFrom)
    if (currency) TextDialog("Currency symbol", Prefs.currency, "$", { Prefs.setCurrency(context, it); currency = false }, { currency = false })
    if (widgetPick) AlertDialog(
        onDismissRequest = { widgetPick = false },
        title = { Text("Show on the widget") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                data.activeHabits.forEach { h ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable {
                        Prefs.setWidgetHabit(context, h.id); Widgets.refreshSoon(context); widgetPick = false
                    }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        HabitBadge(h, 32.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(h.name, fontSize = 15.sp)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { widgetPick = false }) { Text("Close") } },
    )
}
