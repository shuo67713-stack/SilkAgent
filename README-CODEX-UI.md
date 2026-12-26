# SilkCode v0.1 — UI 参考 Codex 的安卓 APP（我们自己的）

老大 2026-12-25 定：做一个类似于 Codex 的可安装 APP，UI 参考 Codex，要源码。
底子是我们自己的 SilkAgent（MIT，Kotlin + Jetpack Compose），clean-room 借 Codex
的界面布局思路，不抄 AiCode / Sozoro 代码。APP 名 **SilkCode**，包名保持
`dev.silkagent.app` 不变（改包名要动 Room/DataStore/Shizuku authority 等一串，
v0.1 先不改；与旧 SilkAgent 同包名，安装是覆盖升级，versionCode 已升到 8）。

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
- **终端页签是只读信息面板**：显示工作区路径、文件数/总大小、APP 版本、包名、
  当前审批模式。**v0.1 不在这里执行任意 shell**，命令执行待接审批后的受限通道。

## 哪些待接（不假装）

- 文件编辑、Git（status/diff/commit/push）、本地 Linux 终端：未接。
  接口层在 `core/codex/CodexRepositories.kt`，实现待做（JGit 候选）。
- 远程模式（扫码配对电脑 Bridge 遥控 Codex/Claude Code）：未接，只有模型与接口。
- 工作区导入外部项目（SAF 授权目录）：未接，目前只有 APP 私有目录。
- 旧版特权终端 UI（`PrivilegeTerminalView`）代码还在仓里，但 v0.1 已从
  终端页签摘下，不再暴露任意命令入口；用户在对话里手动敲的 `/shell` 斜杠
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
