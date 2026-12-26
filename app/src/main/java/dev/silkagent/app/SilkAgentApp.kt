package dev.silkagent.app

import android.app.Application
import android.content.Context
import dev.silkagent.app.core.database.ChatRepository
import dev.silkagent.app.core.database.SilkDatabase
import dev.silkagent.app.core.kernel.KernelToolBus
import dev.silkagent.app.core.kernel.SilkMicroKernel
import dev.silkagent.app.core.market.SilkPluginEngine
import dev.silkagent.app.core.privilege.PrivilegeBridge
import dev.silkagent.app.core.settings.SettingsStore
import dev.silkagent.app.core.transport.AgentTransport
import dev.silkagent.app.core.transport.TransportRegistry
import dev.silkagent.app.feature.agentx.IntegrationConfig
import dev.silkagent.app.feature.platform.AutomationAlarmScheduler
import dev.silkagent.app.feature.platform.AutomationBootReceiver
import dev.silkagent.app.feature.platform.AutomationReceiver
import dev.silkagent.app.feature.platform.SilkNotifications
import java.io.File

class SilkAgentApp : Application() {
    val kernel: SilkMicroKernel by lazy { SilkMicroKernel() }
    val database: SilkDatabase by lazy { SilkDatabase.getInstance(this) }
    val repository: ChatRepository by lazy { ChatRepository(database) }
    val settingsStore: SettingsStore by lazy { SettingsStore(this) }
    val transport: AgentTransport by lazy { TransportRegistry() }
    val privilegeBridge: PrivilegeBridge by lazy { PrivilegeBridge(this) }
    val toolBus: KernelToolBus by lazy {
        KernelToolBus(privilegeBridge, workspaceDir = File(filesDir, "workspace"))
    }
    val pluginEngine: SilkPluginEngine by lazy { SilkPluginEngine(this, privilegeBridge) }
    val notifications: SilkNotifications by lazy { SilkNotifications(this) }

    override fun onCreate() {
        super.onCreate()
        // 自动化到点：发通知带指令（进程内无会话上下文时不静默丢任务）
        AutomationReceiver.handler = { context, task ->
            SilkNotifications(context).notifyTaskCompleted(
                notificationId = task.id.hashCode(),
                title = "自动化任务到点：${task.title}",
                body = task.prompt,
            )
        }
        // 开机重排：读 SharedPreferences 镜像的启用自动化逐个排定
        AutomationBootReceiver.rescheduleAll = { context ->
            val raw = context.getSharedPreferences("silk_automations", Context.MODE_PRIVATE)
                .getString("tasks_json", "") ?: ""
            val scheduler = AutomationAlarmScheduler(context)
            for (task in IntegrationConfig.parseAutomations(raw)) {
                if (task.enabled) scheduler.schedule(task)
            }
        }
    }
}
