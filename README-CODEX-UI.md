# SilkCode v1.0 — UI 参考 Codex 的安卓 APP（我们自己的）

老大 2026-12-25 定：做一个类似于 Codex 的可安装 APP，UI 参考 Codex，要源码。
底子是我们自己的 SilkAgent（MIT，Kotlin + Jetpack Compose），clean-room 借 Codex
的界面布局思路，不抄 AiCode / Sozoro 代码。APP 名 **SilkCode**，包名保持
`dev.silkagent.app` 不变（改包名要动 Room/DataStore/Shizuku authority 等一串，
v0.1 先不改；与旧 SilkAgent 同包名，安装是覆盖升级，versionCode 已升到 8）。

## v1.0 全量整合（Codex 有的都得有，一起做）

- **Git 页签**：JGit 克隆/status/diff/分支/提交/推送/pull + GitHub API 提 PR，
  写操作走审批三档（只读拒绝、请求批准弹确认）。token 只存面板内存。
- **计划模式**：Composer「计划」开关或 `/plan 目标`，先出计划、批准卡批准后执行。
- **斜杠命令全量**：/plan /model /approval /diff /files /terminal /new /search
  /agent /skills /mcp /task /mem /fetch /shell /help，Composer 输入 / 有补全。
- **Skills**：workspace/.silk/skills/*/SKILL.md 自动扫描，相关技能正文注入系统提示。
- **MCP**：「平台」页签配置 Streamable HTTP 服务器，发消息前拉工具列表自动挂载，
  mcp_ 工具走审批闸门。未联调。
- **子代理**：subagent_run 工具 + /agent 命令，独立子任务返回结论。
- **联网搜索**：web_search 工具 + /search，DuckDuckGo 免 Key 或自有端点（平台页签配）。
- **平台页签**：检查点快照/恢复、并行工作区副本/合并、自动化定时（AlarmManager
  +开机重排，到点通知）、远程 Bridge（ws/wss 配对下发，服务端按契约自备）、
  MCP/搜索配置。
- **通知**：任务完成、需要审批发本地通知。**语音**：Composer 麦克风听写回填。
- versionName 1.0.0 / versionCode 10。未验：MCP 未联调、JGit/语音/通知/自动化
  真机未验、远程需服务端、云端沙盒为等价替代（Actions/Bridge）。

## v0.2 新增（功能优化）

- **模型文件工具**：`workspace_list` / `workspace_read` / `workspace_write`，限定
  filesDir/workspace（路径穿越拦截）；write 走审批三档，写入自动生成 unified diff
  到 `.silkcode/last-change.patch`，Diff 页签优先显示。注意：工具调用目前只有
  OpenAI 兼容协议带 tools，Responses/Anthropic 协议暂不带（底子现状）。
- **终端真执行（受限）**：cwd 固定工作区，/system/bin/sh -c，15 秒超时、输出截断、
  显示退出码；只读拒绝、请求批准弹确认、完全访问直接跑。不做 root、不支持交互式会话。
- **文件页签可编辑**：编辑保存（同样生成 patch）、新建文件、删除（二次确认）；
  二进制/>512KB 只预览不可编辑。
- **推理强度**：Composer「推理·默认/低/中/高」轮换，持久化；Responses 带
  reasoning.effort，OpenAI 兼容仅对 o1/o3/o4/gpt-5/codex 类模型带 reasoning_effort，
  Anthropic 暂不带（thinking 待接）。默认不带参。
- **AGENTS.md**：工作区根目录有 AGENTS.md 就自动拼进系统提示（上限 8000 字），没有跳过。
- 功能对齐清单见根目录 `CODEX-PARITY.md`。versionName 0.2.0 / versionCode 9。

## 界面（Codex 式布局）

- **左侧栏**：品牌 SilkCode、「+ 新建任务」、搜索入口、项目分组下的任务线程列表
  （复用现有会话系统，置顶/删除/搜索都是真的）；平板宽屏常驻，手机抽屉。
- **中间任务区**：顶部任务标题 + 审批模式 + 模型徽标；消息与工具调用时间线
  （现有 SilkChatList，工具调用卡、思考卡、流式输出都是真的）。
- **底部 Composer**：输入框、附件 +、审批模式选择、模型名选择、发送/停止。
- **页签**：任务 / 文件 / Diff / 终端 / 轨迹 /（插件门控的任务看板、上下文、远程、记忆）。

## 哪些是真的

- **对话真能发**：复用现有 ChatViewModel + AgentTransport（OpenAI 兼容 /
  OpenAI Responses / Anthropic SSE 流式），BYOK 自带 Key。
- **审批三档真拦截**（默认「请求批准」）：闸门在 `KernelToolBus`——
  - 只读：写类工具（`shell_exec`、`plugin_cli_*`、`task_add`、`memory_save`）
    直接拒绝，不弹卡、不执行，拒绝结果回给模型；
  - 请求批准：写类工具先弹审批卡，批准才执行；
  - 完全访问：不拦截。
  读类工具（`web_fetch`、`device_snapshot`、插件 HTTP 工具）三档都可直接跑。
  模式选择在 Composer 左下角（点击轮换），当前模式在 Composer 与顶栏明示，
  并持久化到设置（DataStore）。
- **文件页签真读文件**：列 APP 私有工作区 `filesDir/workspace` 的真实文件树，
  点开看文本内容（512KB 预览上限，路径穿越已拦截）。首次打开自动建目录并放
  一个 `README.md` 示例文件。
- **Diff 页签真解析**：工作区里有 `.patch` / `.diff` 文件就用
  `UnifiedDiffParser` 解析渲染（多文件可切换）；没有则显示空状态说明，
  点「看示例 diff」看一段明确标注的示例。
- **终端页签受限真执行**：见上方 v0.2 新增。

## 哪些待接（不假装）

- 本地 Linux 容器交互式终端：未接（现为受限 sh 执行）。
- 远程 Bridge 服务端：客户端已接，服务端需按 RemoteBridgeProtocol 契约自备。
- 工作区导入外部项目（SAF 授权目录）：未接，目前只有 APP 私有目录。
- 旧版特权终端 UI（`PrivilegeTerminalView`）代码还在仓里，已从
  终端页签摘下；用户在对话里手动敲的 `/shell` 斜杠
  指令是既有功能（用户本人触发），不在审批闸门范围内。

## 不内置 Key / 端点

出厂无任何 Key、无预设端点（服务商预设的 baseUrl 全为空）。填自己的：
打开 APP → 左侧栏「模型与引擎」（或顶栏模型徽标）→ 选协议
（OpenAI 兼容 / OpenAI Responses / Anthropic）→ 填 Base URL、API Key、模型名 → 保存。
Key 只存在本机 DataStore，不进源码、不进日志。

## 怎么编 APK（GitHub Actions）

本机无 Java/Android SDK，APK 走云端：

1. 把源码推到 GitHub 仓库（本版计划：`shuo67713-stack/SilkAgent` 的
   `silkcode-v0.1` 分支，不碰 main）。
2. 仓库 Actions 页选 **Android CI & APK Build** → **Run workflow** →
   分支选 `silkcode-v0.1`（push 到非 main 分支不会自动触发，必须手动 dispatch）。
3. 构建跑 `testDebugUnitTest` + `assembleDebug assembleRelease`，
   产物 artifact：`SilkAgent-debug-apk` / `SilkAgent-release-apk`（workflow 文件未改，artifact 名沿用底子）。
   release 目前用 debug 签名（`signingConfig = debug`），可直接安装试用；
   正式分发前再换正式 keystore（放 Actions secrets，不进聊天/文件）。

本地有 Android Studio 时也可直接 `gradle testDebugUnitTest assembleDebug`。

## 主要改动文件（相对 route-b 底子）

- 新增 `ui/codex/CodexPanels.kt`：文件 / Diff / 终端信息三面板。
- `MainActivity.kt`：文件/Diff/终端页签接进主界面，标题改「任务」。
- `core/model/ChatModels.kt`：页签表（任务/文件/Diff/终端内置）、
  审批枚举改 Codex 三档、默认请求批准。
- `core/kernel/KernelToolBus.kt` + `ui/chat/ChatViewModel.kt`：只读拒绝 /
  请求批准弹卡的真闸门。
- `ui/sidebar/SidebarPanel.kt`：品牌 SilkCode、新建任务、项目、搜索任务。
- `core/codex/CodexModels.kt`：ApprovalMode 标签对齐三档。
- `strings.xml` / `app/build.gradle.kts`：APP 名 SilkCode，versionName 0.1.0，
  versionCode 8。workflow 文件未改动。
- 单测同步：`KernelToolBusTest`、`SilkKernelTest`。

许可证：MIT（见 LICENSE），与底子 SilkAgent 一致。
