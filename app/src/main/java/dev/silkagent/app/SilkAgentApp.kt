package dev.silkagent.app

import android.app.Application
import dev.silkagent.app.core.database.ChatRepository
import dev.silkagent.app.core.database.SilkDatabase
import dev.silkagent.app.core.kernel.KernelToolBus
import dev.silkagent.app.core.kernel.SilkMicroKernel
import dev.silkagent.app.core.market.SilkPluginEngine
import dev.silkagent.app.core.privilege.PrivilegeBridge
import dev.silkagent.app.core.settings.SettingsStore
import dev.silkagent.app.core.transport.AgentTransport
import dev.silkagent.app.core.transport.TransportRegistry

class SilkAgentApp : Application() {
    val kernel: SilkMicroKernel by lazy { SilkMicroKernel() }
    val database: SilkDatabase by lazy { SilkDatabase.getInstance(this) }
    val repository: ChatRepository by lazy { ChatRepository(database) }
    val settingsStore: SettingsStore by lazy { SettingsStore(this) }
    val transport: AgentTransport by lazy { TransportRegistry() }
    val privilegeBridge: PrivilegeBridge by lazy { PrivilegeBridge(this) }
    val toolBus: KernelToolBus by lazy { KernelToolBus(privilegeBridge) }
    val pluginEngine: SilkPluginEngine by lazy { SilkPluginEngine(this, privilegeBridge) }
}
