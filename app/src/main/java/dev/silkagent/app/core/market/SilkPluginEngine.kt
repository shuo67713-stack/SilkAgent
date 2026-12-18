package dev.silkagent.app.core.market

import android.content.Context
import androidx.compose.runtime.Immutable
import dev.silkagent.app.core.model.AppSettings
import dev.silkagent.app.core.model.ChatMessage
import dev.silkagent.app.core.model.CustomPluginSpec
import dev.silkagent.app.core.model.CustomThemePack
import dev.silkagent.app.core.model.MarketIndexSource
import dev.silkagent.app.core.model.MessageRole
import dev.silkagent.app.core.model.ProviderConfig
import dev.silkagent.app.core.model.StreamChunk
import dev.silkagent.app.core.privilege.PrivilegeBridge
import dev.silkagent.app.core.transport.AgentTransport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Locale
import java.util.PriorityQueue
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private suspend fun <T> Call.awaitMappedResponse(transform: (Response) -> T): T =
    suspendCancellableCoroutine { continuation ->
        val call = this
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (continuation.isActive) runCatching { continuation.resumeWithException(e) }
            }

            override fun onResponse(call: Call, response: Response) {
                try {
                    val value = response.use(transform)
                    if (continuation.isActive) runCatching { continuation.resume(value) }
                } catch (t: Throwable) {
                    if (continuation.isActive) runCatching { continuation.resumeWithException(t) }
                }
            }
        })
    }

private suspend fun <T> runCatchingCancellable(block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (t: Throwable) {
    Result.failure(t)
}

private fun java.io.Reader.readPrefix(limit: Int): String = buildString {
    val buffer = CharArray(minOf(8192, limit))
    while (length < limit) {
        val read = this@readPrefix.read(buffer, 0, minOf(buffer.size, limit - length))
        if (read <= 0) break
        append(buffer, 0, read)
    }
}

private fun InputStream.copyToLimited(output: FileOutputStream, maxBytes: Long) {
    val buffer = ByteArray(32 * 1024)
    var copied = 0L
    while (true) {
        val count = read(buffer)
        if (count < 0) break
        copied += count
        require(copied <= maxBytes) { "响应超过 ${maxBytes / 1024 / 1024}MB 限制" }
        output.write(buffer, 0, count)
    }
}

private fun replaceCatalogCache(source: File, target: File) {
    target.parentFile?.mkdirs()
    try {
        Files.move(
            source.toPath(),
            target.toPath(),
            StandardCopyOption.REPLACE_EXISTING,
            StandardCopyOption.ATOMIC_MOVE,
        )
    } catch (_: AtomicMoveNotSupportedException) {
        Files.move(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }
}

private fun JsonElement?.asIntOrNull(): Int? = runCatching {
    this?.jsonPrimitive?.contentOrNull?.toIntOrNull()
}.getOrNull()

enum class MarketSortMode(val label: String) {
    HOT("综合热度"),
    STARS("最多 Star"),
    DOWNLOADS("最多下载"),
    LATEST("最新收录"),
}

enum class PluginAdapterBadge(val label: String) {
    SILK_NATIVE("Silk 原生"),
    THEME_AUTO("主题自动编译"),
    SKILL_AUTO("Skill 直装"),
    TOOL_AUTO("工具直装"),
    DSH_PACKAGE("DSH 插件包"),
}

@Immutable
data class CommunityPluginEntry(
    val id: String,
    val name: String,
    val owner: String,
    val url: String,
    val page: String = "",
    val categories: List<String> = emptyList(),
    val descZh: String = "",
    val descEn: String = "",
    val npm: String = "",
    val version: String = "",
    val stars: Int = 0,
    val downloads: Int = 0,
    val capabilities: List<String> = emptyList(),
    val capabilityRedLines: List<String> = emptyList(),
    val installCommand: String = "",
    val added: String = "",
    val sourceLabel: String = "DSH 社区目录",
) {
    val displayDescription: String
        get() = descZh.ifBlank { descEn.ifBlank { "暂无简介" } }

    val adapterBadge: PluginAdapterBadge
        get() = when {
            categories.contains("theme") -> PluginAdapterBadge.THEME_AUTO
            categories.contains("skill") || categories.contains("docs") -> PluginAdapterBadge.SKILL_AUTO
            categories.contains("tools") || categories.contains("workflow") || categories.contains("memory") -> PluginAdapterBadge.TOOL_AUTO
            else -> PluginAdapterBadge.DSH_PACKAGE
        }
}

@Immutable
data class MarketCatalogState(
    val isLoading: Boolean = false,
    val plugins: List<CommunityPluginEntry> = emptyList(),
    val categories: Map<String, String> = DEFAULT_CATEGORIES,
    val totalCount: Int = 0,
    val updatedAt: String = "",
    val loadedFrom: String = "",
    val loadDurationMs: Long = 0L,
    val errorMessage: String? = null,
) {
    companion object {
        val DEFAULT_CATEGORIES: Map<String, String> = linkedMapOf(
            "ui" to "UI 增强",
            "tools" to "工具与能力",
            "skill" to "技能包",
            "theme" to "主题与外观",
            "model" to "模型与接入",
            "memory" to "记忆",
            "workflow" to "工作流与自动化",
            "session" to "会话与消息",
            "dev" to "开发与运行时",
            "browser" to "浏览器与网页",
            "vision" to "视觉与多模态",
            "voice" to "语音与音频",
            "docs" to "文档与渲染",
            "notify" to "通知与集成",
            "security" to "安全与权限",
            "remote" to "远程与移动端",
            "git" to "Git 与评审",
            "usage" to "用量与计费",
            "agi" to "AGI 探索",
            "identity" to "身份与通信",
            "fun" to "娱乐",
        )
    }
}

@Immutable
data class AiPluginRecommendation(
    val plugin: CommunityPluginEntry,
    val reason: String,
)

@Immutable
data class PluginInstallResult(
    val success: Boolean,
    val spec: CustomPluginSpec? = null,
    val compiledTheme: CustomThemePack? = null,
    val message: String,
    val detailLines: List<String> = emptyList(),
)

@Immutable
data class MarketDiagnosticsReport(
    val catalogStatus: String,
    val catalogCount: Int,
    val networkRoute: String,
    val installedNativeCount: Int,
    val installedCommunityCount: Int,
    val compiledThemeCount: Int,
    val diskUsageKb: Long,
    val localNodePath: String?,
    val localDshPath: String?,
    val capabilityAudit: List<Pair<String, List<String>>>,
    val sanitizedLog: String,
)

data class OfficialSkillPackPreset(
    val id: String,
    val slug: String,
    val name: String,
    val shortName: String,
    val summary: String,
    val category: String,
    val slashCommand: String,
    val recommended: Boolean = true,
) {
    val githubTreeUrl: String
        get() = "https://github.com/shuo67713-stack/SilkAgent/tree/main/skills/$slug"
    val jsonManifestUrl: String
        get() = "https://cdn.jsdelivr.net/gh/shuo67713-stack/SilkAgent@main/skills/$slug/silk-plugin.json"
    val githubRawManifestUrl: String
        get() = "https://raw.githubusercontent.com/shuo67713-stack/SilkAgent/main/skills/$slug/silk-plugin.json"
}

data class GitHubSkillChannel(
    val id: String,
    val title: String,
    val subtitle: String,
    val repoUrl: String,
    val installTarget: String,
    val badge: String,
)

@Serializable
data class MarketBackupPayload(
    val schema: String = "silkagent-market-backup/v1",
    val exportedAt: Long = System.currentTimeMillis(),
    val activeThemeId: String = "auto",
    val enabledPlugins: List<String> = emptyList(),
    val customPlugins: List<CustomPluginSpec> = emptyList(),
    val customThemes: List<CustomThemePack> = emptyList(),
    val favoritePluginIds: List<String> = emptyList(),
    val pluginNotes: Map<String, String> = emptyMap(),
    val pluginGroups: Map<String, String> = emptyMap(),
    val marketSources: List<MarketIndexSource> = emptyList(),
)

@Serializable
private data class RawLocalizedText(
    val zh: String? = null,
    val en: String? = null,
)

@Serializable
private data class RawPluginItem(
    val name: String = "",
    val owner: String = "",
    val url: String = "",
    val page: String = "",
    val title: String = "",
    val homepage: String = "",
    val category: JsonElement? = null,
    val description: RawLocalizedText? = null,
    val npm: String? = null,
    val version: String? = null,
    val stars: JsonElement? = null,
    val downloads: JsonElement? = null,
    val capabilities: List<String>? = null,
    val capabilityRedLines: List<String>? = null,
    val install: String? = null,
    val added: String? = null,
    val repository: JsonObject? = null,
    val metadata: JsonObject? = null,
)

// Decode one entry at a time: retaining a JsonArray for the entire 16k-entry
// registry alongside the converted entries increases peak memory. Consume a bad
// entry in full before skipping it so the next item remains readable.
private object CatalogItemSerializer : KSerializer<RawPluginItem> {
    private val delegate = RawPluginItem.serializer()
    override val descriptor = delegate.descriptor
    override fun serialize(encoder: Encoder, value: RawPluginItem) = delegate.serialize(encoder, value)
    override fun deserialize(decoder: Decoder): RawPluginItem {
        val source = decoder as JsonDecoder
        val item = source.decodeJsonElement()
        return try {
            source.json.decodeFromJsonElement(delegate, item)
        } catch (_: Exception) {
            RawPluginItem()
        }
    }
}

@Serializable
private data class RawCatalogDoc(
    val name: String? = null,
    val updated: String? = null,
    val count: JsonElement? = null,
    val categories: Map<String, RawLocalizedText>? = null,
    val plugins: List<@Serializable(with = CatalogItemSerializer::class) RawPluginItem>? = null,
    val data: RawCatalogInner? = null,
)

@Serializable
private data class RawCatalogInner(
    val updated: String? = null,
    val count: JsonElement? = null,
    val categories: Map<String, RawLocalizedText>? = null,
    val plugins: List<@Serializable(with = CatalogItemSerializer::class) RawPluginItem>? = null,
)

@Serializable
private data class SilkPluginJsonManifest(
    val id: String = "",
    val name: String = "",
    val description: String = "",
    val version: String = "1.0.0",
    val author: String = "",
    val category: String = "tools",
    val kind: String = "skill",
    val endpointUrl: String = "",
    val httpMethod: String = "GET",
    val shellCommandTemplate: String = "",
    val slashCommand: String = "",
    val skillPrompt: String = "",
    val capabilities: List<String> = emptyList(),
)

/**
 * SilkAgent's independent native Plugin Market & Universal Adaptive Runtime Engine:
 * - Connects directly to the public DSH community catalog (CC0-1.0) + user custom catalogs
 * - Downloads real npm tarballs (.tgz) and GitHub repo archives directly onto device storage
 * - Auto-compiles CSS/JSON theme plugins into native 120Hz SilkPalette themes (zero adaptation wait)
 * - Auto-mounts SKILL.md / prompts / README as live Agent Skills & slash commands
 * - Auto-registers HTTP / Shell / CLI tools into KernelToolBus
 * - Supports local Node / DSH runtime bridge when installed on the device
 */
class SilkPluginEngine private constructor(
    private val cacheDirectory: () -> File,
    private val filesDirectory: () -> File,
    private val bridge: () -> PrivilegeBridge,
    private val httpClient: OkHttpClient,
) {
    constructor(context: Context, privilegeBridge: PrivilegeBridge, httpClient: OkHttpClient = defaultMarketClient()) :
        this({ context.cacheDir }, { context.filesDir }, { privilegeBridge }, httpClient)

    internal constructor(directory: File, client: OkHttpClient) :
        this({ directory }, { directory }, { error("No privilege bridge in isolated storage tests") }, client)

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        prettyPrint = true
        encodeDefaults = true
    }

    private val pluginsRootDir: File
        get() = File(filesDirectory(), "silk-plugins").apply { mkdirs() }

    private val catalogCacheFile: File
        get() = File(cacheDirectory(), "silk_community_catalog.json")
    private val officialSkillCacheFile: File
        get() = File(cacheDirectory(), "silk_official_skill_registry.json")

    private val _catalogState = MutableStateFlow(MarketCatalogState())
    val catalogState: StateFlow<MarketCatalogState> = _catalogState.asStateFlow()
    private val catalogLoadMutex = Mutex()
    private val installMutex = Mutex()
    private data class CatalogKey(val region: String, val sources: List<MarketIndexSource>)
    private var loadedKey: CatalogKey? = null
    @Volatile private var catalogLoadGeneration = 0L
    private var lastNetworkGeneration = 0L

    suspend fun loadCatalog(
        region: String = "china",
        extraSources: List<MarketIndexSource> = emptyList(),
        forceRefresh: Boolean = false,
    ): MarketCatalogState {
        val generation = catalogLoadGeneration
        val key = CatalogKey(region, extraSources.filter { it.enabled && it.url.isNotBlank() }.distinctBy { it.url.trim() })
        catalogLoadMutex.lock()
        val previous = _catalogState.value
        try {
            if (key == loadedKey) {
                if (!forceRefresh && previous.plugins.isNotEmpty() && previous.errorMessage == null) return previous
                if (lastNetworkGeneration > generation || (!forceRefresh && catalogLoadGeneration > generation)) return previous
            }
            val existing = if (key == loadedKey) previous else MarketCatalogState()
            _catalogState.value = existing.copy(isLoading = true, errorMessage = null)
            val loaded = withContext(Dispatchers.IO) { loadCatalogLocked(key, forceRefresh, existing) }
            loadedKey = key
            _catalogState.value = loaded
            catalogLoadGeneration++
            if (forceRefresh) lastNetworkGeneration = catalogLoadGeneration
            return loaded
        } catch (failure: Throwable) {
            // A cancelled refresh must not leave the settings page spinning or
            // publish a partially merged catalog to another waiting caller.
            _catalogState.value = previous
            throw failure
        } finally {
            catalogLoadMutex.unlock()
        }
    }

    private suspend fun readSource(
        cache: File, urls: List<Pair<String, String>>, label: String, forceRefresh: Boolean,
        errors: MutableList<String>,
    ): MarketCatalogState? {
        fun readCache(): MarketCatalogState? {
            if (!cache.isFile || cache.length() !in 1L..MAX_CATALOG_BYTES) return null
            return try {
                cache.inputStream().buffered().use { parseCatalogStream(it, label) }.takeIf { it.plugins.isNotEmpty() }
            } catch (_: Exception) {
                null
            }
        }
        if (!forceRefresh) readCache()?.let { return it }
        for ((name, url) in urls) {
            currentCoroutineContext().ensureActive()
            val result = runCatchingCancellable {
                val request = Request.Builder().url(url)
                    .header("User-Agent", "SilkAgent/0.6 (Android)")
                    .header("Accept", "application/json").build()
                val temp = File.createTempFile("silk_catalog_", ".tmp", cacheDirectory())
                try {
                    httpClient.newCall(request).awaitMappedResponse { response ->
                        if (!response.isSuccessful) error("HTTP ${response.code}")
                        val body = response.body ?: error("空响应")
                        require(body.contentLength() <= MAX_CATALOG_BYTES)
                        temp.outputStream().use { body.byteStream().copyToLimited(it, MAX_CATALOG_BYTES) }
                    }
                    val parsed = temp.inputStream().buffered().use { parseCatalogStream(it, name) }
                    check(parsed.plugins.isNotEmpty())
                    currentCoroutineContext().ensureActive()
                    runCatching { replaceCatalogCache(temp, cache) }
                    parsed
                } finally {
                    temp.delete()
                }
            }
            result.getOrNull()?.let { return it }
        }
        val fallback = if (forceRefresh) readCache() else null
        errors += if (fallback == null) "$label 不可用" else "$label 刷新失败，已保留可用缓存"
        return fallback
    }

    private suspend fun loadCatalogLocked(
        key: CatalogKey, forceRefresh: Boolean, existing: MarketCatalogState,
    ): MarketCatalogState {
        val started = System.nanoTime()
        val errors = mutableListOf<String>()
        val cdn = "jsDelivr CDN" to "https://cdn.jsdelivr.net/npm/dsh-plugin-catalog/plugins.json"
        val origin = "DSH 社区源站" to "https://awesome-dsh-plugin.com/plugins.json"
        val primaryUrls = (if (key.region == "china") listOf(cdn, origin) else listOf(origin, cdn)) +
            ("jsDelivr 精简索引" to "https://cdn.jsdelivr.net/npm/dsh-plugin-catalog/index.json")
        val primary = readSource(catalogCacheFile, primaryUrls, "社区目录", forceRefresh, errors)
        val officialOrigin = "https://raw.githubusercontent.com/shuo67713-stack/SilkAgent/main/skills/registry.json"
        val officialCdn = "https://cdn.jsdelivr.net/gh/shuo67713-stack/SilkAgent@main/skills/registry.json"
        val officialUrls = if (key.region == "china") listOf(officialCdn, "https://gh-proxy.com/$officialOrigin", officialOrigin)
            else listOf(officialOrigin, officialCdn)
        val official = readSource(officialSkillCacheFile, officialUrls.map { "SilkAgent 官方 GitHub 技能库" to it },
            "官方 Skill 缓存", forceRefresh, errors)
        val plugins = linkedMapOf<String, CommunityPluginEntry>()
        val categories = LinkedHashMap(primary?.categories ?: MarketCatalogState.DEFAULT_CATEGORIES)
        official?.categories?.forEach { (id, title) -> categories.putIfAbsent(id, title) }
        official?.plugins?.forEach { plugins[it.id] = it }
        primary?.plugins?.forEach { plugins.putIfAbsent(it.id, it) }
        for (source in key.sources) {
            val url = source.url.trim()
            val id = java.util.UUID.nameUUIDFromBytes(url.toByteArray())
            val cache = File(cacheDirectory(), "silk_extra_$id.json")
            val extra = readSource(cache, listOf(source.name to url), source.name, forceRefresh, errors) ?: continue
            extra.categories.forEach { (category, title) -> categories.putIfAbsent(category, title) }
            extra.plugins.forEach { plugins[it.id] = it }
        }
        // With no disk space a last successful in-memory catalog is still useful.
        if (primary == null) existing.plugins.forEach { plugins.putIfAbsent(it.id, it) }
        return MarketCatalogState(
            plugins = plugins.values.toList(), categories = categories, totalCount = plugins.size,
            updatedAt = primary?.updatedAt ?: existing.updatedAt,
            loadedFrom = primary?.loadedFrom ?: official?.loadedFrom ?: existing.loadedFrom.ifBlank { "自定义索引源" },
            loadDurationMs = ((System.nanoTime() - started) / 1_000_000L).coerceAtLeast(1L),
            errorMessage = errors.takeIf { it.isNotEmpty() }?.joinToString("；"),
        )
    }

    internal fun parseCatalogStream(stream: InputStream, sourceLabel: String): MarketCatalogState =
        parseCatalogStreamWithJson(stream, sourceLabel, json)

    /**
     * Direct zero-wait adaptive installer:
     * 1. Downloads the real npm tarball (.tgz) or GitHub archive/files into filesDir/silk-plugins/<id>/
     * 2. Inspects package.json, silk-plugin.json, SKILL.md, README.md, *.css, theme*.json
     * 3. Automatically compiles CSS/JSON themes, mounts Skills & slash commands, and extracts callable tools!
     */
    suspend fun installCommunityPlugin(
        entry: CommunityPluginEntry,
        region: String = "china",
        onProgress: (String) -> Unit = {},
    ): PluginInstallResult = withContext(Dispatchers.IO) {
        installMutex.lock()
        try {
            val root = pluginsRootDir.canonicalFile
            val target = File(root, sanitizeDirName(entry.id))
            require(target.canonicalFile.parentFile == root && !Files.isSymbolicLink(target.toPath()))
            val staging = Files.createTempDirectory(root.toPath(), ".install-").toFile()
            try {
                val result = preparePlugin(entry, region, onProgress, staging, target)
                if (!result.success) return@withContext result
                currentCoroutineContext().ensureActive()
                val backup = File(root, ".prior-${java.util.UUID.randomUUID()}")
                if (target.exists()) check(target.renameTo(backup)) { "无法备份已安装插件" }
                if (!staging.renameTo(target)) {
                    if (backup.exists()) check(backup.renameTo(target)) { "旧插件保留在备份目录" }
                    error("无法保存插件")
                }
                if (backup.exists()) backup.deleteRecursively()
                result
            } finally {
                if (staging.exists()) staging.deleteRecursively()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            PluginInstallResult(false, message = "插件安装未完成，请检查下载与本地存储")
        } finally {
            installMutex.unlock()
        }
    }

    // Never let files left by a failed mirror satisfy the checks for the next candidate.
    private fun clearFailedExtraction(staging: File) {
        checkNotNull(staging.listFiles()).forEach { check(it.deleteRecursively()) }
    }

    private fun canReplacePlugin(installed: File, staged: File, fromArchive: Boolean, validTheme: Boolean): Boolean {
        if (!installed.isDirectory) return false
        // A raw fallback only knows a few fixed paths. It cannot replace a package with
        // a code entry point, nested assets or other files that were not fetched.
        val previous = installed.walkTopDown().onFail { _, error -> throw error }
        for (file in previous) {
            if (Files.isSymbolicLink(file.toPath())) return false
            if (file.isDirectory) continue
            val relative = file.relativeTo(installed)
            if (fromArchive && relative.parent == null && file.name in listOf("README.md", "README.zh.md")) continue
            val replacement = File(staged, relative.path)
            if (!replacement.isFile || (file.length() > 0 && replacement.length() == 0L)) return false
        }

        var hasPayload = false
        for (file in staged.walkTopDown().maxDepth(4).filter { it.isFile }) {
            val relative = file.relativeTo(staged)
            val name = file.name.lowercase(Locale.ROOT)
            when {
                name == "silk-plugin.json" -> {
                    val manifest = json.decodeFromString<SilkPluginJsonManifest>(file.readText())
                    val old = File(installed, relative.path)
                    if (old.isFile) {
                        val prior = json.decodeFromString<SilkPluginJsonManifest>(old.readText())
                        if (prior.skillPrompt.isNotBlank() && manifest.skillPrompt.isBlank()) return false
                        if (prior.endpointUrl.isNotBlank() && manifest.endpointUrl.isBlank()) return false
                        if (prior.shellCommandTemplate.isNotBlank() && manifest.shellCommandTemplate.isBlank()) return false
                    }
                    if (manifest.skillPrompt.isNotBlank() || manifest.endpointUrl.isNotBlank() ||
                        manifest.shellCommandTemplate.isNotBlank()) hasPayload = true
                }
                name == "skill.md" || (name.endsWith(".md") && !name.startsWith("readme") &&
                    relative.invariantSeparatorsPath.split('/').any { it == "skills" || it == "prompts" }) -> {
                    val text = file.bufferedReader().use { it.readPrefix(2400) }.trimStart()
                    if (text.isEmpty() || text.startsWith("<html", true) || text.startsWith("<!doctype html", true)) return false
                    hasPayload = true
                }
                name == "package.json" -> {
                    val pkg = json.parseToJsonElement(file.readText()).jsonObject
                    val bin = pkg["bin"]
                    val entries = if (bin is JsonObject) bin.values else listOfNotNull(bin)
                    for (entry in entries) {
                        val script = File(file.parentFile, entry.jsonPrimitive.content).canonicalFile
                        if (!script.toPath().startsWith(staged.toPath()) || !script.isFile || script.length() == 0L) return false
                        hasPayload = true
                    }
                }
                fromArchive && file.extension in listOf("js", "mjs", "cjs", "ts") && file.length() > 0 -> hasPayload = true
            }
        }
        return hasPayload || validTheme
    }

    private suspend fun preparePlugin(
        entry: CommunityPluginEntry, region: String, onProgress: (String) -> Unit,
        targetDir: File, destination: File,
    ): PluginInstallResult {
        val logs = mutableListOf<String>()
        var archiveFiles = 0
        var rawFiles = 0
        if (entry.npm.isNotBlank()) {
            onProgress("正在从 npm 镜像拉取 ${entry.npm}…")
            archiveFiles = downloadAndExtractNpmTarball(entry.npm, targetDir, region).getOrDefault(0)
            if (archiveFiles > 0) {
                logs += "已下载并解压 npm 包：${entry.npm}（$archiveFiles 个文件）"
            } else {
                clearFailedExtraction(targetDir)
                logs += "npm 拉取未命中，自动切换 GitHub 仓库下载"
            }
        }

        // A raw probe cannot discover resources in a subdirectory. Prefer the scoped archive.
        if (archiveFiles == 0) {
            extractGitHubOwnerRepo(entry.url)?.let { (owner, repo, subPath) ->
                onProgress("正在直连 GitHub 拉取 $owner/$repo…")
                archiveFiles = downloadAndExtractGitHubZip(owner, repo, subPath, targetDir, region)
                if (archiveFiles > 0) {
                    logs += "已下载并解压 GitHub 仓库源码（$archiveFiles 个文件）"
                } else {
                    onProgress("正在拉取插件核心文件（package.json / SKILL.md / CSS）…")
                    rawFiles = downloadKeyRawFilesFromGitHub(owner, repo, subPath, targetDir, region)
                    if (rawFiles > 0) logs += "已拉取 $rawFiles 个核心清单/文档/样式文件"
                }
            }
        }

        val downloadedFiles = archiveFiles + rawFiles
        onProgress("正在自动分析插件能力并挂载到运行引擎…")
        val synthesized = synthesizePluginFromDir(
            pluginId = entry.id,
            fallbackName = entry.name,
            fallbackDesc = entry.displayDescription,
            fallbackVersion = entry.version.ifBlank { "1.0.0" },
            fallbackAuthor = entry.owner,
            fallbackCategory = entry.categories.firstOrNull() ?: "tools",
            sourceUrl = entry.url,
            npmPackage = entry.npm,
            capabilities = entry.capabilities,
            dir = targetDir,
            destination = destination,
        )

        // Synthesized specs always have fallback text, even for an empty download.
        if (destination.exists()) {
            val complete = downloadedFiles > 0 && canReplacePlugin(
                destination, targetDir, fromArchive = archiveFiles > 0, validTheme = synthesized.compiledTheme != null,
            )
            if (!complete) {
                return PluginInstallResult(false, message = "下载不完整，已保留原有插件和技能", detailLines = logs)
            }
        }
        logs += synthesized.detailLines
        if (downloadedFiles == 0 && synthesized.spec != null) {
            logs += "已按元数据模式挂载 Skill 描述（离线或仓库私有）"
        }

        return PluginInstallResult(
            success = synthesized.spec != null,
            spec = synthesized.spec,
            compiledTheme = synthesized.compiledTheme,
            message = if (synthesized.compiledTheme != null) {
                "已安装「${entry.name}」并自动编译为主题皮肤"
            } else {
                "已安装「${entry.name}」并自动挂载（${synthesized.spec?.mountedAdapters?.joinToString(" · ").orEmpty()}）"
            },
            detailLines = logs,
        )
    }

    /**
     * Direct install from any GitHub repo/subfolder/blob URL, raw SKILL.md URL, npm package name, or silk-plugin.json URL!
     */
    suspend fun installFromDirectInput(
        rawInput: String,
        region: String = "china",
        onProgress: (String) -> Unit = {},
    ): PluginInstallResult = withContext(Dispatchers.IO) {
        val input = rawInput.trim()
        if (input.isEmpty()) {
            return@withContext PluginInstallResult(false, message = "请输入 GitHub 链接、SKILL.md 直链、npm 包名或 JSON 清单地址")
        }

        // Case 0: GitHub single-file blob URL -> expand to multi-mirror raw/jsDelivr URLs
        val blobTarget = extractGitHubBlobFile(input)
        if (blobTarget != null) {
            val (owner, repo, filePath) = blobTarget
            val mirrorUrls = buildGitHubRawUrls(owner, repo, filePath, region)
            if (filePath.endsWith(".json", ignoreCase = true)) {
                onProgress("正在通过多线路镜像下载 GitHub JSON 清单…")
                val body = fetchTextWithFallback(mirrorUrls)
                    ?: return@withContext PluginInstallResult(false, message = "无法访问 GitHub 清单：$input")
                return@withContext installFromJsonPayload(body, input)
            }
            if (filePath.endsWith(".md", ignoreCase = true)) {
                onProgress("正在通过多线路镜像下载 GitHub Skill 文档…")
                val body = fetchTextWithFallback(mirrorUrls)
                    ?: return@withContext PluginInstallResult(false, message = "无法下载 GitHub Skill 文件：$input")
                return@withContext installFromMarkdownSkill(body, input, owner = owner, fallbackName = filePath.substringBeforeLast('/').substringAfterLast('/').ifBlank { repo })
            }
        }

        // Case 1: Direct JSON manifest or theme URL (with GitHub mirror acceleration if applicable)
        if (input.startsWith("http") && input.endsWith(".json", ignoreCase = true)) {
            onProgress("正在下载 JSON 清单…")
            val body = fetchTextWithFallback(expandMirrorUrls(input, region))
                ?: return@withContext PluginInstallResult(false, message = "无法访问地址：$input")
            return@withContext installFromJsonPayload(body, input)
        }

        // Case 1.5: Direct Markdown Skill URL (SKILL.md / README.md)
        if (input.startsWith("http") && input.endsWith(".md", ignoreCase = true)) {
            onProgress("正在下载远程 Skill 技能文档…")
            val body = fetchTextWithFallback(expandMirrorUrls(input, region))
                ?: return@withContext PluginInstallResult(false, message = "无法访问 Skill 文档：$input")
            val fallbackName = input.substringBeforeLast('/').substringAfterLast('/').ifBlank { "github-skill" }
            return@withContext installFromMarkdownSkill(body, input, owner = "GitHub", fallbackName = fallbackName)
        }

        // Case 2: GitHub URL or owner/repo shorthand (including /tree/main/skills/xxx)
        val ownerRepo = extractGitHubOwnerRepo(input)
        if (ownerRepo != null) {
            val subSlug = ownerRepo.third.trim('/').substringAfterLast('/').takeIf { it.isNotBlank() }
            val entryName = subSlug ?: ownerRepo.second
            val pseudoEntry = CommunityPluginEntry(
                id = buildPluginId(ownerRepo.first, entryName),
                name = entryName,
                owner = ownerRepo.first,
                url = if (ownerRepo.third.isNotBlank()) {
                    "https://github.com/${ownerRepo.first}/${ownerRepo.second}/tree/main/${ownerRepo.third}"
                } else {
                    "https://github.com/${ownerRepo.first}/${ownerRepo.second}"
                },
                categories = listOf(if (ownerRepo.third.contains("skill", ignoreCase = true)) "runtime" else "tools"),
                descZh = "从 GitHub 直接下载并挂载的技能/插件",
            )
            return@withContext installCommunityPlugin(pseudoEntry, region, onProgress)
        }

        // Case 3: npm package name (e.g. @scope/pkg or pkg-name)
        val pseudoEntry = CommunityPluginEntry(
            id = "npm_${sanitizeDirName(input)}",
            name = input.substringAfterLast('/'),
            owner = input.substringBefore('/', "npm").removePrefix("@"),
            url = "https://www.npmjs.com/package/$input",
            npm = input,
            categories = listOf("tools"),
            descZh = "从 npm 直接下载并挂载的 DSH / 社区插件",
        )
        installCommunityPlugin(pseudoEntry, region, onProgress)
    }

    private fun installFromMarkdownSkill(
        markdown: String,
        sourceUrl: String,
        owner: String,
        fallbackName: String,
    ): PluginInstallResult {
        val heading = markdown.lines()
            .firstOrNull { it.trim().startsWith("# ") }
            ?.trim()
            ?.removePrefix("# ")
            ?.trim()
            ?.take(60)
            ?.ifBlank { fallbackName }
            ?: fallbackName
        val safeId = "skill_${sanitizeDirName("${owner}_${fallbackName}")}"
        val spec = CustomPluginSpec(
            id = safeId,
            name = heading,
            description = "从 GitHub / 远程 Markdown 直接下载挂载的 Skill 技能包",
            version = "1.0.0",
            author = owner,
            category = "runtime",
            kind = "skill",
            sourceUrl = sourceUrl,
            skillContent = markdown.take(4000),
            slashCommand = "/${sanitizeDirName(fallbackName).take(18)}",
            capabilities = listOf("prompt"),
            mountedAdapters = listOf("Skill 技能"),
            installedAt = System.currentTimeMillis(),
        )
        return PluginInstallResult(
            success = true,
            spec = spec,
            message = "已下载并挂载 Skill 技能「${spec.name}」",
            detailLines = listOf("来源：$sourceUrl", "已提取 ${spec.skillContent.length} 字符技能指令并生效"),
        )
    }

    private fun installFromJsonPayload(rawJson: String, sourceUrl: String): PluginInstallResult {
        // Check if it's a Theme JSON first
        val theme = runCatching { json.decodeFromString<CustomThemePack>(rawJson) }.getOrNull()
        if (theme != null && theme.name.isNotBlank() && theme.canvasHex != 0L) {
            val spec = CustomPluginSpec(
                id = "theme_plug_${sanitizeDirName(theme.id)}",
                name = theme.name,
                description = theme.description.ifBlank { "导入的自定义主题包" },
                author = theme.author,
                category = "theme",
                kind = "theme",
                sourceUrl = sourceUrl,
                mountedAdapters = listOf("主题自动编译"),
                themeId = theme.id,
                installedAt = System.currentTimeMillis(),
            )
            return PluginInstallResult(
                success = true,
                spec = spec,
                compiledTheme = theme,
                message = "已导入主题「${theme.name}」",
            )
        }

        val manifest = runCatching { json.decodeFromString<SilkPluginJsonManifest>(rawJson) }.getOrNull()
            ?: return PluginInstallResult(false, message = "JSON 格式不合法，无法识别为插件或主题清单")

        val safeId = manifest.id.ifBlank { "custom_${sanitizeDirName(manifest.name.ifBlank { "plugin" })}" }
        val adapters = buildList {
            if (manifest.endpointUrl.isNotBlank()) add("HTTP 工具")
            if (manifest.shellCommandTemplate.isNotBlank()) add("Shell 工具")
            if (manifest.skillPrompt.isNotBlank()) add("Skill 技能")
            if (isEmpty()) add("扩展清单")
        }
        val spec = CustomPluginSpec(
            id = safeId,
            name = manifest.name.ifBlank { safeId },
            description = manifest.description.ifBlank { "自定义插件" },
            version = manifest.version,
            author = manifest.author.ifBlank { "社区开发者" },
            category = manifest.category,
            endpointUrl = manifest.endpointUrl,
            kind = manifest.kind,
            sourceUrl = sourceUrl,
            skillContent = manifest.skillPrompt,
            slashCommand = manifest.slashCommand,
            httpMethod = manifest.httpMethod,
            shellCommandTemplate = manifest.shellCommandTemplate,
            capabilities = manifest.capabilities,
            mountedAdapters = adapters,
            installedAt = System.currentTimeMillis(),
        )
        return PluginInstallResult(true, spec = spec, message = "已安装插件「${spec.name}」")
    }

    fun removePluginFiles(spec: CustomPluginSpec) {
        if (spec.localPath.isNotBlank()) {
            val root = pluginsRootDir.canonicalFile
            val target = File(root, sanitizeDirName(spec.id))
            if (target.canonicalFile.parentFile == root && !Files.isSymbolicLink(target.toPath()) &&
                File(spec.localPath).canonicalFile == target.canonicalFile) {
                target.deleteRecursively()
            }
        }
    }

    /**
     * Bridge install into local DSH profile if user has DSH running on device.
     */
    suspend fun bridgeInstallToLocalDsh(entry: CommunityPluginEntry, settings: AppSettings): String {
        val cmd = entry.installCommand.ifBlank {
            when {
                entry.npm.isNotBlank() -> "dsh plugin --profile web add ${entry.npm}"
                entry.url.isNotBlank() -> "dsh plugin --profile web add github:${entry.owner}/${entry.name.substringBefore('#')}"
                else -> return "该条目缺少可用安装命令"
            }
        }
        val res = bridge().executeCommand(cmd, settings.privilegeMode)
        return "[${res.usedChannel} · exit=${res.exitCode} · ${res.durationMs}ms]\n${res.output.take(1500)}"
    }

    /**
     * AI Search: fast local synonym pre-filter + LLM ranking with reasons (only uses Token when user asks!).
     */
    suspend fun aiSearchPlugins(
        query: String,
        provider: ProviderConfig,
        transport: AgentTransport,
        excludeIds: Set<String> = emptySet(),
    ): Result<List<AiPluginRecommendation>> {
        val catalog = _catalogState.value.plugins
        if (catalog.isEmpty()) {
            return Result.failure(IllegalStateException("请先加载社区插件目录"))
        }
        val candidates = withContext(Dispatchers.Default) { preRankCandidates(catalog, query, excludeIds, limit = 40) }
        if (candidates.isEmpty()) {
            return Result.success(emptyList())
        }
        return runLlmPluginPicker(
            userPrompt = "用户需求：$query\n请从以下候选插件中挑选最匹配的 6 个并给出简短中文推荐理由。",
            candidates = candidates,
            provider = provider,
            transport = transport,
        )
    }

    /**
     * AI Guess You Like ("AI 猜你喜欢"): reads installed + favorited plugins only on click!
     */
    suspend fun aiRecommendPlugins(
        settings: AppSettings,
        transport: AgentTransport,
        excludeIds: Set<String> = emptySet(),
    ): Result<List<AiPluginRecommendation>> {
        val catalog = _catalogState.value.plugins
        if (catalog.isEmpty()) {
            return Result.failure(IllegalStateException("请先加载社区插件目录"))
        }
        val installedNames = settings.customPlugins.map { it.name } +
            settings.enabledPlugins.map { it.removePrefix("plugin.") }
        val favNames = catalog.filter { it.id in settings.favoritePluginIds }.map { it.name }
        val allExcluded = excludeIds + settings.customPlugins.map { it.id } + settings.enabledPlugins

        // Diverse popular pool across categories
        val candidates = withContext(Dispatchers.Default) {
            preRankCandidates(catalog, "", allExcluded, limit = 50, downloadWeight = 10)
        }

        val prompt = buildString {
            appendLine("用户已安装插件：${installedNames.take(15).joinToString(", ").ifBlank { "无" }}")
            appendLine("用户收藏插件：${favNames.take(15).joinToString(", ").ifBlank { "无" }}")
            append("请结合用户的偏好，从候选列表挑选 6 个最值得搭配的新插件，给出 1 句中文推荐理由。")
        }
        return runLlmPluginPicker(prompt, candidates, settings.provider, transport)
    }

    private suspend fun runLlmPluginPicker(
        userPrompt: String,
        candidates: List<CommunityPluginEntry>,
        provider: ProviderConfig,
        transport: AgentTransport,
    ): Result<List<AiPluginRecommendation>> {
        val isLocal = provider.baseUrl.contains("127.0.0.1") || provider.baseUrl.contains("localhost")
        if (provider.apiKey.isBlank() && !isLocal) {
            return Result.failure(IllegalStateException("尚未配置模型 API Key，请先到「模型」设置页配置"))
        }

        val candidateTable = candidates.mapIndexed { idx, p ->
            "${idx + 1}. id=${p.id} | name=${p.name} | cat=${p.categories.joinToString(",")} | stars=${p.stars} | desc=${p.displayDescription.take(90)}"
        }.joinToString("\n")

        val pickerProvider = provider.copy(
            systemPrompt = """
                你是 SilkAgent 插件市场推荐助手。请严格只输出 JSON 数组，不要输出任何额外说明或 Markdown 代码块。
                格式：[{"id":"插件id","reason":"一句话中文推荐理由"}]
                只从提供的候选 id 中选择，最多返回 6 条。
            """.trimIndent(),
            temperature = 0.2f,
        )

        val history = listOf(
            ChatMessage(
                id = "ai_pick_req",
                sessionId = "market",
                role = MessageRole.USER,
                content = "$userPrompt\n\n候选插件列表：\n$candidateTable",
                createdAt = System.currentTimeMillis(),
            )
        )

        return runCatchingCancellable {
            val out = StringBuilder()
            transport.streamChat(pickerProvider, history).collect { chunk ->
                if (chunk is StreamChunk.TextDelta) out.append(chunk.delta)
            }
            val parsed = parseAiRecommendations(out.toString(), candidates)
            if (parsed.isEmpty()) {
                // Graceful fallback to top local matches if model returned prose
                candidates.take(6).map { AiPluginRecommendation(it, "按关键词与热度匹配") }
            } else {
                parsed
            }
        }
    }

    fun exportBackupJson(settings: AppSettings): String {
        val payload = MarketBackupPayload(
            exportedAt = System.currentTimeMillis(),
            activeThemeId = settings.activeThemeId,
            enabledPlugins = settings.enabledPlugins.toList(),
            customPlugins = settings.customPlugins,
            customThemes = settings.customThemes,
            favoritePluginIds = settings.favoritePluginIds.toList(),
            pluginNotes = settings.pluginNotes,
            pluginGroups = settings.pluginGroups,
            marketSources = settings.marketSources,
        )
        return json.encodeToString(payload)
    }

    fun parseBackupJson(raw: String): Result<MarketBackupPayload> = runCatching {
        val trimmed = raw.trim()
        require(trimmed.startsWith("{")) { "备份内容不是合法的 JSON 对象" }
        json.decodeFromString<MarketBackupPayload>(trimmed)
    }

    suspend fun runDiagnostics(settings: AppSettings): MarketDiagnosticsReport = withContext(Dispatchers.IO) {
        val state = _catalogState.value
        val diskBytes = computeDirBytes(pluginsRootDir)
        val nodeProbe = bridge().executeCommand("command -v node || ls /data/data/com.termux/files/usr/bin/node 2>/dev/null || true", settings.privilegeMode)
        val dshProbe = bridge().executeCommand("command -v dsh || ls /data/user/0/app.dsh.mobile/files/engine/bin/dsh 2>/dev/null || true", settings.privilegeMode)
        val nodePath = nodeProbe.output.lines().firstOrNull { it.startsWith("/") }?.trim()
        val dshPath = dshProbe.output.lines().firstOrNull { it.startsWith("/") }?.trim()

        val audit = settings.customPlugins.map { p ->
            p.name to p.capabilities.ifEmpty {
                buildList {
                    if (p.endpointUrl.isNotBlank()) add("network")
                    if (p.shellCommandTemplate.isNotBlank()) add("shell")
                    if (p.skillContent.isNotBlank()) add("prompt")
                }
            }
        }

        val log = buildString {
            appendLine("=== SilkAgent 插件市场诊断报告 ===")
            appendLine("目录状态: ${if (state.plugins.isNotEmpty()) "已就绪 (${state.totalCount} 条, 来源: ${state.loadedFrom}, 耗时 ${state.loadDurationMs}ms)" else "未加载"}")
            appendLine("下载区域: ${settings.marketRegion}")
            appendLine("已启用内置插件: ${settings.enabledPlugins.count { it.startsWith("plugin.") }}")
            appendLine("已安装社区/自定义插件: ${settings.customPlugins.size}")
            appendLine("已编译自定义主题: ${settings.customThemes.size} (当前主题: ${settings.activeThemeId})")
            appendLine("本地插件存储占用: ${diskBytes / 1024} KB")
            appendLine("本机 Node 运行时: ${nodePath ?: "未检测到"}")
            appendLine("本机 DSH CLI: ${dshPath ?: "未检测到"}")
            if (audit.isNotEmpty()) {
                appendLine("--- 已装扩展权限审计 ---")
                audit.forEach { (name, caps) ->
                    appendLine("• $name: ${caps.joinToString(", ").ifBlank { "无敏感权限" }}")
                }
            }
        }

        MarketDiagnosticsReport(
            catalogStatus = if (state.plugins.isNotEmpty()) "正常 · ${state.loadedFrom} (${state.loadDurationMs}ms)" else (state.errorMessage ?: "尚未拉取"),
            catalogCount = state.totalCount,
            networkRoute = if (settings.marketRegion == "china") "中国大陆加速线路 (jsDelivr + npmmirror + gh-proxy)" else "全球直连线路 (awesome-dsh-plugin + npmjs + GitHub)",
            installedNativeCount = settings.enabledPlugins.count { it.startsWith("plugin.") },
            installedCommunityCount = settings.customPlugins.size,
            compiledThemeCount = settings.customThemes.size,
            diskUsageKb = diskBytes / 1024L,
            localNodePath = nodePath,
            localDshPath = dshPath,
            capabilityAudit = audit,
            sanitizedLog = log,
        )
    }

    private suspend fun downloadAndExtractNpmTarball(pkg: String, targetDir: File, region: String): Result<Int> = runCatchingCancellable {
        val registries = if (region == "china") {
            listOf("https://registry.npmmirror.com", "https://mirrors.cloud.tencent.com/npm", "https://registry.npmjs.org")
        } else {
            listOf("https://registry.npmjs.org", "https://registry.npmmirror.com")
        }
        val encodedPkg = pkg.replace("/", "%2F")
        var tarballUrl: String? = null
        for (reg in registries) {
            val metaText = fetchTextWithFallback(listOf("$reg/$encodedPkg/latest")) ?: continue
            val root = runCatching { json.parseToJsonElement(metaText).jsonObject }.getOrNull() ?: continue
            val url = root["dist"]?.jsonObject?.get("tarball")?.jsonPrimitive?.contentOrNull
            if (!url.isNullOrBlank()) {
                tarballUrl = url
                break
            }
        }
        require(!tarballUrl.isNullOrBlank()) { "未找到 npm tarball" }

        val req = Request.Builder()
            .url(tarballUrl!!)
            .header("User-Agent", "SilkAgent/0.6 (Android)")
            .get()
            .build()
        httpClient.newCall(req).awaitMappedResponse { resp ->
            if (resp.code != 200) error("tarball HTTP ${resp.code}")
            val stream = resp.body?.byteStream() ?: error("空流")
            extractTarGz(stream, targetDir)
        }
    }

    private suspend fun downloadAndExtractGitHubZip(
        owner: String,
        repo: String,
        subPath: String,
        targetDir: File,
        region: String,
    ): Int {
        val branches = listOf("main", "master")
        for (branch in branches) {
            val canonical = "https://codeload.github.com/$owner/$repo/zip/refs/heads/$branch"
            val candidates = if (region == "china") {
                listOf("https://gh-proxy.com/$canonical", "https://ghfast.top/$canonical", canonical)
            } else {
                listOf(canonical)
            }
            for (url in candidates) {
                val extracted = runCatchingCancellable {
                    val req = Request.Builder()
                        .url(url)
                        .header("User-Agent", "SilkAgent/0.6 (Android)")
                        .get()
                        .build()
                    httpClient.newCall(req).awaitMappedResponse { resp ->
                        if (resp.code != 200) return@awaitMappedResponse 0
                        val body = resp.body ?: return@awaitMappedResponse 0
                        val limit = 15L * 1024 * 1024
                        if (body.contentLength() > limit) return@awaitMappedResponse 0
                        if (resp.header("Content-Type").orEmpty().contains("text/html", true)) return@awaitMappedResponse 0
                        // ZipInputStream alone can report success on EOF between local entries.
                        val archive = File.createTempFile("silk_plugin_", ".zip", cacheDirectory())
                        try {
                            archive.outputStream().use { body.byteStream().copyToLimited(it, limit) }
                            ZipFile(archive).use { require(it.size() > 0) }
                            archive.inputStream().use { extractZip(it, targetDir, subPath) }
                        } finally {
                            archive.delete()
                        }
                    }
                }.getOrDefault(0)
                if (extracted > 0) return extracted
                clearFailedExtraction(targetDir)
            }
        }
        return 0
    }

    private suspend fun downloadKeyRawFilesFromGitHub(
        owner: String,
        repo: String,
        subPath: String,
        targetDir: File,
        region: String,
    ): Int {
        val prefix = if (subPath.isNotBlank()) "${subPath.trim('/')}/" else ""
        val relPaths = listOf(
            "${prefix}silk-plugin.json",
            "${prefix}package.json",
            "${prefix}SKILL.md",
            "${prefix}README.zh.md",
            "${prefix}README.md",
            "${prefix}theme.json",
            "${prefix}style.css",
            "${prefix}theme.css",
        )
        var count = 0
        for (rel in relPaths) {
            val urls = buildGitHubRawUrls(owner, repo, rel, region)
            val content = fetchTextWithFallback(urls) ?: continue
            val outFile = File(targetDir, rel.substringAfterLast('/'))
            outFile.writeText(content)
            count++
        }
        return count
    }

    private suspend fun fetchTextWithFallback(urls: List<String>): String? {
        for (url in urls) {
            val text = runCatchingCancellable {
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", "SilkAgent/0.6 (Android)")
                    .get()
                    .build()
                httpClient.newCall(req).awaitMappedResponse { resp ->
                    if (resp.code != 200) return@awaitMappedResponse null
                    val ctype = resp.header("Content-Type").orEmpty()
                    if (ctype.contains("text/html", ignoreCase = true) && !url.endsWith(".html")) return@awaitMappedResponse null
                    resp.body?.charStream()?.use { reader ->
                        reader.readPrefix(512_001).takeIf { it.length <= 512_000 }
                    }
                }
            }.getOrNull()
            if (!text.isNullOrBlank()) return text
        }
        return null
    }

    private fun synthesizePluginFromDir(
        pluginId: String,
        fallbackName: String,
        fallbackDesc: String,
        fallbackVersion: String,
        fallbackAuthor: String,
        fallbackCategory: String,
        sourceUrl: String,
        npmPackage: String,
        capabilities: List<String>,
        dir: File,
        destination: File,
    ): PluginInstallResult {
        val allFiles = dir.walkTopDown().maxDepth(4).filter { it.isFile }.toList()
        val detailLines = mutableListOf<String>()
        val adapters = mutableListOf<String>()

        // 1. Check native silk-plugin.json if present
        val silkManifestFile = allFiles.firstOrNull { it.name.equals("silk-plugin.json", ignoreCase = true) }
        val silkManifest = silkManifestFile?.let {
            runCatching { json.decodeFromString<SilkPluginJsonManifest>(it.readText()) }.getOrNull()
        }

        // 2. Read package.json metadata
        val pkgJsonFile = allFiles.firstOrNull { it.name == "package.json" }
        val pkgObj = pkgJsonFile?.let {
            runCatching { json.parseToJsonElement(it.readText()).jsonObject }.getOrNull()
        }
        val pkgVersion = pkgObj?.get("version")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: silkManifest?.version?.takeIf { it.isNotBlank() }
            ?: fallbackVersion
        val pkgDesc = pkgObj?.get("description")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
        val hasNodeEntry = pkgObj?.get("main") != null || allFiles.any { it.extension == "js" || it.extension == "mjs" }

        // 3. Auto-compile Theme from CSS / theme JSON if applicable
        val cssFiles = allFiles.filter { it.extension.equals("css", ignoreCase = true) }
        val themeJsonFile = allFiles.firstOrNull {
            it.name.contains("theme", ignoreCase = true) && it.extension.equals("json", ignoreCase = true)
        }
        var compiledTheme: CustomThemePack? = null
        if (fallbackCategory == "theme" || cssFiles.isNotEmpty() || themeJsonFile != null) {
            compiledTheme = compileThemeFromFiles(
                pluginId = pluginId,
                name = fallbackName,
                author = fallbackAuthor,
                description = fallbackDesc,
                cssFiles = cssFiles,
                themeJsonFile = themeJsonFile,
            )
            if (compiledTheme != null) {
                adapters += "主题自动编译"
                detailLines += "已自动解析 CSS/JSON 色板并编译为原生 120Hz 主题「${compiledTheme.name}」"
            }
        }

        // 4. Auto-mount Skill / Prompt / README docs
        val skillFiles = allFiles.filter {
            it.name.equals("SKILL.md", ignoreCase = true) ||
                it.path.contains("/skills/", ignoreCase = true) && it.extension.equals("md", ignoreCase = true) ||
                it.path.contains("/prompts/", ignoreCase = true) && it.extension.equals("md", ignoreCase = true)
        }
        val readmeFile = allFiles.firstOrNull { it.name.equals("README.zh.md", ignoreCase = true) }
            ?: allFiles.firstOrNull { it.name.equals("README.md", ignoreCase = true) }

        val skillContent = buildString {
            if (!silkManifest?.skillPrompt.isNullOrBlank()) {
                appendLine(silkManifest!!.skillPrompt)
            }
            for (sf in skillFiles.take(2)) {
                appendLine(sf.bufferedReader().use { it.readPrefix(2400) })
            }
            if (isEmpty() && readmeFile != null) {
                appendLine(readmeFile.bufferedReader().use { it.readPrefix(2000) })
            }
            if (isEmpty()) {
                appendLine("插件 $fallbackName ($fallbackAuthor): $fallbackDesc")
            }
        }.trim().take(3200)

        if (skillFiles.isNotEmpty() || !silkManifest?.skillPrompt.isNullOrBlank()) {
            adapters += "Skill 技能注入"
            detailLines += "已挂载 ${skillFiles.size.coerceAtLeast(1)} 份 Skill 提示词，支持对话自动调用"
        } else if (readmeFile != null) {
            adapters += "文档技能挂载"
            detailLines += "已提取 README 文档挂载为智能体参考技能"
        }

        // 5. Auto-extract HTTP / Shell / CLI tools
        val endpointUrl = silkManifest?.endpointUrl.orEmpty()
        var shellTemplate = silkManifest?.shellCommandTemplate.orEmpty()
        if (shellTemplate.isBlank() && pkgObj?.get("bin") != null) {
            val binEl = pkgObj["bin"]
            val binRel = when (binEl) {
                is JsonPrimitive -> binEl.contentOrNull
                is JsonObject -> binEl.values.firstOrNull()?.jsonPrimitive?.contentOrNull
                else -> null
            }
            if (!binRel.isNullOrBlank()) {
                val binFile = File(destination, binRel.removePrefix("./"))
                shellTemplate = "node \"${binFile.absolutePath}\" {{input}}"
            }
        }
        if (endpointUrl.isNotBlank()) {
            adapters += "HTTP 工具"
            detailLines += "已注册 HTTP 工具：$endpointUrl"
        }
        if (shellTemplate.isNotBlank()) {
            adapters += "CLI 工具"
            detailLines += "已注册本地命令工具"
        }
        if (hasNodeEntry && adapters.none { it.contains("工具") }) {
            adapters += "本机包落盘"
            detailLines += "插件源码包已落盘至本机沙盒目录（${allFiles.size} 个文件）"
        }
        if (adapters.isEmpty()) {
            adapters += "元数据 Skill"
        }

        val slug = sanitizeDirName(fallbackName.substringBefore('#')).take(20)
        val slashCmd = silkManifest?.slashCommand?.takeIf { it.startsWith("/") } ?: "/$slug"
        val kind = when {
            compiledTheme != null -> "theme"
            endpointUrl.isNotBlank() -> "http_tool"
            shellTemplate.isNotBlank() -> "shell_tool"
            skillFiles.isNotEmpty() || fallbackCategory == "skill" -> "skill"
            else -> "dsh_package"
        }

        val spec = CustomPluginSpec(
            id = pluginId,
            name = silkManifest?.name?.ifBlank { fallbackName } ?: fallbackName,
            description = fallbackDesc.ifBlank { pkgDesc ?: "社区扩展插件" },
            version = pkgVersion,
            author = fallbackAuthor.ifBlank { "community" },
            category = fallbackCategory,
            endpointUrl = endpointUrl,
            kind = kind,
            sourceUrl = sourceUrl,
            npmPackage = npmPackage,
            localPath = destination.absolutePath,
            skillContent = skillContent,
            slashCommand = slashCmd,
            httpMethod = silkManifest?.httpMethod ?: "GET",
            shellCommandTemplate = shellTemplate,
            capabilities = (capabilities + (silkManifest?.capabilities ?: emptyList())).distinct(),
            mountedAdapters = adapters.distinct(),
            themeId = compiledTheme?.id.orEmpty(),
            installedAt = System.currentTimeMillis(),
        )
        return PluginInstallResult(
            success = true,
            spec = spec,
            compiledTheme = compiledTheme,
            message = "安装成功",
            detailLines = detailLines,
        )
    }

    companion object {
        private const val MAX_CATALOG_BYTES = 32L * 1024 * 1024
        private val HEX_COLOR_REGEX = Regex("#([0-9a-fA-F]{6}|[0-9a-fA-F]{3})\\b")
        private val CSS_VAR_HEX_REGEX = Regex("--([a-zA-Z0-9_-]+)\\s*:\\s*(#[0-9a-fA-F]{3,6})")
        private val CATALOG_TEST_JSON = Json { ignoreUnknownKeys = true; isLenient = true }

        internal fun parseCatalogStreamForTesting(stream: InputStream, sourceLabel: String): MarketCatalogState =
            parseCatalogStreamWithJson(stream, sourceLabel, CATALOG_TEST_JSON)

        @OptIn(ExperimentalSerializationApi::class)
        private fun parseCatalogStreamWithJson(
            stream: InputStream,
            sourceLabel: String,
            parser: Json,
        ): MarketCatalogState {
            val doc = parser.decodeFromStream<RawCatalogDoc>(stream)
            val rawPlugins = (doc.plugins ?: doc.data?.plugins).orEmpty()
            val rawCats = doc.categories ?: doc.data?.categories ?: emptyMap()
            val categories = LinkedHashMap<String, String>(MarketCatalogState.DEFAULT_CATEGORIES)
            for ((key, value) in rawCats) {
                val label = value.zh?.takeIf { it.isNotBlank() } ?: value.en?.takeIf { it.isNotBlank() } ?: key
                categories[key] = label
            }

            val plugins = ArrayList<CommunityPluginEntry>(rawPlugins.size)
            val seen = HashSet<String>(rawPlugins.size)
            for (item in rawPlugins) {
                val rawName = item.name.ifBlank { item.title }
                if (rawName.isBlank()) continue
                val repoUrl = item.url.ifBlank {
                    (item.repository?.get("url") as? JsonPrimitive)?.contentOrNull.orEmpty()
                }
                val owner = item.owner.ifBlank {
                    extractGitHubOwnerRepo(repoUrl)?.first ?: item.title.substringBefore('/', "")
                }
                val id = buildPluginId(owner, rawName)
                if (!seen.add(id)) continue

                val npmName = item.npm?.trim().orEmpty()
                plugins += CommunityPluginEntry(
                    id = id,
                    name = rawName,
                    owner = owner.ifBlank { "community" },
                    url = repoUrl,
                    page = item.page.ifBlank { item.homepage },
                    categories = extractCategories(item),
                    descZh = item.description?.zh?.trim().orEmpty(),
                    descEn = item.description?.en?.trim().orEmpty(),
                    npm = npmName,
                    version = item.version?.trim().orEmpty(),
                    stars = item.stars.asIntOrNull()?.coerceAtLeast(0) ?: 0,
                    downloads = item.downloads.asIntOrNull()?.coerceAtLeast(0) ?: 0,
                    capabilities = item.capabilities ?: emptyList(),
                    capabilityRedLines = item.capabilityRedLines ?: emptyList(),
                    installCommand = item.install?.trim().orEmpty().ifBlank {
                        when {
                            npmName.isNotBlank() -> "dsh plugin --profile web add $npmName"
                            repoUrl.isNotBlank() -> "dsh plugin --profile web add github:$owner/${rawName.substringBefore('#')}"
                            else -> ""
                        }
                    },
                    added = item.added?.trim().orEmpty(),
                    sourceLabel = sourceLabel,
                )
            }
            val declaredCount = (doc.count ?: doc.data?.count).asIntOrNull() ?: plugins.size
            return MarketCatalogState(
                plugins = plugins,
                categories = categories,
                totalCount = maxOf(declaredCount.coerceAtLeast(0), plugins.size),
                updatedAt = doc.updated ?: doc.data?.updated.orEmpty(),
                loadedFrom = sourceLabel,
            )
        }

        private data class IndexedPlugin(
            val entry: CommunityPluginEntry,
            val normalizedName: String,
            val normalizedDescription: String,
        )

        private data class SearchCandidate(val index: Int, val entry: CommunityPluginEntry, val score: Long)

        private data class CatalogSearchIndex(
            val source: List<CommunityPluginEntry>,
            val entries: List<IndexedPlugin>,
        )

        @Volatile private var cachedSearchIndex: CatalogSearchIndex? = null

        private val SYNONYM_MAP: Map<String, List<String>> = mapOf(
            "主题" to listOf("theme", "skin", "dark", "light", "color", "外观", "皮肤", "配色"),
            "记忆" to listOf("memory", "mem", "rag", "note", "obsidian", "知识库"),
            "搜索" to listOf("search", "web", "browser", "fetch", "google", "bing", "联网"),
            "画图" to listOf("draw", "image", "diagram", "mermaid", "vision", "图片", "视觉"),
            "语音" to listOf("voice", "tts", "audio", "speech", "朗读"),
            "通知" to listOf("notify", "notification", "telegram", "wechat", "feishu", "提醒"),
            "模型" to listOf("model", "provider", "codex", "claude", "gemini", "free", "ollama"),
            "任务" to listOf("task", "kanban", "todo", "plan", "workflow", "看板"),
            "终端" to listOf("shell", "terminal", "ssh", "cli", "git"),
            "技能" to listOf("skill", "prompt", "agent", "mcp"),
        )

        val OFFICIAL_SKILL_PACKS: List<OfficialSkillPackPreset> = listOf(
            OfficialSkillPackPreset(
                id = "shuo67713-stack/silk-core-runtime",
                slug = "core-runtime",
                name = "核心运行技能包 (Core Runtime)",
                shortName = "核心运行",
                summary = "推荐必装：工具决策、自然术语、防注入与结构化输出准则",
                category = "runtime",
                slashCommand = "/core",
                recommended = true,
            ),
            OfficialSkillPackPreset(
                id = "shuo67713-stack/silk-android-ops",
                slug = "android-ops",
                name = "Android 设备运维技能包",
                shortName = "设备运维",
                summary = "Root / Shizuku 巡检模板、只读优先与系统分区红线保护",
                category = "ops",
                slashCommand = "/ops",
                recommended = true,
            ),
            OfficialSkillPackPreset(
                id = "shuo67713-stack/silk-web-research",
                slug = "web-research",
                name = "深度网页调研技能包",
                shortName = "网页调研",
                summary = "多源对比、网页去噪提炼与引用溯源规范",
                category = "research",
                slashCommand = "/research",
                recommended = true,
            ),
            OfficialSkillPackPreset(
                id = "shuo67713-stack/silk-code-architect",
                slug = "code-architect",
                name = "全栈代码工程技能包",
                shortName = "代码工程",
                summary = "Kotlin/Compose/Python 最小 Diff 重构与单元测试规范",
                category = "dev",
                slashCommand = "/arch",
                recommended = false,
            ),
            OfficialSkillPackPreset(
                id = "shuo67713-stack/silk-plugin-author",
                slug = "plugin-author",
                name = "插件与主题创作技能包",
                shortName = "插件创作",
                summary = "现场生成 SilkAgent / DSH 兼容技能包与主题 JSON",
                category = "dev",
                slashCommand = "/mkplugin",
                recommended = false,
            ),
            OfficialSkillPackPreset(
                id = "shuo67713-stack/silk-memory-workflow",
                slug = "memory-workflow",
                name = "长期记忆与任务流技能包",
                shortName = "记忆工作流",
                summary = "配合 /mem、/task 与 /find-plugin 的跨会话沉淀规范",
                category = "productivity",
                slashCommand = "/workflow",
                recommended = false,
            ),
        )

        val GITHUB_DOWNLOAD_CHANNELS: List<GitHubSkillChannel> = listOf(
            GitHubSkillChannel(
                id = "silk-official-skills",
                title = "SilkAgent 官方 GitHub 技能库",
                subtitle = "包含 6 套开箱即用的运行技能包，自动走 jsDelivr / 国内加速下载",
                repoUrl = "https://github.com/shuo67713-stack/SilkAgent/tree/main/skills",
                installTarget = "https://cdn.jsdelivr.net/gh/shuo67713-stack/SilkAgent@main/skills/core-runtime/silk-plugin.json",
                badge = "官方",
            ),
            GitHubSkillChannel(
                id = "anthropic-skills",
                title = "Anthropic 官方 Agent Skills",
                subtitle = "GitHub 热门标准 SKILL.md 技能包仓库（可直装任意子目录或单文件）",
                repoUrl = "https://github.com/anthropics/skills",
                installTarget = "anthropics/skills",
                badge = "GitHub",
            ),
            GitHubSkillChannel(
                id = "awesome-agent-skills",
                title = "Awesome Agent Skills 开源合集",
                subtitle = "社区精选开发、文档、检索、自动化工作流技能包索引",
                repoUrl = "https://github.com/VoltAgent/awesome-agent-skills",
                installTarget = "VoltAgent/awesome-agent-skills",
                badge = "社区",
            ),
            GitHubSkillChannel(
                id = "awesome-dsh-plugin",
                title = "DSH 社区插件与主题总库",
                subtitle = "16,000+ 社区扩展、Skill 与 CSS 主题（已与下方发现页直连）",
                repoUrl = "https://github.com/awesome-dsh-plugin/awesome-dsh-plugin",
                installTarget = "https://cdn.jsdelivr.net/npm/dsh-plugin-catalog/plugins.json",
                badge = "直连",
            ),
        )

        fun defaultMarketClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()

        fun buildPluginId(owner: String, name: String): String {
            val cleanOwner = owner.trim().lowercase(Locale.ROOT).ifBlank { "community" }
            val cleanName = name.trim().lowercase(Locale.ROOT)
            return "dsh_${cleanOwner}_${cleanName}".replace(Regex("[^a-z0-9._-]"), "_")
        }

        fun sanitizeDirName(raw: String): String =
            raw.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9._-]"), "_").take(64).ifBlank { "plugin" }

        /**
         * Extracts (owner, repo, filePath) from GitHub single-file `blob/<branch>/<path>` URLs.
         */
        fun extractGitHubBlobFile(raw: String): Triple<String, String, String>? {
            val trimmed = raw.trim()
            val match = Regex("(?:https?://)?github\\.com/([^/\\s]+)/([^/\\s]+)/blob/[^/]+/([^#?\\s]+)", RegexOption.IGNORE_CASE)
                .find(trimmed)
                ?: return null
            return Triple(match.groupValues[1], match.groupValues[2], match.groupValues[3])
        }

        /**
         * Expands raw GitHub URLs into China-friendly multi-mirror fallback lists.
         */
        fun expandMirrorUrls(url: String, region: String): List<String> {
            val rawMatch = Regex("https?://raw\\.githubusercontent\\.com/([^/]+)/([^/]+)/([^/]+)/(.+)", RegexOption.IGNORE_CASE)
                .find(url.trim())
            if (rawMatch != null) {
                val owner = rawMatch.groupValues[1]
                val repo = rawMatch.groupValues[2]
                val branch = rawMatch.groupValues[3]
                val path = rawMatch.groupValues[4]
                val jsd = "https://cdn.jsdelivr.net/gh/$owner/$repo@$branch/$path"
                return if (region == "china") {
                    listOf(jsd, "https://gh-proxy.com/$url", "https://ghfast.top/$url", url)
                } else {
                    listOf(url, jsd)
                }
            }
            return listOf(url)
        }

        /**
         * Extracts (owner, repo, subPath) from GitHub URLs or `owner/repo` shorthand.
         */
        fun extractGitHubOwnerRepo(raw: String): Triple<String, String, String>? {
            val trimmed = raw.trim().removePrefix("github:").removeSuffix(".git")
            val match = Regex("(?:https?://)?github\\.com/([^/\\s]+)/([^/\\s#?]+)(?:/tree/[^/]+/([^#?\\s]+))?", RegexOption.IGNORE_CASE)
                .find(trimmed)
            if (match != null) {
                return Triple(match.groupValues[1], match.groupValues[2], match.groupValues.getOrElse(3) { "" })
            }
            if (!trimmed.contains("://") && trimmed.count { it == '/' } == 1 && !trimmed.startsWith("@")) {
                val parts = trimmed.split('/')
                if (parts[0].isNotBlank() && parts[1].isNotBlank()) {
                    return Triple(parts[0], parts[1], "")
                }
            }
            return null
        }

        fun buildGitHubRawUrls(owner: String, repo: String, relPath: String, region: String): List<String> {
            val cleanRel = relPath.trimStart('/')
            val jsdMain = "https://cdn.jsdelivr.net/gh/$owner/$repo@main/$cleanRel"
            val rawMain = "https://raw.githubusercontent.com/$owner/$repo/main/$cleanRel"
            val rawMaster = "https://raw.githubusercontent.com/$owner/$repo/master/$cleanRel"
            return if (region == "china") {
                listOf(
                    jsdMain,
                    "https://gh-proxy.com/$rawMain",
                    "https://ghfast.top/$rawMain",
                    rawMain,
                    "https://gh-proxy.com/$rawMaster",
                    rawMaster,
                )
            } else {
                listOf(rawMain, jsdMain, rawMaster)
            }
        }

        fun exportBackupJsonStatic(settings: AppSettings): String {
            val payload = MarketBackupPayload(
                exportedAt = System.currentTimeMillis(),
                activeThemeId = settings.activeThemeId,
                enabledPlugins = settings.enabledPlugins.toList(),
                customPlugins = settings.customPlugins,
                customThemes = settings.customThemes,
                favoritePluginIds = settings.favoritePluginIds.toList(),
                pluginNotes = settings.pluginNotes,
                pluginGroups = settings.pluginGroups,
                marketSources = settings.marketSources,
            )
            return Json { ignoreUnknownKeys = true; isLenient = true; prettyPrint = true; encodeDefaults = true }
                .encodeToString(payload)
        }

        fun parseBackupJsonStatic(raw: String): Result<MarketBackupPayload> = runCatching {
            val trimmed = raw.trim()
            require(trimmed.startsWith("{")) { "备份内容不是合法的 JSON 对象" }
            Json { ignoreUnknownKeys = true; isLenient = true }
                .decodeFromString<MarketBackupPayload>(trimmed)
        }

        fun capabilityLabel(cap: String): String = when (cap.lowercase(Locale.ROOT)) {
            "fs-read" -> "读文件"
            "fs-write" -> "写文件"
            "network" -> "联网"
            "shell" -> "执行命令"
            "env" -> "环境变量"
            "credentials" -> "读取凭证"
            "llm" -> "调用模型"
            "dynamic-code" -> "动态代码"
            "host-runtime" -> "宿主运行时"
            "subagent" -> "子智能体"
            "prompt" -> "提示词注入"
            else -> cap
        }

        fun isSensitiveCapability(cap: String): Boolean =
            cap.lowercase(Locale.ROOT) in setOf("shell", "credentials", "dynamic-code", "host-runtime", "fs-write")

        private fun extractCategories(item: RawPluginItem): List<String> {
            val out = mutableListOf<String>()
            when (val catEl = item.category) {
                is JsonPrimitive -> catEl.contentOrNull?.takeIf { it.isNotBlank() }?.let { out += it }
                else -> runCatching {
                    catEl?.jsonArray?.forEach { el ->
                        el.jsonPrimitive.contentOrNull?.takeIf { it.isNotBlank() }?.let { out += it }
                    }
                }
            }
            if (out.isEmpty()) {
                (item.metadata?.get("category") as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }?.let { out += it }
            }
            return out.distinct()
        }

        /**
         * Fast local candidate ranker with Chinese/English synonym expansion for search & AI Search pre-filter.
         */
        fun preRankCandidates(
            catalog: List<CommunityPluginEntry>,
            query: String,
            excludeIds: Set<String> = emptySet(),
            limit: Int = 50,
            downloadWeight: Int = 20,
        ): List<CommunityPluginEntry> {
            if (limit <= 0 || catalog.isEmpty()) return emptyList()
            val index = cachedSearchIndex?.takeIf { it.source === catalog } ?: synchronized(this) {
                cachedSearchIndex?.takeIf { it.source === catalog } ?: CatalogSearchIndex(
                    source = catalog,
                    entries = catalog.map { entry ->
                        IndexedPlugin(
                            entry = entry,
                            normalizedName = entry.name.lowercase(Locale.ROOT),
                            normalizedDescription = "${entry.descZh} ${entry.descEn} ${entry.owner} ${entry.categories.joinToString(" ")}".lowercase(Locale.ROOT),
                        )
                    },
                ).also { cachedSearchIndex = it }
            }
            val q = query.trim().lowercase(Locale.ROOT)
            val expanded = if (q.isBlank()) emptySet() else {
                val tokens = q.split(Regex("[\\s,，、/]+")).filter { it.isNotBlank() }
                LinkedHashSet<String>().apply {
                    for (token in tokens) {
                        add(token)
                        SYNONYM_MAP.forEach { (key, synonyms) ->
                            if (token.contains(key) || synonyms.any { token.contains(it) }) {
                                add(key)
                                addAll(synonyms)
                            }
                        }
                    }
                }
            }
            val weakestFirst = compareBy<SearchCandidate> { it.score }.thenByDescending { it.index }
            val top = PriorityQueue(minOf(limit, catalog.size), weakestFirst)
            index.entries.forEachIndexed { itemIndex, item ->
                if (item.entry.id in excludeIds) return@forEachIndexed
                val score = if (q.isBlank()) {
                    item.entry.stars.toLong() * 2L + item.entry.downloads.toLong() / downloadWeight.coerceAtLeast(1)
                } else {
                    var value = 0L
                    if (item.normalizedName.contains(q)) value += 120
                    if (item.normalizedDescription.contains(q)) value += 60
                    for (token in expanded) {
                        if (item.normalizedName.contains(token)) value += 35
                        else if (item.normalizedDescription.contains(token)) value += 14
                    }
                    if (value == 0L) return@forEachIndexed
                    value + item.entry.stars.coerceIn(0, 5000) / 80L + item.entry.downloads.coerceIn(0, 50_000) / 1000L
                }
                val candidate = SearchCandidate(itemIndex, item.entry, score)
                if (top.size < limit) {
                    top += candidate
                } else if (weakestFirst.compare(candidate, top.peek()) > 0) {
                    top.poll()
                    top += candidate
                }
            }
            return top.sortedWith(compareByDescending<SearchCandidate> { it.score }.thenBy { it.index })
                .map { it.entry }
        }

        fun parseAiRecommendations(
            rawResponse: String,
            candidates: List<CommunityPluginEntry>,
        ): List<AiPluginRecommendation> {
            val byId = candidates.associateBy { it.id }
            val start = rawResponse.indexOf('[')
            val end = rawResponse.lastIndexOf(']')
            if (start < 0 || end <= start) return emptyList()
            val snippet = rawResponse.substring(start, end + 1)
            val parser = Json { ignoreUnknownKeys = true; isLenient = true }
            return runCatching {
                val arr = parser.parseToJsonElement(snippet).jsonArray
                arr.mapNotNull { el ->
                    val obj = el.jsonObject
                    val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                    val reason = obj["reason"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifBlank { "AI 推荐匹配" }
                    val plugin = byId[id] ?: return@mapNotNull null
                    AiPluginRecommendation(plugin, reason)
                }.distinctBy { it.plugin.id }
            }.getOrDefault(emptyList())
        }

        /**
         * Pure-Kotlin CSS / JSON -> Native SilkPalette Auto-Compiler!
         * Automatically turns downloaded DSH CSS themes into instant 120Hz native themes.
         */
        fun compileThemeFromFiles(
            pluginId: String,
            name: String,
            author: String,
            description: String,
            cssFiles: List<File>,
            themeJsonFile: File?,
        ): CustomThemePack? {
            if (themeJsonFile != null) {
                val parsed = runCatching {
                    Json { ignoreUnknownKeys = true; isLenient = true }
                        .decodeFromString<CustomThemePack>(themeJsonFile.readText())
                }.getOrNull()
                if (parsed != null && parsed.canvasHex != 0L) {
                    return parsed.copy(sourcePluginId = pluginId)
                }
            }

            val cssText = cssFiles.take(4).joinToString("\n") { runCatching { it.bufferedReader().use { reader -> reader.readPrefix(64_000) } }.getOrDefault("") }
            return compileThemeFromCss(pluginId, name, author, description, cssText)
        }

        fun compileThemeFromCss(
            pluginId: String,
            name: String,
            author: String,
            description: String,
            cssText: String,
        ): CustomThemePack? {
            if (cssText.isBlank()) return null
            val vars = LinkedHashMap<String, Long>()
            CSS_VAR_HEX_REGEX.findAll(cssText).forEach { m ->
                val key = m.groupValues[1].lowercase(Locale.ROOT)
                val color = parseHexColorToArgb(m.groupValues[2])
                if (color != null) vars[key] = color
            }
            val fallbackHexes = HEX_COLOR_REGEX.findAll(cssText)
                .mapNotNull { parseHexColorToArgb(it.value) }
                .distinct()
                .toList()
            if (vars.isEmpty() && fallbackHexes.size < 2) return null

            fun pickVar(vararg keywords: String): Long? {
                for (kw in keywords) {
                    vars.entries.firstOrNull { it.key.contains(kw) }?.let { return it.value }
                }
                return null
            }

            val canvas = pickVar("bg-canvas", "canvas", "background", "bg-primary", "bg-main", "bg")
                ?: fallbackHexes.firstOrNull()
                ?: 0xFF171719
            val isDark = colorLuminance(canvas) < 0.45f
            val sidebar = pickVar("sidebar", "rail", "bg-secondary", "bg-subtle", "panel")
                ?: adjustShade(canvas, if (isDark) -0.04f else -0.03f)
            val surface = pickVar("surface", "elevated", "input", "bg-card", "card")
                ?: adjustShade(canvas, if (isDark) 0.05f else 0.03f)
            val card = pickVar("card", "modal", "popover", "surface")
                ?: adjustShade(canvas, if (isDark) 0.04f else 0.02f)
            val border = pickVar("border", "divider", "stroke", "outline")
                ?: adjustShade(canvas, if (isDark) 0.12f else -0.10f)
            val accent = pickVar("accent", "primary", "brand", "link", "focus")
                ?: fallbackHexes.firstOrNull { isVibrantColor(it) }
                ?: if (isDark) 0xFF6B8AFF else 0xFF3B63F6
            val textPrimary = pickVar("text-primary", "fg-primary", "foreground", "text-main", "text")
                ?: if (isDark) 0xFFECEEF2 else 0xFF14161B
            val textSecondary = pickVar("text-secondary", "text-muted", "fg-muted", "muted")
                ?: if (isDark) 0xFFA1A5B0 else 0xFF525866

            return CustomThemePack(
                id = "theme_${sanitizeDirName(pluginId)}",
                name = name,
                author = author.ifBlank { "社区作者" },
                description = description.ifBlank { "由社区 CSS 主题包自动编译" },
                isDark = isDark,
                canvasHex = canvas,
                sidebarHex = sidebar,
                surfaceHex = surface,
                cardHex = card,
                borderHex = border,
                accentHex = accent,
                textPrimaryHex = textPrimary,
                textSecondaryHex = textSecondary,
                sourcePluginId = pluginId,
            )
        }

        fun parseHexColorToArgb(hex: String): Long? {
            val clean = hex.trim().removePrefix("#")
            val full = when (clean.length) {
                3 -> "${clean[0]}${clean[0]}${clean[1]}${clean[1]}${clean[2]}${clean[2]}"
                6 -> clean
                else -> return null
            }
            val rgb = full.toLongOrNull(16) ?: return null
            return 0xFF000000L or rgb
        }

        private fun colorLuminance(argb: Long): Float {
            val r = ((argb shr 16) and 0xFF) / 255f
            val g = ((argb shr 8) and 0xFF) / 255f
            val b = (argb and 0xFF) / 255f
            return 0.2126f * r + 0.7152f * g + 0.0722f * b
        }

        private fun isVibrantColor(argb: Long): Boolean {
            val r = ((argb shr 16) and 0xFF).toInt()
            val g = ((argb shr 8) and 0xFF).toInt()
            val b = (argb and 0xFF).toInt()
            val max = maxOf(r, g, b)
            val min = minOf(r, g, b)
            return (max - min) >= 48
        }

        private fun adjustShade(argb: Long, delta: Float): Long {
            val shift = (delta * 255f).toInt()
            val r = (((argb shr 16) and 0xFF).toInt() + shift).coerceIn(0, 255)
            val g = (((argb shr 8) and 0xFF).toInt() + shift).coerceIn(0, 255)
            val b = ((argb and 0xFF).toInt() + shift).coerceIn(0, 255)
            return 0xFF000000L or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong()
        }

        /**
         * Pure-Kotlin GZIP + POSIX TAR extractor for npm .tgz tarballs (with path-traversal guard).
         */
        fun extractTarGz(rawStream: InputStream, targetDir: File, maxFiles: Int = 400): Int {
            val canonRoot = targetDir.canonicalPath
            var extracted = 0
            GZIPInputStream(BufferedInputStream(rawStream)).use { gis ->
                val header = ByteArray(512)
                while (true) {
                    require(readExact(gis, header, 512) == 512) { "tar 目录未完整下载" }
                    if (header.all { it == 0.toByte() }) {
                        // Read through the gzip trailer so truncated transfers and CRC errors fail.
                        while (gis.read(header) != -1) Unit
                        break
                    }
                    val rawName = readTarString(header, 0, 100)
                    val prefix = readTarString(header, 345, 155)
                    val fullName = if (prefix.isNotBlank()) "$prefix/$rawName" else rawName
                    val size = readTarOctal(header, 124, 12)
                    val typeFlag = header[156].toInt().toChar()

                    val stripped = fullName.removePrefix("./").removePrefix("package/").trimStart('/')
                    val isRegularFile = typeFlag == '0' || typeFlag == '\u0000'
                    if (isRegularFile && stripped.isNotBlank()) {
                        require(extracted < maxFiles && size in 0L..(4L * 1024 * 1024)) { "tar 解压超限" }
                        val outFile = File(targetDir, stripped)
                        if (outFile.canonicalPath.startsWith(canonRoot + File.separator)) {
                            outFile.parentFile?.mkdirs()
                            FileOutputStream(outFile).use { fos ->
                                copyExact(gis, fos, size)
                            }
                            extracted++
                        } else {
                            skipExact(gis, size)
                        }
                    } else if (size > 0L) {
                        skipExact(gis, size)
                    }
                    val pad = ((512L - (size % 512L)) % 512L)
                    if (pad > 0L) skipExact(gis, pad)
                }
            }
            return extracted
        }

        /**
         * Pure-Kotlin ZIP extractor for GitHub source archives (with path-traversal & subdir support).
         */
        fun extractZip(rawStream: InputStream, targetDir: File, subPath: String = "", maxFiles: Int = 400): Int {
            val canonRoot = targetDir.canonicalPath
            val cleanSub = subPath.trim('/')
            var extracted = 0
            ZipInputStream(BufferedInputStream(rawStream)).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    if (!entry.isDirectory) {
                        // Strip top-level `<repo>-<branch>/` folder
                        val withoutTop = entry.name.substringAfter('/', "")
                        val relative = if (cleanSub.isNotBlank()) {
                            if (!withoutTop.startsWith("$cleanSub/")) {
                                zis.closeEntry()
                                continue
                            }
                            withoutTop.removePrefix("$cleanSub/")
                        } else {
                            withoutTop
                        }
                        if (relative.isNotBlank() && !relative.contains("node_modules/")) {
                            val outFile = File(targetDir, relative)
                            if (outFile.canonicalPath.startsWith(canonRoot + File.separator)) {
                                require(extracted < maxFiles) { "ZIP 文件数量超限" }
                                outFile.parentFile?.mkdirs()
                                FileOutputStream(outFile).use { fos ->
                                    zis.copyToLimited(fos, 16L * 1024 * 1024)
                                }
                                extracted++
                            }
                        }
                    }
                    zis.closeEntry()
                }
            }
            return extracted
        }

        private fun readExact(input: InputStream, buf: ByteArray, len: Int): Int {
            var offset = 0
            while (offset < len) {
                val n = input.read(buf, offset, len - offset)
                if (n <= 0) break
                offset += n
            }
            return offset
        }

        private fun copyExact(input: InputStream, output: FileOutputStream, size: Long) {
            val buf = ByteArray(8192)
            var remaining = size
            while (remaining > 0L) {
                val n = input.read(buf, 0, minOf(buf.size.toLong(), remaining).toInt())
                if (n <= 0) break
                output.write(buf, 0, n)
                remaining -= n
            }
        }

        private fun skipExact(input: InputStream, size: Long) {
            var remaining = size
            val buf = ByteArray(4096)
            while (remaining > 0L) {
                val n = input.read(buf, 0, minOf(buf.size.toLong(), remaining).toInt())
                if (n <= 0) break
                remaining -= n
            }
        }

        private fun readTarString(buf: ByteArray, offset: Int, len: Int): String {
            var end = offset
            while (end < offset + len && buf[end] != 0.toByte()) end++
            return String(buf, offset, end - offset, Charsets.UTF_8).trim()
        }

        private fun readTarOctal(buf: ByteArray, offset: Int, len: Int): Long {
            val s = readTarString(buf, offset, len).trim()
            if (s.isEmpty()) return 0L
            return s.toLongOrNull(8) ?: 0L
        }

        private fun computeDirBytes(dir: File): Long {
            if (!dir.exists()) return 0L
            return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        }
    }
}
