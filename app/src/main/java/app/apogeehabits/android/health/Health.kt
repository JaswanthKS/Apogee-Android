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
import androidx.health.connect.client.records.NutritionRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.units.Volume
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
 * Health Connect: steps, exercise, sleep, water, distance, active calories and food (calories, protein, carbs, fat)
 * fill amount habits on their own. Food you log in Google Health shows up here.
 * The Pixel Watch (through the Fitbit / Google Health app), Samsung Health, Google Fit and others write there.
 * Reads only the kinds of data a habit is set to follow. The one thing it writes, and only when the person turns it on,
 * is the water they log in the app (see [pushWater]).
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
        HealthSource.CALORIES_IN, HealthSource.PROTEIN, HealthSource.CARBS, HealthSource.FAT -> HealthPermission.getReadPermission(NutritionRecord::class)
    }

    fun writeWaterPermission(): String = HealthPermission.getWritePermission(HydrationRecord::class)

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
                HealthSource.CALORIES_IN -> client.aggregate(AggregateRequest(setOf(NutritionRecord.ENERGY_TOTAL), TimeRangeFilter.between(start, end)))[NutritionRecord.ENERGY_TOTAL]?.inKilocalories?.let { Math.round(it).toDouble() }
                HealthSource.PROTEIN -> client.aggregate(AggregateRequest(setOf(NutritionRecord.PROTEIN_TOTAL), TimeRangeFilter.between(start, end)))[NutritionRecord.PROTEIN_TOTAL]?.inGrams?.let { Math.round(it).toDouble() }
                HealthSource.CARBS -> client.aggregate(AggregateRequest(setOf(NutritionRecord.TOTAL_CARBOHYDRATE_TOTAL), TimeRangeFilter.between(start, end)))[NutritionRecord.TOTAL_CARBOHYDRATE_TOTAL]?.inGrams?.let { Math.round(it).toDouble() }
                HealthSource.FAT -> client.aggregate(AggregateRequest(setOf(NutritionRecord.TOTAL_FAT_TOTAL), TimeRangeFilter.between(start, end)))[NutritionRecord.TOTAL_FAT_TOTAL]?.inGrams?.let { Math.round(it).toDouble() }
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

    /**
     * Sends the water logged in Apogee to Health Connect, for the first water habit, today and yesterday.
     * One record per day, owned by Apogee: its size is the day's total minus what other apps wrote, so running this
     * again changes nothing, and lowering the number in the app lowers the record. Other apps' water is never touched.
     */
    suspend fun pushWater(context: Context) {
        val c = context.applicationContext
        Prefs.load(c)
        if (!Prefs.healthWriteWater || status(c) != Status.READY) return
        val granted = granted(c)
        if (writeWaterPermission() !in granted || permissionFor(HealthSource.WATER) !in granted) return
        Store.awaitReady(c)
        val d = Store.data.value
        val habit = d.activeHabits.firstOrNull { it.isAuto && it.health == HealthSource.WATER } ?: return
        val client = HealthConnectClient.getOrCreate(c)
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        for (k in 0..1) {
            val day = today.minusDays(k.toLong())
            if (day.isBefore(habit.startDate)) continue
            writeWaterDay(c, client, day, d.entry(habit.id, day)?.value ?: 0.0, zone)
        }
    }

    private suspend fun writeWaterDay(c: Context, client: HealthConnectClient, day: LocalDate, total: Double, zone: ZoneId) {
        val dayStart = day.atStartOfDay(zone).toInstant()
        val dayEnd = day.plusDays(1).atStartOfDay(zone).toInstant()
        val id = "apogee-water-$day"
        val records = client.readRecords(
            ReadRecordsRequest(HydrationRecord::class, timeRangeFilter = TimeRangeFilter.between(dayStart, dayEnd), pageSize = 1000),
        ).records
        val others = records.filter { it.metadata.dataOrigin.packageName != c.packageName }.sumOf { it.volume.inMilliliters }
        val mine = records.firstOrNull { it.metadata.clientRecordId == id }
        val wanted = Math.round((total - others).coerceAtLeast(0.0))
        if (wanted < 1) {
            if (mine != null) client.deleteRecords(HydrationRecord::class, emptyList(), listOf(id))
            return
        }
        if (mine != null && Math.round(mine.volume.inMilliliters) == wanted) return
        val now = Instant.now()
        val end = if (day == LocalDate.now(zone)) now else day.atTime(12, 0).atZone(zone).toInstant()
        val start = end.minusSeconds(60)
        if (start.isBefore(dayStart)) return
        val offset = zone.rules.getOffset(start)
        client.insertRecords(
            listOf(
                HydrationRecord(
                    startTime = start, startZoneOffset = offset, endTime = end, endZoneOffset = zone.rules.getOffset(end),
                    volume = Volume.milliliters(wanted.toDouble()),
                    metadata = Metadata.manualEntry(clientRecordId = id, clientRecordVersion = System.currentTimeMillis()),
                ),
            ),
        )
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
                            "Apogee reads the kinds of data you choose for a habit, such as steps, exercise minutes, " +
                                "sleep, water, distance, active calories, or the calories, protein, carbs and fat you log in your health app, so those habits fill in on their own.",
                            fontSize = 16.sp,
                        )
                        Text(
                            "The numbers stay on your phone with your habits. They are never sold, shared, used for ads " +
                                "or sent to the app's developer. If you turn on Google Drive backup, the daily totals are " +
                                "part of the backup in your own Drive.",
                            fontSize = 16.sp,
                        )
                        Text(
                            "Apogee writes only one thing to Health Connect, and only if you turn it on in Settings: the water " +
                                "you log in the app, so it shows up in your other health apps. It never changes or deletes data from " +
                                "other apps. You can remove its access at any time in Health Connect or in your phone's settings; " +
                                "habits then go back to being filled in by hand.",
                            fontSize = 16.sp,
                        )
                        Button(onClick = { finish() }) { Text("Close") }
                    }
                }
            }
        }
    }
}
