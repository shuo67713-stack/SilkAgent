package dev.silkagent.app.core.privilege

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import androidx.compose.runtime.Immutable
import dev.silkagent.app.core.model.PrivilegeMode
import dev.silkagent.app.core.model.SshHostConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.TimeUnit

@Immutable
data class PrivilegeStatus(
    val rootAvailable: Boolean = false,
    val rootDetail: String = "未检测到 Root",
    val shizukuInstalled: Boolean = false,
    val shizukuBinderAlive: Boolean = false,
    val shizukuGranted: Boolean = false,
    val shizukuDetail: String = "未安装 Shizuku",
    val activeChannelLabel: String = "普通终端",
)

@Immutable
data class CommandExecResult(
    val exitCode: Int,
    val output: String,
    val durationMs: Long,
    val usedChannel: String,
)

@Immutable
data class DeviceSnapshot(
    val modelName: String,
    val androidVersion: String,
    val abi: String,
    val batteryPercent: Int,
    val ramUsedMb: Long,
    val ramTotalMb: Long,
    val storageFreeGb: Float,
    val openLocalPorts: List<Int>,
)

/**
 * Native Android privilege & execution bridge supporting:
 * - Root (Magisk / KernelSU / APatch via `su`)
 * - Shizuku (ADB-level binder permission via `rikka.shizuku.Shizuku`)
 * - Standard sandbox shell fallback
 * - SSH command invocation & local AI engine port probing
 */
class PrivilegeBridge(private val context: Context) {

    companion object {
        const val SHIZUKU_PERMISSION_REQUEST_CODE = 10420
        private val SU_PATHS = listOf(
            "/system/bin/su",
            "/system/xbin/su",
            "/sbin/su",
            "/su/bin/su",
            "/data/adb/ksu/bin/su",
            "/data/adb/ap/bin/su",
            "/data/adb/magisk/su",
        )
        private val AI_PORTS = listOf(11434, 8787, 8080, 1234, 3000, 3001)
    }

    suspend fun probeStatus(preferred: PrivilegeMode): PrivilegeStatus = withContext(Dispatchers.IO) {
        val suBinary = SU_PATHS.firstOrNull { File(it).exists() }
        val rootCheck = runCatching {
            val proc = ProcessBuilder(suBinary ?: "su", "-c", "id").redirectErrorStream(true).start()
            val finished = proc.waitFor(2500L, TimeUnit.MILLISECONDS)
            val text = if (finished) proc.inputStream.bufferedReader().readText().trim() else ""
            if (!finished) proc.destroyForcibly()
            finished && proc.exitValue() == 0 && text.contains("uid=0")
        }.getOrDefault(false)

        val rootDetail = when {
            rootCheck -> "已授权超级用户 (uid=0)"
            suBinary != null -> "检测到 su，尚未对本应用授权"
            else -> "未检测到 Root 环境"
        }

        val shizukuInstalled = runCatching {
            context.packageManager.getPackageInfo("moe.shizuku.privileged.api", 0)
            true
        }.getOrDefault(false)

        val shizukuBinder = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        val shizukuGranted = if (shizukuBinder) {
            runCatching {
                !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
            }.getOrDefault(false)
        } else {
            false
        }

        val shizukuDetail = when {
            shizukuBinder && shizukuGranted -> "Shizuku 已连接并授权 (v${runCatching { Shizuku.getVersion() }.getOrDefault(13)})"
            shizukuBinder -> "Shizuku 服务运行中，点击下方授权"
            shizukuInstalled -> "已安装 Shizuku，但后台服务未启动"
            else -> "未安装 Shizuku"
        }

        val activeChannel = when (preferred) {
            PrivilegeMode.ROOT -> if (rootCheck) "Root (su)" else "Root 未就绪（回退普通）"
            PrivilegeMode.SHIZUKU -> if (shizukuGranted) "Shizuku" else "Shizuku 未授权（回退普通）"
            PrivilegeMode.NORMAL -> "普通终端"
            PrivilegeMode.AUTO -> when {
                rootCheck -> "Root (su)"
                shizukuGranted -> "Shizuku"
                else -> "普通终端"
            }
        }

        PrivilegeStatus(
            rootAvailable = rootCheck,
            rootDetail = rootDetail,
            shizukuInstalled = shizukuInstalled,
            shizukuBinderAlive = shizukuBinder,
            shizukuGranted = shizukuGranted,
            shizukuDetail = shizukuDetail,
            activeChannelLabel = activeChannel,
        )
    }

    fun requestShizukuPermission(): Boolean {
        return runCatching {
            if (Shizuku.pingBinder() && !Shizuku.isPreV11()) {
                if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                    Shizuku.requestPermission(SHIZUKU_PERMISSION_REQUEST_CODE)
                }
                true
            } else {
                false
            }
        }.getOrDefault(false)
    }

    suspend fun executeCommand(
        command: String,
        preferredMode: PrivilegeMode,
        timeoutMs: Long = 15_000L,
    ): CommandExecResult = withContext(Dispatchers.IO) {
        val clean = command.trim()
        if (clean.isEmpty()) {
            return@withContext CommandExecResult(0, "", 0L, "空指令")
        }
        val status = probeStatus(preferredMode)
        val useRoot = (preferredMode == PrivilegeMode.ROOT || preferredMode == PrivilegeMode.AUTO) && status.rootAvailable
        val useShizuku = !useRoot && (preferredMode == PrivilegeMode.SHIZUKU || preferredMode == PrivilegeMode.AUTO) && status.shizukuGranted

        val start = System.currentTimeMillis()
        when {
            useRoot -> runStandardProcess(listOf("su", "-c", clean), "Root (su)", start, timeoutMs)
            useShizuku -> runShizukuProcess(clean, start, timeoutMs)
            else -> runStandardProcess(listOf("sh", "-c", clean), "普通终端", start, timeoutMs)
        }
    }

    suspend fun executeSshCommand(
        host: SshHostConfig,
        remoteCommand: String,
        preferredMode: PrivilegeMode,
    ): CommandExecResult {
        val target = if (host.user.isNotBlank()) "${host.user}@${host.host}" else host.host
        val cdPrefix = if (host.workspacePath.isNotBlank()) "cd ${host.workspacePath} && " else ""
        val escaped = (cdPrefix + remoteCommand).replace("'", "'\"'\"'")
        val extra = host.extraArgs.trim()
        val sshCmd = buildString {
            append("PATH=\$PATH:/data/data/com.termux/files/usr/bin:/system/bin:/system/xbin; ")
            append("if command -v ssh >/dev/null 2>&1; then ")
            append("ssh -o BatchMode=yes -o StrictHostKeyChecking=accept-new -o ConnectTimeout=8 ")
            append("-p ${host.port} ")
            if (extra.isNotEmpty()) append("$extra ")
            append("$target '$escaped'; ")
            append("else echo '未在本机 PATH 或 Termux 中找到 ssh 可执行文件，请先安装 OpenSSH 或在 Root 环境中配置 ssh'; exit 127; fi")
        }
        return executeCommand(sshCmd, preferredMode, timeoutMs = 20_000L)
    }

    suspend fun collectDeviceSnapshot(): DeviceSnapshot = withContext(Dispatchers.IO) {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)
        val totalMb = memInfo.totalMem / (1024L * 1024L)
        val availMb = memInfo.availMem / (1024L * 1024L)

        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val battery = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1

        val stat = runCatching { StatFs(Environment.getDataDirectory().path) }.getOrNull()
        val freeGb = if (stat != null) {
            (stat.availableBlocksLong * stat.blockSizeLong) / (1024f * 1024f * 1024f)
        } else 0f

        val openPorts = AI_PORTS.filter { port ->
            runCatching {
                Socket().use { sock ->
                    sock.connect(InetSocketAddress("127.0.0.1", port), 160)
                    true
                }
            }.getOrDefault(false)
        }

        DeviceSnapshot(
            modelName = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
            androidVersion = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            abi = Build.SUPPORTED_ABIS.firstOrNull() ?: "arm64-v8a",
            batteryPercent = battery,
            ramUsedMb = (totalMb - availMb).coerceAtLeast(0L),
            ramTotalMb = totalMb,
            storageFreeGb = freeGb,
            openLocalPorts = openPorts,
        )
    }

    private fun runStandardProcess(
        args: List<String>,
        channel: String,
        startMs: Long,
        timeoutMs: Long,
    ): CommandExecResult {
        return try {
            val proc = ProcessBuilder(args).redirectErrorStream(true).start()
            val finished = proc.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
            val text = proc.inputStream.bufferedReader().readText().take(24_000)
            val code = if (finished) proc.exitValue() else {
                proc.destroyForcibly()
                124
            }
            val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
            CommandExecResult(
                exitCode = code,
                output = if (finished) text.ifBlank { "(执行完成，无输出)" } else "$text\n[执行超时，已终止]",
                durationMs = elapsed,
                usedChannel = channel,
            )
        } catch (t: Throwable) {
            CommandExecResult(
                exitCode = -1,
                output = "执行失败：${t.message ?: t.javaClass.simpleName}",
                durationMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L),
                usedChannel = channel,
            )
        }
    }

    private fun runShizukuProcess(
        command: String,
        startMs: Long,
        timeoutMs: Long,
    ): CommandExecResult {
        return try {
            val method = Shizuku::class.java.getDeclaredMethod(
                "newProcess",
                Array<String>::class.java,
                Array<String>::class.java,
                String::class.java,
            )
            method.isAccessible = true
            val proc = method.invoke(null, arrayOf("sh", "-c", command), null, null) as Process
            val finished = proc.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
            val stdout = proc.inputStream.bufferedReader().readText()
            val stderr = proc.errorStream.bufferedReader().readText()
            val combined = buildString {
                append(stdout)
                if (stderr.isNotBlank()) {
                    if (isNotEmpty()) append("\n")
                    append(stderr)
                }
            }.take(24_000)
            val code = if (finished) proc.exitValue() else {
                proc.destroyForcibly()
                124
            }
            CommandExecResult(
                exitCode = code,
                output = if (finished) combined.ifBlank { "(Shizuku 执行完成，无输出)" } else "$combined\n[执行超时]",
                durationMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L),
                usedChannel = "Shizuku",
            )
        } catch (t: Throwable) {
            val fallback = runStandardProcess(listOf("sh", "-c", command), "普通终端 (Shizuku 回退)", startMs, timeoutMs)
            fallback.copy(
                output = "[Shizuku 通道提示: ${t.cause?.message ?: t.message}]\n${fallback.output}"
            )
        }
    }
}
