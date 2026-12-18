package dev.silkagent.app

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.silkagent.app.ui.chat.ChatUiState
import dev.silkagent.app.ui.chat.ChatViewModel
import dev.silkagent.app.ui.chat.SilkChatList
import dev.silkagent.app.ui.chat.SilkComposer
import dev.silkagent.app.ui.settings.SettingsOverlay
import dev.silkagent.app.ui.sidebar.SidebarPanel
import dev.silkagent.app.ui.theme.LocalSilkPalette
import dev.silkagent.app.ui.theme.SilkTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestHighestRefreshRate()

        val app = application as SilkAgentApp
        setContent {
            val vm: ChatViewModel = viewModel(
                factory = ChatViewModel.factory(app.repository, app.settingsStore, app.transport)
            )
            val state by vm.uiState.collectAsStateWithLifecycle()

            SilkTheme(themeMode = state.settings.themeMode) {
                SilkAgentRoot(
                    state = state,
                    onSend = vm::sendMessage,
                    onStop = vm::stopGeneration,
                    onNewChat = vm::createNewSession,
                    onSelectSession = vm::selectSession,
                    onTogglePin = vm::togglePin,
                    onDeleteSession = vm::deleteSession,
                    onSearchChange = vm::setSearchQuery,
                    onDismissBanner = vm::dismissBanner,
                    onSaveSettings = { next -> vm.updateSettings { next } },
                )
            }
        }
    }

    private fun requestHighestRefreshRate() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bestMode = display?.supportedModes?.maxByOrNull { it.refreshRate }
            if (bestMode != null) {
                val attrs = window.attributes
                attrs.preferredDisplayModeId = bestMode.modeId
                window.attributes = attrs
            }
        }
    }
}

@Composable
private fun SilkAgentRoot(
    state: ChatUiState,
    onSend: (String) -> Unit,
    onStop: () -> Unit,
    onNewChat: () -> Unit,
    onSelectSession: (String) -> Unit,
    onTogglePin: (dev.silkagent.app.core.model.ChatSession) -> Unit,
    onDeleteSession: (String) -> Unit,
    onSearchChange: (String) -> Unit,
    onDismissBanner: () -> Unit,
    onSaveSettings: (dev.silkagent.app.core.model.AppSettings) -> Unit,
) {
    val palette = LocalSilkPalette.current
    var showSettings by remember { mutableStateOf(false) }
    var desktopSidebarOpen by remember { mutableStateOf(true) }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    val activeTitle = remember(state.sessions, state.activeSessionId) {
        state.sessions.firstOrNull { it.id == state.activeSessionId }?.title ?: "New Conversation"
    }

    // Graded frosted glass: ONLY blur underlying surface when Settings overlay is visible on Android 12+
    val canHardwareBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && state.settings.enableFrostedGlass
    val backdropBlur by animateDpAsState(
        targetValue = if (showSettings && canHardwareBlur) 14.dp else 0.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "settingsBackdropBlur",
    )

    Box(modifier = Modifier.fillMaxSize().background(palette.canvas)) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .then(if (backdropBlur > 0.dp) Modifier.blur(backdropBlur) else Modifier),
        ) {
            val isWide = maxWidth >= 840.dp

            if (isWide) {
                Row(modifier = Modifier.fillMaxSize()) {
                    AnimatedVisibility(visible = desktopSidebarOpen) {
                        Row(modifier = Modifier.fillMaxHeight()) {
                            SidebarPanel(
                                sessions = state.sessions,
                                activeSessionId = state.activeSessionId,
                                searchQuery = state.searchQuery,
                                onSearchChange = onSearchChange,
                                onNewChat = onNewChat,
                                onSelectSession = onSelectSession,
                                onTogglePin = onTogglePin,
                                onDeleteSession = onDeleteSession,
                                onOpenSettings = { showSettings = true },
                                modifier = Modifier.width(284.dp),
                            )
                            VerticalDivider(color = palette.glassBorder, thickness = 0.5.dp)
                        }
                    }

                    ChatWorkspacePane(
                        title = activeTitle,
                        state = state,
                        onToggleMenu = { desktopSidebarOpen = !desktopSidebarOpen },
                        onNewChat = onNewChat,
                        onOpenSettings = { showSettings = true },
                        onSend = onSend,
                        onStop = onStop,
                        onDismissBanner = onDismissBanner,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
            } else {
                ModalNavigationDrawer(
                    drawerState = drawerState,
                    scrimColor = palette.scrim,
                    drawerContent = {
                        ModalDrawerSheet(
                            drawerContainerColor = Color.Transparent,
                            modifier = Modifier.width(300.dp),
                        ) {
                            SidebarPanel(
                                sessions = state.sessions,
                                activeSessionId = state.activeSessionId,
                                searchQuery = state.searchQuery,
                                onSearchChange = onSearchChange,
                                onNewChat = {
                                    onNewChat()
                                    scope.launch { drawerState.close() }
                                },
                                onSelectSession = { id ->
                                    onSelectSession(id)
                                    scope.launch { drawerState.close() }
                                },
                                onTogglePin = onTogglePin,
                                onDeleteSession = onDeleteSession,
                                onOpenSettings = {
                                    scope.launch { drawerState.close() }
                                    showSettings = true
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    },
                ) {
                    ChatWorkspacePane(
                        title = activeTitle,
                        state = state,
                        onToggleMenu = { scope.launch { drawerState.open() } },
                        onNewChat = onNewChat,
                        onOpenSettings = { showSettings = true },
                        onSend = onSend,
                        onStop = onStop,
                        onDismissBanner = onDismissBanner,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = showSettings,
            enter = fadeIn() + scaleIn(
                initialScale = 0.96f,
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
            ),
            exit = fadeOut() + scaleOut(targetScale = 0.97f),
        ) {
            SettingsOverlay(
                settings = state.settings,
                onSave = onSaveSettings,
                onDismiss = { showSettings = false },
            )
        }
    }
}

@Composable
private fun ChatWorkspacePane(
    title: String,
    state: ChatUiState,
    onToggleMenu: () -> Unit,
    onNewChat: () -> Unit,
    onOpenSettings: () -> Unit,
    onSend: (String) -> Unit,
    onStop: () -> Unit,
    onDismissBanner: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSilkPalette.current

    Column(
        modifier = modifier
            .background(palette.canvas)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        // Top minimal header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
            ) {
                IconButton(onClick = onToggleMenu) {
                    Icon(
                        imageVector = Icons.Rounded.Menu,
                        contentDescription = "Toggle sidebar",
                        tint = palette.textPrimary,
                    )
                }
                Text(
                    text = title,
                    color = palette.textPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 6.dp),
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onNewChat) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "New chat",
                        tint = palette.textSecondary,
                        modifier = Modifier.size(22.dp),
                    )
                }
                IconButton(onClick = onOpenSettings) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = "Settings",
                        tint = palette.textSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        val banner = state.bannerMessage
        if (banner != null) {
            Surface(
                onClick = {
                    onDismissBanner()
                    onOpenSettings()
                },
                shape = RoundedCornerShape(12.dp),
                color = palette.accentSoft,
                border = BorderStroke(0.5.dp, palette.glassBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                Text(
                    text = banner,
                    color = palette.accent,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }
        }

        SilkChatList(
            messages = state.messages,
            modelName = state.settings.provider.model,
            onStarterClick = onSend,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        )

        SilkComposer(
            isStreaming = state.isStreaming,
            modelBadge = state.settings.provider.model,
            onSend = onSend,
            onStop = onStop,
            onOpenSettings = onOpenSettings,
        )
    }
}
