package dev.silkagent.app.ui.market

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.silkagent.app.core.kernel.SilkPluginCatalog
import dev.silkagent.app.core.market.AiPluginRecommendation
import dev.silkagent.app.core.market.CommunityPluginEntry
import dev.silkagent.app.core.market.MarketCatalogState
import dev.silkagent.app.core.market.MarketDiagnosticsReport
import dev.silkagent.app.core.market.MarketSortMode
import dev.silkagent.app.core.market.PluginAdapterBadge
import dev.silkagent.app.core.market.PluginInstallResult
import dev.silkagent.app.core.market.SilkPluginEngine
import dev.silkagent.app.core.model.AppSettings
import dev.silkagent.app.core.model.CustomPluginSpec
import dev.silkagent.app.core.model.CustomThemePack
import dev.silkagent.app.core.model.MarketIndexSource
import dev.silkagent.app.ui.motion.moPressScale
import dev.silkagent.app.ui.motion.moRiseIn
import dev.silkagent.app.ui.theme.LocalSilkPalette
import dev.silkagent.app.ui.theme.SilkThemeCatalog
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID

enum class MarketTab(val label: String) {
    DISCOVER("发现"),
    THEMES("主题"),
    FAVORITES("收藏"),
    INSTALLED("已安装"),
    BACKUP("备份与恢复"),
    DIAGNOSTICS("诊断"),
}

data class PluginMarketCallbacks(
    val onLoadCatalog: suspend (Boolean) -> MarketCatalogState,
    val onInstallCommunity: suspend (CommunityPluginEntry, (String) -> Unit) -> PluginInstallResult,
    val onInstallDirectInput: suspend (String, (String) -> Unit) -> PluginInstallResult,
    val onUninstallCustom: (String) -> Unit,
    val onBridgeInstallDsh: suspend (CommunityPluginEntry) -> String,
    val onAiSearch: suspend (String) -> Result<List<AiPluginRecommendation>>,
    val onAiRecommend: suspend (Set<String>) -> Result<List<AiPluginRecommendation>>,
    val onExportBackup: () -> String,
    val onImportBackup: suspend (String) -> Result<String>,
    val onRunDiagnostics: suspend () -> MarketDiagnosticsReport,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PluginMarketHub(
    settings: AppSettings,
    catalog: MarketCatalogState,
    callbacks: PluginMarketCallbacks,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onToast: (String) -> Unit,
) {
    val palette = LocalSilkPalette.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current

    var activeTab by remember { mutableStateOf(MarketTab.DISCOVER) }
    var previewEntry by remember { mutableStateOf<CommunityPluginEntry?>(null) }
    var showDirectInstallDialog by remember { mutableStateOf(false) }
    var directInstallPrefill by remember { mutableStateOf("") }

    // Auto-load live DSH community catalog on first open
    LaunchedEffect(Unit) {
        if (catalog.plugins.isEmpty() && !catalog.isLoading) {
            callbacks.onLoadCatalog(false)
        }
    }

    // Security & capability preview modal before installing a community plugin
    previewEntry?.let { entry ->
        val alreadyInstalled = settings.customPlugins.any { it.id == entry.id }
        PluginInstallPreviewDialog(
            entry = entry,
            alreadyInstalled = alreadyInstalled,
            onInstallSilk = { onProgress ->
                callbacks.onInstallCommunity(entry, onProgress)
            },
            onBridgeDsh = {
                callbacks.onBridgeInstallDsh(entry)
            },
            onCopy = { text, label ->
                clipboard.setText(AnnotatedString(text))
                onToast("已复制$label")
            },
            onToast = onToast,
            onDismiss = { previewEntry = null },
        )
    }

    // Direct GitHub / npm / JSON / SKILL.md installer modal
    if (showDirectInstallDialog) {
        DirectInstallDialog(
            initialInput = directInstallPrefill,
            onInstall = { input, onProgress ->
                callbacks.onInstallDirectInput(input, onProgress)
            },
            onToast = onToast,
            onDismiss = {
                showDirectInstallDialog = false
                directInstallPrefill = ""
            },
        )
    }

    // Top 6-tab bar matching clean modern plugin market layout
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (tab in MarketTab.entries) {
            val selected = activeTab == tab
            val badgeCount = when (tab) {
                MarketTab.FAVORITES -> settings.favoritePluginIds.size.takeIf { it > 0 }
                MarketTab.INSTALLED -> (settings.enabledPlugins.count { it.startsWith("plugin.") } + settings.customPlugins.size)
                else -> null
            }
            Column(
                modifier = Modifier
                    .heightIn(min = 40.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { activeTab = tab }
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Bottom,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = tab.label,
                        color = if (selected) palette.textPrimary else palette.textMuted,
                        fontSize = 13.5.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    )
                    if (badgeCount != null) {
                        Text(
                            text = badgeCount.toString(),
                            color = if (selected) palette.accent else palette.textMuted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .width(if (selected) 34.dp else 0.dp)
                        .height(2.dp)
                        .clip(RoundedCornerShape(1.dp))
                        .background(palette.accent),
                )
            }
        }
    }

    HorizontalDivider(color = palette.divider, thickness = 0.5.dp)

    when (activeTab) {
        MarketTab.DISCOVER -> MarketDiscoverTab(
            settings = settings,
            catalog = catalog,
            onRefresh = {
                scope.launch {
                    val res = callbacks.onLoadCatalog(true)
                    if (res.errorMessage != null) {
                        onToast(res.errorMessage)
                    } else {
                        onToast("已刷新社区目录：${res.totalCount} 个插件")
                    }
                }
            },
            onOpenDirectInstall = {
                directInstallPrefill = ""
                showDirectInstallDialog = true
            },
            onOpenDirectInstallWith = { prefill ->
                directInstallPrefill = prefill
                showDirectInstallDialog = true
            },
            onInstallDirectInput = callbacks.onInstallDirectInput,
            onCopyUrl = { url, label ->
                clipboard.setText(AnnotatedString(url))
                onToast("已复制$label")
            },
            onSelectPreview = { previewEntry = it },
            onToggleFavorite = { id ->
                onUpdateSettings { prev ->
                    val next = if (id in prev.favoritePluginIds) prev.favoritePluginIds - id else prev.favoritePluginIds + id
                    prev.copy(favoritePluginIds = next)
                }
            },
            onToggleAiSearch = { enabled ->
                onUpdateSettings { it.copy(aiSearchEnabled = enabled) }
            },
            onToggleRegion = { region ->
                onUpdateSettings { it.copy(marketRegion = region) }
                scope.launch { callbacks.onLoadCatalog(true) }
                onToast(if (region == "china") "已切换中国大陆加速线路" else "已切换全球直连线路")
            },
            onAiSearch = callbacks.onAiSearch,
            onAiRecommend = callbacks.onAiRecommend,
            onToast = onToast,
        )

        MarketTab.THEMES -> MarketThemesTab(
            settings = settings,
            catalog = catalog,
            onApplyTheme = { themeId, themeName ->
                onUpdateSettings { it.copy(activeThemeId = themeId) }
                onToast("已切换主题：$themeName")
            },
            onDeleteCustomTheme = { theme ->
                onUpdateSettings { prev ->
                    prev.copy(
                        customThemes = prev.customThemes.filterNot { it.id == theme.id },
                        activeThemeId = if (prev.activeThemeId == theme.id) "auto" else prev.activeThemeId,
                    )
                }
                onToast("已移除自定义主题，恢复默认配色")
            },
            onSelectCommunityTheme = { previewEntry = it },
            onOpenDirectInstall = { showDirectInstallDialog = true },
        )

        MarketTab.FAVORITES -> MarketFavoritesTab(
            settings = settings,
            catalog = catalog,
            onSelectPreview = { previewEntry = it },
            onRemoveFavorite = { id ->
                onUpdateSettings { prev -> prev.copy(favoritePluginIds = prev.favoritePluginIds - id) }
                onToast("已取消收藏")
            },
            onCleanMissing = {
                val validIds = catalog.plugins.map { it.id }.toSet()
                onUpdateSettings { prev -> prev.copy(favoritePluginIds = prev.favoritePluginIds.intersect(validIds)) }
                onToast("已清理下架收藏条目")
            },
        )

        MarketTab.INSTALLED -> MarketInstalledTab(
            settings = settings,
            onTogglePlugin = { id, enabled ->
                onUpdateSettings { prev ->
                    val next = if (enabled) prev.enabledPlugins + id else prev.enabledPlugins - id
                    prev.copy(enabledPlugins = next)
                }
                onToast(if (enabled) "插件已启用" else "插件已停用")
            },
            onToggleGroup = { ids, enableAll ->
                onUpdateSettings { prev ->
                    val next = if (enableAll) prev.enabledPlugins + ids else prev.enabledPlugins - ids
                    prev.copy(enabledPlugins = next)
                }
                onToast(if (enableAll) "已整组启用" else "已整组停用")
            },
            onSetNote = { id, note ->
                onUpdateSettings { prev ->
                    val next = if (note.isBlank()) prev.pluginNotes - id else prev.pluginNotes + (id to note.trim())
                    prev.copy(pluginNotes = next)
                }
                onToast("已保存备注")
            },
            onSetGroup = { id, group ->
                onUpdateSettings { prev ->
                    val clean = group.trim()
                    val next = if (clean.isEmpty() || clean == "未分组") prev.pluginGroups - id else prev.pluginGroups + (id to clean)
                    prev.copy(pluginGroups = next)
                }
                onToast("已更新分组")
            },
            onUninstallCustom = { id ->
                callbacks.onUninstallCustom(id)
                onToast("已卸载并清理插件本地文件")
            },
            onOpenDirectInstall = { showDirectInstallDialog = true },
        )

        MarketTab.BACKUP -> MarketBackupTab(
            settings = settings,
            onExportJson = {
                val jsonText = callbacks.onExportBackup()
                clipboard.setText(AnnotatedString(jsonText))
                onToast("已导出并复制插件与主题备份 JSON")
                jsonText
            },
            onImportJson = { raw ->
                scope.launch {
                    callbacks.onImportBackup(raw)
                        .onSuccess { onToast(it) }
                        .onFailure { onToast("导入失败：${it.message}") }
                }
            },
            onAddSource = { name, url ->
                val src = MarketIndexSource(
                    id = "src_${UUID.randomUUID().toString().take(6)}",
                    name = name.trim().ifBlank { "自定义源" },
                    url = url.trim(),
                )
                onUpdateSettings { prev -> prev.copy(marketSources = prev.marketSources + src) }
                scope.launch { callbacks.onLoadCatalog(true) }
                onToast("已添加索引源「${src.name}」并开始同步")
            },
            onDeleteSource = { id ->
                onUpdateSettings { prev -> prev.copy(marketSources = prev.marketSources.filterNot { it.id == id }) }
                onToast("已移除自定义索引源")
            },
        )

        MarketTab.DIAGNOSTICS -> MarketDiagnosticsTab(
            onRunDiagnostics = callbacks.onRunDiagnostics,
            onCopyLog = { log ->
                clipboard.setText(AnnotatedString(log))
                onToast("已复制脱敏诊断日志")
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MarketDiscoverTab(
    settings: AppSettings,
    catalog: MarketCatalogState,
    onRefresh: () -> Unit,
    onOpenDirectInstall: () -> Unit,
    onOpenDirectInstallWith: (String) -> Unit,
    onInstallDirectInput: suspend (String, (String) -> Unit) -> PluginInstallResult,
    onCopyUrl: (String, String) -> Unit,
    onSelectPreview: (CommunityPluginEntry) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onToggleAiSearch: (Boolean) -> Unit,
    onToggleRegion: (String) -> Unit,
    onAiSearch: suspend (String) -> Result<List<AiPluginRecommendation>>,
    onAiRecommend: suspend (Set<String>) -> Result<List<AiPluginRecommendation>>,
    onToast: (String) -> Unit,
) {
    val palette = LocalSilkPalette.current
    val scope = rememberCoroutineScope()

    var query by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<String?>(null) }
    var sortMode by remember { mutableStateOf(MarketSortMode.HOT) }
    var pageSize by remember { mutableIntStateOf(24) }
    var aiSearching by remember { mutableStateOf(false) }
    var aiResults by remember { mutableStateOf<List<AiPluginRecommendation>?>(null) }
    var recommendLoading by remember { mutableStateOf(false) }
    var recommendations by remember { mutableStateOf<List<AiPluginRecommendation>>(emptyList()) }
    var shownRecommendIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    val installedIds = remember(settings.customPlugins) { settings.customPlugins.map { it.id }.toSet() }

    val filteredPlugins = remember(catalog.plugins, query, selectedCategory, sortMode, settings.aiSearchEnabled) {
        val base = if (selectedCategory == null) {
            catalog.plugins
        } else {
            catalog.plugins.filter { selectedCategory in it.categories }
        }
        val searched = if (query.isBlank() || settings.aiSearchEnabled) {
            base
        } else {
            SilkPluginEngine.preRankCandidates(base, query, limit = 200)
        }
        if (query.isNotBlank() && !settings.aiSearchEnabled) {
            searched
        } else {
            when (sortMode) {
                MarketSortMode.HOT -> searched.sortedByDescending { it.stars * 2 + it.downloads / 15 }
                MarketSortMode.STARS -> searched.sortedByDescending { it.stars }
                MarketSortMode.DOWNLOADS -> searched.sortedByDescending { it.downloads }
                MarketSortMode.LATEST -> searched.sortedByDescending { it.added }
            }
        }
    }

    // Search bar with embedded AI Search toggle + direct GitHub/npm install button
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(11.dp),
            color = palette.settingsCard,
            border = BorderStroke(
                1.dp,
                if (settings.aiSearchEnabled) palette.accent.copy(alpha = 0.65f) else palette.settingsCardBorder,
            ),
            modifier = Modifier.weight(1f).height(40.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = if (settings.aiSearchEnabled) Icons.Rounded.AutoAwesome else Icons.Rounded.Search,
                    contentDescription = null,
                    tint = if (settings.aiSearchEnabled) palette.accent else palette.textMuted,
                    modifier = Modifier.size(16.dp),
                )
                Box(modifier = Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text(
                            text = if (settings.aiSearchEnabled) "一句话描述想要的插件，点右侧 AI 搜…" else "搜索 16,000+ 社区插件（名称 / 简介 / 作者）",
                            color = palette.textMuted,
                            fontSize = 12.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = {
                            query = it
                            if (it.isBlank()) aiResults = null
                            pageSize = 24
                        },
                        singleLine = true,
                        textStyle = TextStyle(color = palette.textPrimary, fontSize = 13.sp),
                        cursorBrush = SolidColor(palette.accent),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (query.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .clickable {
                                query = ""
                                aiResults = null
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "清空",
                            tint = palette.textMuted,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
                Surface(
                    onClick = {
                        val next = !settings.aiSearchEnabled
                        onToggleAiSearch(next)
                        if (!next) aiResults = null
                        onToast(if (next) "已开启 AI 搜索（点搜索按钮时才会消耗 Token）" else "已切回本地即时关键词搜索")
                    },
                    shape = RoundedCornerShape(6.dp),
                    color = if (settings.aiSearchEnabled) palette.accent else palette.settingsChipBg,
                ) {
                    Text(
                        text = "AI 搜索",
                        color = if (settings.aiSearchEnabled) Color.White else palette.textSecondary,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                    )
                }
                if (settings.aiSearchEnabled) {
                    Surface(
                        onClick = {
                            if (query.isBlank() || aiSearching) return@Surface
                            aiSearching = true
                            scope.launch {
                                onAiSearch(query)
                                    .onSuccess { aiResults = it }
                                    .onFailure { onToast(it.message ?: "AI 搜索失败") }
                                aiSearching = false
                            }
                        },
                        shape = RoundedCornerShape(6.dp),
                        color = palette.settingsNavActiveBg,
                    ) {
                        Text(
                            text = if (aiSearching) "…" else "搜",
                            color = palette.accent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
            }
        }

        Surface(
            onClick = onOpenDirectInstall,
            shape = RoundedCornerShape(10.dp),
            color = palette.accent,
            modifier = Modifier.height(40.dp).moPressScale(),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(Icons.Rounded.CloudDownload, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                Text("直装", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
            }
        }
    }

    // Live catalog status bar + Region switcher + AI Guess You Like trigger
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.weight(1f),
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(if (catalog.plugins.isNotEmpty()) palette.success else palette.warning),
            )
            Text(
                text = when {
                    catalog.isLoading -> "正在直连 DSH 社区目录…"
                    catalog.plugins.isNotEmpty() -> "直连 ${catalog.totalCount} 个插件 · ${catalog.loadedFrom} (${catalog.loadDurationMs}ms)"
                    else -> catalog.errorMessage ?: "目录未加载"
                },
                color = palette.textSecondary,
                fontSize = 11.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Surface(
                onClick = {
                    val next = if (settings.marketRegion == "china") "global" else "china"
                    onToggleRegion(next)
                },
                shape = RoundedCornerShape(7.dp),
                color = palette.settingsChipBg,
            ) {
                Text(
                    text = if (settings.marketRegion == "china") "大陆加速" else "全球直连",
                    color = palette.textSecondary,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
            IconButton(onClick = onRefresh, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Rounded.Refresh, contentDescription = "刷新目录", tint = palette.textSecondary, modifier = Modifier.size(18.dp))
            }
        }
    }

    // GitHub Runtime Skill Packs & Download Channels card
    GitHubSkillPacksCard(
        settings = settings,
        installedIds = installedIds,
        onInstallDirect = onInstallDirectInput,
        onOpenDirectWith = onOpenDirectInstallWith,
        onCopyUrl = onCopyUrl,
        onToast = onToast,
    )

    // "AI 猜你喜欢" bar (opt-in, zero token cost until clicked)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(enabled = !recommendLoading && catalog.plugins.isNotEmpty()) {
                    recommendLoading = true
                    scope.launch {
                        onAiRecommend(shownRecommendIds)
                            .onSuccess { list ->
                                recommendations = list
                                shownRecommendIds = shownRecommendIds + list.map { it.plugin.id }
                            }
                            .onFailure { onToast(it.message ?: "AI 推荐失败") }
                        recommendLoading = false
                    }
                }
                .padding(vertical = 3.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = palette.accent, modifier = Modifier.size(14.dp))
            Text(
                text = if (recommendLoading) "AI 正在结合你已装和收藏的插件挑选中…" else if (recommendations.isEmpty()) "让 AI 猜你喜欢什么插件" else "AI 猜你喜欢 · 换一批",
                color = palette.accent,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            )
        }
        if (recommendations.isNotEmpty()) {
            Text(
                text = "收起",
                color = palette.textMuted,
                fontSize = 11.5.sp,
                modifier = Modifier.clickable { recommendations = emptyList() },
            )
        }
    }

    // AI Search or AI Guess You Like result strip
    val activeAiList = aiResults ?: recommendations.takeIf { it.isNotEmpty() }
    if (activeAiList != null) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = palette.accentSoft,
            border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (aiResults != null) "AI 搜索挑选结果（${activeAiList.size}）" else "AI 猜你喜欢（${activeAiList.size}）",
                    color = palette.accent,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                for (rec in activeAiList) {
                    CommunityPluginCard(
                        entry = rec.plugin,
                        aiReason = rec.reason,
                        isInstalled = rec.plugin.id in installedIds,
                        isFavorite = rec.plugin.id in settings.favoritePluginIds,
                        onToggleFavorite = { onToggleFavorite(rec.plugin.id) },
                        onClick = { onSelectPreview(rec.plugin) },
                    )
                }
            }
        }
    }

    // Category filter bar (23 categories from catalog)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        MarketChip("全部", selectedCategory == null) {
            selectedCategory = null
            pageSize = 24
        }
        for ((catId, catLabel) in catalog.categories) {
            MarketChip(catLabel, selectedCategory == catId) {
                selectedCategory = catId
                pageSize = 24
            }
        }
    }

    // Sort row
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (mode in MarketSortMode.entries) {
            MarketChip(mode.label, sortMode == mode) { sortMode = mode }
        }
    }

    // Loading / Error / List
    if (catalog.isLoading && catalog.plugins.isEmpty()) {
        Box(
            modifier = Modifier.fillMaxWidth().padding(vertical = 36.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                CircularProgressIndicator(color = palette.accent, strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
                Text("正在直连拉取社区插件目录…", color = palette.textSecondary, fontSize = 13.sp)
            }
        }
    } else if (filteredPlugins.isEmpty()) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = palette.settingsCard,
            border = BorderStroke(1.dp, palette.settingsCardBorder),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = catalog.errorMessage ?: "当前筛选条件下没有匹配的插件",
                    color = palette.textSecondary,
                    fontSize = 13.sp,
                )
                OutlinedButton(onClick = onRefresh, shape = RoundedCornerShape(9.dp)) {
                    Text("重试拉取目录", color = palette.accent, fontSize = 12.5.sp)
                }
            }
        }
    } else {
        val visibleSlice = filteredPlugins.take(pageSize)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            visibleSlice.forEachIndexed { idx, entry ->
                CommunityPluginCard(
                    entry = entry,
                    aiReason = null,
                    isInstalled = entry.id in installedIds,
                    isFavorite = entry.id in settings.favoritePluginIds,
                    onToggleFavorite = { onToggleFavorite(entry.id) },
                    onClick = { onSelectPreview(entry) },
                    modifier = Modifier.moRiseIn(key = "disc_${entry.id}", staggerIndex = idx.coerceAtMost(8), offsetDp = 10.dp),
                )
            }
            if (filteredPlugins.size > pageSize) {
                OutlinedButton(
                    onClick = { pageSize += 24 },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, palette.settingsCardBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "加载更多（已显示 $pageSize / ${filteredPlugins.size}）",
                        color = palette.textPrimary,
                        fontSize = 12.5.sp,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CommunityPluginCard(
    entry: CommunityPluginEntry,
    aiReason: String?,
    isInstalled: Boolean,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSilkPalette.current
    val badgeColor = when (entry.adapterBadge) {
        PluginAdapterBadge.THEME_AUTO -> Color(0xFFC084FC)
        PluginAdapterBadge.SKILL_AUTO -> palette.success
        PluginAdapterBadge.TOOL_AUTO -> palette.accent
        else -> palette.textSecondary
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(13.dp),
        color = palette.settingsCard,
        border = BorderStroke(
            1.dp,
            if (isInstalled) palette.accent.copy(alpha = 0.55f) else palette.settingsCardBorder,
        ),
        modifier = modifier.fillMaxWidth().moPressScale(),
    ) {
        Column(modifier = Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = entry.name,
                        color = palette.textPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Surface(
                        shape = RoundedCornerShape(5.dp),
                        color = badgeColor.copy(alpha = 0.16f),
                    ) {
                        Text(
                            text = entry.adapterBadge.label,
                            color = badgeColor,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    IconButton(onClick = onToggleFavorite, modifier = Modifier.size(36.dp)) {
                        Icon(
                            imageVector = if (isFavorite) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                            contentDescription = "收藏",
                            tint = if (isFavorite) palette.warning else palette.textMuted,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(7.dp),
                        color = if (isInstalled) palette.successSoft else palette.accent,
                    ) {
                        Text(
                            text = if (isInstalled) "✓ 已安装" else "安装",
                            color = if (isInstalled) palette.success else Color.White,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            if (!aiReason.isNullOrBlank()) {
                Text(
                    text = "AI 理由：$aiReason",
                    color = palette.accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
            }

            Text(
                text = entry.displayDescription,
                color = palette.textSecondary,
                fontSize = 12.sp,
                lineHeight = 19.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("@${entry.owner}", color = palette.textMuted, fontSize = 11.sp)
                    if (entry.stars > 0) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            Icon(Icons.Rounded.Star, contentDescription = null, tint = palette.warning, modifier = Modifier.size(12.dp))
                            Text(formatCompactCount(entry.stars), color = palette.textMuted, fontSize = 11.sp)
                        }
                    }
                    if (entry.downloads > 0) {
                        Text("${formatCompactCount(entry.downloads)} 下载", color = palette.textMuted, fontSize = 11.sp)
                    }
                    if (entry.version.isNotBlank()) {
                        Text("v${entry.version}", color = palette.textMuted, fontSize = 11.sp)
                    }
                }
            }

            if (entry.capabilities.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for (cap in entry.capabilities.take(5)) {
                        val sensitive = SilkPluginEngine.isSensitiveCapability(cap)
                        Surface(
                            shape = RoundedCornerShape(5.dp),
                            color = if (sensitive) palette.warning.copy(alpha = 0.14f) else palette.settingsChipBg,
                        ) {
                            Text(
                                text = SilkPluginEngine.capabilityLabel(cap),
                                color = if (sensitive) palette.warning else palette.textMuted,
                                fontSize = 10.sp,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MarketThemesTab(
    settings: AppSettings,
    catalog: MarketCatalogState,
    onApplyTheme: (String, String) -> Unit,
    onDeleteCustomTheme: (CustomThemePack) -> Unit,
    onSelectCommunityTheme: (CommunityPluginEntry) -> Unit,
    onOpenDirectInstall: () -> Unit,
) {
    val palette = LocalSilkPalette.current
    val allLocalThemes = remember(settings.customThemes) {
        SilkThemeCatalog.builtIns + settings.customThemes
    }
    val communityThemes = remember(catalog.plugins) {
        catalog.plugins
            .filter { "theme" in it.categories }
            .sortedByDescending { it.stars * 2 + it.downloads / 10 }
            .take(16)
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = "点击任意主题立刻生效（无需重启，主题之间互斥）",
            color = palette.textSecondary,
            fontSize = 12.sp,
            modifier = Modifier.weight(1f),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (settings.activeThemeId != "auto") {
                TextButton(onClick = { onApplyTheme("auto", "跟随深浅色设置") }) {
                    Text("恢复默认", color = palette.textSecondary, fontSize = 12.sp)
                }
            }
            Surface(
                onClick = onOpenDirectInstall,
                shape = RoundedCornerShape(8.dp),
                color = palette.accent,
                modifier = Modifier.moPressScale(),
            ) {
                Text(
                    text = "+ 导入主题",
                    color = Color.White,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for (pack in allLocalThemes) {
            val active = settings.activeThemeId == pack.id
            val isCustom = settings.customThemes.any { it.id == pack.id }
            Surface(
                onClick = { onApplyTheme(pack.id, pack.name) },
                shape = RoundedCornerShape(13.dp),
                color = palette.settingsCard,
                border = BorderStroke(
                    1.5.dp,
                    if (active) palette.accent else palette.settingsCardBorder,
                ),
                modifier = Modifier.fillMaxWidth().moPressScale(),
            ) {
                Row(
                    modifier = Modifier.padding(13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // Mini visual color swatch preview
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(pack.canvasHex))
                            .border(1.dp, Color(pack.borderHex), RoundedCornerShape(10.dp))
                            .padding(5.dp),
                    ) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            Box(
                                modifier = Modifier
                                    .width(10.dp)
                                    .height(32.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(Color(pack.sidebarHex)),
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Box(
                                    modifier = Modifier
                                        .width(20.dp)
                                        .height(10.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(Color(pack.accentHex)),
                                )
                                Box(
                                    modifier = Modifier
                                        .width(20.dp)
                                        .height(18.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(Color(pack.cardHex)),
                                )
                            }
                        }
                    }

                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(pack.name, color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Surface(shape = RoundedCornerShape(5.dp), color = palette.settingsChipBg) {
                                Text(
                                    text = if (pack.isDark) "暗色" else "亮色",
                                    color = palette.textMuted,
                                    fontSize = 10.sp,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.5.dp),
                                )
                            }
                            if (isCustom) {
                                Surface(shape = RoundedCornerShape(5.dp), color = palette.accentSoft) {
                                    Text(
                                        text = "社区编译",
                                        color = palette.accent,
                                        fontSize = 10.sp,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.5.dp),
                                    )
                                }
                            }
                        }
                        Text(
                            text = pack.description.ifBlank { "作者：${pack.author}" },
                            color = palette.textSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (isCustom) {
                            IconButton(onClick = { onDeleteCustomTheme(pack) }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "卸载主题", tint = palette.textMuted, modifier = Modifier.size(16.dp))
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (active) palette.successSoft else palette.settingsChipBg,
                        ) {
                            Text(
                                text = if (active) "✓ 使用中" else "应用",
                                color = if (active) palette.success else palette.textPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    if (communityThemes.isNotEmpty()) {
        Spacer(modifier = Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Rounded.Palette, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
            Text(
                text = "社区 CSS 主题直装（自动编译为 120Hz 原生主题）",
                color = palette.textPrimary,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (themeEntry in communityThemes) {
                Surface(
                    onClick = { onSelectCommunityTheme(themeEntry) },
                    shape = RoundedCornerShape(11.dp),
                    color = palette.settingsCard,
                    border = BorderStroke(1.dp, palette.settingsCardBorder),
                    modifier = Modifier.fillMaxWidth().moPressScale(),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${themeEntry.name} · ★${themeEntry.stars}", color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            Text(themeEntry.displayDescription, color = palette.textSecondary, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text("下载并编译", color = palette.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun MarketFavoritesTab(
    settings: AppSettings,
    catalog: MarketCatalogState,
    onSelectPreview: (CommunityPluginEntry) -> Unit,
    onRemoveFavorite: (String) -> Unit,
    onCleanMissing: () -> Unit,
) {
    val palette = LocalSilkPalette.current
    val favEntries = remember(settings.favoritePluginIds, catalog.plugins) {
        val byId = catalog.plugins.associateBy { it.id }
        settings.favoritePluginIds.mapNotNull { byId[it] }
    }
    val missingCount = (settings.favoritePluginIds.size - favEntries.size).coerceAtLeast(0)
    val installedIds = remember(settings.customPlugins) { settings.customPlugins.map { it.id }.toSet() }

    if (missingCount > 0 && catalog.plugins.isNotEmpty()) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = palette.warning.copy(alpha = 0.14f),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("有 $missingCount 个收藏条目已从目录移除", color = palette.warning, fontSize = 12.sp)
                TextButton(onClick = onCleanMissing) {
                    Text("一键清理", color = palette.warning, fontSize = 12.sp)
                }
            }
        }
    }

    if (favEntries.isEmpty()) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = palette.settingsCard,
            border = BorderStroke(1.dp, palette.settingsCardBorder),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(Icons.Rounded.BookmarkBorder, contentDescription = null, tint = palette.textMuted, modifier = Modifier.size(28.dp))
                Text("暂无收藏插件", color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Text("在「发现」页点书签图标即可收藏，AI 猜你喜欢也会参考你的收藏列表。", color = palette.textMuted, fontSize = 12.sp)
            }
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            for (entry in favEntries) {
                CommunityPluginCard(
                    entry = entry,
                    aiReason = null,
                    isInstalled = entry.id in installedIds,
                    isFavorite = true,
                    onToggleFavorite = { onRemoveFavorite(entry.id) },
                    onClick = { onSelectPreview(entry) },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MarketInstalledTab(
    settings: AppSettings,
    onTogglePlugin: (String, Boolean) -> Unit,
    onToggleGroup: (Set<String>, Boolean) -> Unit,
    onSetNote: (String, String) -> Unit,
    onSetGroup: (String, String) -> Unit,
    onUninstallCustom: (String) -> Unit,
    onOpenDirectInstall: () -> Unit,
) {
    val palette = LocalSilkPalette.current
    var collapsedGroups by remember { mutableStateOf<Set<String>>(emptySet()) }
    var editingMetaFor by remember { mutableStateOf<Pair<String, String>?>(null) } // (id, name)
    var confirmUninstallId by remember { mutableStateOf<String?>(null) }
    var installedQuery by remember { mutableStateOf("") }

    val allManifests = remember(settings.customPlugins) {
        SilkPluginCatalog.allPlugins(settings.customPlugins)
    }
    val customById = remember(settings.customPlugins) { settings.customPlugins.associateBy { it.id } }

    val filteredManifests = remember(allManifests, installedQuery, settings.pluginNotes, settings.pluginGroups) {
        val q = installedQuery.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) allManifests else allManifests.filter { m ->
            m.name.lowercase(Locale.ROOT).contains(q) ||
                m.summary.lowercase(Locale.ROOT).contains(q) ||
                (settings.pluginNotes[m.id]?.lowercase(Locale.ROOT)?.contains(q) == true) ||
                (settings.pluginGroups[m.id]?.lowercase(Locale.ROOT)?.contains(q) == true)
        }
    }

    val grouped = remember(filteredManifests, settings.pluginGroups) {
        filteredManifests.groupBy { m -> settings.pluginGroups[m.id]?.takeIf { it.isNotBlank() } ?: "未分组" }
            .toList()
            .sortedBy { if (it.first == "未分组") "zzz" else it.first }
    }

    editingMetaFor?.let { (pluginId, pluginName) ->
        PluginMetaEditDialog(
            pluginName = pluginName,
            initialNote = settings.pluginNotes[pluginId].orEmpty(),
            initialGroup = settings.pluginGroups[pluginId].orEmpty(),
            onSave = { note, group ->
                onSetNote(pluginId, note)
                onSetGroup(pluginId, group)
                editingMetaFor = null
            },
            onDismiss = { editingMetaFor = null },
        )
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = palette.settingsCard,
        border = BorderStroke(1.dp, palette.settingsCardBorder),
        modifier = Modifier.fillMaxWidth().height(40.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(Icons.Rounded.Search, contentDescription = null, tint = palette.textMuted, modifier = Modifier.size(16.dp))
            Box(modifier = Modifier.weight(1f)) {
                if (installedQuery.isEmpty()) {
                    Text("搜索已安装插件、备注或分组…", color = palette.textMuted, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                BasicTextField(
                    value = installedQuery,
                    onValueChange = { installedQuery = it },
                    singleLine = true,
                    textStyle = TextStyle(color = palette.textPrimary, fontSize = 13.sp),
                    cursorBrush = SolidColor(palette.accent),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (installedQuery.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .clickable { installedQuery = "" },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "清除", tint = palette.textMuted, modifier = Modifier.size(15.dp))
                }
            }
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Surface(
                onClick = {
                    val allNames = grouped.map { it.first }.toSet()
                    collapsedGroups = if (collapsedGroups.size == allNames.size) emptySet() else allNames
                },
                shape = RoundedCornerShape(8.dp),
                color = palette.settingsChipBg,
            ) {
                Text(
                    text = if (collapsedGroups.isNotEmpty()) "全部展开" else "全部收起",
                    color = palette.textSecondary,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        }
        Surface(
            onClick = onOpenDirectInstall,
            shape = RoundedCornerShape(8.dp),
            color = palette.accent,
            modifier = Modifier.moPressScale(),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                Text("安装 GitHub / npm", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        for ((groupName, members) in grouped) {
            val isCollapsed = groupName in collapsedGroups
            val memberIds = members.map { it.id }.toSet()
            val enabledCount = memberIds.count { it in settings.enabledPlugins }
            val allOn = enabledCount == memberIds.size

            Surface(
                shape = RoundedCornerShape(13.dp),
                color = palette.settingsCard,
                border = BorderStroke(1.dp, palette.settingsCardBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clickable {
                                    collapsedGroups = if (isCollapsed) collapsedGroups - groupName else collapsedGroups + groupName
                                },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = if (isCollapsed) Icons.Rounded.ExpandMore else Icons.Rounded.ExpandLess,
                                contentDescription = null,
                                tint = palette.textMuted,
                                modifier = Modifier.size(18.dp),
                            )
                            Icon(Icons.Rounded.FolderOpen, contentDescription = null, tint = palette.accent, modifier = Modifier.size(15.dp))
                            Text(
                                text = "$groupName（$enabledCount/${members.size}）",
                                color = palette.textPrimary,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Switch(
                            checked = allOn,
                            onCheckedChange = { onToggleGroup(memberIds, it) },
                            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = palette.accent),
                        )
                    }

                    AnimatedVisibility(visible = !isCollapsed) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (plugin in members) {
                                val enabled = plugin.id in settings.enabledPlugins
                                val customSpec = customById[plugin.id]
                                val customNote = settings.pluginNotes[plugin.id]
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = palette.canvas,
                                    border = BorderStroke(
                                        1.dp,
                                        if (enabled) palette.accent.copy(alpha = 0.35f) else palette.settingsCardBorder,
                                    ),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(11.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                Text(plugin.name, color = palette.textPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                                                Text("v${plugin.version}", color = palette.textMuted, fontSize = 10.5.sp)
                                                if (plugin.builtIn) {
                                                    Surface(shape = RoundedCornerShape(4.dp), color = palette.settingsChipBg) {
                                                        Text("原生", color = palette.textSecondary, fontSize = 9.5.sp, modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp))
                                                    }
                                                }
                                            }
                                            Text(
                                                text = customNote?.let { "备注：$it" } ?: plugin.summary,
                                                color = if (customNote != null) palette.accent else palette.textSecondary,
                                                fontSize = 11.5.sp,
                                                lineHeight = 16.sp,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            if (customSpec != null && customSpec.mountedAdapters.isNotEmpty()) {
                                                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                    for (ad in customSpec.mountedAdapters) {
                                                        Surface(shape = RoundedCornerShape(4.dp), color = palette.successSoft) {
                                                            Text(ad, color = palette.success, fontSize = 9.5.sp, modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.5.dp))
                                                        }
                                                    }
                                                }
                                            }
                                        }

                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                            IconButton(
                                                onClick = { editingMetaFor = plugin.id to plugin.name },
                                                modifier = Modifier.size(36.dp),
                                            ) {
                                                Icon(Icons.Rounded.EditNote, contentDescription = "备注与分组", tint = palette.textMuted, modifier = Modifier.size(18.dp))
                                            }
                                            if (!plugin.builtIn) {
                                                if (confirmUninstallId == plugin.id) {
                                                    TextButton(
                                                        onClick = {
                                                            confirmUninstallId = null
                                                            onUninstallCustom(plugin.id)
                                                        },
                                                    ) {
                                                        Text("确认卸载", color = palette.danger, fontSize = 11.sp)
                                                    }
                                                } else {
                                                    IconButton(
                                                        onClick = { confirmUninstallId = plugin.id },
                                                        modifier = Modifier.size(36.dp),
                                                    ) {
                                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "卸载", tint = palette.textMuted, modifier = Modifier.size(18.dp))
                                                    }
                                                }
                                            }
                                            Switch(
                                                checked = enabled,
                                                onCheckedChange = { onTogglePlugin(plugin.id, it) },
                                                colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = palette.accent),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MarketBackupTab(
    settings: AppSettings,
    onExportJson: () -> String,
    onImportJson: (String) -> Unit,
    onAddSource: (String, String) -> Unit,
    onDeleteSource: (String) -> Unit,
) {
    val palette = LocalSilkPalette.current
    var exportedPreview by remember { mutableStateOf("") }
    var importDraft by remember { mutableStateOf("") }
    var srcName by remember { mutableStateOf("") }
    var srcUrl by remember { mutableStateOf("") }

    Surface(
        shape = RoundedCornerShape(13.dp),
        color = palette.settingsCard,
        border = BorderStroke(1.dp, palette.settingsCardBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("导出与合并恢复", color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(
                text = "导出内容包含已启用插件、已装扩展、编译主题、收藏、备注、分组与自定义索引源。恢复采用合并策略，不会清空新装插件。",
                color = palette.textSecondary,
                fontSize = 12.sp,
                lineHeight = 17.sp,
            )
            Button(
                onClick = { exportedPreview = onExportJson() },
                shape = RoundedCornerShape(9.dp),
                colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                modifier = Modifier.fillMaxWidth().moPressScale(),
            ) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("导出并复制备份 JSON", fontSize = 13.sp)
            }
            if (exportedPreview.isNotBlank()) {
                Text(
                    text = exportedPreview.take(480) + if (exportedPreview.length > 480) "\n…" else "",
                    color = palette.textMuted,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.canvas)
                        .padding(10.dp),
                )
            }

            OutlinedTextField(
                value = importDraft,
                onValueChange = { importDraft = it },
                label = { Text("粘贴备份 JSON 以合并恢复", fontSize = 12.sp) },
                minLines = 3,
                maxLines = 5,
                shape = RoundedCornerShape(10.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = palette.accent,
                    unfocusedBorderColor = palette.settingsCardBorder,
                    focusedContainerColor = palette.canvas,
                    unfocusedContainerColor = palette.canvas,
                    focusedTextColor = palette.textPrimary,
                    unfocusedTextColor = palette.textPrimary,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedButton(
                onClick = {
                    if (importDraft.isNotBlank()) {
                        onImportJson(importDraft)
                        importDraft = ""
                    }
                },
                enabled = importDraft.isNotBlank(),
                shape = RoundedCornerShape(9.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("校验并合并恢复", color = palette.textPrimary, fontSize = 13.sp)
            }
        }
    }

    // Custom catalog index sources
    Surface(
        shape = RoundedCornerShape(13.dp),
        color = palette.settingsCard,
        border = BorderStroke(1.dp, palette.settingsCardBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("插件目录索引源", color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(
                text = "默认直连 DSH 社区公开目录（CC0-1.0），也可叠加任意企业私有或社区 plugins.json 源。",
                color = palette.textSecondary,
                fontSize = 12.sp,
            )
            Surface(shape = RoundedCornerShape(9.dp), color = palette.canvas, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("DSH 社区公开目录 (内置默认)", color = palette.textPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                        Text("cdn.jsdelivr.net/npm/dsh-plugin-catalog/plugins.json", color = palette.textMuted, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                    }
                    Text("已启用", color = palette.success, fontSize = 11.5.sp)
                }
            }
            for (src in settings.marketSources) {
                Surface(shape = RoundedCornerShape(9.dp), color = palette.canvas, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(src.name, color = palette.textPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                            Text(src.url, color = palette.textMuted, fontSize = 11.sp, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(onClick = { onDeleteSource(src.id) }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除源", tint = palette.textMuted, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = srcName,
                    onValueChange = { srcName = it },
                    label = { Text("源名称", fontSize = 11.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(9.dp),
                    modifier = Modifier.weight(0.4f),
                )
                OutlinedTextField(
                    value = srcUrl,
                    onValueChange = { srcUrl = it },
                    label = { Text("plugins.json 地址", fontSize = 11.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(9.dp),
                    modifier = Modifier.weight(0.6f),
                )
            }
            OutlinedButton(
                onClick = {
                    if (srcUrl.isNotBlank()) {
                        onAddSource(srcName, srcUrl)
                        srcName = ""
                        srcUrl = ""
                    }
                },
                enabled = srcUrl.isNotBlank(),
                shape = RoundedCornerShape(9.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("+ 添加索引源", color = palette.accent, fontSize = 12.5.sp)
            }
        }
    }
}

@Composable
private fun MarketDiagnosticsTab(
    onRunDiagnostics: suspend () -> MarketDiagnosticsReport,
    onCopyLog: (String) -> Unit,
) {
    val palette = LocalSilkPalette.current
    val scope = rememberCoroutineScope()
    var report by remember { mutableStateOf<MarketDiagnosticsReport?>(null) }
    var running by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        running = true
        report = onRunDiagnostics()
        running = false
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Button(
            onClick = {
                if (!running) {
                    running = true
                    scope.launch {
                        report = onRunDiagnostics()
                        running = false
                    }
                }
            },
            shape = RoundedCornerShape(9.dp),
            colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
            modifier = Modifier.weight(1f).moPressScale(),
        ) {
            Icon(Icons.Rounded.HealthAndSafety, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(if (running) "正在检测…" else "重新诊断", fontSize = 12.5.sp)
        }
        OutlinedButton(
            onClick = { report?.let { onCopyLog(it.sanitizedLog) } },
            enabled = report != null,
            shape = RoundedCornerShape(9.dp),
            modifier = Modifier.weight(1f),
        ) {
            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
            Spacer(modifier = Modifier.width(5.dp))
            Text("导出脱敏日志", color = palette.textPrimary, fontSize = 12.5.sp)
        }
    }

    report?.let { r ->
        Surface(
            shape = RoundedCornerShape(13.dp),
            color = palette.settingsCard,
            border = BorderStroke(1.dp, palette.settingsCardBorder),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DiagLine("目录连接状态", r.catalogStatus, palette.success)
                DiagLine("网络线路", r.networkRoute, palette.textPrimary)
                DiagLine("插件概览", "内置 ${r.installedNativeCount} · 社区 ${r.installedCommunityCount} · 编译主题 ${r.compiledThemeCount}", palette.textPrimary)
                DiagLine("本地沙盒占用", "${r.diskUsageKb} KB", palette.textSecondary)
                DiagLine("本机 Node 运行时", r.localNodePath ?: "未检测到（可选，Skill 与主题无需 Node）", if (r.localNodePath != null) palette.success else palette.textMuted)
                DiagLine("本机 DSH CLI", r.localDshPath ?: "未检测到（可选，检测到可直接桥接）", if (r.localDshPath != null) palette.success else palette.textMuted)
            }
        }

        if (r.capabilityAudit.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(13.dp),
                color = palette.settingsCard,
                border = BorderStroke(1.dp, palette.settingsCardBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("已安装扩展权限审计", color = palette.textPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                    for ((name, caps) in r.capabilityAudit) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(name, color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            Text(
                                text = caps.joinToString(" · ") { SilkPluginEngine.capabilityLabel(it) }.ifBlank { "无敏感权限" },
                                color = palette.textMuted,
                                fontSize = 11.5.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DiagLine(label: String, value: String, valueColor: Color) {
    val palette = LocalSilkPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, color = palette.textMuted, fontSize = 11.sp)
        Text(value, color = valueColor, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PluginInstallPreviewDialog(
    entry: CommunityPluginEntry,
    alreadyInstalled: Boolean,
    onInstallSilk: suspend ((String) -> Unit) -> PluginInstallResult,
    onBridgeDsh: suspend () -> String,
    onCopy: (String, String) -> Unit,
    onToast: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalSilkPalette.current
    val scope = rememberCoroutineScope()
    var installing by remember { mutableStateOf(false) }
    var progressText by remember { mutableStateOf<String?>(null) }
    var installDetails by remember { mutableStateOf<List<String>>(emptyList()) }
    var bridgeOutput by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!installing) onDismiss() },
        containerColor = palette.settingsCard,
        titleContentColor = palette.textPrimary,
        textContentColor = palette.textSecondary,
        shape = RoundedCornerShape(16.dp),
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(entry.name, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = palette.textPrimary)
                Text(
                    text = "@${entry.owner} · ★${entry.stars} · ${entry.adapterBadge.label}",
                    fontSize = 12.sp,
                    color = palette.textMuted,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(entry.displayDescription, color = palette.textPrimary, fontSize = 13.sp, lineHeight = 19.sp)

                // Static capability security check section
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = palette.canvas,
                    border = BorderStroke(1.dp, palette.settingsCardBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Rounded.Shield, contentDescription = null, tint = palette.accent, modifier = Modifier.size(15.dp))
                            Text("装前安全能力扫描", color = palette.textPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                        if (entry.capabilities.isEmpty()) {
                            Text("静态扫描未发现敏感系统能力声明（仍请仅安装信任来源）。", color = palette.textMuted, fontSize = 11.5.sp)
                        } else {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                for (cap in entry.capabilities) {
                                    val sensitive = SilkPluginEngine.isSensitiveCapability(cap)
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = if (sensitive) palette.warning.copy(alpha = 0.16f) else palette.settingsChipBg,
                                    ) {
                                        Text(
                                            text = SilkPluginEngine.capabilityLabel(cap),
                                            color = if (sensitive) palette.warning else palette.textSecondary,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                        )
                                    }
                                }
                            }
                        }
                        if (entry.capabilityRedLines.isNotEmpty()) {
                            Text(
                                text = "风险提示：${entry.capabilityRedLines.joinToString("；")}",
                                color = palette.danger,
                                fontSize = 11.5.sp,
                            )
                        }
                    }
                }

                if (entry.npm.isNotBlank() || entry.url.isNotBlank()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (entry.npm.isNotBlank()) {
                            Text("npm 包：${entry.npm}", color = palette.textMuted, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace)
                        }
                        if (entry.url.isNotBlank()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = entry.url,
                                    color = palette.accent,
                                    fontSize = 11.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = { onCopy(entry.url, "仓库地址") }) {
                                    Text("复制", fontSize = 11.5.sp)
                                }
                            }
                        }
                    }
                }

                if (progressText != null) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (installing) {
                            CircularProgressIndicator(color = palette.accent, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                        }
                        Text(progressText!!, color = palette.accent, fontSize = 12.sp)
                    }
                }

                if (installDetails.isNotEmpty()) {
                    Surface(shape = RoundedCornerShape(9.dp), color = palette.successSoft, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            for (line in installDetails) {
                                Text("• $line", color = palette.success, fontSize = 11.5.sp)
                            }
                        }
                    }
                }

                if (bridgeOutput != null) {
                    Text(
                        text = bridgeOutput!!,
                        color = palette.textPrimary,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(palette.canvas)
                            .padding(8.dp),
                    )
                }

                // Secondary row: bridge to local DSH or copy CLI command
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            if (!installing) {
                                installing = true
                                progressText = "正在通过本机通道桥接安装到 DSH…"
                                scope.launch {
                                    bridgeOutput = onBridgeDsh()
                                    progressText = null
                                    installing = false
                                }
                            }
                        },
                        shape = RoundedCornerShape(9.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Rounded.Terminal, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("桥接装到 DSH", color = palette.textPrimary, fontSize = 11.5.sp)
                    }
                    if (entry.installCommand.isNotBlank()) {
                        OutlinedButton(
                            onClick = { onCopy(entry.installCommand, "安装命令") },
                            shape = RoundedCornerShape(9.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("复制命令", color = palette.textPrimary, fontSize = 11.5.sp)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !installing,
                onClick = {
                    installing = true
                    progressText = "准备直连下载…"
                    scope.launch {
                        val res = onInstallSilk { step -> progressText = step }
                        installing = false
                        progressText = null
                        installDetails = res.detailLines
                        onToast(res.message)
                    }
                },
                shape = RoundedCornerShape(9.dp),
                colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
            ) {
                Icon(if (alreadyInstalled) Icons.Rounded.Refresh else Icons.Rounded.CloudDownload, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(modifier = Modifier.width(5.dp))
                Text(if (alreadyInstalled) "重新拉取挂载" else "直连下载并挂载", fontSize = 12.5.sp)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !installing) {
                Text("关闭", color = palette.textSecondary)
            }
        },
    )
}

@Composable
private fun GitHubSkillPacksCard(
    settings: AppSettings,
    installedIds: Set<String>,
    onInstallDirect: suspend (String, (String) -> Unit) -> PluginInstallResult,
    onOpenDirectWith: (String) -> Unit,
    onCopyUrl: (String, String) -> Unit,
    onToast: (String) -> Unit,
) {
    val palette = LocalSilkPalette.current
    val scope = rememberCoroutineScope()
    var showChannels by remember { mutableStateOf(false) }
    var busySlug by remember { mutableStateOf<String?>(null) }
    var batchInstalling by remember { mutableStateOf(false) }

    val packs = SilkPluginEngine.OFFICIAL_SKILL_PACKS
    val installedCount = packs.count { it.id in installedIds }

    Surface(
        shape = RoundedCornerShape(13.dp),
        color = palette.settingsCard,
        border = BorderStroke(1.dp, palette.settingsCardBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(13.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CloudDownload,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "运行技能包 · GitHub 下载途径",
                            color = palette.textPrimary,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Surface(shape = RoundedCornerShape(5.dp), color = palette.settingsNavActiveBg) {
                            Text(
                                text = "$installedCount/${packs.size}",
                                color = palette.accent,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.5.dp),
                            )
                        }
                    }
                    Text(
                        text = "托管于 GitHub（自动走 jsDelivr / 国内加速），按需一键下载挂载",
                        color = palette.textMuted,
                        fontSize = 11.5.sp,
                    )
                }

                Surface(
                    onClick = {
                        if (batchInstalling || busySlug != null) return@Surface
                        val pending = packs.filter { it.recommended && it.id !in installedIds }
                        if (pending.isEmpty()) {
                            onToast("推荐基础运行技能包已全部安装")
                            return@Surface
                        }
                        batchInstalling = true
                        scope.launch {
                            var okCount = 0
                            for (pack in pending) {
                                busySlug = pack.slug
                                val target = if (settings.marketRegion == "china") pack.jsonManifestUrl else pack.githubRawManifestUrl
                                val res = onInstallDirect(target) {}
                                if (res.success) okCount++
                            }
                            busySlug = null
                            batchInstalling = false
                            onToast("已从 GitHub 下载并挂载 $okCount/${pending.size} 套推荐运行技能包")
                        }
                    },
                    shape = RoundedCornerShape(8.dp),
                    color = palette.accent,
                    modifier = Modifier.moPressScale(),
                ) {
                    Text(
                        text = if (batchInstalling) "下载中…" else "一键装基础包",
                        color = Color.White,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }

            // Horizontal row of 6 official GitHub runtime skill packs
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (pack in packs) {
                    val isInstalled = pack.id in installedIds
                    val isBusy = busySlug == pack.slug
                    Surface(
                        onClick = {
                            if (busySlug != null || batchInstalling) return@Surface
                            busySlug = pack.slug
                            scope.launch {
                                val target = if (settings.marketRegion == "china") pack.jsonManifestUrl else pack.githubRawManifestUrl
                                val res = onInstallDirect(target) {}
                                busySlug = null
                                onToast(res.message)
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = palette.canvas,
                        border = BorderStroke(
                            1.dp,
                            if (isInstalled) palette.success.copy(alpha = 0.55f) else palette.settingsCardBorder,
                        ),
                        modifier = Modifier.width(172.dp).moPressScale(),
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = pack.shortName,
                                    color = palette.textPrimary,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = when {
                                        isBusy -> "下载中…"
                                        isInstalled -> "已装"
                                        else -> "下载"
                                    },
                                    color = if (isInstalled) palette.success else palette.accent,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            Text(
                                text = pack.summary,
                                color = palette.textSecondary,
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${pack.slashCommand} · GitHub",
                                color = palette.textMuted,
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                    }
                }
            }

            // Expandable GitHub channels / external skill repositories
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(7.dp))
                    .clickable { showChannels = !showChannels }
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "更多 GitHub 技能仓库与直链下载途径 (${SilkPluginEngine.GITHUB_DOWNLOAD_CHANNELS.size})",
                    color = palette.accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
                Icon(
                    imageVector = if (showChannels) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(16.dp),
                )
            }

            AnimatedVisibility(visible = showChannels) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (ch in SilkPluginEngine.GITHUB_DOWNLOAD_CHANNELS) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = palette.canvas,
                            border = BorderStroke(1.dp, palette.settingsCardBorder),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(ch.title, color = palette.textPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                                        Surface(shape = RoundedCornerShape(4.dp), color = palette.settingsChipBg) {
                                            Text(ch.badge, color = palette.textSecondary, fontSize = 10.sp, modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp))
                                        }
                                    }
                                    Text(ch.subtitle, color = palette.textSecondary, fontSize = 11.sp, lineHeight = 15.sp)
                                    Text(
                                        text = ch.repoUrl,
                                        color = palette.textMuted,
                                        fontSize = 10.5.sp,
                                        fontFamily = FontFamily.Monospace,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                IconButton(
                                    onClick = { onCopyUrl(ch.repoUrl, " GitHub 仓库地址") },
                                    modifier = Modifier.size(28.dp),
                                ) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = "复制地址", tint = palette.textMuted, modifier = Modifier.size(14.dp))
                                }
                                Surface(
                                    onClick = { onOpenDirectWith(ch.installTarget) },
                                    shape = RoundedCornerShape(7.dp),
                                    color = palette.settingsNavActiveBg,
                                    modifier = Modifier.moPressScale(),
                                ) {
                                    Text(
                                        text = "拉取",
                                        color = palette.accent,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DirectInstallDialog(
    initialInput: String = "",
    onInstall: suspend (String, (String) -> Unit) -> PluginInstallResult,
    onToast: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalSilkPalette.current
    val scope = rememberCoroutineScope()
    var input by remember(initialInput) { mutableStateOf(initialInput) }
    var installing by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!installing) onDismiss() },
        containerColor = palette.settingsCard,
        titleContentColor = palette.textPrimary,
        textContentColor = palette.textSecondary,
        shape = RoundedCornerShape(16.dp),
        title = { Text("多途径直装 GitHub 技能包 / 插件", fontSize = 16.sp, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "支持以下全部下载途径（大陆线路自动经 jsDelivr / 镜像加速）：\n• GitHub 仓库或子目录（owner/repo 或 /tree/main/skills/xxx）\n• GitHub 单文件（SKILL.md、blob 链接或 silk-plugin.json）\n• npm 包名（如 @scope/dsh-xxx）或主题 JSON 直链",
                    color = palette.textSecondary,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val quickChannels = listOf(
                        "SilkAgent 核心技能" to "https://cdn.jsdelivr.net/gh/shuo67713-stack/SilkAgent@main/skills/core-runtime/silk-plugin.json",
                        "Anthropic Skills" to "anthropics/skills",
                        "Awesome Skills" to "VoltAgent/awesome-agent-skills",
                    )
                    for ((label, target) in quickChannels) {
                        Surface(
                            onClick = { input = target },
                            shape = RoundedCornerShape(7.dp),
                            color = palette.settingsChipBg,
                        ) {
                            Text(
                                text = label,
                                color = palette.textSecondary,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    label = { Text("GitHub 地址 / SKILL.md / JSON / npm 包名", fontSize = 12.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (status != null) {
                    Text(status!!, color = palette.accent, fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !installing && input.isNotBlank(),
                onClick = {
                    installing = true
                    scope.launch {
                        val res = onInstall(input) { step -> status = step }
                        installing = false
                        onToast(res.message)
                        if (res.success) onDismiss() else status = res.message
                    }
                },
                shape = RoundedCornerShape(9.dp),
                colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
            ) {
                Text(if (installing) "安装中…" else "下载并自动挂载")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !installing) {
                Text("取消", color = palette.textSecondary)
            }
        },
    )
}

@Composable
private fun PluginMetaEditDialog(
    pluginName: String,
    initialNote: String,
    initialGroup: String,
    onSave: (String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalSilkPalette.current
    var note by remember { mutableStateOf(initialNote) }
    var group by remember { mutableStateOf(initialGroup) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.settingsCard,
        titleContentColor = palette.textPrimary,
        textContentColor = palette.textSecondary,
        shape = RoundedCornerShape(16.dp),
        title = { Text("编辑备注与分组 · $pluginName", fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("自定义备注（在列表中代替作者简介）", fontSize = 11.5.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(9.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = group,
                    onValueChange = { group = it },
                    label = { Text("所属分组（留空为未分组）", fontSize = 11.5.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(9.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(note, group) }) {
                Text("保存", color = palette.accent, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消", color = palette.textSecondary)
            }
        },
    )
}

@Composable
private fun MarketChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val palette = LocalSilkPalette.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = if (selected) palette.settingsNavActiveBg else palette.settingsChipBg,
        modifier = Modifier.heightIn(min = 34.dp).moPressScale(),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)) {
            Text(
                text = label,
                color = if (selected) palette.settingsNavActiveIcon else palette.textSecondary,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            )
        }
    }
}

private fun formatCompactCount(count: Int): String = when {
    count >= 10_000 -> String.format(Locale.US, "%.1fw", count / 10_000f)
    count >= 1_000 -> String.format(Locale.US, "%.1fk", count / 1_000f)
    else -> count.toString()
}
