package app.apogeehabits.core

import java.time.ZoneId
import kotlin.math.max

data class QuitStats(
    val start: Long,
    /** When the current clean run began (the start, or the last slip). */
    val runStart: Long,
    val currentMs: Long,
    val bestMs: Long,
    val slips: Int,
    /** Days since the start that had no slip. */
    val cleanDays: Double,
    val moneySaved: Double,
    val unitsAvoided: Double,
)

data class Milestone(val days: Int, val short: String, val label: String)

object QuitMath {
    val milestones = listOf(
        Milestone(1, "1d", "1 day"), Milestone(3, "3d", "3 days"), Milestone(7, "1w", "1 week"),
        Milestone(14, "2w", "2 weeks"), Milestone(21, "3w", "3 weeks"), Milestone(30, "1m", "1 month"),
        Milestone(60, "2m", "2 months"), Milestone(90, "3m", "3 months"), Milestone(180, "6m", "6 months"),
        Milestone(365, "1y", "1 year"), Milestone(730, "2y", "2 years"),
    )

    fun start(h: Habit, zone: ZoneId): Long =
        if (h.quitSince > 0) h.quitSince else h.startDate.atStartOfDay(zone).toInstant().toEpochMilli()

    fun stats(h: Habit, allSlips: List<Slip>, now: Long, zone: ZoneId): QuitStats {
        val start = start(h, zone)
        val slips = allSlips.filter { it.habitId == h.id && it.at >= start && it.at <= now }.sortedBy { it.at }
        var prev = start
        var best = 0L
        for (s in slips) {
            best = max(best, s.at - prev)
            prev = s.at
        }
        val current = max(0L, now - prev)
        best = max(best, current)
        val totalDays = max(0L, now - start).toDouble() / HabitMath.DAY_MS
        val slipDays = slips.map { HabitMath.dayOf(it.at, zone) }.toSet().size
        val clean = max(0.0, totalDays - slipDays)
        return QuitStats(
            start = start, runStart = prev, currentMs = current, bestMs = best, slips = slips.size,
            cleanDays = clean, moneySaved = clean * h.costPerDay, unitsAvoided = clean * h.unitsPerDay,
        )
    }

    /** The next milestone not yet reached in the current run (null after the last one). */
    fun next(currentMs: Long): Milestone? = milestones.firstOrNull { currentMs < it.days * HabitMath.DAY_MS }

    fun reached(currentMs: Long): List<Milestone> = milestones.filter { currentMs >= it.days * HabitMath.DAY_MS }

    /** 0..1 of the way from the last milestone reached to the next one. */
    fun towardNext(currentMs: Long): Double {
        val n = next(currentMs) ?: return 1.0
        val prevDays = milestones.lastOrNull { it.days < n.days && currentMs >= it.days * HabitMath.DAY_MS }?.days ?: 0
        val from = prevDays * HabitMath.DAY_MS
        val to = n.days * HabitMath.DAY_MS
        return ((currentMs - from).toDouble() / (to - from)).coerceIn(0.0, 1.0)
    }
}
