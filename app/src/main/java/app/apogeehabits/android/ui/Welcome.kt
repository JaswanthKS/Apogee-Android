package app.apogeehabits.android.ui

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.apogeehabits.android.AppViewModel
import app.apogeehabits.android.data.Auth
import app.apogeehabits.android.data.DriveBackup
import app.apogeehabits.android.data.Store
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.launch

/**
 * Runs something that needs a Drive token. The first time, Google shows its "Allow" screen;
 * after the person allows it, the same job runs again with the new token.
 */
@Composable
fun rememberDriveRunner(onError: (Throwable) -> Unit): (suspend (String) -> Unit) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<(suspend (String) -> Unit)?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        val job = pending
        pending = null
        if (job != null) scope.launch {
            try { job(DriveBackup.tokenFromAllowScreen(context, res.data)) } catch (t: Throwable) { onError(t) }
        }
    }
    return { job ->
        scope.launch {
            try {
                job(DriveBackup.token(context))
            } catch (e: DriveBackup.NeedsPermission) {
                pending = job
                AppLock.outForPicker = true
                launcher.launch(IntentSenderRequest.Builder(e.intent.intentSender).build())
            } catch (t: Throwable) {
                onError(t)
            }
        }
    }
}

fun backupDate(millis: Long): String =
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT))

/** Ask whether to bring back a backup found in Drive. */
@Composable
fun RestoreDialog(remote: DriveBackup.Remote, replacing: Boolean, onRestore: () -> Unit, onSkip: () -> Unit) {
    AlertDialog(
        onDismissRequest = onSkip,
        title = { Text("Restore your backup?") },
        text = {
            Text(
                "Found a backup in your Google Drive from ${backupDate(remote.savedAt.takeIf { it > 0 } ?: remote.modified)} " +
                    "with ${remote.habits} ${if (remote.habits == 1) "habit" else "habits"}." +
                    if (replacing) "\n\nRestoring replaces the habits and tasks on this phone." else "",
            )
        },
        confirmButton = { Button(onClick = onRestore) { Text("Restore") } },
        dismissButton = { TextButton(onClick = onSkip) { Text(if (replacing) "Cancel" else "Start fresh") } },
    )
}

@Composable
fun WelcomeScreen(vm: AppViewModel, onDone: () -> Unit) {
    val context = LocalContext.current
    val activity = context as Activity
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var found by remember { mutableStateOf<DriveBackup.Remote?>(null) }
    val drive = rememberDriveRunner { t -> busy = false; if (t !is DriveBackup.Denied) error = DriveBackup.describe(t); if (found == null) onDone() }
    val canSignIn = remember { Auth.available(context) }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(56.dp))
            Box(Modifier.size(128.dp).clip(CookieShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                PathIcon(Icons24.CHECK, MaterialTheme.colorScheme.onPrimaryContainer, 60.dp, 2.6f)
            }
            Spacer(Modifier.height(28.dp))
            Text("Small habits.\nReal change.", fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(12.dp))
            Text(
                "Build habits, quit bad ones and plan your tasks — all in one place, with no ads.",
                fontSize = 16.sp, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(28.dp))
            listOf(
                Icons24.FLAME to "Streaks, a strength score and a grid of every day you showed up",
                Icons24.HEALTH to "Steps, sleep and workouts fill in on their own from Health Connect",
                Icons24.WIDGET to "Widgets for your home screen: today's list, one habit, a grid and this week",
                Icons24.SHIELD to "Your habits stay on your phone. Backup goes to your own Google Drive.",
            ).forEach { (icon, text) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    SettingIcon(icon, MaterialTheme.colorScheme.primary, size = 40.dp)
                    Spacer(Modifier.width(14.dp))
                    Text(text, fontSize = 15.sp)
                }
            }
            Spacer(Modifier.height(28.dp))
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 14.sp, textAlign = TextAlign.Center); Spacer(Modifier.height(10.dp)) }
            if (canSignIn) {
                Button(
                    onClick = {
                        busy = true
                        error = null
                        scope.launch {
                            Auth.signIn(activity).onSuccess {
                                // look for an earlier backup to bring back
                                drive { token ->
                                    val r = DriveBackup.remote(context, token)
                                    busy = false
                                    if (r != null && r.habits > 0) { found = r } else { onDone() }
                                }
                            }.onFailure { t ->
                                busy = false
                                if (!Auth.cancelled(t)) error = Auth.describeFailure(t).let { "${it.first} (${it.second})" }
                            }
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                    shape = RoundedCornerShape(28.dp),
                ) {
                    if (busy) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                    else Text("Continue with Google", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Signing in only turns on backup to your Google Drive. You can do it later in Settings.",
                    fontSize = 13.sp, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
            }
            TextButton(onClick = onDone, enabled = !busy, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Text(if (canSignIn) "Use without an account" else "Get started", fontSize = 16.sp)
            }
            Spacer(Modifier.height(32.dp))
        }
    }

    found?.let { r ->
        RestoreDialog(
            r, replacing = !Store.data.value.isEmpty,
            onRestore = {
                scope.launch {
                    runCatching { DriveBackup.restore(context, r) }.onFailure { error = DriveBackup.describe(it) }
                    found = null
                    onDone()
                }
            },
            onSkip = { found = null; onDone() },
        )
    }
}
