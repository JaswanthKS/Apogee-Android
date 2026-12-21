package app.apogeehabits.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId

/**
 * Today's list, small and flat, for the home-screen widgets. [WearCodec] turns it into text, ready
 * for a watch app later (the watch app was taken out for now).
 */
data class WearItem(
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

data class WearSnapshot(val date: LocalDate, val items: List<WearItem>, val done: Int, val total: Int, val tasksLeft: Int = 0) {
    companion object {
        fun build(data: AppData, today: LocalDate, weekStart: DayOfWeek, zone: ZoneId, now: Long): WearSnapshot {
            val items = HabitMath.dayItems(data, today, today, weekStart, zone).map { it.toWear(data, now, zone) }
            val sum = HabitMath.daySummary(data, today, today, weekStart, zone)
            return WearSnapshot(today, items, sum.done, sum.total, TaskMath.forDay(data.tasks, today, today).size)
        }

        private fun DayItem.toWear(data: AppData, now: Long, zone: ZoneId): WearItem {
            val h = habit
            val quitDays = if (h.isQuit) (QuitMath.stats(h, data.slips, now, zone).currentMs / HabitMath.DAY_MS).toInt() else 0
            val sub = when {
                h.isQuit -> StreakUnit.DAYS.of(quitDays) + " clean"
                h.schedule.isPeriodic -> "$periodDone/$periodQuota this ${if (h.schedule.repeat == Repeat.PER_MONTH) "month" else "week"}"
                h.kind == HabitKind.AMOUNT -> "${Format.number(entry?.value ?: 0.0)} / ${Format.withUnit(h.target, h.unit)}"
                h.kind == HabitKind.CHECKLIST -> "${h.checklist.count { it.id in (entry?.checked ?: emptySet()) }} of ${h.checklist.size} steps"
                else -> ""
            }
            return WearItem(
                h.id, h.name, h.icon, h.color, h.kind, done, progress, entry?.value ?: 0.0, h.target, h.unit, h.step,
                quitDays, h.isAuto, sub, h.isMeasured,
            )
        }
    }
}

object WearCodec {
    fun encode(s: WearSnapshot): String = Json.write(
        linkedMapOf(
            "date" to s.date.toString(), "done" to s.done, "total" to s.total, "tasksLeft" to s.tasksLeft,
            "items" to s.items.map {
                linkedMapOf(
                    "id" to it.id, "name" to it.name, "icon" to it.icon, "color" to it.color, "kind" to it.kind.name,
                    "done" to it.done, "progress" to it.progress, "value" to it.value, "target" to it.target,
                    "unit" to it.unit, "step" to it.step, "quitDays" to it.quitDays, "auto" to it.auto, "sub" to it.subtitle, "measured" to it.measured,
                )
            },
        ),
    )

    fun decode(text: String): WearSnapshot? = runCatching {
        val m = Json.obj(text)
        WearSnapshot(
            LocalDate.parse(m.str("date")),
            m.maps("items").map {
                WearItem(
                    it.str("id"), it.str("name"), it.str("icon"), it.lng("color"),
                    HabitKind.values().firstOrNull { k -> k.name == it.str("kind") } ?: HabitKind.CHECK,
                    it.bool("done"), it.dbl("progress"), it.dbl("value"), it.dbl("target"), it.str("unit"),
                    it.dbl("step", 1.0), it.int("quitDays"), it.bool("auto"), it.str("sub"), it.bool("measured"),
                )
            },
            m.int("done"), m.int("total"), m.int("tasksLeft"),
        )
    }.getOrNull()
}
