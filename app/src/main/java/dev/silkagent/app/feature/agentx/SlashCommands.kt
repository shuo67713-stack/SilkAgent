package dev.silkagent.app.feature.agentx

import dev.silkagent.app.core.model.AgentPermissionMode

/**
 * 斜杠命令解析器（Codex 式 /plan /model /diff …）。
 *
 * 整合点：
 * 1. ChatViewModel.sendMessage 开头先 `val cmd = SlashCommandParser.parse(prompt)`，
 *    用 when(cmd) 分发；[SlashCommand.NotCommand] 时走原有发送流程。
 *    现有内置命令（/task /new /mem /shell /fetch /find-plugin）本解析器也覆盖，
 *    整合时可逐步替换手写 startsWith 判断，注意 /shell 仍是用户本人触发、
 *    不在审批闸门内（沿用 README 既有说明，不要悄悄改语义）。
 * 2. Composer 输入「/」时用 [SlashCommandParser.catalog] 做补全下拉。
 * 3. 各命令的实际动作由整合者在 ChatViewModel/MainActivity 实现：
 *    Plan -> 切 PlanState；Model -> 切 settings.provider.model；
 *    Approval -> 切 settings.permissionMode；Diff/Files/Terminal -> 切页签；
 *    NewTask -> createNewSession()；Search -> 调 WebSearchTool 并把结果发进会话；
 *    Skills -> 列 WorkspaceSkills；Mcp -> 列 MCP 服务器/工具；
 *    Agent -> 调 SubAgentRunner 跑子任务；Help -> 把 catalog 渲染成消息。
 *
 * 纯逻辑，可 JVM 单测（PlanAndSlashTest）。
 */

sealed interface SlashCommand {
    /** 不是斜杠命令，按普通消息发送。 */
    data class NotCommand(val text: String) : SlashCommand

    /** /plan [目标] 开计划模式；/plan off 关。goal 为空表示只切换开关。 */
    data class Plan(val enabled: Boolean, val goal: String = "") : SlashCommand

    /** /model [模型名]，name 为空表示查看/打开模型选择。 */
    data class Model(val name: String = "") : SlashCommand

    /** /approval [只读|请求批准|完全访问|readonly|approval|full]，mode 为空表示查看当前。 */
    data class Approval(val mode: AgentPermissionMode? = null, val raw: String = "") : SlashCommand

    data object Diff : SlashCommand
    data object Files : SlashCommand
    data object Terminal : SlashCommand
    data object NewTask : SlashCommand
    data object Help : SlashCommand
    data object Skills : SlashCommand
    data object Mcp : SlashCommand

    /** /search <关键词> 联网搜索。 */
    data class Search(val query: String) : SlashCommand

    /** /agent <子任务描述> 派子代理。 */
    data class Agent(val task: String) : SlashCommand

    // ---- 与现有内置命令对齐，方便整合者统一分发 ----
    data class Task(val title: String) : SlashCommand
    data class Mem(val body: String) : SlashCommand
    data class Shell(val command: String) : SlashCommand
    data class Fetch(val url: String) : SlashCommand
    data class FindPlugin(val query: String) : SlashCommand

    /** 未知斜杠命令，UI 应提示而不是当普通消息发给模型。 */
    data class Unknown(val name: String, val args: String) : SlashCommand
}

data class SlashCommandSpec(
    val name: String,
    val usage: String,
    val description: String,
)

object SlashCommandParser {

    val catalog: List<SlashCommandSpec> = listOf(
        SlashCommandSpec("plan", "/plan [目标]", "计划模式：先出计划，批准后执行（/plan off 关闭）"),
        SlashCommandSpec("model", "/model [模型名]", "查看或切换模型"),
        SlashCommandSpec("approval", "/approval [只读|请求批准|完全访问]", "查看或切换审批模式"),
        SlashCommandSpec("diff", "/diff", "打开 Diff 页签审查变更"),
        SlashCommandSpec("files", "/files", "打开文件页签"),
        SlashCommandSpec("terminal", "/terminal", "打开终端页签"),
        SlashCommandSpec("new", "/new", "新建任务"),
        SlashCommandSpec("search", "/search <关键词>", "联网搜索"),
        SlashCommandSpec("agent", "/agent <子任务>", "派子代理独立跑一个子任务"),
        SlashCommandSpec("skills", "/skills", "列出工作区 Skills"),
        SlashCommandSpec("mcp", "/mcp", "列出 MCP 服务器与工具"),
        SlashCommandSpec("task", "/task <标题>", "加一条任务看板待办"),
        SlashCommandSpec("mem", "/mem <内容>", "存一条长期记忆"),
        SlashCommandSpec("fetch", "/fetch <网址>", "抓取网页正文"),
        SlashCommandSpec("shell", "/shell <命令>", "在本机执行命令（用户本人触发）"),
        SlashCommandSpec("help", "/help", "列出所有斜杠命令"),
    )

    fun parse(raw: String): SlashCommand {
        val text = raw.trim()
        if (!text.startsWith("/") || text.length < 2) return SlashCommand.NotCommand(raw)
        // 路径类输入（如 /sdcard/xxx）不当命令：命令名只允许字母、数字、连字符
        val body = text.substring(1)
        val spaceIdx = body.indexOfFirst { it.isWhitespace() }
        val name = (if (spaceIdx < 0) body else body.substring(0, spaceIdx)).lowercase()
        if (name.isEmpty() || !name.all { it.isLetterOrDigit() || it == '-' }) {
            return SlashCommand.NotCommand(raw)
        }
        val args = if (spaceIdx < 0) "" else body.substring(spaceIdx + 1).trim()

        return when (name) {
            "plan" -> when {
                args.equals("off", ignoreCase = true) || args == "关" || args == "关闭" ->
                    SlashCommand.Plan(enabled = false)
                args.equals("on", ignoreCase = true) || args == "开" ->
                    SlashCommand.Plan(enabled = true)
                else -> SlashCommand.Plan(enabled = true, goal = args)
            }
            "model" -> SlashCommand.Model(args)
            "approval", "approve", "permission" -> SlashCommand.Approval(parseApprovalMode(args), args)
            "diff" -> SlashCommand.Diff
            "files", "file" -> SlashCommand.Files
            "terminal", "term" -> SlashCommand.Terminal
            "new" -> SlashCommand.NewTask
            "help", "commands" -> SlashCommand.Help
            "skills", "skill" -> SlashCommand.Skills
            "mcp" -> SlashCommand.Mcp
            "search", "web" -> SlashCommand.Search(args)
            "agent", "subagent" -> SlashCommand.Agent(args)
            "task" -> SlashCommand.Task(args)
            "mem", "memory" -> SlashCommand.Mem(args)
            "shell", "sh" -> SlashCommand.Shell(args)
            "fetch" -> SlashCommand.Fetch(args)
            "find-plugin" -> SlashCommand.FindPlugin(args)
            else -> SlashCommand.Unknown(name, args)
        }
    }

    fun parseApprovalMode(raw: String): AgentPermissionMode? = when (raw.trim().lowercase()) {
        "只读", "readonly", "read-only", "read_only", "ro" -> AgentPermissionMode.READ_ONLY
        "请求批准", "批准", "approval", "ask", "require-approval" -> AgentPermissionMode.REQUIRE_APPROVAL
        "完全访问", "完全", "full", "full-access", "yolo" -> AgentPermissionMode.FULL_ACCESS
        else -> null
    }

    /** Composer 补全：按已输入前缀过滤 catalog。 */
    fun completions(prefix: String): List<SlashCommandSpec> {
        val p = prefix.trim().removePrefix("/").lowercase()
        if (p.isEmpty()) return catalog
        return catalog.filter { it.name.startsWith(p) }
    }
}
