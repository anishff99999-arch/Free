package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.avatar.NovaOrb3D
import com.example.domain.AiProvider
import com.example.domain.AppSettings
import com.example.domain.LanguageMode
import com.example.domain.OrbSize
import com.example.domain.OrbState
import com.example.domain.ThemeMode
import com.example.permissions.PermissionManager
import com.example.permissions.PermissionStatusSnapshot
import com.example.voice.TtsVoiceOption
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    settings: AppSettings,
    availableVoices: List<TtsVoiceOption>,
    isServiceRunning: Boolean,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onRefreshVoices: () -> Unit,
    onTestVoice: () -> Unit,
    onToggleFloatingService: (Boolean) -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var permissions by remember { mutableStateOf(PermissionManager.getSnapshot(context)) }
    var geminiKeyDraft by remember(settings.geminiCustomApiKey) { mutableStateOf(settings.geminiCustomApiKey) }
    var openAiKeyDraft by remember(settings.openAiApiKey) { mutableStateOf(settings.openAiApiKey) }
    var claudeKeyDraft by remember(settings.claudeApiKey) { mutableStateOf(settings.claudeApiKey) }
    var searchKeyDraft by remember(settings.searchApiKey) { mutableStateOf(settings.searchApiKey) }
    var proxyUrlDraft by remember(settings.proxyBaseUrl) { mutableStateOf(settings.proxyBaseUrl) }
    var proxyTokenDraft by remember(settings.proxyAuthToken) { mutableStateOf(settings.proxyAuthToken) }

    LaunchedEffect(Unit) {
        permissions = PermissionManager.getSnapshot(context)
        onRefreshVoices()
    }

    val notificationPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        permissions = PermissionManager.getSnapshot(context)
        if (granted) {
            onToggleFloatingService(true)
        } else {
            onShowMessage("Notification permission recommended for background foreground service.")
        }
    }

    val micPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        permissions = PermissionManager.getSnapshot(context)
    }

    val contactsPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        permissions = PermissionManager.getSnapshot(context)
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier.fillMaxSize()
    ) {
        item {
            Text("Settings Dashboard", style = MaterialTheme.typography.headlineMedium)
            Text(
                text = "Configure AI Brains, Hindi/English Voice, Optional 3D Orb, Background Service, & Permissions",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // 1. AI Brain & Provider Selection
        item {
            SettingsCard(title = "AI Brain & Models", icon = Icons.Filled.Psychology) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AiProvider.entries.forEach { provider ->
                        FilterChip(
                            selected = settings.aiProvider == provider,
                            onClick = { onUpdateSettings { it.copy(aiProvider = provider) } },
                            label = { Text(provider.displayName) }
                        )
                    }
                }

                when (settings.aiProvider) {
                    AiProvider.GEMINI -> {
                        Text(
                            text = "Built-in Firebase AI Logic is ready out of the box (no Gemini API key needed). Select model:",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf("gemini-4-hydrogen", "gemini-3.5-flash-lite", "gemini-3.8-flash").forEach { model ->
                                FilterChip(
                                    selected = settings.geminiModel == model,
                                    onClick = { onUpdateSettings { it.copy(geminiModel = model) } },
                                    label = { Text(model) }
                                )
                            }
                        }
                    }
                    AiProvider.OPENAI -> {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf("gpt-4o-mini", "gpt-4o", "o3-mini").forEach { model ->
                                FilterChip(
                                    selected = settings.openAiModel == model,
                                    onClick = { onUpdateSettings { it.copy(openAiModel = model) } },
                                    label = { Text(model) }
                                )
                            }
                        }
                    }
                    AiProvider.CLAUDE -> {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf("claude-sonnet-4-20250514", "claude-3-5-haiku-latest").forEach { model ->
                                FilterChip(
                                    selected = settings.claudeModel == model,
                                    onClick = { onUpdateSettings { it.copy(claudeModel = model) } },
                                    label = { Text(model) }
                                )
                            }
                        }
                    }
                    AiProvider.PROXY -> {
                        Text(
                            text = "Routes requests through your secure production backend proxy so no API keys sit inside the APK.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // 2. API Keys & Secure Backend Proxy Configuration
        item {
            SettingsCard(title = "API Keys & Backend Proxy", icon = Icons.Filled.Key) {
                OutlinedTextField(
                    value = geminiKeyDraft,
                    onValueChange = { geminiKeyDraft = it },
                    label = { Text("Custom Gemini API Key (Optional Override)") },
                    supportingText = { Text("Leave blank to use built-in keyless Firebase AI Logic.") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = openAiKeyDraft,
                    onValueChange = { openAiKeyDraft = it },
                    label = { Text("OpenAI API Key (sk-...)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = claudeKeyDraft,
                    onValueChange = { claudeKeyDraft = it },
                    label = { Text("Claude Anthropic API Key (sk-ant-...)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = searchKeyDraft,
                    onValueChange = { searchKeyDraft = it },
                    label = { Text("Serper Web Search API Key (Optional)") },
                    supportingText = { Text("Leave blank to use built-in keyless Wikipedia + DuckDuckGo search.") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = proxyUrlDraft,
                    onValueChange = { proxyUrlDraft = it },
                    label = { Text("Production Backend Proxy URL (https://...)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = proxyTokenDraft,
                    onValueChange = { proxyTokenDraft = it },
                    label = { Text("Proxy Bearer Token (Optional)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        onUpdateSettings {
                            it.copy(
                                geminiCustomApiKey = geminiKeyDraft.trim(),
                                openAiApiKey = openAiKeyDraft.trim(),
                                claudeApiKey = claudeKeyDraft.trim(),
                                searchApiKey = searchKeyDraft.trim(),
                                proxyBaseUrl = proxyUrlDraft.trim(),
                                proxyAuthToken = proxyTokenDraft.trim()
                            )
                        }
                        onShowMessage("API configuration saved securely on device.")
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Save API Configuration")
                }
            }
        }

        // 3. Voice Quality & Language
        item {
            SettingsCard(title = "Voice & Language", icon = Icons.Filled.RecordVoiceOver) {
                Text("Conversation Language", style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LanguageMode.entries.forEach { lang ->
                        FilterChip(
                            selected = settings.languageMode == lang,
                            onClick = { onUpdateSettings { it.copy(languageMode = lang) } },
                            label = { Text(lang.displayName) }
                        )
                    }
                }

                SettingToggleRow(
                    title = "Auto-Speak AI Replies",
                    subtitle = "Automatically read responses aloud in Hindi or English",
                    checked = settings.autoSpeakReplies,
                    onCheckedChange = { checked -> onUpdateSettings { it.copy(autoSpeakReplies = checked) } }
                )

                Text(
                    text = "Speech Speed: ${(settings.speechSpeed * 100).roundToInt() / 100f}x",
                    style = MaterialTheme.typography.labelMedium
                )
                Slider(
                    value = settings.speechSpeed,
                    onValueChange = { v -> onUpdateSettings { it.copy(speechSpeed = v) } },
                    valueRange = 0.6f..1.8f
                )

                Text(
                    text = "Voice Pitch: ${(settings.speechPitch * 100).roundToInt() / 100f}",
                    style = MaterialTheme.typography.labelMedium
                )
                Slider(
                    value = settings.speechPitch,
                    onValueChange = { v -> onUpdateSettings { it.copy(speechPitch = v) } },
                    valueRange = 0.7f..1.4f
                )

                if (availableVoices.isNotEmpty()) {
                    Text("Natural TTS Voices (Hindi & English)", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = settings.preferredVoiceName.isBlank(),
                            onClick = { onUpdateSettings { it.copy(preferredVoiceName = "") } },
                            label = { Text("Auto Best Voice") }
                        )
                        availableVoices.take(8).forEach { voice ->
                            FilterChip(
                                selected = settings.preferredVoiceName == voice.name,
                                onClick = { onUpdateSettings { it.copy(preferredVoiceName = voice.name) } },
                                label = { Text(voice.displayLabel) }
                            )
                        }
                    }
                }

                OutlinedButton(
                    onClick = onTestVoice,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Filled.VolumeUp, null)
                    Text(" Test Natural Hindi / English Voice")
                }
            }
        }

        // 4. Optional Floating 3D Orb & Background Service
        item {
            SettingsCard(title = "Floating 3D Orb & Background", icon = Icons.Filled.Layers) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    NovaOrb3D(
                        orbState = OrbState.IDLE,
                        animationsEnabled = settings.orbAnimationsEnabled,
                        size = settings.orbSize.dpValue.dp
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text("3D Glowing Plasma Orb", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = if (isServiceRunning) "Overlay Service: Running" else "Overlay Service: Stopped",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isServiceRunning) Color(0xFF10B981) else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                SettingToggleRow(
                    title = "Floating 3D Orb Overlay",
                    subtitle = "Show movable 3D orb over other apps (Normal Chat stays uncluttered)",
                    checked = settings.floatingOrbEnabled,
                    onCheckedChange = { enabled ->
                        if (enabled && !PermissionManager.getSnapshot(context).overlayGranted) {
                            PermissionManager.openOverlaySettings(context)
                            onShowMessage("Enable 'Display over other apps' for Nova Flow AI, then toggle ON.")
                        } else {
                            onUpdateSettings {
                                it.copy(floatingOrbEnabled = enabled, backgroundServiceEnabled = enabled)
                            }
                            if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                !PermissionManager.getSnapshot(context).notificationsGranted
                            ) {
                                notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                onToggleFloatingService(enabled)
                                if (enabled) {
                                    onShowMessage("Floating 3D Orb enabled! Minimize the app to use it over other apps.")
                                }
                            }
                        }
                    },
                    testTag = "floating_orb_switch"
                )

                SettingToggleRow(
                    title = "Auto-Show Orb When Minimized",
                    subtitle = "Automatically display small orb when leaving Nova Flow AI",
                    checked = settings.showOrbOnMinimize,
                    onCheckedChange = { checked ->
                        if (checked && !PermissionManager.getSnapshot(context).overlayGranted) {
                            PermissionManager.openOverlaySettings(context)
                        } else {
                            onUpdateSettings { it.copy(showOrbOnMinimize = checked) }
                        }
                    }
                )

                SettingToggleRow(
                    title = "Background Foreground Service",
                    subtitle = "Keep assistant notification controls active in background",
                    checked = settings.backgroundServiceEnabled,
                    onCheckedChange = { enabled ->
                        onUpdateSettings { it.copy(backgroundServiceEnabled = enabled) }
                        if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            !PermissionManager.getSnapshot(context).notificationsGranted
                        ) {
                            notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            onToggleFloatingService(enabled)
                        }
                    },
                    testTag = "background_service_switch"
                )

                Text("Orb Size", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OrbSize.entries.forEach { size ->
                        FilterChip(
                            selected = settings.orbSize == size,
                            onClick = { onUpdateSettings { it.copy(orbSize = size) } },
                            label = { Text(size.label) }
                        )
                    }
                }

                SettingToggleRow(
                    title = "Orb 3D Glow & Motion Animations",
                    subtitle = "Disable for minimal battery usage",
                    checked = settings.orbAnimationsEnabled,
                    onCheckedChange = { checked -> onUpdateSettings { it.copy(orbAnimationsEnabled = checked) } }
                )

                OutlinedButton(
                    onClick = { PermissionManager.openBatteryOptimizationSettings(context) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Filled.BatteryChargingFull, null)
                    Text(" Allow Unrestricted Background (Realme / Android 16)")
                }
            }
        }

        // 5. Theme & Privacy
        item {
            SettingsCard(title = "Appearance & Privacy", icon = Icons.Filled.Palette) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.themeMode == mode,
                            onClick = { onUpdateSettings { it.copy(themeMode = mode) } },
                            label = { Text(mode.displayName) }
                        )
                    }
                }
                SettingToggleRow(
                    title = "Auto Web Search",
                    subtitle = "Automatically enrich replies with live web sources",
                    checked = settings.webSearchAuto,
                    onCheckedChange = { checked -> onUpdateSettings { it.copy(webSearchAuto = checked) } }
                )
                SettingToggleRow(
                    title = "Memory Suggestions",
                    subtitle = "Allow quick saving of helpful facts to Smart Memory",
                    checked = settings.memoryAutoSuggest,
                    onCheckedChange = { checked -> onUpdateSettings { it.copy(memoryAutoSuggest = checked) } }
                )
            }
        }

        // 6. Permission Status Panel
        item {
            SettingsCard(title = "Android 16 Permission Status", icon = Icons.Filled.Security) {
                PermissionRow(
                    name = "Microphone (Voice Input)",
                    granted = permissions.microphoneGranted,
                    onAction = { micPermLauncher.launch(Manifest.permission.RECORD_AUDIO) }
                )
                PermissionRow(
                    name = "Display Over Other Apps (3D Orb)",
                    granted = permissions.overlayGranted,
                    onAction = { PermissionManager.openOverlaySettings(context) }
                )
                PermissionRow(
                    name = "Notifications (Background Service)",
                    granted = permissions.notificationsGranted,
                    onAction = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            PermissionManager.openAppDetailsSettings(context)
                        }
                    }
                )
                PermissionRow(
                    name = "Contacts (Call / SMS Search)",
                    granted = permissions.contactsGranted,
                    onAction = { contactsPermLauncher.launch(Manifest.permission.READ_CONTACTS) }
                )
                PermissionRow(
                    name = "Battery Unrestricted",
                    granted = permissions.batteryOptimizationIgnored,
                    onAction = { PermissionManager.openBatteryOptimizationSettings(context) }
                )
                OutlinedButton(
                    onClick = { permissions = PermissionManager.getSnapshot(context) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Refresh Permission Status")
                }
            }
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    icon: ImageVector,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(title, style = MaterialTheme.typography.titleLarge)
            }
            content()
        }
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = if (testTag != null) Modifier.testTag(testTag) else Modifier
        )
    }
}

@Composable
private fun PermissionRow(
    name: String,
    granted: Boolean,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = if (granted) "Granted" else "Not Granted",
                style = MaterialTheme.typography.labelSmall,
                color = if (granted) Color(0xFF10B981) else MaterialTheme.colorScheme.error
            )
        }
        if (!granted) {
            OutlinedButton(onClick = onAction) { Text("Grant") }
        }
    }
}
