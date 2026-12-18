package dev.silkagent.app.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.silkagent.app.core.model.AppSettings
import dev.silkagent.app.core.model.ProviderConfig
import dev.silkagent.app.core.model.ProviderPresets
import dev.silkagent.app.core.model.ProviderProtocol
import dev.silkagent.app.core.model.ThemeMode
import dev.silkagent.app.ui.theme.LocalSilkPalette
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsOverlay(
    settings: AppSettings,
    onSave: (AppSettings) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalSilkPalette.current

    var presetId by remember(settings) { mutableStateOf(settings.provider.presetId) }
    var protocol by remember(settings) { mutableStateOf(settings.provider.protocol) }
    var baseUrl by remember(settings) { mutableStateOf(settings.provider.baseUrl) }
    var apiKey by remember(settings) { mutableStateOf(settings.provider.apiKey) }
    var model by remember(settings) { mutableStateOf(settings.provider.model) }
    var systemPrompt by remember(settings) { mutableStateOf(settings.provider.systemPrompt) }
    var temperature by remember(settings) { mutableFloatStateOf(settings.provider.temperature) }
    var themeMode by remember(settings) { mutableStateOf(settings.themeMode) }
    var frostedGlass by remember(settings) { mutableStateOf(settings.enableFrostedGlass) }
    var showKey by remember { mutableStateOf(false) }

    val activePreset = remember(presetId) { ProviderPresets.byId(presetId) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.scrim)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            )
            .padding(20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = palette.surfaceElevated.copy(alpha = 0.94f),
            border = BorderStroke(0.5.dp, palette.glassBorder),
            shadowElevation = 18.dp,
            modifier = Modifier
                .widthIn(max = 580.dp)
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Settings",
                        color = palette.textPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close",
                            tint = palette.textSecondary,
                        )
                    }
                }

                // Provider Presets
                Text(
                    text = "Provider Preset",
                    color = palette.textSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    for (preset in ProviderPresets.all) {
                        FilterChip(
                            selected = presetId == preset.id,
                            onClick = {
                                presetId = preset.id
                                protocol = preset.protocol
                                baseUrl = preset.defaultBaseUrl
                                model = preset.defaultModel
                            },
                            label = { Text(preset.name, fontSize = 13.sp) },
                        )
                    }
                }

                // Protocol
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (p in ProviderProtocol.entries) {
                        FilterChip(
                            selected = protocol == p,
                            onClick = { protocol = p },
                            label = { Text(p.displayName, fontSize = 12.sp) },
                        )
                    }
                }

                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = { Text("Base URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text("API Key (optional for localhost)") },
                    singleLine = true,
                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showKey = !showKey }) {
                            Icon(
                                imageVector = if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = "Toggle API key visibility",
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = model,
                    onValueChange = { model = it },
                    label = { Text("Model ID") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for (suggested in activePreset.suggestedModels) {
                        FilterChip(
                            selected = model == suggested,
                            onClick = { model = suggested },
                            label = { Text(suggested, fontSize = 12.sp) },
                        )
                    }
                }

                OutlinedTextField(
                    value = systemPrompt,
                    onValueChange = { systemPrompt = it },
                    label = { Text("System Prompt") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )

                Column {
                    Text(
                        text = "Temperature: ${String.format(Locale.US, "%.2f", temperature)}",
                        color = palette.textSecondary,
                        fontSize = 13.sp,
                    )
                    Slider(
                        value = temperature,
                        onValueChange = { temperature = it },
                        valueRange = 0f..1.5f,
                    )
                }

                // Theme Mode
                Text(
                    text = "Appearance",
                    color = palette.textSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (mode in ThemeMode.entries) {
                        FilterChip(
                            selected = themeMode == mode,
                            onClick = { themeMode = mode },
                            label = { Text(mode.label, fontSize = 12.sp) },
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Frosted Modal Backdrop",
                            color = palette.textPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = "Android 12+ RenderEffect blur on overlays only (0 blur on chat scroll)",
                            color = palette.textMuted,
                            fontSize = 12.sp,
                        )
                    }
                    Switch(
                        checked = frostedGlass,
                        onCheckedChange = { frostedGlass = it },
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                Button(
                    onClick = {
                        onSave(
                            AppSettings(
                                provider = ProviderConfig(
                                    presetId = presetId,
                                    protocol = protocol,
                                    baseUrl = baseUrl.trim(),
                                    apiKey = apiKey.trim(),
                                    model = model.trim().ifBlank { activePreset.defaultModel },
                                    systemPrompt = systemPrompt,
                                    temperature = temperature,
                                ),
                                themeMode = themeMode,
                                enableFrostedGlass = frostedGlass,
                            )
                        )
                        onDismiss()
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                ) {
                    Text("Save Configuration", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
