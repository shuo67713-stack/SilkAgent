package dev.silkagent.app.feature.platform

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

/**
 * 本地通知：任务完成 / 需要审批 / 自动化到点。
 *
 * 整合点：
 * 1. Manifest 增加 `<uses-permission android:name=
 *    "android.permission.POST_NOTIFICATIONS" />`（本文件不改 Manifest）。
 * 2. 权限请求留给整合者：Android 13+ 需运行时申请 POST_NOTIFICATIONS，
 *    建议在用户首次开启自动化或首次长任务时申请；未授予时本类所有
 *    notify 方法返回 false 静默跳过，不崩溃。
 * 3. 调用时机：ChatViewModel 任务结束 -> [notifyTaskCompleted]；
 *    审批卡弹出且 APP 在后台 -> [notifyApprovalNeeded]。
 * 4. 点击通知默认打开 APP 主界面（launch intent）；整合者如需深链到
 *    具体任务，可用 [notify] 的 contentIntent 参数自传。
 */
class SilkNotifications(private val context: Context) {

    init {
        ensureChannels()
    }

    fun ensureChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE)
            as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_TASKS,
                "任务完成",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply { description = "Agent 任务完成或自动化到点时通知" },
        )
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_APPROVALS,
                "需要审批",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply { description = "Agent 等待你批准文件修改或命令执行时通知" },
        )
    }

    /** 是否已具备发通知权限（Android 12 及以下恒为 true）。 */
    fun hasPermission(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun notifyTaskCompleted(
        notificationId: Int,
        title: String,
        body: String,
        contentIntent: PendingIntent? = null,
    ): Boolean = notify(
        notificationId = notificationId,
        channelId = CHANNEL_TASKS,
        title = title,
        body = body,
        priority = NotificationCompat.PRIORITY_DEFAULT,
        contentIntent = contentIntent,
    )

    fun notifyApprovalNeeded(
        notificationId: Int,
        title: String,
        body: String,
        contentIntent: PendingIntent? = null,
    ): Boolean = notify(
        notificationId = notificationId,
        channelId = CHANNEL_APPROVALS,
        title = title,
        body = body,
        priority = NotificationCompat.PRIORITY_HIGH,
        contentIntent = contentIntent,
    )

    fun notify(
        notificationId: Int,
        channelId: String,
        title: String,
        body: String,
        priority: Int = NotificationCompat.PRIORITY_DEFAULT,
        contentIntent: PendingIntent? = null,
    ): Boolean {
        if (!hasPermission()) return false
        val tapIntent = contentIntent ?: defaultLaunchPendingIntent(notificationId)
        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.sym_def_app_icon)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(priority)
            .setAutoCancel(true)
            .apply { if (tapIntent != null) setContentIntent(tapIntent) }
            .build()
        return try {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
            true
        } catch (e: SecurityException) {
            // 权限在检查与发送之间被撤销等情况：静默跳过。
            false
        }
    }

    fun cancel(notificationId: Int) {
        NotificationManagerCompat.from(context).cancel(notificationId)
    }

    private fun defaultLaunchPendingIntent(requestCode: Int): PendingIntent? {
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?: return null
        launch.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        return PendingIntent.getActivity(
            context,
            requestCode,
            launch,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        const val CHANNEL_TASKS = "silkcode_tasks"
        const val CHANNEL_APPROVALS = "silkcode_approvals"
    }
}
