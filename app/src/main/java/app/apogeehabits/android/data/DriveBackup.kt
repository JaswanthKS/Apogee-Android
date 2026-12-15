package app.apogeehabits.android.data

import android.accounts.Account
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.apogeehabits.core.AppData
import app.apogeehabits.core.Codec
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Instant
import java.util.concurrent.TimeUnit

/**
 * Backup to a hidden app folder in the person's OWN Google Drive ("appDataFolder"): free, private to them,
 * and only this app can see it (the app asks for drive.appdata, so it can't see any of their other files).
 * One file, habits-backup.json, holds everything; it is replaced on each backup.
 *
 * Automatic backups run in the background a little while after a change, and once a day, when signed in.
 * They never overwrite a newer backup from another phone, and never back up an empty app over a real backup.
 */
object DriveBackup {
    private const val SCOPE = "https://www.googleapis.com/auth/drive.appdata"
    private const val FILES = "https://www.googleapis.com/drive/v3/files"
    private const val UPLOAD = "https://www.googleapis.com/upload/drive/v3/files"
    private const val NAME = "apogee-backup.json"
    private const val DIRTY = "backupDirty"

    class NeedsPermission(val intent: PendingIntent) : Exception("Drive permission needed")
    class Denied : Exception("Drive access not allowed")
    class DriveError(val code: Int, val body: String) : IOException("Drive error $code")
    class NewerElsewhere(val remoteSavedAt: Long) : Exception("A newer backup is in Drive")

    data class Remote(val id: String, val savedAt: Long, val habits: Int, val modified: Long, val json: String)

    // ---------- Google permission ----------

    private fun request(withAccount: Boolean): AuthorizationRequest {
        val b = AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(SCOPE)))
        val email = Auth.email
        if (withAccount && email != null) b.setAccount(Account(email, "com.google"))
        return b.build()
    }

    /** A short-lived Drive token. Throws [NeedsPermission] the first time, until the person taps "Allow". */
    suspend fun token(context: Context): String {
        val client = Identity.getAuthorizationClient(context)
        val result = try {
            client.authorize(request(withAccount = true)).await()
        } catch (e: Exception) {
            client.authorize(request(withAccount = false)).await()
        }
        if (result.hasResolution()) throw NeedsPermission(result.pendingIntent ?: throw Denied())
        return result.accessToken ?: throw Denied()
    }

    fun tokenFromAllowScreen(context: Context, data: Intent?): String {
        val intent = data ?: throw Denied()
        return Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(intent).accessToken ?: throw Denied()
    }

    suspend fun tokenIfAllowed(context: Context): String? = try {
        token(context)
    } catch (e: NeedsPermission) {
        null
    } catch (e: Denied) {
        null
    }

    // ---------- Drive calls ----------

    private fun open(url: String, token: String, method: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            setRequestProperty("Authorization", "Bearer $token")
            connectTimeout = 20_000
            readTimeout = 60_000
        }

    private fun HttpURLConnection.ok(): HttpURLConnection {
        val code = responseCode
        if (code !in 200..299) {
            val body = runCatching { errorStream?.bufferedReader()?.use { it.readText().take(2000) } }.getOrNull().orEmpty()
            throw DriveError(code, body)
        }
        return this
    }

    private fun HttpURLConnection.text(): String = inputStream.bufferedReader().use { it.readText() }

    private suspend fun findId(token: String): Pair<String, Long>? = withContext(Dispatchers.IO) {
        val q = URLEncoder.encode("name='$NAME'", "UTF-8")
        val fields = URLEncoder.encode("files(id,modifiedTime)", "UTF-8")
        val c = open("$FILES?spaces=appDataFolder&q=$q&fields=$fields&orderBy=modifiedTime%20desc&pageSize=5", token, "GET")
        try {
            val files = JSONObject(c.ok().text()).optJSONArray("files") ?: return@withContext null
            if (files.length() == 0) return@withContext null
            val f = files.getJSONObject(0)
            val modified = runCatching { Instant.parse(f.optString("modifiedTime")).toEpochMilli() }.getOrDefault(0L)
            f.getString("id") to modified
        } finally {
            c.disconnect()
        }
    }

    private suspend fun download(token: String, id: String): String = withContext(Dispatchers.IO) {
        val c = open("$FILES/$id?alt=media", token, "GET")
        try { c.ok().text() } finally { c.disconnect() }
    }

    private suspend fun upload(token: String, id: String?, json: String): Unit = withContext(Dispatchers.IO) {
        val bytes = json.toByteArray(Charsets.UTF_8)
        if (id != null) {
            // replace the file's contents (HttpURLConnection has no PATCH, so Google's override header is used)
            val c = open("$UPLOAD/$id?uploadType=media&fields=id", token, "POST").apply {
                setRequestProperty("X-HTTP-Method-Override", "PATCH")
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                doOutput = true
                setFixedLengthStreamingMode(bytes.size)
            }
            try { c.outputStream.use { it.write(bytes) }; c.ok() } finally { c.disconnect() }
        } else {
            val boundary = "habits${System.nanoTime()}"
            val meta = JSONObject().put("name", NAME).put("parents", org.json.JSONArray().put("appDataFolder"))
                .put("mimeType", "application/json").toString()
            val body = ("--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$meta\r\n" +
                "--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n").toByteArray(Charsets.UTF_8) +
                bytes + "\r\n--$boundary--\r\n".toByteArray(Charsets.UTF_8)
            val c = open("$UPLOAD?uploadType=multipart&fields=id", token, "POST").apply {
                setRequestProperty("Content-Type", "multipart/related; boundary=$boundary")
                doOutput = true
                setFixedLengthStreamingMode(body.size)
            }
            try { c.outputStream.use { it.write(body) }; c.ok() } finally { c.disconnect() }
        }
    }

    // ---------- what the app uses ----------

    /** The backup in Drive, if there is one. */
    suspend fun remote(context: Context, token: String? = null): Remote? {
        val t = token ?: token(context)
        val (id, modified) = findId(t) ?: return null
        val json = download(t, id)
        val (savedAt, habits) = Codec.peek(json) ?: (0L to 0)
        return Remote(id, savedAt, habits, modified, json)
    }

    /**
     * Backs up now. [force] = the person pressed "Back up now" and has seen any warning,
     * so a newer backup from another phone may be replaced.
     */
    suspend fun backup(context: Context, force: Boolean, token: String? = null) {
        val t = token ?: token(context)
        val d = Store.data.value
        val found = findId(t)
        if (!force) {
            if (found == null && d.isEmpty) return // nothing to keep yet
            if (found != null) {
                if (d.isEmpty) throw NewerElsewhere(0L)
                // this phone never backed up, or another phone backed up since: never overwrite that silently
                if (Prefs.lastBackupAt == 0L) throw NewerElsewhere(Codec.peek(download(t, found.first))?.first ?: 0L)
                if (found.second > Prefs.lastBackupAt + 60_000) {
                    val remoteSaved = Codec.peek(download(t, found.first))?.first ?: 0L
                    if (remoteSaved > d.savedAt) throw NewerElsewhere(remoteSaved)
                }
            }
        }
        upload(t, found?.first, Codec.encode(d))
        Prefs.setBackupResult(context, System.currentTimeMillis(), "")
        context.getSharedPreferences("backup", Context.MODE_PRIVATE).edit().putBoolean(DIRTY, false).apply()
    }

    /** Replaces everything on this phone with the backup. */
    suspend fun restore(context: Context, remote: Remote) {
        val d: AppData = Codec.decode(remote.json)
        Store.replaceAll(d)
        // what is on the phone now is exactly what is in Drive
        Prefs.setBackupResult(context, System.currentTimeMillis(), "")
    }

    suspend fun deleteBackup(context: Context) {
        val t = tokenIfAllowed(context) ?: return
        val (id, _) = findId(t) ?: return
        withContext(Dispatchers.IO) {
            val c = open("$FILES/$id", t, "DELETE")
            try { c.responseCode } finally { c.disconnect() }
        }
    }

    // ---------- automatic backups ----------

    private val netConstraint = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    /** Something changed: back up in about 15 minutes (a burst of changes makes one backup). */
    fun markDirty(context: Context) {
        context.getSharedPreferences("backup", Context.MODE_PRIVATE).edit().putBoolean(DIRTY, true).apply()
        if (Auth.account.value == null || !Prefs.autoBackup) return
        val work = OneTimeWorkRequestBuilder<BackupWorker>().setInitialDelay(15, TimeUnit.MINUTES).setConstraints(netConstraint).build()
        WorkManager.getInstance(context).enqueueUniqueWork("backup-soon", ExistingWorkPolicy.KEEP, work)
    }

    /** A daily safety net. */
    fun scheduleDaily(context: Context) {
        val work = PeriodicWorkRequestBuilder<BackupWorker>(1, TimeUnit.DAYS).setConstraints(netConstraint).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork("backup-daily", ExistingPeriodicWorkPolicy.KEEP, work)
    }

    fun isDirty(context: Context): Boolean = context.getSharedPreferences("backup", Context.MODE_PRIVATE).getBoolean(DIRTY, false)

    /** A short, friendly reason a backup or restore didn't work. */
    fun describe(t: Throwable): String = when {
        t is Denied -> "Drive access wasn’t allowed"
        t is NewerElsewhere -> "Your Drive already has a backup (maybe from another phone). Restore it, or back up from this phone to replace it."
        t is DriveError && t.code == 403 && t.body.contains("storageQuotaExceeded") -> "Your Google Drive is full"
        t is DriveError && t.code == 403 && (t.body.contains("accessNotConfigured") || t.body.contains("SERVICE_DISABLED")) ->
            "Drive backup isn’t switched on for the app yet (Drive API)"
        t is DriveError && t.code == 401 -> "Google needs you to sign in again"
        t is DriveError -> "Drive problem (${t.code}). Try again."
        t is java.net.UnknownHostException || t is java.net.SocketTimeoutException || t is java.net.ConnectException -> "No connection. Try again."
        t is IllegalArgumentException -> t.message ?: "That isn’t an Apogee backup"
        else -> "Backup didn’t work. Try again."
    }
}

class BackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val c = applicationContext
        Prefs.load(c)
        Auth.load(c)
        Store.awaitReady(c)
        if (Auth.account.value == null || !Prefs.autoBackup) return Result.success()
        if (!DriveBackup.isDirty(c) && Prefs.lastBackupAt > 0) return Result.success()
        // in the background only use a permission the person already gave; never show anything
        val token = DriveBackup.tokenIfAllowed(c) ?: return Result.success()
        return try {
            DriveBackup.backup(c, force = false, token = token)
            Result.success()
        } catch (t: DriveBackup.NewerElsewhere) {
            Prefs.setBackupResult(c, 0L, DriveBackup.describe(t))
            Result.success()
        } catch (t: Throwable) {
            Prefs.setBackupResult(c, 0L, DriveBackup.describe(t))
            if (runAttemptCount < 3) Result.retry() else Result.success()
        }
    }
}
