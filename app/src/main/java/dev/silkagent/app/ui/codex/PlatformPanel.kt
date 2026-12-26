package dev.silkagent.app.ui.codex

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.silkagent.app.core.model.AppSettings
import dev.silkagent.app.feature.agentx.IntegrationConfig
import dev.silkagent.app.feature.agentx.McpHttpClient
import dev.silkagent.app.feature.agentx.McpServerConfig
import dev.silkagent.app.feature.agentx.WebSearchMode
import dev.silkagent.app.feature.platform.AutomationAlarmScheduler
import dev.silkagent.app.feature.platform.AutomationRepeat
import dev.silkagent.app.feature.platform.AutomationTask
import dev.silkagent.app.feature.platform.ParallelWorkspaceStore
import dev.silkagent.app.feature.platform.RemoteBridgeState
import dev.silkagent.app.feature.platform.RemoteBridgeWsClient
import dev.silkagent.app.feature.platform.WorkspaceCheckpointStore
import dev.silkagent.app.ui.theme.LocalSilkPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * 平台页签（v1.0 整合）：检查点 / 并行工作区 / 自动化 / 远程 Bridge /
 * MCP 服务器 / 联网搜索配置。入口从简，但每个按钮都是真调用。
 */
@Composable
fun PlatformPanel(
    settings: AppSettings,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onToast: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSilkPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val filesDir = context.filesDir
    val checkpointStore = remember(filesDir) { WorkspaceCheckpointStore(filesDir) }
    val parallelStore = remember(filesDir) { ParallelWorkspaceStore(filesDir) }

    var status by remember { mutableStateOf("") }
    fun io(block: () -> String) {
        scope.launch {
            status = withContext(Dispatchers.IO) {
                runCatching(block).getOrElse { "失败：${it.message ?: it.javaClass.simpleName}" }
            }
            onToast(status.lineSequence().firstOrNull() ?: "")
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.canvas)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("平台", color = palette.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        if (status.isNotBlank()) {
            Text(status, color = palette.accent, fontSize = 12.5.sp)
        }

        // ---------- 检查点 ----------
        var cpNote by remember { mutableStateOf("") }
        var cpTick by remember { mutableStateOf(0) }
        SectionCard("检查点（工作区快照 / 撤销）") {
            PanelField(cpNote, { cpNote = it }, "快照说明")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PanelButton("打检查点") {
                    io {
                        val info = checkpointStore.create(cpNote.ifBlank { "手动检查点" })
                        cpTick++
                        "已打检查点 ${info.id}（${info.fileCount} 个文件）"
                    }
                }
                PanelButton("刷新列表") { cpTick++ }
            }
            val checkpoints = remember(cpTick) {
                runCatching { checkpointStore.list() }.getOrDefault(emptyList())
            }
            if (checkpoints.isEmpty()) {
                MutedText("暂无检查点")
            }
            for (cp in checkpoints.take(10)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    MutedText("${fmtTime(cp.createdAtMillis)} ${cp.note}（${cp.fileCount} 文件）")
                    Row {
                        PanelButton("恢复") {
                            io {
                                checkpointStore.restore(cp.id)
                                cpTick++
                                "已恢复到 ${cp.id}（恢复前状态已自动快照）"
                            }
                        }
                        PanelButton("删除") {
                            io {
                                checkpointStore.delete(cp.id)
                                cpTick++
                                "已删除检查点 ${cp.id}"
                            }
                        }
                    }
                }
            }
        }

        // ---------- 并行工作区 ----------
        var parallelName by remember { mutableStateOf("") }
        var parallelTick by remember { mutableStateOf(0) }
        SectionCard("并行工作区（worktree 等价物）") {
            PanelField(parallelName, { parallelName = it }, "副本名称，如 feature-a")
            PanelButton("复制主工作区为副本") {
                val name = parallelName.trim()
                if (name.isEmpty()) {
                    status = "先填副本名称"
                } else {
                    io {
                        val info = parallelStore.createCopy(name)
                        parallelTick++
                        "已建副本 ${info.name}（${info.fileCount} 文件）：${info.dir.absolutePath}"
                    }
                }
            }
            val copies = remember(parallelTick) {
                runCatching { parallelStore.list() }.getOrDefault(emptyList())
            }
            if (copies.isEmpty()) MutedText("暂无并行副本")
            for (copy in copies) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    MutedText("${copy.name}（${copy.fileCount} 文件）")
                    Row {
                        PanelButton("合并回主工作区") {
                            io {
                                val report = parallelStore.mergeBack(copy.name)
                                parallelTick++
                                "合并完成：复制 ${report.copied.size}，冲突 ${report.conflicts.size}" +
                                    if (report.hasConflicts) {
                                        "（冲突保留为 ${report.conflicts.joinToString { it.keptCopyRelativePath }}）"
                                    } else ""
                            }
                        }
                        PanelButton("删除副本") {
                            io {
                                parallelStore.delete(copy.name)
                                parallelTick++
                                "已删除副本 ${copy.name}"
                            }
                        }
                    }
                }
            }
        }

        // ---------- 自动化 ----------
        var autoTitle by remember { mutableStateOf("") }
        var autoPrompt by remember { mutableStateOf("") }
        var autoHour by remember { mutableStateOf("9") }
        var autoMinute by remember { mutableStateOf("0") }
        var autoRepeat by remember { mutableStateOf(AutomationRepeat.DAILY) }
        SectionCard("自动化（定时任务）") {
            PanelField(autoTitle, { autoTitle = it }, "标题")
            PanelField(autoPrompt, { autoPrompt = it }, "到点要跑的指令")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PanelField(autoHour, { autoHour = it.filter { c -> c.isDigit() }.take(2) }, "时", Modifier.weight(1f))
                PanelField(autoMinute, { autoMinute = it.filter { c -> c.isDigit() }.take(2) }, "分", Modifier.weight(1f))
                PanelButton("周期：${repeatLabel(autoRepeat)}") {
                    val all = AutomationRepeat.entries
                    autoRepeat = all[(all.indexOf(autoRepeat) + 1) % all.size]
                }
            }
            PanelButton("创建并排定") {
                val task = AutomationTask(
                    id = "auto_${UUID.randomUUID().toString().take(8)}",
                    title = autoTitle.ifBlank { "自动化任务" },
                    prompt = autoPrompt,
                    repeat = autoRepeat,
                    hour = autoHour.toIntOrNull()?.coerceIn(0, 23) ?: 9,
                    minute = autoMinute.toIntOrNull()?.coerceIn(0, 59) ?: 0,
                    scheduledAtMillis = System.currentTimeMillis() + 60_000,
                    createdAtMillis = System.currentTimeMillis(),
                )
                val next = AutomationAlarmScheduler(context).schedule(task)
                val tasks = IntegrationConfig.parseAutomations(settings.automationsJson) + task
                saveAutomations(context, tasks, onUpdateSettings)
                status = if (next != null) {
                    "已排定「${task.title}」，下次 ${fmtTime(next)}"
                } else {
                    "已保存但排定失败（校验未过或已过期）"
                }
                onToast(status)
            }
            val automations = IntegrationConfig.parseAutomations(settings.automationsJson)
            if (automations.isEmpty()) MutedText("暂无自动化")
            for (task in automations) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    MutedText("${task.title} · ${repeatLabel(task.repeat)} ${task.hour}:${task.minute.toString().padStart(2, '0')}")
                    PanelButton("取消并删除") {
                        AutomationAlarmScheduler(context).cancel(task.id)
                        saveAutomations(
                            context,
                            automations.filterNot { it.id == task.id },
                            onUpdateSettings,
                        )
                        status = "已取消自动化「${task.title}」"
                    }
                }
            }
            MutedText("到点发通知并记录指令；精确闹钟未授权时系统可能延迟数分钟。")
        }

        // ---------- 远程 Bridge ----------
        var bridgeUrl by remember(settings.bridgeUrl) { mutableStateOf(settings.bridgeUrl) }
        var bridgeCode by remember(settings.bridgePairingCode) { mutableStateOf(settings.bridgePairingCode) }
        var bridgeState by remember { mutableStateOf(RemoteBridgeState.DISCONNECTED) }
        var bridgeLog by remember { mutableStateOf("") }
        val bridgeClient = remember {
            RemoteBridgeWsClient(object : RemoteBridgeWsClient.Listener {
                override fun onStateChanged(state: RemoteBridgeState, detail: String?) {
                    bridgeState = state
                    if (!detail.isNullOrBlank()) bridgeLog = detail
                }

                override fun onMessage(message: dev.silkagent.app.feature.platform.RemoteMessage) {
                    bridgeLog = "收到 ${message.type.wire}：${message.title ?: message.prompt ?: message.status ?: ""}"
                }
            })
        }
        DisposableEffect(bridgeClient) {
            onDispose { bridgeClient.disconnect() }
        }
        var dispatchTitle by remember { mutableStateOf("") }
        var dispatchPrompt by remember { mutableStateOf("") }
        SectionCard("远程遥控（Bridge）") {
            PanelField(bridgeUrl, { bridgeUrl = it }, "Bridge 地址 ws:// 或 wss://")
            PanelField(bridgeCode, { bridgeCode = it }, "配对码", password = true)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PanelButton("保存并连接") {
                    onUpdateSettings {
                        it.copy(bridgeUrl = bridgeUrl.trim(), bridgePairingCode = bridgeCode)
                    }
                    val ok = bridgeClient.connect(bridgeUrl.trim(), bridgeCode, "SilkCode")
                    status = if (ok) "正在连接 Bridge…" else "Bridge 地址不合法（须 ws:// 或 wss://）"
                }
                PanelButton("断开") {
                    bridgeClient.disconnect()
                    status = "已断开 Bridge"
                }
            }
            MutedText("状态：$bridgeState $bridgeLog")
            PanelField(dispatchTitle, { dispatchTitle = it }, "远程任务标题")
            PanelField(dispatchPrompt, { dispatchPrompt = it }, "远程任务指令")
            PanelButton("下发远程任务") {
                val ok = bridgeClient.dispatchTask(
                    taskId = "task_${System.currentTimeMillis()}",
                    title = dispatchTitle.ifBlank { "远程任务" },
                    prompt = dispatchPrompt,
                )
                status = if (ok) "已下发远程任务" else "下发失败：未连接 Bridge"
            }
            MutedText("服务端需按 RemoteBridgeProtocol 契约实现；公网请用 wss://。")
        }

        // ---------- MCP 服务器 ----------
        var mcpName by remember { mutableStateOf("") }
        var mcpUrl by remember { mutableStateOf("") }
        var mcpAuth by remember { mutableStateOf("") }
        SectionCard("MCP 服务器（Streamable HTTP）") {
            PanelField(mcpName, { mcpName = it }, "名称")
            PanelField(mcpUrl, { mcpUrl = it }, "端点 https://…/mcp")
            PanelField(mcpAuth, { mcpAuth = it }, "Authorization 头（可选，如 Bearer xxx）", password = true)
            PanelButton("添加服务器") {
                if (mcpUrl.isBlank()) {
                    status = "先填 MCP 端点"
                } else {
                    val server = McpServerConfig(
                        id = "mcp_${UUID.randomUUID().toString().take(6)}",
                        name = mcpName.ifBlank { "MCP 服务器" },
                        url = mcpUrl.trim(),
                        headers = if (mcpAuth.isBlank()) emptyMap()
                        else mapOf("Authorization" to mcpAuth.trim()),
                    )
                    val servers = IntegrationConfig.parseMcpServers(settings.mcpServersJson) + server
                    onUpdateSettings {
                        it.copy(mcpServersJson = IntegrationConfig.encodeMcpServers(servers))
                    }
                    status = "已添加 MCP 服务器「${server.name}」，发消息前会自动拉工具列表"
                }
            }
            val servers = IntegrationConfig.parseMcpServers(settings.mcpServersJson)
            if (servers.isEmpty()) MutedText("未配置 MCP 服务器（不配置不影响其它功能）")
            for (server in servers) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    MutedText("${server.name} · ${server.url}")
                    Row {
                        PanelButton("测工具列表") {
                            scope.launch {
                                status = McpHttpClient(server).listTools().fold(
                                    onSuccess = { "「${server.name}」工具 ${it.size} 个：${it.joinToString { t -> t.name }}" },
                                    onFailure = { "MCP 连接失败：${it.message ?: it.javaClass.simpleName}" },
                                )
                            }
                        }
                        PanelButton("删除") {
                            onUpdateSettings {
                                it.copy(
                                    mcpServersJson = IntegrationConfig.encodeMcpServers(
                                        servers.filterNot { s -> s.id == server.id },
                                    ),
                                )
                            }
                            status = "已删除 MCP 服务器「${server.name}」"
                        }
                    }
                }
            }
        }

        // ---------- 联网搜索 ----------
        val searchConfig = IntegrationConfig.parseWebSearch(settings.webSearchJson)
        var searchMode by remember(settings.webSearchJson) { mutableStateOf(searchConfig.mode) }
        var searchEndpoint by remember(settings.webSearchJson) { mutableStateOf(searchConfig.endpointUrl) }
        var searchKey by remember(settings.webSearchJson) { mutableStateOf(searchConfig.apiKey) }
        SectionCard("联网搜索（web_search 工具 / /search）") {
            PanelButton("模式：${searchModeLabel(searchMode)}（点按切换）") {
                val all = WebSearchMode.entries
                searchMode = all[(all.indexOf(searchMode) + 1) % all.size]
            }
            PanelField(searchEndpoint, { searchEndpoint = it }, "自有搜索端点（USER_ENDPOINT 模式）")
            PanelField(searchKey, { searchKey = it }, "搜索端点 Key（可选）", password = true)
            PanelButton("保存搜索配置") {
                onUpdateSettings {
                    it.copy(
                        webSearchJson = IntegrationConfig.encodeWebSearch(
                            searchConfig.copy(
                                mode = searchMode,
                                endpointUrl = searchEndpoint.trim(),
                                apiKey = searchKey.trim(),
                            ),
                        ),
                    )
                }
                status = "已保存联网搜索配置（${searchModeLabel(searchMode)}）"
            }
            MutedText("免 Key 模式走 DuckDuckGo，能力有限；填自己的端点更稳。")
        }
    }
}

private fun saveAutomations(
    context: Context,
    tasks: List<AutomationTask>,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
) {
    val encoded = IntegrationConfig.encodeAutomations(tasks)
    onUpdateSettings { it.copy(automationsJson = encoded) }
    // SharedPreferences 镜像：开机重排 receiver 同步读取
    context.getSharedPreferences("silk_automations", Context.MODE_PRIVATE)
        .edit().putString("tasks_json", encoded).apply()
}

private fun repeatLabel(repeat: AutomationRepeat): String = when (repeat) {
    AutomationRepeat.ONCE -> "一次"
    AutomationRepeat.DAILY -> "每天"
    AutomationRepeat.WEEKLY -> "每周"
    AutomationRepeat.INTERVAL -> "间隔"
}

private fun searchModeLabel(mode: WebSearchMode): String = when (mode) {
    WebSearchMode.USER_ENDPOINT -> "自有端点"
    WebSearchMode.DUCKDUCKGO_INSTANT -> "DuckDuckGo 即时"
    WebSearchMode.DUCKDUCKGO_HTML -> "DuckDuckGo 网页"
}

private fun fmtTime(millis: Long): String =
    SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(millis))

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    val palette = LocalSilkPalette.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = palette.settingsCard,
        border = androidx.compose.foundation.BorderStroke(1.dp, palette.settingsCardBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(title, color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}

@Composable
private fun PanelField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier.fillMaxWidth(),
    password: Boolean = false,
) {
    val palette = LocalSilkPalette.current
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, fontSize = 12.sp) },
        singleLine = true,
        shape = RoundedCornerShape(10.dp),
        visualTransformation = if (password) PasswordVisualTransformation()
        else androidx.compose.ui.text.input.VisualTransformation.None,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = palette.accent,
            unfocusedBorderColor = palette.settingsCardBorder,
            focusedContainerColor = palette.canvas,
            unfocusedContainerColor = palette.canvas,
            focusedTextColor = palette.textPrimary,
            unfocusedTextColor = palette.textPrimary,
        ),
        modifier = modifier,
    )
}

@Composable
private fun PanelButton(text: String, onClick: () -> Unit) {
    val palette = LocalSilkPalette.current
    TextButton(onClick = onClick) {
        Text(text, color = palette.accent, fontSize = 12.5.sp)
    }
}

@Composable
private fun MutedText(text: String) {
    val palette = LocalSilkPalette.current
    Text(text, color = palette.textSecondary, fontSize = 12.5.sp)
}
