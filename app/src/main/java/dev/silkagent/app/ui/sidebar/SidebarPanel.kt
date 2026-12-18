package dev.silkagent.app.ui.sidebar

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material.icons.rounded.ViewSidebar
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.silkagent.app.core.model.ChatSession
import dev.silkagent.app.core.model.PluginIds
import dev.silkagent.app.core.model.ProviderPresets
import dev.silkagent.app.core.model.WorkspaceViewTab
import dev.silkagent.app.ui.motion.moPressScale
import dev.silkagent.app.ui.theme.LocalSilkPalette

@Composable
fun SidebarPanel(
    sessions: List<ChatSession>,
    activeSessionId: String?,
    activeWorkspace: String,
    activeTab: WorkspaceViewTab,
    enabledPlugins: Set<String>,
    isStreaming: Boolean,
    providerPresetId: String,
    apiKeyConfigured: Boolean,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    onNewChat: (String) -> Unit,
    onSelectSession: (String) -> Unit,
    onSelectTab: (WorkspaceViewTab) -> Unit,
    onTogglePin: (ChatSession) -> Unit,
    onDeleteSession: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenMarketplace: () -> Unit,
    onCollapseSidebar: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSilkPalette.current
    var showSearch by remember { mutableStateOf(false) }
    var showNewWorkspaceDialog by remember { mutableStateOf(false) }
    var newWorkspaceName by remember { mutableStateOf("") }
    var customWorkspaces by remember { mutableStateOf(listOf("默认工作区")) }
    val collapsedMap = remember { mutableStateMapOf<String, Boolean>() }

    val groupedSessions = remember(sessions, customWorkspaces, activeWorkspace) {
        val allNames = LinkedHashSet<String>()
        allNames.add("默认工作区")
        allNames.add(activeWorkspace)
        allNames.addAll(customWorkspaces)
        sessions.forEach { allNames.add(it.workspace) }
        allNames.associateWith { ws -> sessions.filter { it.workspace == ws } }
    }

    val providerName = remember(providerPresetId) { ProviderPresets.byId(providerPresetId).name }

    // Pure neutral charcoal AlertDialog (eliminates default Material3 purple tint)
    if (showNewWorkspaceDialog) {
        AlertDialog(
            onDismissRequest = { showNewWorkspaceDialog = false },
            containerColor = palette.settingsCard,
            titleContentColor = palette.textPrimary,
            textContentColor = palette.textSecondary,
            shape = RoundedCornerShape(16.dp),
            title = {
                Text(
                    text = "新建工作区",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            },
            text = {
                OutlinedTextField(
                    value = newWorkspaceName,
                    onValueChange = { newWorkspaceName = it },
                    label = { Text("工作区名称", fontSize = 12.sp) },
                    placeholder = { Text("例如：研发项目 / 日常助手", color = palette.textMuted, fontSize = 13.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = palette.accent,
                        unfocusedBorderColor = palette.settingsCardBorder,
                        focusedContainerColor = palette.canvas,
                        unfocusedContainerColor = palette.canvas,
                        focusedTextColor = palette.textPrimary,
                        unfocusedTextColor = palette.textPrimary,
                        focusedLabelColor = palette.accent,
                        unfocusedLabelColor = palette.textMuted,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val name = newWorkspaceName.trim()
                        if (name.isNotEmpty()) {
                            customWorkspaces = (customWorkspaces + name).distinct()
                            onNewChat(name)
                        }
                        newWorkspaceName = ""
                        showNewWorkspaceDialog = false
                    },
                ) {
                    Text("创建", color = palette.accent, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showNewWorkspaceDialog = false }) {
                    Text("取消", color = palette.textSecondary)
                }
            },
        )
    }

    Column(
        modifier = modifier
            .fillMaxHeight()
            .background(palette.sidebar)
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        // Brand row (100% Chinese badge)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = "SilkAgent",
                    color = palette.textPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.3).sp,
                )
                Surface(
                    shape = RoundedCornerShape(5.dp),
                    color = palette.settingsNavActiveBg,
                ) {
                    Text(
                        text = "120Hz",
                        color = palette.settingsNavActiveIcon,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.5.dp),
                    )
                }
            }
            IconButton(
                onClick = onCollapseSidebar,
                modifier = Modifier.size(30.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.ViewSidebar,
                    contentDescription = "折叠侧边栏",
                    tint = palette.textSecondary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Unified neutral charcoal "+ 新会话" pill button
        Surface(
            onClick = { onNewChat(activeWorkspace) },
            shape = RoundedCornerShape(11.dp),
            color = palette.settingsCard,
            border = BorderStroke(1.dp, palette.settingsCardBorder),
            modifier = Modifier.fillMaxWidth().height(40.dp).moPressScale(),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.AddCircleOutline,
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(17.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "新建会话",
                    color = palette.textPrimary,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Core & Plugin-driven sidebar shortcuts (Context Insight only shows if installed!)
        SidebarNavRow(
            icon = Icons.Rounded.Storefront,
            label = "插件市场",
            badge = "${enabledPlugins.size}",
            selected = false,
            onClick = onOpenMarketplace,
        )
        SidebarNavRow(
            icon = Icons.Rounded.Extension,
            label = "模型与引擎",
            selected = false,
            onClick = onOpenSettings,
        )
        SidebarNavRow(
            icon = Icons.Rounded.Timeline,
            label = "执行轨迹",
            selected = activeTab == WorkspaceViewTab.TRAJECTORY,
            onClick = { onSelectTab(WorkspaceViewTab.TRAJECTORY) },
        )

        if (enabledPlugins.contains(PluginIds.KANBAN)) {
            SidebarNavRow(
                icon = Icons.Rounded.CheckCircleOutline,
                label = "任务看板",
                selected = activeTab == WorkspaceViewTab.TASKS,
                onClick = { onSelectTab(WorkspaceViewTab.TASKS) },
            )
        }
        if (enabledPlugins.contains(PluginIds.CONTEXT_INSIGHT)) {
            SidebarNavRow(
                icon = Icons.Rounded.Insights,
                label = "上下文洞察",
                selected = activeTab == WorkspaceViewTab.CONTEXT,
                onClick = { onSelectTab(WorkspaceViewTab.CONTEXT) },
            )
        }
        if (enabledPlugins.contains(PluginIds.SSH_WORKSPACE)) {
            SidebarNavRow(
                icon = Icons.Rounded.Dns,
                label = "SSH 远程工作区",
                selected = activeTab == WorkspaceViewTab.SSH,
                onClick = { onSelectTab(WorkspaceViewTab.SSH) },
            )
        }
        if (enabledPlugins.contains(PluginIds.PRIVILEGE_SHELL)) {
            SidebarNavRow(
                icon = Icons.Rounded.Terminal,
                label = "特权终端",
                selected = activeTab == WorkspaceViewTab.TERMINAL,
                onClick = { onSelectTab(WorkspaceViewTab.TERMINAL) },
            )
        }
        if (enabledPlugins.contains(PluginIds.MEMORY_VAULT)) {
            SidebarNavRow(
                icon = Icons.Rounded.Memory,
                label = "长期记忆",
                selected = activeTab == WorkspaceViewTab.MEMORY,
                onClick = { onSelectTab(WorkspaceViewTab.MEMORY) },
            )
        }

        Spacer(modifier = Modifier.height(10.dp))
        HorizontalDivider(color = palette.divider, thickness = 0.5.dp)
        Spacer(modifier = Modifier.height(10.dp))

        // Workspaces header + Search / New Workspace actions
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "工作区",
                color = palette.textMuted,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { showSearch = !showSearch },
                    modifier = Modifier.size(28.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = "搜索会话",
                        tint = if (showSearch || searchQuery.isNotEmpty()) palette.accent else palette.textMuted,
                        modifier = Modifier.size(16.dp),
                    )
                }
                IconButton(
                    onClick = { showNewWorkspaceDialog = true },
                    modifier = Modifier.size(28.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CreateNewFolder,
                        contentDescription = "新建工作区",
                        tint = palette.textMuted,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }

        AnimatedVisibility(visible = showSearch || searchQuery.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = palette.settingsCard,
                border = BorderStroke(0.5.dp, palette.settingsCardBorder),
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = palette.textMuted,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (searchQuery.isEmpty()) {
                            Text("搜索会话或内容…", color = palette.textMuted, fontSize = 12.sp)
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = onSearchChange,
                            singleLine = true,
                            textStyle = TextStyle(color = palette.textPrimary, fontSize = 12.sp),
                            cursorBrush = SolidColor(palette.accent),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }

        // Grouped workspace & sessions list
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            for ((wsName, wsSessions) in groupedSessions) {
                val isCollapsed = collapsedMap[wsName] == true
                item(key = "ws_header_$wsName") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { collapsedMap[wsName] = !isCollapsed }
                            .padding(start = 6.dp, end = 2.dp, top = 6.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FolderOpen,
                                contentDescription = null,
                                tint = palette.textSecondary,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = wsName,
                                color = palette.textPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(
                            onClick = { onNewChat(wsName) },
                            modifier = Modifier.size(26.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = "在 $wsName 新建会话",
                                tint = palette.textMuted,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }
                }

                if (!isCollapsed) {
                    items(wsSessions, key = { it.id }) { session ->
                        val selected = session.id == activeSessionId
                        val runningHere = selected && isStreaming
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (selected) palette.surfaceHover else palette.sidebar.copy(alpha = 0f))
                                .clickable { onSelectSession(session.id) }
                                .padding(start = 10.dp, end = 2.dp, top = 7.dp, bottom = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            runningHere -> palette.success
                                            selected -> palette.accent
                                            else -> palette.warning.copy(alpha = 0.7f)
                                        }
                                    ),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = session.title,
                                color = if (selected) palette.textPrimary else palette.textSecondary,
                                fontSize = 13.sp,
                                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = { onTogglePin(session) },
                                modifier = Modifier.size(24.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PushPin,
                                    contentDescription = "置顶会话",
                                    tint = if (session.pinned) palette.accent else palette.textMuted.copy(alpha = 0.45f),
                                    modifier = Modifier.size(13.dp),
                                )
                            }
                            IconButton(
                                onClick = { onDeleteSession(session.id) },
                                modifier = Modifier.size(24.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "删除会话",
                                    tint = palette.textMuted.copy(alpha = 0.55f),
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = palette.divider, thickness = 0.5.dp)
        Spacer(modifier = Modifier.height(6.dp))

        // Bottom account / provider status row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onOpenSettings)
                .padding(horizontal = 8.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.PersonOutline,
                contentDescription = null,
                tint = palette.textSecondary,
                modifier = Modifier.size(18.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (apiKeyConfigured) "已接入 $providerName" else "配置 $providerName 密钥",
                    color = palette.textPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(if (apiKeyConfigured) palette.success else palette.warning),
            )
        }
    }
}

@Composable
private fun SidebarNavRow(
    icon: ImageVector,
    label: String,
    badge: String? = null,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalSilkPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(9.dp))
            .background(if (selected) palette.settingsNavActiveBg else palette.sidebar.copy(alpha = 0f))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) palette.settingsNavActiveIcon else palette.textSecondary,
                modifier = Modifier.size(17.dp),
            )
            Text(
                text = label,
                color = if (selected) palette.textPrimary else palette.textSecondary,
                fontSize = 13.5.sp,
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (badge != null) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = palette.settingsChipBg,
            ) {
                Text(
                    text = badge,
                    color = palette.textMuted,
                    fontSize = 10.5.sp,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                )
            }
        }
    }
}
