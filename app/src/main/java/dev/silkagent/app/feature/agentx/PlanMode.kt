package dev.silkagent.app.feature.agentx

/**
 * 计划模式（Codex 式 Plan Mode）：先出计划、用户批准后才执行。
 *
 * 整合点（整合者照此接，不要改本文件语义）：
 * 1. ChatViewModel 持有一个 `MutableStateFlow<PlanState>`（默认 [PlanState.OFF]），
 *    Composer 加「计划」开关或斜杠命令 /plan 切换（见 SlashCommands.kt）。
 * 2. 发消息前：phase == PLANNING 时把用户目标用 [PlanModePrompts.planningUserPrompt]
 *    包一层再发；同时把 [PlanModePrompts.systemPromptSuffix] 拼进
 *    buildEffectiveProvider 的 systemPrompt。计划阶段建议同时把审批模式临时压到
 *    只读（AgentPermissionMode.READ_ONLY），双保险防模型偷跑写工具。
 * 3. 模型回复后：用 [PlanState.withPlanText] 解析步骤，phase 变 AWAITING_APPROVAL，
 *    UI 弹计划卡（步骤列表 + 批准/改计划/取消）。批准 -> [PlanState.approve]，
 *    再用 [PlanModePrompts.executionUserPrompt] 作为一条用户消息自动发出；
 *    拒绝 -> [PlanState.reject] 回到 PLANNING 让用户补充。
 * 4. 执行中每完成一步 UI 可调 [PlanState.toggleStep] 打勾；全部完成或用户退出
 *    计划模式 -> [PlanState.OFF]。
 *
 * 本文件纯逻辑、无 Android 依赖，可 JVM 单测（PlanAndSlashTest）。
 */

enum class PlanPhase {
    /** 未开启计划模式，普通对话。 */
    OFF,

    /** 已开启，等待模型产出计划（此阶段不应执行写操作）。 */
    PLANNING,

    /** 计划已产出，等待用户批准。 */
    AWAITING_APPROVAL,

    /** 用户已批准，按计划执行中。 */
    EXECUTING,
}

data class PlanStep(
    val title: String,
    val detail: String = "",
    val done: Boolean = false,
)

data class PlanState(
    val phase: PlanPhase = PlanPhase.OFF,
    val goal: String = "",
    val steps: List<PlanStep> = emptyList(),
    val planMarkdown: String = "",
) {
    val isActive: Boolean get() = phase != PlanPhase.OFF

    /** 开启计划模式并锁定目标。 */
    fun start(goal: String): PlanState =
        PlanState(phase = PlanPhase.PLANNING, goal = goal.trim())

    /** 模型产出计划文本后调用：解析步骤，进入待批准。解析不到步骤时保留原文，步骤为空。 */
    fun withPlanText(markdown: String): PlanState = copy(
        phase = PlanPhase.AWAITING_APPROVAL,
        planMarkdown = markdown.trim(),
        steps = PlanModePrompts.parsePlanSteps(markdown),
    )

    /** 用户批准计划，进入执行。无计划内容时不允许批准，原样返回。 */
    fun approve(): PlanState =
        if (phase == PlanPhase.AWAITING_APPROVAL && planMarkdown.isNotBlank()) {
            copy(phase = PlanPhase.EXECUTING)
        } else {
            this
        }

    /** 用户拒绝/要求改计划，回到规划阶段（保留目标，清掉旧计划）。 */
    fun reject(): PlanState =
        if (phase == PlanPhase.AWAITING_APPROVAL) {
            copy(phase = PlanPhase.PLANNING, steps = emptyList(), planMarkdown = "")
        } else {
            this
        }

    fun toggleStep(index: Int): PlanState {
        if (index !in steps.indices) return this
        val updated = steps.toMutableList()
        updated[index] = updated[index].copy(done = !updated[index].done)
        return copy(steps = updated)
    }

    fun exit(): PlanState = OFF

    companion object {
        val OFF = PlanState()
    }
}

object PlanModePrompts {

    /** 拼进系统提示的计划模式约束。phase 为 OFF/EXECUTING 时返回空串或执行约束。 */
    fun systemPromptSuffix(state: PlanState): String = when (state.phase) {
        PlanPhase.OFF -> ""
        PlanPhase.PLANNING, PlanPhase.AWAITING_APPROVAL -> """
            [计划模式]
            你现在处于计划模式。只做只读调查（读文件、搜索、看结构），
            严禁写文件、执行命令或做任何有副作用的操作。
            输出一份可执行的编号计划：每步一行，格式「1. 步骤标题 — 具体做什么、动哪些文件」，
            最后列出风险与需要用户确认的点。等用户批准后再执行。
        """.trimIndent()
        PlanPhase.EXECUTING -> """
            [计划模式·执行中]
            用户已批准计划。严格按已批准的步骤顺序执行，每完成一步简要汇报；
            发现计划需要变更时先停下来说明，不要擅自扩大范围。
        """.trimIndent()
    }

    /** 规划阶段把用户目标包成明确的出计划指令。 */
    fun planningUserPrompt(goal: String): String = buildString {
        appendLine("请为下面的目标制定执行计划（先不要执行任何写操作）：")
        appendLine()
        appendLine(goal.trim())
        appendLine()
        append("输出编号步骤列表，每步说明做什么、涉及哪些文件，最后列风险与待确认点。")
    }

    /** 用户批准后自动发出的执行指令，带上计划原文防模型遗忘。 */
    fun executionUserPrompt(state: PlanState): String = buildString {
        appendLine("计划已批准，请按下面计划开始执行，逐步汇报进度：")
        appendLine()
        if (state.goal.isNotBlank()) {
            appendLine("目标：${state.goal}")
            appendLine()
        }
        append(state.planMarkdown)
    }

    private val NUMBERED = Regex("""^\s*(?:\d+)[.)、]\s+(.+)$""")
    private val CHECKBOX = Regex("""^\s*[-*]\s*\[( |x|X)\]\s+(.+)$""")
    private val BULLET = Regex("""^\s*[-*]\s+(.+)$""")

    /**
     * 从模型计划文本里解析步骤：优先编号行，其次 checkbox，再次普通 bullet。
     * 「标题 — 细节」/「标题 - 细节」/「标题：细节」拆成 title+detail。
     * 代码块内的行不解析。最多取 30 步，防模型刷屏。
     */
    fun parsePlanSteps(markdown: String): List<PlanStep> {
        val numbered = mutableListOf<PlanStep>()
        val checkboxes = mutableListOf<PlanStep>()
        val bullets = mutableListOf<PlanStep>()
        var inFence = false
        for (rawLine in markdown.lineSequence()) {
            val line = rawLine.trimEnd()
            if (line.trimStart().startsWith("```")) {
                inFence = !inFence
                continue
            }
            if (inFence) continue
            val checkbox = CHECKBOX.matchEntire(line)
            val number = NUMBERED.matchEntire(line)
            val bullet = BULLET.matchEntire(line)
            when {
                checkbox != null -> checkboxes += toStep(
                    checkbox.groupValues[2],
                    done = checkbox.groupValues[1].lowercase() == "x",
                )
                number != null -> numbered += toStep(number.groupValues[1], done = false)
                bullet != null -> bullets += toStep(bullet.groupValues[1], done = false)
            }
        }
        val picked = when {
            numbered.isNotEmpty() -> numbered
            checkboxes.isNotEmpty() -> checkboxes
            else -> bullets
        }
        return picked.take(30)
    }

    private fun toStep(text: String, done: Boolean): PlanStep {
        val clean = text.trim().trim('*', '`').trim()
        val separators = listOf(" — ", " – ", " - ", "：", ": ")
        for (sep in separators) {
            val idx = clean.indexOf(sep)
            if (idx > 0) {
                return PlanStep(
                    title = clean.substring(0, idx).trim(),
                    detail = clean.substring(idx + sep.length).trim(),
                    done = done,
                )
            }
        }
        return PlanStep(title = clean, done = done)
    }
}
