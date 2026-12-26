package dev.silkagent.app.feature.agentx

import dev.silkagent.app.core.model.AgentPermissionMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanAndSlashTest {

    @Test
    fun planLifecycle() {
        val planning = PlanState.OFF.start("给 APP 加 Git 功能")
        assertEquals(PlanPhase.PLANNING, planning.phase)

        val awaiting = planning.withPlanText(
            """
            计划如下：
            1. 引入 JGit — 加依赖并验证编译
            2. 状态页签：显示变更文件
            3. 提交推送
            风险：包体积变大
            """.trimIndent(),
        )
        assertEquals(PlanPhase.AWAITING_APPROVAL, awaiting.phase)
        assertEquals(3, awaiting.steps.size)
        assertEquals("引入 JGit", awaiting.steps[0].title)
        assertEquals("加依赖并验证编译", awaiting.steps[0].detail)
        assertEquals("状态页签", awaiting.steps[1].title)

        val executing = awaiting.approve()
        assertEquals(PlanPhase.EXECUTING, executing.phase)
        assertTrue(PlanModePrompts.executionUserPrompt(executing).contains("引入 JGit"))

        val toggled = executing.toggleStep(0)
        assertTrue(toggled.steps[0].done)

        val rejected = awaiting.reject()
        assertEquals(PlanPhase.PLANNING, rejected.phase)
        assertTrue(rejected.steps.isEmpty())
    }

    @Test
    fun parseCheckboxAndBulletFallback() {
        val checkbox = PlanModePrompts.parsePlanSteps("- [x] 已完成\n- [ ] 待办")
        assertEquals(2, checkbox.size)
        assertTrue(checkbox[0].done)

        val bullets = PlanModePrompts.parsePlanSteps("- 第一步\n- 第二步")
        assertEquals(2, bullets.size)

        val fenced = PlanModePrompts.parsePlanSteps("```\n1. 代码里的不是步骤\n```\n1. 真步骤")
        assertEquals(1, fenced.size)
        assertEquals("真步骤", fenced[0].title)
    }

    @Test
    fun slashParsing() {
        assertEquals(SlashCommand.Plan(true, "重构登录"), SlashCommandParser.parse("/plan 重构登录"))
        assertEquals(SlashCommand.Plan(false), SlashCommandParser.parse("/plan off"))
        assertEquals(SlashCommand.Model("gpt-5"), SlashCommandParser.parse("/model gpt-5"))
        assertEquals(
            SlashCommand.Approval(AgentPermissionMode.READ_ONLY, "只读"),
            SlashCommandParser.parse("/approval 只读"),
        )
        assertEquals(SlashCommand.Diff, SlashCommandParser.parse("/diff"))
        assertEquals(SlashCommand.Files, SlashCommandParser.parse("/files"))
        assertEquals(SlashCommand.Terminal, SlashCommandParser.parse("/terminal"))
        assertEquals(SlashCommand.NewTask, SlashCommandParser.parse("/new"))
        assertEquals(SlashCommand.Search("kotlin 协程"), SlashCommandParser.parse("/search kotlin 协程"))
        assertEquals(SlashCommand.Unknown("nope", "x"), SlashCommandParser.parse("/nope x"))
        assertTrue(SlashCommandParser.parse("普通消息") is SlashCommand.NotCommand)
        assertTrue(SlashCommandParser.parse("/sdcard/file.txt") is SlashCommand.NotCommand)
    }

    @Test
    fun slashCompletions() {
        val names = SlashCommandParser.completions("/pl").map { it.name }
        assertEquals(listOf("plan"), names)
        assertTrue(SlashCommandParser.completions("/").isNotEmpty())
    }
}
