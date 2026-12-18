package dev.silkagent.app.core.privilege

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class PrivilegeBridgeTest {

    @Test
    fun cancellationDestroysSimulatedProcessAndClosesItsStreams() = runBlocking {
        val process = BlockingProcess()
        val task = launch(Dispatchers.Default) {
            executeCancellableProcess(
                processFactory = { process },
                channel = "simulated",
                timeoutMs = 10_000,
                timeoutMessage = "timeout",
            )
        }
        assertTrue(withContext(Dispatchers.IO) { process.waitStarted.await(2, TimeUnit.SECONDS) })
        task.cancelAndJoin()
        assertTrue(process.destroyed.get())
        assertTrue(process.inputClosed.get())
        assertTrue(process.errorClosed.get())
    }

    @Test
    fun outputCaptureIsBoundedButTheStreamIsDrained() = runBlocking {
        val process = CompletedProcess(ByteArray(48_000) { 'x'.code.toByte() })
        val result = executeCancellableProcess(
            processFactory = { process },
            channel = "simulated",
            timeoutMs = 2_000,
            timeoutMessage = "timeout",
        )
        assertEquals(0, result.exitCode)
        assertEquals(24_000, result.output.length)
        assertTrue(process.inputClosed.get())
    }

    private class BlockingProcess : Process() {
        val waitStarted = CountDownLatch(1)
        val destroyed = AtomicBoolean(false)
        val inputClosed = AtomicBoolean(false)
        val errorClosed = AtomicBoolean(false)

        override fun getOutputStream(): OutputStream = ByteArrayOutputStream()
        override fun getInputStream(): InputStream = object : ByteArrayInputStream(ByteArray(0)) {
            override fun close() {
                inputClosed.set(true)
                super.close()
            }
        }
        override fun getErrorStream(): InputStream = object : ByteArrayInputStream(ByteArray(0)) {
            override fun close() {
                errorClosed.set(true)
                super.close()
            }
        }
        override fun waitFor(): Int {
            waitStarted.countDown()
            while (!destroyed.get()) Thread.sleep(10)
            return 143
        }
        override fun waitFor(timeout: Long, unit: TimeUnit): Boolean {
            waitStarted.countDown()
            CountDownLatch(1).await(timeout, unit)
            return false
        }
        override fun exitValue(): Int = if (destroyed.get()) 143 else throw IllegalThreadStateException()
        override fun destroy() {
            destroyed.set(true)
        }
        override fun destroyForcibly(): Process {
            destroyed.set(true)
            return this
        }
        override fun isAlive(): Boolean = !destroyed.get()
    }

    private class CompletedProcess(private val bytes: ByteArray) : Process() {
        val inputClosed = AtomicBoolean(false)
        override fun getOutputStream(): OutputStream = ByteArrayOutputStream()
        override fun getInputStream(): InputStream = object : ByteArrayInputStream(bytes) {
            override fun close() {
                inputClosed.set(true)
                super.close()
            }
        }
        override fun getErrorStream(): InputStream = ByteArrayInputStream(ByteArray(0))
        override fun waitFor(): Int = 0
        override fun waitFor(timeout: Long, unit: TimeUnit): Boolean = true
        override fun exitValue(): Int = 0
        override fun destroy() = Unit
        override fun destroyForcibly(): Process = this
        override fun isAlive(): Boolean = false
    }
}
