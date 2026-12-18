# SilkAgent

**A 120Hz Native Android AI & Agent Client — Zero WebView, Built with Kotlin & Jetpack Compose.**

**极度丝滑的 120Hz 原生 Android AI 与 Agent 客户端——零 WebView，纯 Kotlin + Jetpack Compose 打造。**

---

## Why SilkAgent? / 为什么做 SilkAgent？

Many mobile AI clients wrap heavy desktop web UIs inside an Android WebView, leading to sluggish keyboard popups, high RAM usage, and frame drops on 3K 120Hz tablets and phones.

**SilkAgent** is built 100% natively from the ground up with five strict 120Hz engineering rules:

1. **Zero-Recomposition Typing (`TextFieldState`)**: Typing in `SilkComposer` never triggers recomposition of the chat transcript or toolbar.
2. **32ms SSE Stream Coalescing**: Incoming tokens (including DeepSeek `reasoning_content` & Claude `thinking_delta`) are buffered and flushed smoothly so scrolling stays locked at 120Hz during fast generation.
3. **Zero-WebView Native Markdown Engine**: Incremental block/inline Markdown & fenced code block renderer with one-tap copy, gracefully handling unclosed code blocks mid-stream.
4. **Graded Frosted Glass**: Hardware-accelerated Android 12+ `RenderEffect` blur is applied **only** to modal backdrops (Settings overlay), keeping the chat scroll region at **0 blur cost**.
5. **Tablet-First Adaptive Split Layout**: Persistent sleek sidebar + centered reading column on tablets (`>= 840dp`), gesture drawer on phones (`< 840dp`), with automatic high-refresh-rate mode selection.

---

## Features (V0.1)

- **Multi-Provider Native SSE Streaming**:
  - **DeepSeek** (`deepseek-reasoner` with collapsible live Thinking Card, `deepseek-chat`)
  - **OpenAI** (`gpt-4o`, `o3-mini`, etc.)
  - **Anthropic Claude** (native Messages SSE protocol + thinking blocks)
  - **Local / Custom OpenAI-Compatible Engines** (Ollama, vLLM, local `127.0.0.1` Agent gateways)
- **Extensible `AgentTransport` Abstraction**: Ready for MCP servers, tool-call approvals, and local/remote Agent bridges in V0.2+.
- **Local Room SQLite Storage**: Instant session switching, pinning, search, and cascade delete.
- **GitHub Actions CI**: Every push runs JVM unit tests and automatically compiles downloadable Debug & Release APKs.

---

## Architecture / 目录架构

```text
SilkAgent/
├── .github/workflows/android-build.yml   # CI: JVM unit tests + auto APK build & tag release
├── app/src/main/java/dev/silkagent/app/
│   ├── MainActivity.kt                   # Edge-to-edge, 120Hz display mode, adaptive tablet/phone layout
│   ├── SilkAgentApp.kt                   # Lightweight manual DI graph
│   ├── core/
│   │   ├── model/ChatModels.kt           # @Immutable domain models & provider presets
│   │   ├── database/SilkDatabase.kt      # Room SQLite entities, DAOs & ChatRepository
│   │   ├── settings/SettingsStore.kt     # DataStore Preferences persistence
│   │   ├── transport/AgentTransport.kt   # OpenAI-compatible & Anthropic native SSE transports
│   │   └── markdown/SilkMarkdownParser.kt# Pure-Kotlin incremental Markdown parser
│   └── ui/
│       ├── theme/SilkTheme.kt            # Minimalist dark/light glass palette & typography
│       ├── markdown/SilkMarkdownView.kt  # Native Compose Markdown + code copy cards
│       ├── chat/ChatViewModel.kt         # 32ms stream coalescing + state orchestration
│       ├── chat/ChatComponents.kt        # 120Hz LazyColumn, ThinkingCard, ToolCallCard, SilkComposer
│       ├── sidebar/SidebarPanel.kt       # Search, pin, delete & session switching
│       └── settings/SettingsDialog.kt    # Frosted modal settings & provider presets
└── app/src/test/                         # JVM unit tests for Markdown & SSE parsers
```

---

## Quick Start / 如何编译出 APK

### Option 1: GitHub Actions (Recommended — No Local Android SDK Needed)
1. Create a new empty repository named `SilkAgent` on GitHub.
2. Push this repo:
   ```bash
   git remote add origin https://github.com/shuo67713-stack/SilkAgent.git
   git push -u origin main
   ```
3. Open the **Actions** tab on GitHub → wait ~2 minutes → download **`SilkAgent-debug-apk`** or **`SilkAgent-release-apk`** directly to your phone/tablet and install!
4. Tag a release (e.g. `git tag v0.1.0 && git push --tags`) to automatically publish a GitHub Release with attached APKs.

### Option 2: Local Android Studio / Gradle
```bash
gradle testDebugUnitTest assembleDebug
```

---

## Roadmap
- **V0.1** (Current): 120Hz native chat, DeepSeek/OpenAI/Claude/Local SSE, Thinking Card, native Markdown, Room persistence, adaptive tablet/phone frosted UI, GitHub Actions APK CI.
- **V0.2**: Multimodal image/file attachments, FTS5 full-text message search, message fork/regenerate, encrypted keystore API keys.
- **V0.3**: Pluggable MCP (Model Context Protocol) client, interactive Tool Call approval sheets, local Agent Bridge adapter, in-place Android live task notifications.

## License
[MIT](LICENSE)
