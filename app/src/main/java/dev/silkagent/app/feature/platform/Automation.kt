package dev.silkagent.app.feature.platform

import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * 自动化 / 定时任务的数据模型与下次运行时间计算（纯逻辑，可单测）。
 *
 * 整合点：
 * 1. 持久化由整合者接现有 DataStore/Room，本文件只定模型与算法；
 *    字段均为基本类型，可直接映射到 Room Entity / DataStore JSON。
 * 2. 调度执行见同包 AutomationScheduler.kt（AlarmManager + Receiver），
 *    Manifest 声明与权限写在那个文件头。
 * 3. UI 新建/编辑自动化后：存模型 -> AutomationAlarmScheduler.schedule；
 *    删除/停用 -> cancel。开机后需重新 schedule 全部启用项
 *    （BOOT_COMPLETED receiver 整合点见 AutomationScheduler.kt 文件头）。
 */
enum class AutomationRepeat {
    /** 一次性：到 [AutomationTask.scheduledAtMillis] 执行一次。 */
    ONCE,

    /** 每天 [AutomationTask.hour]:[AutomationTask.minute]。 */
    DAILY,

    /** 每周 [AutomationTask.weekdays]（ISO：1=周一 … 7=周日）的时分。 */
    WEEKLY,

    /** 每隔 [AutomationTask.intervalMinutes] 分钟（锚点为 scheduledAtMillis）。 */
    INTERVAL,
}

data class AutomationTask(
    val id: String,
    val title: String,
    val prompt: String,
    val enabled: Boolean = true,
    val repeat: AutomationRepeat = AutomationRepeat.DAILY,
    val hour: Int = 9,
    val minute: Int = 0,
    /** ISO 星期：1=周一 … 7=周日，仅 WEEKLY 用。 */
    val weekdays: Set<Int> = emptySet(),
    /** 仅 INTERVAL 用，至少 1 分钟。 */
    val intervalMinutes: Long = 60,
    /** ONCE 的执行时刻 / INTERVAL 的锚点时刻（epoch 毫秒）。 */
    val scheduledAtMillis: Long = 0L,
    val createdAtMillis: Long = 0L,
    val lastRunAtMillis: Long? = null,
)

object AutomationSchedule {

    /** 返回校验错误信息列表；空列表表示可调度。 */
    fun validate(task: AutomationTask): List<String> {
        val errors = mutableListOf<String>()
        if (task.id.isBlank()) errors += "id 不能为空"
        if (task.title.isBlank()) errors += "标题不能为空"
        if (task.prompt.isBlank()) errors += "任务内容不能为空"
        when (task.repeat) {
            AutomationRepeat.ONCE -> {
                if (task.scheduledAtMillis <= 0) errors += "一次性任务必须设置执行时刻"
            }
            AutomationRepeat.DAILY -> checkTime(task, errors)
            AutomationRepeat.WEEKLY -> {
                checkTime(task, errors)
                if (task.weekdays.isEmpty()) errors += "每周任务必须至少选一天"
                if (task.weekdays.any { it !in 1..7 }) errors += "weekdays 必须在 1..7"
            }
            AutomationRepeat.INTERVAL -> {
                if (task.intervalMinutes < 1) errors += "间隔至少 1 分钟"
            }
        }
        return errors
    }

    private fun checkTime(task: AutomationTask, errors: MutableList<String>) {
        if (task.hour !in 0..23) errors += "hour 必须在 0..23"
        if (task.minute !in 0..59) errors += "minute 必须在 0..59"
    }

    /**
     * 计算 [afterMillis] 之后（严格大于）的下次运行时刻；停用或一次性
     * 已过期返回 null。时区由调用方传入（通常 ZoneId.systemDefault()），
     * 夏令时跳变由 java.time 处理。
     */
    fun nextRunMillis(
        task: AutomationTask,
        afterMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Long? {
        if (!task.enabled) return null
        if (validate(task).isNotEmpty()) return null
        return when (task.repeat) {
            AutomationRepeat.ONCE ->
                task.scheduledAtMillis.takeIf { it > afterMillis }

            AutomationRepeat.DAILY -> {
                val after = LocalDateTime.ofInstant(Instant.ofEpochMilli(afterMillis), zoneId)
                val time = LocalTime.of(task.hour, task.minute)
                var candidate = LocalDateTime.of(after.toLocalDate(), time)
                if (!candidate.isAfter(after)) candidate = candidate.plusDays(1)
                candidate.atZone(zoneId).toInstant().toEpochMilli()
            }

            AutomationRepeat.WEEKLY -> {
                val after = LocalDateTime.ofInstant(Instant.ofEpochMilli(afterMillis), zoneId)
                val time = LocalTime.of(task.hour, task.minute)
                // 从今天起最多往后找 8 天，保证命中至少一个选中星期。
                (0..7).firstNotNullOfOrNull { offset ->
                    val date = after.toLocalDate().plusDays(offset.toLong())
                    if (date.dayOfWeek.value !in task.weekdays) {
                        null
                    } else {
                        val candidate = LocalDateTime.of(date, time)
                        if (candidate.isAfter(after)) {
                            candidate.atZone(zoneId).toInstant().toEpochMilli()
                        } else {
                            null
                        }
                    }
                }
            }

            AutomationRepeat.INTERVAL -> {
                val intervalMillis = task.intervalMinutes * 60_000L
                val anchor = if (task.scheduledAtMillis > 0) {
                    task.scheduledAtMillis
                } else {
                    task.createdAtMillis
                }
                if (anchor > afterMillis) {
                    anchor
                } else {
                    val elapsed = afterMillis - anchor
                    val steps = elapsed / intervalMillis + 1
                    anchor + steps * intervalMillis
                }
            }
        }
    }
}
