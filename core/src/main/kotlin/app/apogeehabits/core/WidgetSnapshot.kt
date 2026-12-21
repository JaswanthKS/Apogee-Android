package app.apogeehabits.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId

/** Today's list, small and flat, for the home-screen widgets. */
data class WidgetItem(
    val id: String,
    val name: String,
    val icon: String,
    val color: Long,
    val kind: HabitKind,
    val done: Boolean,
    val progress: Double,
    val value: Double,
    val target: Double,
    val unit: String,
    val step: Double,
    /** Quit habits: whole days clean; amount habits filled by Health Connect: true. */
    val quitDays: Int = 0,
    val auto: Boolean = false,
    val subtitle: String = "",
    /** Steps, sleep...: counted by the phone or watch, so there is no "+". */
    val measured: Boolean = false,
)

data class WidgetSnapshot(val date: LocalDate, val items: List<WidgetItem>, val done: Int, val total: Int, val tasksLeft: Int = 0) {
    companion object {
        fun build(data: AppData, today: LocalDate, weekStart: DayOfWeek, zone: ZoneId, now: Long): WidgetSnapshot {
            val items = HabitMath.dayItems(data, today, today, weekStart, zone).map { it.toWidget(data, now, zone) }
            val sum = HabitMath.daySummary(data, today, today, weekStart, zone)
            return WidgetSnapshot(today, items, sum.done, sum.total, TaskMath.forDay(data.tasks, today, today).size)
        }

        private fun DayItem.toWidget(data: AppData, now: Long, zone: ZoneId): WidgetItem {
            val h = habit
            val quitDays = if (h.isQuit) (QuitMath.stats(h, data.slips, now, zone).currentMs / HabitMath.DAY_MS).toInt() else 0
            val sub = when {
                h.isQuit -> StreakUnit.DAYS.of(quitDays) + " clean"
                h.schedule.isPeriodic -> "$periodDone/$periodQuota this ${if (h.schedule.repeat == Repeat.PER_MONTH) "month" else "week"}"
                h.kind == HabitKind.AMOUNT -> "${Format.number(entry?.value ?: 0.0)} / ${Format.withUnit(h.target, h.unit)}"
                h.kind == HabitKind.CHECKLIST -> "${h.checklist.count { it.id in (entry?.checked ?: emptySet()) }} of ${h.checklist.size} steps"
                else -> ""
            }
            return WidgetItem(
                h.id, h.name, h.icon, h.color, h.kind, done, progress, entry?.value ?: 0.0, h.target, h.unit, h.step,
                quitDays, h.isAuto, sub, h.isMeasured,
            )
        }
    }
}
