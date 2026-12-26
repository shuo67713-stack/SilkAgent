package dev.silkagent.app.feature.platform

import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutomationScheduleTest {

    private val zone: ZoneId = ZoneId.of("America/Los_Angeles")

    private fun millis(dateTime: LocalDateTime): Long =
        dateTime.atZone(zone).toInstant().toEpochMilli()

    private fun task(repeat: AutomationRepeat) = AutomationTask(
        id = "t1",
        title = "晨间简报",
        prompt = "总结今天的待办",
        repeat = repeat,
        hour = 9,
        minute = 0,
    )

    @Test
    fun dailyNextRunTodayOrTomorrow() {
        val daily = task(AutomationRepeat.DAILY)
        // 2026-12-25 08:00 -> 当天 09:00
        assertEquals(
            millis(LocalDateTime.of(2026, 12, 25, 9, 0)),
            AutomationSchedule.nextRunMillis(
                daily,
                millis(LocalDateTime.of(2026, 12, 25, 8, 0)),
                zone,
            ),
        )
        // 2026-12-25 09:00 整（严格大于）-> 次日 09:00
        assertEquals(
            millis(LocalDateTime.of(2026, 12, 26, 9, 0)),
            AutomationSchedule.nextRunMillis(
                daily,
                millis(LocalDateTime.of(2026, 12, 25, 9, 0)),
                zone,
            ),
        )
    }

    @Test
    fun weeklyPicksNextSelectedWeekday() {
        // 2026-12-25 是周五；选周一(1)、周五(5)，09:00。
        val weekly = task(AutomationRepeat.WEEKLY).copy(weekdays = setOf(1, 5))
        // 周五 10:00 已过 -> 下周一 2026-12-28 09:00
        assertEquals(
            millis(LocalDateTime.of(2026, 12, 28, 9, 0)),
            AutomationSchedule.nextRunMillis(
                weekly,
                millis(LocalDateTime.of(2026, 12, 25, 10, 0)),
                zone,
            ),
        )
        // 周五 08:00 -> 当天周五 09:00
        assertEquals(
            millis(LocalDateTime.of(2026, 12, 25, 9, 0)),
            AutomationSchedule.nextRunMillis(
                weekly,
                millis(LocalDateTime.of(2026, 12, 25, 8, 0)),
                zone,
            ),
        )
    }

    @Test
    fun intervalAnchoredSteps() {
        val anchor = millis(LocalDateTime.of(2026, 12, 25, 8, 0))
        val interval = task(AutomationRepeat.INTERVAL).copy(
            intervalMinutes = 90,
            scheduledAtMillis = anchor,
        )
        // 锚点后 100 分钟 -> 锚点 + 180 分钟
        assertEquals(
            anchor + 180 * 60_000L,
            AutomationSchedule.nextRunMillis(interval, anchor + 100 * 60_000L, zone),
        )
        // 锚点之前 -> 锚点本身
        assertEquals(
            anchor,
            AutomationSchedule.nextRunMillis(interval, anchor - 1, zone),
        )
    }

    @Test
    fun onceExpiredAndDisabledReturnNull() {
        val at = millis(LocalDateTime.of(2026, 12, 25, 9, 0))
        val once = task(AutomationRepeat.ONCE).copy(scheduledAtMillis = at)
        assertEquals(at, AutomationSchedule.nextRunMillis(once, at - 1, zone))
        assertNull(AutomationSchedule.nextRunMillis(once, at, zone))
        assertNull(
            AutomationSchedule.nextRunMillis(once.copy(enabled = false), at - 1, zone),
        )
    }

    @Test
    fun validateCatchesBadInput() {
        val bad = AutomationTask(
            id = "",
            title = "",
            prompt = "",
            repeat = AutomationRepeat.WEEKLY,
            hour = 25,
            minute = 70,
            weekdays = emptySet(),
        )
        val errors = AutomationSchedule.validate(bad)
        assertTrue(errors.size >= 5)
        assertNull(AutomationSchedule.nextRunMillis(bad, 0L, zone))
    }
}
