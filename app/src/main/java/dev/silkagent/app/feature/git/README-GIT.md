# Git 全套模块（feature/git）整合说明

Codex 对齐：克隆 / status / diff / 分支切换与新建 / add / commit / push /
pull / GitHub PR 创建。实现路线 **JGit**（纯 Java，不依赖系统 git，安卓可用）。

## 文件

- `GitModels.kt`：模型、写操作枚举、审批闸门接口与三档判定、凭据（toString 打码）
- `GitLogic.kt`：纯逻辑（远程地址解析、目录名清洗、路径围栏、分支名校验），可单测
- `GitRepository.kt`：JGit 实现，读不拦截、写全过审批闸门
- `GitHubApi.kt`：GitHub REST 创建 PR（OkHttp + kotlinx-serialization，均为现有依赖）
- `GitPanel.kt`：自包含 Compose 面板（状态/分支/提交/推送/拉取/克隆/PR）
- 单测：`app/src/test/java/dev/silkagent/app/feature/git/GitLogicTest.kt`

## 整合者要做的（本模块未改任何现有文件）

1. `app/build.gradle.kts` dependencies 加：
   ```kotlin
   implementation("org.eclipse.jgit:org.eclipse.jgit:6.10.0.202406032230-r")
   ```
   选 6.10 理由：6.x 基线 Java 11，与安卓 API 26+ 兼容性最好；7.x 要求
   Java 17，ART 上风险高。传递依赖 JavaEWAH、slf4j-api 可直接进 APK；
   SSH/GPG 为可选依赖，本模块只走 HTTPS，不引入。
   若 packaging 报重复文件，在现有 `packaging.resources.excludes` 里补
   `/META-INF/DEPENDENCIES`、`/META-INF/NOTICE*`、`/META-INF/LICENSE*`。
   release 开了 R8：`proguard-rules.pro` 建议加
   `-keep class org.eclipse.jgit.** { *; }`（JGit 有 ServiceLoader/反射面），
   编译验证后再按需收窄。
2. 导航接线：MainActivity 页签加「Git」一项，调用
   `GitPanel(workspaceDir = File(filesDir, "workspace"), approvalMode = 当前模式)`。
   页签枚举在 `core/model/ChatModels.kt`，按现有页签表加一项即可。
3. Agent 工具层（可选，第二步）：KernelToolBus 加 `git_status`（读）/
   `git_commit` / `git_push`（写）工具，写类登记进 `isWriteTool`，
   闸门回调接现有审批卡，语义与 `workspace_write` 一致。
4. token 持久化（可选）：面板内 token 只存内存；要记住走设置层加密存储，
   不要明文进 DataStore。

## 边界（如实标注）

- 只支持 HTTPS 远程（公开仓免凭据，私有仓/PR 用用户自填 token）；SSH 未接。
- 未跟踪文件不进 git diff（与桌面 git 一致），状态列表单独标 U。
- pull 冲突只报告不自动解；push 被拒（non-fast-forward）明示报错。
- 本机无编译器：本模块未经编译/真机验证，不确定点见交付报告。
