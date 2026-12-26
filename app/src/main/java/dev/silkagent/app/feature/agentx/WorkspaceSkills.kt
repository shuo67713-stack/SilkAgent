package dev.silkagent.app.feature.agentx

import java.io.File

/**
 * Skills 加载器：扫描工作区 `.silk/skills/<技能名>/SKILL.md`。
 *
 * SKILL.md 格式（与主流 Agent Skills 约定兼容）：
 * ```
 * ---
 * name: 代码审查
 * description: 审查 diff 时使用，关注正确性与安全
 * ---
 * 正文指令……
 * ```
 * 无 frontmatter 时：第一个 `# 标题` 作名称，第一个非空段落作描述，全文作正文。
 *
 * 整合点：
 * 1. ChatViewModel.buildEffectiveProvider 里，在 AGENTS.md 拼装旁加：
 *    `val skills = WorkspaceSkillLoader(workspaceDir).loadAll()`，
 *    再把 [WorkspaceSkillLoader.promptSection] 拼进 systemPrompt。
 *    workspaceDir 需与 KernelToolBus 同一个 filesDir/workspace；
 *    若 ViewModel 拿不到，给 KernelToolBus 加一个只读 workspaceDir 访问器
 *    或在 SilkAgentApp 装配处把同一个 File 传给 ViewModel。
 * 2. 注入策略二选一：全量注入（技能少时简单）或按用户消息
 *    [WorkspaceSkillLoader.selectRelevant] 挑相关技能注入（省 token，推荐）。
 *    目录清单（名称+描述）建议始终注入，让模型知道有哪些技能可用。
 * 3. /skills 斜杠命令用 loadAll() 渲染列表。
 *
 * 安全：只读工作区内文件，单文件上限 64KB、最多 50 个技能；
 * 技能正文是用户自己放进工作区的指令，注入前不做内容审查，
 * UI 上应让用户能看到已加载哪些技能（/skills 列表即为此）。
 *
 * 解析部分纯逻辑可单测（SkillsAndMcpTest）；扫描部分依赖 java.io.File，
 * JVM 单测可用临时目录覆盖。
 */

data class WorkspaceSkill(
    val name: String,
    val description: String,
    val body: String,
    /** 技能目录名（.silk/skills 下的子目录名），作稳定 id。 */
    val dirName: String,
    /** 相对工作区的路径，如 .silk/skills/review/SKILL.md。 */
    val relativePath: String,
)

object SkillMdParser {

    fun parse(content: String, fallbackName: String, dirName: String, relativePath: String): WorkspaceSkill {
        val text = content.replace("\r\n", "\n")
        var name = ""
        var description = ""
        var body = text.trim()

        if (text.startsWith("---\n") || text.startsWith("---\r")) {
            val end = text.indexOf("\n---", startIndex = 3)
            if (end > 0) {
                val frontMatter = text.substring(3, end)
                for (line in frontMatter.lineSequence()) {
                    val idx = line.indexOf(':')
                    if (idx <= 0) continue
                    val key = line.substring(0, idx).trim().lowercase()
                    val value = line.substring(idx + 1).trim().trim('"', '\'')
                    when (key) {
                        "name" -> name = value
                        "description", "desc" -> description = value
                    }
                }
                val afterFence = text.indexOf('\n', end + 1)
                body = if (afterFence >= 0) text.substring(afterFence + 1).trim() else ""
            }
        }

        if (name.isBlank()) {
            name = body.lineSequence()
                .firstOrNull { it.trimStart().startsWith("# ") }
                ?.trimStart()?.removePrefix("#")?.trim()
                .orEmpty()
                .ifBlank { fallbackName }
        }
        if (description.isBlank()) {
            description = body.lineSequence()
                .map { it.trim() }
                .firstOrNull { it.isNotEmpty() && !it.startsWith("#") && !it.startsWith("---") }
                .orEmpty()
                .take(200)
        }
        return WorkspaceSkill(
            name = name,
            description = description,
            body = body,
            dirName = dirName,
            relativePath = relativePath,
        )
    }
}

class WorkspaceSkillLoader(
    private val workspaceDir: File?,
    private val maxSkills: Int = 50,
    private val maxFileBytes: Long = 64 * 1024,
) {

    /** 扫描 .silk/skills 下各子目录的 SKILL.md，按目录名排序。目录不存在返回空表。 */
    fun loadAll(): List<WorkspaceSkill> {
        val root = workspaceDir ?: return emptyList()
        val skillsRoot = File(root, ".silk/skills")
        if (!skillsRoot.isDirectory) return emptyList()
        val dirs = skillsRoot.listFiles { f -> f.isDirectory }
            ?.sortedBy { it.name.lowercase() }
            ?: return emptyList()
        val result = mutableListOf<WorkspaceSkill>()
        for (dir in dirs) {
            if (result.size >= maxSkills) break
            val file = File(dir, "SKILL.md")
            if (!file.isFile || file.length() > maxFileBytes) continue
            val content = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: continue
            if (content.isBlank()) continue
            result += SkillMdParser.parse(
                content = content,
                fallbackName = dir.name,
                dirName = dir.name,
                relativePath = ".silk/skills/${dir.name}/SKILL.md",
            )
        }
        return result
    }

    /**
     * 按用户消息挑相关技能：名称/描述命中关键词计分。
     * 中文按二元组切分做子串匹配，英文按单词。无命中返回空表
     * （调用方此时只注入目录清单即可）。
     */
    fun selectRelevant(query: String, skills: List<WorkspaceSkill>, limit: Int = 3): List<WorkspaceSkill> {
        if (query.isBlank() || skills.isEmpty()) return emptyList()
        val q = query.lowercase()
        val terms = buildSet {
            addAll(q.split(Regex("[^a-z0-9_\\u4e00-\\u9fff]+")).filter { it.length >= 2 })
            // 中文二元组，提高召回
            val han = q.filter { it in '\u4e00'..'\u9fff' }
            for (i in 0 until han.length - 1) add(han.substring(i, i + 2))
        }
        if (terms.isEmpty()) return emptyList()
        return skills
            .map { skill ->
                val haystack = (skill.name + " " + skill.description + " " + skill.dirName).lowercase()
                skill to terms.count { haystack.contains(it) }
            }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
            .take(limit)
            .map { it.first }
    }

    /**
     * 拼进系统提示的技能段落：始终含目录清单；[injectBodies] 里的技能附正文。
     * 单技能正文截断 4000 字符，总量由调用方控制（建议 injectBodies 不超过 3 个）。
     */
    fun promptSection(skills: List<WorkspaceSkill>, injectBodies: List<WorkspaceSkill>): String {
        if (skills.isEmpty()) return ""
        return buildString {
            appendLine("[工作区 Skills]")
            appendLine("可用技能（.silk/skills/）：")
            for (skill in skills) {
                appendLine("- ${skill.name}（${skill.dirName}）：${skill.description}")
            }
            for (skill in injectBodies) {
                appendLine()
                appendLine("## 技能：${skill.name}")
                appendLine(skill.body.take(4000))
            }
        }.trim()
    }
}
