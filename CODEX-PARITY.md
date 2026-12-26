# Codex 功能对齐清单（v1.0 全量整合，2026-12-25）

老大标准：Codex 有的都得有，一起做。状态：已有 / 部分 / 等价替代。
依赖 OpenAI 云端沙盒/账号体系的功能只能等价替代（BYOK/远程 Bridge/GitHub Actions），不冒充已具备。
未验项：本机无编译器，全部靠 GitHub Actions 编译验证；MCP 未联调、JGit 真机未验、
远程协议需服务端按 RemoteBridgeProtocol 契约实现、语音/通知/自动化真机未验。

| 功能 | 现状 |
|---|---|
| 项目/仓库 | 部分：APP 私有工作区 + Git 克隆（JGit）；SAF 导入外部目录未接 |
| 任务线程 | 已有：会话列表/搜索/置顶 |
| 计划模式 | 已有：Composer 开关 + /plan，先出计划、批准卡批准后执行 |
| 工具时间线 | 已有：工具卡/思考卡/流式 |
| 文件编辑 | 已有：模型 workspace_write + 文件页签编辑/新建/删除 |
| Diff 审查 | 部分：自动 patch + 渲染 + Git diff；行内评论回给模型未接 |
| 终端 | 部分：受限 sh 真执行（审批联动）；交互式会话需本地 Linux 容器，未接 |
| Git 状态/分支/提交/推送/PR | 已有：JGit 全套 + GitHub API 提 PR（Git 页签，写操作走审批三档） |
| 审批与沙盒三档 | 已有：只读/请求批准/完全访问真拦截（含 mcp_/subagent_run） |
| 模型与推理强度 | 已有：多服务商 BYOK + 推理低/中/高 |
| 图片/文件附件 | 已有 |
| 斜杠命令 | 已有：/plan /model /approval /diff /files /terminal /new /search /agent /skills /mcp /task /mem /fetch /shell /help |
| AGENTS.md 项目指令 | 已有：工作区 AGENTS.md 自动注入 |
| Skills | 已有：.silk/skills/*/SKILL.md 扫描、相关性注入、/skills 列表 |
| MCP/插件 | 已有：Streamable HTTP MCP 客户端（平台页签配置，工具自动挂载，走审批）；未联调 |
| 子代理 | 已有：subagent_run 工具 + /agent 命令（纯推理子任务） |
| 联网搜索 | 已有：web_search 工具 + /search（DuckDuckGo 免 Key 或自有端点） |
| 记忆 | 已有：本地长期记忆 |
| 自动化/定时任务 | 已有：AlarmManager 定时 + 开机重排（平台页签创建）；到点通知带指令 |
| 通知 | 已有：任务完成/需要审批本地通知 |
| 语音输入 | 已有：Composer 麦克风，系统语音识别回填输入框 |
| 远程遥控 | 部分：Bridge WebSocket 客户端已接（平台页签填地址配对下发）；服务端需按契约自备 |
| 云端任务 | 等价替代：GitHub Actions 远程编译 + 远程 Bridge；无 OpenAI 云沙盒 |
| 检查点/撤销 | 已有：工作区快照/恢复/删除（平台页签，恢复前自动快照） |
| 工作树并行 | 已有：并行副本创建/合并回主工作区（冲突保留两份） |
| 代码审查 | 部分：Diff 页签人工看 + 子代理审查；/review 专用命令未接 |
