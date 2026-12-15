package app.apogeehabits.android.health

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HydrationRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.apogeehabits.android.data.Prefs
import app.apogeehabits.android.data.Store
import app.apogeehabits.android.ui.HabitsTheme
import app.apogeehabits.core.Actions
import app.apogeehabits.core.AppData
import app.apogeehabits.core.HealthSource
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/**
 * Health Connect: steps, exercise, sleep, water, distance and active calories fill amount habits on their own.
 * The Pixel Watch (through the Fitbit / Google Health app), Samsung Health, Google Fit and others write there.
 * Read only, and only the kinds of data a habit is set to follow.
 */
object Health {
    private const val PROVIDER = "com.google.android.apps.healthdata"
    const val BACKGROUND = "android.permission.health.READ_HEALTH_DATA_IN_BACKGROUND"

    fun permissionFor(s: HealthSource): String? = when (s) {
        HealthSource.NONE -> null
        HealthSource.STEPS -> HealthPermission.getReadPermission(StepsRecord::class)
        HealthSource.EXERCISE -> HealthPermission.getReadPermission(ExerciseSessionRecord::class)
        HealthSource.SLEEP -> HealthPermission.getReadPermission(SleepSessionRecord::class)
        HealthSource.WATER -> HealthPermission.getReadPermission(HydrationRecord::class)
        HealthSource.DISTANCE -> HealthPermission.getReadPermission(DistanceRecord::class)
        HealthSource.ACTIVE_CALORIES -> HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class)
    }

    enum class Status { READY, NOT_INSTALLED, NEEDS_UPDATE, UNSUPPORTED }

    fun status(context: Context): Status = when (HealthConnectClient.getSdkStatus(context, PROVIDER)) {
        HealthConnectClient.SDK_AVAILABLE -> Status.READY
        HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> Status.NEEDS_UPDATE
        else -> if (android.os.Build.VERSION.SDK_INT >= 34) Status.UNSUPPORTED else Status.NOT_INSTALLED
    }

    /** Opens the Play Store page to install or update Health Connect (Android 13 and older). */
    fun installIntent(): Intent = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$PROVIDER&url=healthconnect%3A%2F%2Fonboarding"))
        .setPackage("com.android.vending")

    /** The permission screen. Use with rememberLauncherForActivityResult. */
    fun requestContract(): ActivityResultContract<Set<String>, Set<String>> = PermissionController.createRequestPermissionResultContract()

    /** What the current habits need (plus reading in the background, so widgets and the watch stay current). */
    fun neededPermissions(d: AppData): Set<String> {
        val s = d.activeHabits.filter { it.isAuto }.mapNotNull { permissionFor(it.health) }.toSet()
        return if (s.isEmpty()) s else s + BACKGROUND
    }

    fun allPermissions(): Set<String> = HealthSource.values().mapNotNull { permissionFor(it) }.toSet() + BACKGROUND

    suspend fun granted(context: Context): Set<String> =
        if (status(context) != Status.READY) emptySet()
        else runCatching { HealthConnectClient.getOrCreate(context).permissionController.getGrantedPermissions() }.getOrDefault(emptySet())

    /** Today's (or another day's) total for one kind of data, in the habit's unit. Null when it can't be read. */
    suspend fun read(context: Context, source: HealthSource, day: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Double? {
        if (source == HealthSource.NONE) return null
        val client = HealthConnectClient.getOrCreate(context)
        val now = Instant.now()
        val start = day.atStartOfDay(zone).toInstant()
        val end = minOf(day.plusDays(1).atStartOfDay(zone).toInstant(), now)
        if (!end.isAfter(start)) return null
        return runCatching<Double?> {
            when (source) {
                HealthSource.STEPS -> client.aggregate(AggregateRequest(setOf(StepsRecord.COUNT_TOTAL), TimeRangeFilter.between(start, end)))[StepsRecord.COUNT_TOTAL]?.toDouble()
                HealthSource.EXERCISE -> client.aggregate(AggregateRequest(setOf(ExerciseSessionRecord.EXERCISE_DURATION_TOTAL), TimeRangeFilter.between(start, end)))[ExerciseSessionRecord.EXERCISE_DURATION_TOTAL]?.toMinutes()?.toDouble()
                HealthSource.SLEEP -> {
                    // last night's sleep: from 6 PM the evening before until 6 PM on the day
                    val from = day.minusDays(1).atTime(18, 0).atZone(zone).toInstant()
                    val to = minOf(day.atTime(18, 0).atZone(zone).toInstant(), now)
                    client.aggregate(AggregateRequest(setOf(SleepSessionRecord.SLEEP_DURATION_TOTAL), TimeRangeFilter.between(from, to)))[SleepSessionRecord.SLEEP_DURATION_TOTAL]
                        ?.let { Math.round(it.toMinutes() / 60.0 * 10) / 10.0 }
                }
                HealthSource.WATER -> client.aggregate(AggregateRequest(setOf(HydrationRecord.VOLUME_TOTAL), TimeRangeFilter.between(start, end)))[HydrationRecord.VOLUME_TOTAL]?.inMilliliters?.let { Math.round(it).toDouble() }
                HealthSource.DISTANCE -> client.aggregate(AggregateRequest(setOf(DistanceRecord.DISTANCE_TOTAL), TimeRangeFilter.between(start, end)))[DistanceRecord.DISTANCE_TOTAL]?.inKilometers?.let { Math.round(it * 100) / 100.0 }
                HealthSource.ACTIVE_CALORIES -> client.aggregate(AggregateRequest(setOf(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL), TimeRangeFilter.between(start, end)))[ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL]?.inKilocalories?.let { Math.round(it).toDouble() }
                HealthSource.NONE -> null
            }
        }.getOrNull()
    }

    /** Reads today and yesterday for every habit that follows Health Connect, and saves what changed. */
    suspend fun sync(context: Context, days: Int = 2) {
        val c = context.applicationContext
        if (status(c) != Status.READY) return
        Store.awaitReady(c)
        val habits = Store.data.value.activeHabits.filter { it.isAuto }
        if (habits.isEmpty()) return
        val granted = granted(c)
        val today = LocalDate.now()
        val values = mutableListOf<Triple<String, LocalDate, Double>>()
        for (h in habits) {
            val perm = permissionFor(h.health) ?: continue
            if (perm !in granted) continue
            for (k in 0 until days) {
                val day = today.minusDays(k.toLong())
                if (day.isBefore(h.startDate)) continue
                read(c, h.health, day)?.let { values += Triple(h.id, day, it) }
            }
        }
        if (values.isEmpty()) return
        val now = System.currentTimeMillis()
        Store.update { d ->
            values.fold(d) { acc, (id, day, v) -> acc.habit(id)?.let { Actions.setFromHealth(acc, it, day, v, now) } ?: acc }
        }
    }

    /** Every 30 minutes, so the widgets, reminders and the watch see new steps without opening the app. */
    fun schedule(context: Context) {
        val work = PeriodicWorkRequestBuilder<HealthWorker>(30, TimeUnit.MINUTES).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork("health", ExistingPeriodicWorkPolicy.KEEP, work)
    }
}

class HealthWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        Prefs.load(applicationContext)
        if (!Prefs.healthOn) return Result.success()
        runCatching { Health.sync(applicationContext) }
        return Result.success()
    }
}

/** Health Connect opens this from its permission screen ("Read privacy policy"). */
class HealthRationaleActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Prefs.load(this)
        setContent {
            HabitsTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column(
                        Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Text("How Apogee uses health data", fontSize = 24.sp, fontWeight = FontWeight.Bold)
                        Text(
                            "Apogee only reads the kinds of data you choose for a habit, such as steps, exercise minutes, " +
                                "sleep, water, distance or active calories, so those habits fill in on their own.",
                            fontSize = 16.sp,
                        )
                        Text(
                            "The numbers stay on your phone with your habits. They are never sold, shared, used for ads " +
                                "or sent to the app's developer. If you turn on Google Drive backup, the daily totals are " +
                                "part of the backup in your own Drive.",
                            fontSize = 16.sp,
                        )
                        Text(
                            "Apogee never writes to Health Connect. You can remove its access at any time in Health Connect " +
                                "or in your phone's settings; habits then go back to being filled in by hand.",
                            fontSize = 16.sp,
                        )
                        Button(onClick = { finish() }) { Text("Close") }
                    }
                }
            }
        }
    }
}
