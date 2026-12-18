package dev.silkagent.app.core.kernel

import dev.silkagent.app.core.model.PluginIds
import dev.silkagent.app.core.model.WorkspaceViewTab
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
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
        assertFalse(WorkspaceViewTab.TERMINAL in tabs)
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

    @Test
    fun cancellingTaskReleasesMetricsWithoutCountingFailure() = runBlocking {
        val kernel = SilkMicroKernel()
        val started = CompletableDeferred<Unit>()
        kernel.schedule("cancel-me") {
            started.complete(Unit)
            awaitCancellation()
        }
        started.await()

        kernel.cancelTask("cancel-me")
        withTimeout(2_000) { kernel.metrics.first { it.activeJobs == 0 } }
        assertEquals(0, kernel.metrics.value.failedJobs)
        assertEquals(0, kernel.metrics.value.completedJobs)
    }

    @Test
    fun replacingSameTaskIdKeepsReplacementTracked() = runBlocking {
        val kernel = SilkMicroKernel()
        val oldStarted = CompletableDeferred<Unit>()
        val newStarted = CompletableDeferred<Unit>()
        val oldJob = kernel.schedule("same-id") {
            oldStarted.complete(Unit)
            awaitCancellation()
        }
        oldStarted.await()

        kernel.schedule("same-id") {
            newStarted.complete(Unit)
            awaitCancellation()
        }
        newStarted.await()
        oldJob.join()

        assertEquals(1, kernel.metrics.value.activeJobs)
        kernel.cancelTask("same-id")
        withTimeout(2_000) { kernel.metrics.first { it.activeJobs == 0 } }
        assertEquals(0, kernel.metrics.value.activeJobs)
    }

    @Test
    fun immediateCallerCancellationRetiresQueuedJobs() = runBlocking {
        val kernel = SilkMicroKernel()
        val jobs = List(32) { id ->
            kernel.schedule("cancel-$id") { awaitCancellation() }.also { it.cancel() }
        }
        withTimeout(3_000) { jobs.forEach { it.join() } }
        assertEquals(0, kernel.metrics.value.activeJobs)
        assertEquals(0, kernel.metrics.value.failedJobs)
    }
}
