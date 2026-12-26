package dev.silkagent.app.feature.platform

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build

/**
 * 自动化调度执行：AlarmManager + BroadcastReceiver，不引 WorkManager。
 *
 * 整合者必须在 AndroidManifest.xml 增加（本文件不改 Manifest）：
 *
 * ```xml
 * <uses-permission android:name="android.permission.SCHEDULE_EXACT_ALARM" />
 * <uses-permission android:name="android.permission.RECEIVE_BOOT_COMPLETED" />
 * <uses-permission android:name="android.permission.POST_NOTIFICATIONS" />
 *
 * <application ...>
 *     <receiver
 *         android:name=".feature.platform.AutomationReceiver"
 *         android:exported="false" />
 *     <!-- 开机重排：整合者自写 BootReceiver，读持久化的启用自动化后
 *          逐个 AutomationAlarmScheduler(context).schedule(task) -->
 *     <receiver
 *         android:name=".feature.platform.AutomationBootReceiver"
 *         android:exported="true">
 *         <intent-filter>
 *             <action android:name="android.intent.action.BOOT_COMPLETED" />
 *         </intent-filter>
 *     </receiver>
 * </application>
 * ```
 *
 * 注意：SCHEDULE_EXACT_ALARM 在 Android 13+ 默认不授予，需引导用户到
 * 系统设置开启；未授予时本类自动降级为非精确闹钟（可能延迟数分钟），
 * 不崩溃。POST_NOTIFICATIONS 供触发时兜底通知用（见 SilkNotifications）。
 *
 * 触发后的真正执行：整合者在应用启动时设置
 * `AutomationReceiver.handler = { context, task -> 建会话跑 prompt }`；
 * 未设置 handler 时只发一条本地通知兜底，不静默丢任务。
 * 重复任务触发后由 Receiver 自动排下一次。
 */
class AutomationAlarmScheduler(private val context: Context) {

    /**
     * 按 [AutomationSchedule.nextRunMillis] 排下一次闹钟。
     * 返回排定的时刻；任务停用/已过期/校验不过返回 null（同时取消旧闹钟）。
     */
    fun schedule(task: AutomationTask, nowMillis: Long = System.currentTimeMillis()): Long? {
        val next = AutomationSchedule.nextRunMillis(task, nowMillis)
        if (next == null) {
            cancel(task.id)
            return null
        }
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pendingIntent = pendingIntent(task)
        val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            alarmManager.canScheduleExactAlarms()
        if (canExact) {
            alarmManager.setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                next,
                pendingIntent,
            )
        } else {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                next,
                pendingIntent,
            )
        }
        return next
    }

    fun cancel(taskId: String) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, AutomationReceiver::class.java)
            .setAction(ACTION_AUTOMATION_FIRE)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode(taskId),
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        )
        if (pendingIntent != null) {
            alarmManager.cancel(pendingIntent)
            pendingIntent.cancel()
        }
    }

    private fun pendingIntent(task: AutomationTask): PendingIntent {
        val intent = Intent(context, AutomationReceiver::class.java)
            .setAction(ACTION_AUTOMATION_FIRE)
            .putExtra(EXTRA_ID, task.id)
            .putExtra(EXTRA_TITLE, task.title)
            .putExtra(EXTRA_PROMPT, task.prompt)
            .putExtra(EXTRA_REPEAT, task.repeat.name)
            .putExtra(EXTRA_HOUR, task.hour)
            .putExtra(EXTRA_MINUTE, task.minute)
            .putExtra(EXTRA_WEEKDAYS, task.weekdays.toIntArray())
            .putExtra(EXTRA_INTERVAL_MINUTES, task.intervalMinutes)
            .putExtra(EXTRA_SCHEDULED_AT, task.scheduledAtMillis)
            .putExtra(EXTRA_CREATED_AT, task.createdAtMillis)
        return PendingIntent.getBroadcast(
            context,
            requestCode(task.id),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        const val ACTION_AUTOMATION_FIRE = "dev.silkagent.app.action.AUTOMATION_FIRE"
        const val EXTRA_ID = "automation_id"
        const val EXTRA_TITLE = "automation_title"
        const val EXTRA_PROMPT = "automation_prompt"
        const val EXTRA_REPEAT = "automation_repeat"
        const val EXTRA_HOUR = "automation_hour"
        const val EXTRA_MINUTE = "automation_minute"
        const val EXTRA_WEEKDAYS = "automation_weekdays"
        const val EXTRA_INTERVAL_MINUTES = "automation_interval_minutes"
        const val EXTRA_SCHEDULED_AT = "automation_scheduled_at"
        const val EXTRA_CREATED_AT = "automation_created_at"

        fun requestCode(taskId: String): Int = taskId.hashCode()

        /** 从触发 Intent 还原任务模型；字段缺失返回 null。 */
        fun taskFromIntent(intent: Intent): AutomationTask? {
            val id = intent.getStringExtra(EXTRA_ID) ?: return null
            val repeat = try {
                AutomationRepeat.valueOf(
                    intent.getStringExtra(EXTRA_REPEAT) ?: AutomationRepeat.DAILY.name,
                )
            } catch (e: IllegalArgumentException) {
                AutomationRepeat.DAILY
            }
            return AutomationTask(
                id = id,
                title = intent.getStringExtra(EXTRA_TITLE) ?: "",
                prompt = intent.getStringExtra(EXTRA_PROMPT) ?: "",
                enabled = true,
                repeat = repeat,
                hour = intent.getIntExtra(EXTRA_HOUR, 9),
                minute = intent.getIntExtra(EXTRA_MINUTE, 0),
                weekdays = intent.getIntArrayExtra(EXTRA_WEEKDAYS)?.toSet() ?: emptySet(),
                intervalMinutes = intent.getLongExtra(EXTRA_INTERVAL_MINUTES, 60),
                scheduledAtMillis = intent.getLongExtra(EXTRA_SCHEDULED_AT, 0),
                createdAtMillis = intent.getLongExtra(EXTRA_CREATED_AT, 0),
                lastRunAtMillis = System.currentTimeMillis(),
            )
        }
    }
}

/**
 * 闹钟触发接收器。Manifest 声明见文件头。
 * 整合者在 Application.onCreate 设置 [handler] 接真正的任务执行；
 * 未设置时发兜底通知。重复任务在此自动排下一次。
 */
class AutomationReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != AutomationAlarmScheduler.ACTION_AUTOMATION_FIRE) return
        val task = AutomationAlarmScheduler.taskFromIntent(intent) ?: return
        // 先排下一次（重复任务），再执行本次，避免执行耗时丢调度。
        if (task.repeat != AutomationRepeat.ONCE) {
            AutomationAlarmScheduler(context).schedule(task)
        }
        val currentHandler = handler
        if (currentHandler != null) {
            currentHandler(context, task)
        } else {
            SilkNotifications(context).notifyTaskCompleted(
                notificationId = task.id.hashCode(),
                title = "自动化任务到点：${task.title}",
                body = task.prompt,
            )
        }
    }

    companion object {
        /** 整合者注入的真正执行入口；进程重启后需在 Application 里重新设置。 */
        @Volatile
        var handler: ((Context, AutomationTask) -> Unit)? = null
    }
}

/**
 * 开机重排接收器骨架：整合者设置 [rescheduleAll] 为
 * 「读持久化启用自动化并逐个 schedule」，Manifest 声明见文件头。
 */
class AutomationBootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        rescheduleAll?.invoke(context)
    }

    companion object {
        @Volatile
        var rescheduleAll: ((Context) -> Unit)? = null
    }
}
