package dev.silkagent.app.core.kernel

import dev.silkagent.app.core.model.PluginIds
import dev.silkagent.app.core.model.WorkspaceViewTab
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SilkKernelTest {

    @Test
    fun defaultKernelLeavesContextInsightAndSshOptIn() {
        val tabs = SilkPluginCatalog.visibleTabs(PluginIds.defaultEnabled)
        assertTrue(WorkspaceViewTab.CHAT in tabs)
        assertTrue(WorkspaceViewTab.TRAJECTORY in tabs)
        assertTrue(WorkspaceViewTab.TASKS in tabs)
        assertFalse(WorkspaceViewTab.CONTEXT in tabs)
        assertFalse(WorkspaceViewTab.SSH in tabs)
        // SilkCode v0.1：文件/Diff/终端为内置页签，不再走插件门控
        assertTrue(WorkspaceViewTab.FILES in tabs)
        assertTrue(WorkspaceViewTab.DIFF in tabs)
        assertTrue(WorkspaceViewTab.TERMINAL in tabs)
    }

    @Test
    fun enablingPluginsDynamicallyMountsWorkspaceTabs() {
        val enabled = PluginIds.defaultEnabled +
            PluginIds.CONTEXT_INSIGHT +
            PluginIds.SSH_WORKSPACE +
            PluginIds.PRIVILEGE_SHELL +
            PluginIds.MEMORY_VAULT
        val tabs = SilkPluginCatalog.visibleTabs(enabled)
        assertTrue(WorkspaceViewTab.CONTEXT in tabs)
        assertTrue(WorkspaceViewTab.SSH in tabs)
        assertTrue(WorkspaceViewTab.TERMINAL in tabs)
        assertTrue(WorkspaceViewTab.MEMORY in tabs)
    }
}
