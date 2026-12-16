package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.phonecontrol.ContactMatch
import com.example.phonecontrol.LaunchableAppInfo
import com.example.phonecontrol.PhoneControlManager

@Composable
fun ToolsScreen(
    phoneControlManager: PhoneControlManager,
    installedApps: List<LaunchableAppInfo>,
    onRefreshApps: () -> Unit,
    onPrepareCall: (String, String) -> Unit,
    onPrepareSms: (String, String, String) -> Unit,
    onLaunchCodingPrompt: (String) -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var appFilter by remember { mutableStateOf("") }
    var contactQuery by remember { mutableStateOf("") }
    var contactResults by remember { mutableStateOf<List<ContactMatch>>(emptyList()) }
    var smsDraft by remember { mutableStateOf("Hi, reaching out via Nova Flow AI!") }
    var manualPhone by remember { mutableStateOf("") }

    val contactsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            contactResults = phoneControlManager.searchContacts(contactQuery.ifBlank { "a" })
        } else {
            onShowMessage("Contacts permission denied. You can still type a phone number manually.")
        }
    }

    val filteredApps = remember(installedApps, appFilter) {
        if (appFilter.isBlank()) installedApps.take(18)
        else installedApps.filter { appFilter.lowercase() in it.label.lowercase() }.take(24)
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = modifier.fillMaxSize()
    ) {
        item {
            Text("Phone Control & Coding Hub", style = MaterialTheme.typography.headlineMedium)
            Text(
                text = "Launch apps, open system settings, prepare calls/SMS with confirmation, or start coding templates.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Quick App & System Shortcuts
        item {
            Text("Quick Shortcuts", style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AssistChip(
                    onClick = {
                        if (!phoneControlManager.launchWhatsApp()) {
                            onShowMessage("WhatsApp could not be opened.")
                        }
                    },
                    label = { Text("WhatsApp") },
                    leadingIcon = { Icon(Icons.Filled.Sms, null, Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("shortcut_whatsapp")
                )
                AssistChip(
                    onClick = {
                        if (!phoneControlManager.launchInstagram()) {
                            onShowMessage("Instagram could not be opened.")
                        }
                    },
                    label = { Text("Instagram") },
                    leadingIcon = { Icon(Icons.Filled.Apps, null, Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("shortcut_instagram")
                )
                AssistChip(
                    onClick = {
                        if (!phoneControlManager.launchYouTube()) {
                            onShowMessage("YouTube could not be opened.")
                        }
                    },
                    label = { Text("YouTube") },
                    leadingIcon = { Icon(Icons.Filled.PlayCircle, null, Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("shortcut_youtube")
                )
                AssistChip(
                    onClick = {
                        if (!phoneControlManager.openGamesCategory()) {
                            onShowMessage("No games launcher found on this device.")
                        }
                    },
                    label = { Text("Games") },
                    leadingIcon = { Icon(Icons.Filled.SportsEsports, null, Modifier.size(16.dp)) }
                )
                AssistChip(
                    onClick = { phoneControlManager.openSystemSettings(Settings.ACTION_SETTINGS) },
                    label = { Text("Settings") },
                    leadingIcon = { Icon(Icons.Filled.Settings, null, Modifier.size(16.dp)) }
                )
                AssistChip(
                    onClick = { phoneControlManager.openSystemSettings(Settings.ACTION_WIFI_SETTINGS) },
                    label = { Text("Wi-Fi") },
                    leadingIcon = { Icon(Icons.Filled.Wifi, null, Modifier.size(16.dp)) }
                )
                AssistChip(
                    onClick = { phoneControlManager.openSystemSettings(Settings.ACTION_BLUETOOTH_SETTINGS) },
                    label = { Text("Bluetooth") },
                    leadingIcon = { Icon(Icons.Filled.Bluetooth, null, Modifier.size(16.dp)) }
                )
            }
        }

        // Coding Assistant Templates
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.Terminal, null, tint = MaterialTheme.colorScheme.tertiary)
                        Text("Coding Assistant Shortcuts", style = MaterialTheme.typography.titleMedium)
                    }
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val templates = listOf(
                            "Kotlin & Compose" to "Help me write clean Kotlin Jetpack Compose UI code with MVVM.",
                            "Java" to "Help me write and explain clean Java code.",
                            "Python" to "Write a Python script and explain how it works.",
                            "HTML/CSS/JS" to "Build a responsive HTML, CSS, and JavaScript page.",
                            "Termux & APK" to "Explain Termux commands and how to build Android APKs step-by-step in Hindi."
                        )
                        templates.forEach { (label, prompt) ->
                            AssistChip(
                                onClick = { onLaunchCodingPrompt(prompt) },
                                label = { Text(label) },
                                leadingIcon = { Icon(Icons.Filled.Code, null, Modifier.size(16.dp)) }
                            )
                        }
                    }
                }
            }
        }

        // Phone Call & SMS Preparation with Explicit Confirmation
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Call & SMS Preparation (Confirmed)", style = MaterialTheme.typography.titleMedium)

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = contactQuery,
                            onValueChange = { contactQuery = it },
                            label = { Text("Search Contact Name") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                val granted = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.READ_CONTACTS
                                ) == PackageManager.PERMISSION_GRANTED
                                if (granted) {
                                    contactResults = phoneControlManager.searchContacts(contactQuery.ifBlank { "a" })
                                    if (contactResults.isEmpty()) {
                                        onShowMessage("No matching contacts found.")
                                    }
                                } else {
                                    contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                                }
                            }
                        ) {
                            Icon(Icons.Filled.Contacts, null, Modifier.size(18.dp))
                            Text(" Find")
                        }
                    }

                    contactResults.forEach { contact ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(contact.displayName, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    contact.phoneNumber,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Row {
                                OutlinedButton(onClick = {
                                    onPrepareCall(contact.displayName, contact.phoneNumber)
                                }) {
                                    Icon(Icons.Filled.Call, null, Modifier.size(16.dp))
                                }
                                Spacer(Modifier.size(6.dp))
                                OutlinedButton(onClick = {
                                    onPrepareSms(contact.displayName, contact.phoneNumber, smsDraft)
                                }) {
                                    Icon(Icons.Filled.Sms, null, Modifier.size(16.dp))
                                }
                            }
                        }
                    }

                    OutlinedTextField(
                        value = manualPhone,
                        onValueChange = { manualPhone = it },
                        label = { Text("Or enter phone number directly") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = smsDraft,
                        onValueChange = { smsDraft = it },
                        label = { Text("SMS message draft") },
                        maxLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                if (manualPhone.isNotBlank()) {
                                    onPrepareCall("Dial Number", manualPhone.trim())
                                } else {
                                    onShowMessage("Enter a phone number first.")
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.Call, null, Modifier.size(18.dp))
                            Text(" Prepare Call")
                        }
                        OutlinedButton(
                            onClick = {
                                if (manualPhone.isNotBlank()) {
                                    onPrepareSms("SMS Recipient", manualPhone.trim(), smsDraft)
                                } else {
                                    onShowMessage("Enter a phone number first.")
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.Sms, null, Modifier.size(18.dp))
                            Text(" Prepare SMS")
                        }
                    }
                }
            }
        }

        // Installed Apps Launcher
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Installed Apps (${installedApps.size})", style = MaterialTheme.typography.titleMedium)
                OutlinedButton(onClick = onRefreshApps) { Text("Refresh") }
            }
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedTextField(
                value = appFilter,
                onValueChange = { appFilter = it },
                label = { Text("Filter installed apps…") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        items(filteredApps, key = { it.packageName }) { app ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        val ok = phoneControlManager.launchApp(app.packageName)
                        if (!ok) onShowMessage("Unable to launch ${app.label}")
                    }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(app.label, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            app.packageName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text("Launch", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}
