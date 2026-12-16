package com.example

import android.Manifest
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.ui.Alignment
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.auth.safeAuthStateFlow
import com.example.auth.safeCurrentUser
import com.example.auth.signOutGoogle
import com.example.core.AppContainer
import com.example.core.configureAppCheck
import com.example.domain.PendingActionConfirmation
import com.example.floating.FloatingOrbService
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.MemoryScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.ToolsScreen
import com.example.ui.theme.NovaFlowTheme
import com.example.ui.viewmodel.NovaViewModel
import kotlinx.coroutines.launch

private enum class NovaRoute(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    CHAT("chat", "Chat", Icons.Filled.AutoAwesome, Icons.Outlined.AutoAwesome, "nav_chat"),
    HISTORY("history", "History", Icons.Filled.History, Icons.Outlined.History, "nav_history"),
    MEMORY("memory", "Memory", Icons.Filled.Psychology, Icons.Outlined.Psychology, "nav_memory"),
    CONTROL("control", "Control", Icons.Filled.Build, Icons.Outlined.Build, "nav_control"),
    SETTINGS("settings", "Settings", Icons.Filled.Settings, Icons.Outlined.Settings, "nav_settings")
}

class MainActivity : ComponentActivity() {

    private var startVoiceOnResume by mutableStateOf(false)
    @Volatile
    private var latestSettings: com.example.domain.AppSettings = com.example.domain.AppSettings()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Mandatory Step 1: Configure App Check with launch intent before Compose or Firebase operations
        configureAppCheck(this, intent)

        if (intent?.getBooleanExtra(FloatingOrbService.EXTRA_START_VOICE, false) == true) {
            startVoiceOnResume = true
        }

        enableEdgeToEdge()

        setContent {
            val container = remember { AppContainer.getInstance(applicationContext) }
            val viewModel: NovaViewModel = viewModel(
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY])
                        NovaViewModel(AppContainer.getInstance(app))
                    }
                }
            )
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            LaunchedEffect(settings) {
                latestSettings = settings
            }

            NovaFlowTheme(themeMode = settings.themeMode) {
                NovaFlowApp(
                    viewModel = viewModel,
                    container = container,
                    startVoiceRequested = startVoiceOnResume,
                    onConsumeVoiceRequest = { startVoiceOnResume = false }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(FloatingOrbService.EXTRA_START_VOICE, false)) {
            startVoiceOnResume = true
        }
    }

    override fun onStart() {
        super.onStart()
        com.example.avatar.OrbStateHolder.setAppInForeground(true)
        if (com.example.avatar.OrbStateHolder.isServiceRunning.value) {
            FloatingOrbService.hideOrb(this)
        }
    }

    override fun onResume() {
        super.onResume()
        com.example.avatar.OrbStateHolder.setAppInForeground(true)
        if (com.example.avatar.OrbStateHolder.isServiceRunning.value) {
            FloatingOrbService.hideOrb(this)
        }
    }

    override fun onStop() {
        super.onStop()
        com.example.avatar.OrbStateHolder.setAppInForeground(false)
        val canDraw = Settings.canDrawOverlays(this)
        if (canDraw && (latestSettings.floatingOrbEnabled || latestSettings.showOrbOnMinimize)) {
            FloatingOrbService.start(this, showOrbImmediately = true)
        }
    }
}

@Composable
private fun NovaFlowApp(
    viewModel: NovaViewModel,
    container: AppContainer,
    startVoiceRequested: Boolean,
    onConsumeVoiceRequest: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val messages by viewModel.activeMessages.collectAsStateWithLifecycle()
    val sessions by viewModel.sessions.collectAsStateWithLifecycle()
    val messageMatches by viewModel.messageSearchResults.collectAsStateWithLifecycle()
    val historyQuery by viewModel.historySearchQuery.collectAsStateWithLifecycle()
    val activeSessionId by viewModel.activeSessionId.collectAsStateWithLifecycle()
    val memories by viewModel.memories.collectAsStateWithLifecycle()
    val streamingReply by viewModel.streamingReply.collectAsStateWithLifecycle()
    val isGenerating by viewModel.isGenerating.collectAsStateWithLifecycle()
    val codingMode by viewModel.codingMode.collectAsStateWithLifecycle()
    val webSearchOneShot by viewModel.webSearchOneShot.collectAsStateWithLifecycle()
    val attachedImageUri by viewModel.attachedImageUri.collectAsStateWithLifecycle()
    val voiceInputState by viewModel.voiceInputState.collectAsStateWithLifecycle()
    val ttsPlaybackState by viewModel.ttsPlaybackState.collectAsStateWithLifecycle()
    val availableVoices by viewModel.availableVoices.collectAsStateWithLifecycle()
    val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()
    val isServiceRunning by viewModel.isServiceRunning.collectAsStateWithLifecycle()
    val pendingConfirmation by viewModel.pendingConfirmation.collectAsStateWithLifecycle()
    val pendingContactsAction by viewModel.pendingContactPermissionAction.collectAsStateWithLifecycle()
    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()

    val currentUser by safeAuthStateFlow()
        .collectAsStateWithLifecycle(initialValue = safeCurrentUser())

    // Gate Cloud Sync strictly behind authenticated Firebase User UID
    LaunchedEffect(currentUser?.uid, settings.cloudSyncEnabled) {
        val uid = currentUser?.uid
        if (uid != null && settings.cloudSyncEnabled) {
            viewModel.attachCloudSyncForUser(uid)
        } else {
            viewModel.detachCloudSync()
        }
    }

    LaunchedEffect(statusBanner) {
        statusBanner?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearBanner()
        }
    }

    val contactsPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.onContactsPermissionResolved(granted)
    }

    LaunchedEffect(pendingContactsAction) {
        if (pendingContactsAction != null) {
            contactsPermLauncher.launch(Manifest.permission.READ_CONTACTS)
        }
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: NovaRoute.CHAT.route
    val isWideScreen = LocalConfiguration.current.screenWidthDp >= 600

    fun navigateTo(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    LaunchedEffect(startVoiceRequested) {
        if (startVoiceRequested) {
            onConsumeVoiceRequest()
            navigateTo(NovaRoute.CHAT.route)
            viewModel.startVoiceListening()
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing.only(
            WindowInsetsSides.Top + WindowInsetsSides.Horizontal
        ),
        bottomBar = {
            if (!isWideScreen) {
                NavigationBar {
                    NovaRoute.entries.forEach { dest ->
                        val selected = currentRoute == dest.route
                        NavigationBarItem(
                            selected = selected,
                            onClick = { navigateTo(dest.route) },
                            icon = {
                                Icon(
                                    imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                    contentDescription = dest.label
                                )
                            },
                            label = { Text(dest.label) },
                            modifier = Modifier.testTag(dest.testTag)
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (isWideScreen) {
                NavigationRail {
                    NovaRoute.entries.forEach { dest ->
                        val selected = currentRoute == dest.route
                        NavigationRailItem(
                            selected = selected,
                            onClick = { navigateTo(dest.route) },
                            icon = {
                                Icon(
                                    imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                    contentDescription = dest.label
                                )
                            },
                            label = { Text(dest.label) },
                            modifier = Modifier.testTag(dest.testTag)
                        )
                    }
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                NavHost(
                    navController = navController,
                    startDestination = NovaRoute.CHAT.route
                ) {
                    composable(NovaRoute.CHAT.route) {
                        ChatScreen(
                            messages = messages,
                            streamingReply = streamingReply,
                            isGenerating = isGenerating,
                            isOnline = isOnline,
                            settings = settings,
                            codingMode = codingMode,
                            webSearchOneShot = webSearchOneShot,
                            attachedImageUri = attachedImageUri,
                            voiceInputState = voiceInputState,
                            ttsPlaybackState = ttsPlaybackState,
                            onToggleCodingMode = viewModel::setCodingMode,
                            onToggleWebSearch = viewModel::setWebSearchOneShot,
                            onToggleAutoSpeak = { enabled ->
                                viewModel.updateSettings { it.copy(autoSpeakReplies = enabled) }
                                if (!enabled) viewModel.stopSpeech()
                            },
                            onAttachImage = viewModel::setAttachedImageUri,
                            onStartVoice = viewModel::startVoiceListening,
                            onStopVoice = viewModel::stopVoiceListening,
                            onCreateSystemVoiceIntent = viewModel::createSystemVoiceIntent,
                            onSystemVoiceResult = viewModel::onSystemVoiceResult,
                            onDismissVoiceError = viewModel::dismissVoiceError,
                            onSendMessage = { text ->
                                viewModel.sendMessage(text, contextForImage = context)
                            },
                            onNewChat = viewModel::startNewChat,
                            onRegenerateLast = { viewModel.regenerateLastResponse(context) },
                            onSpeakText = viewModel::speakText,
                            onPauseSpeech = viewModel::pauseSpeech,
                            onResumeSpeech = viewModel::resumeSpeech,
                            onStopSpeech = viewModel::stopSpeech,
                            onSaveMemory = { content, cat -> viewModel.saveSmartMemory(content, cat) },
                            onShowMessage = { msg ->
                                scope.launch { snackbarHostState.showSnackbar(msg) }
                            }
                        )
                    }

                    composable(NovaRoute.HISTORY.route) {
                        HistoryScreen(
                            sessions = sessions,
                            messageMatches = messageMatches,
                            searchQuery = historyQuery,
                            activeSessionId = activeSessionId,
                            onSearchChange = viewModel::updateHistorySearch,
                            onSelectSession = { sid ->
                                viewModel.selectSession(sid)
                                navigateTo(NovaRoute.CHAT.route)
                            },
                            onNewChat = {
                                viewModel.startNewChat()
                                navigateTo(NovaRoute.CHAT.route)
                            },
                            onTogglePin = viewModel::togglePinSession,
                            onDeleteSession = viewModel::deleteSession,
                            onClearAllHistory = viewModel::clearAllHistory
                        )
                    }

                    composable(NovaRoute.MEMORY.route) {
                        MemoryScreen(
                            memories = memories,
                            cloudSyncEnabled = settings.cloudSyncEnabled,
                            signedInEmail = currentUser?.email ?: currentUser?.displayName,
                            onAddMemory = { content, cat -> viewModel.saveSmartMemory(content, cat) },
                            onToggleApprove = viewModel::toggleMemoryApproval,
                            onDeleteMemory = viewModel::deleteMemory,
                            onClearAllMemories = viewModel::clearAllMemories,
                            onToggleCloudSync = { enabled ->
                                viewModel.updateSettings { it.copy(cloudSyncEnabled = enabled) }
                            },
                            onSignOut = {
                                viewModel.detachCloudSync()
                                viewModel.updateSettings { it.copy(cloudSyncEnabled = false) }
                                signOutGoogle(credentialManager, scope) {
                                    scope.launch {
                                        snackbarHostState.showSnackbar("Signed out. Switched to local storage.")
                                    }
                                }
                            },
                            onShowMessage = { msg ->
                                scope.launch { snackbarHostState.showSnackbar(msg) }
                            }
                        )
                    }

                    composable(NovaRoute.CONTROL.route) {
                        ToolsScreen(
                            phoneControlManager = container.phoneControlManager,
                            installedApps = installedApps,
                            onRefreshApps = viewModel::refreshInstalledApps,
                            onPrepareCall = viewModel::prepareCallConfirmation,
                            onPrepareSms = viewModel::prepareSmsConfirmation,
                            onLaunchCodingPrompt = { prompt ->
                                viewModel.setCodingMode(true)
                                viewModel.startNewChat()
                                navigateTo(NovaRoute.CHAT.route)
                                viewModel.sendMessage(prompt, contextForImage = context)
                            },
                            onShowMessage = { msg ->
                                scope.launch { snackbarHostState.showSnackbar(msg) }
                            }
                        )
                    }

                    composable(NovaRoute.SETTINGS.route) {
                        SettingsScreen(
                            settings = settings,
                            availableVoices = availableVoices,
                            isServiceRunning = isServiceRunning,
                            onUpdateSettings = viewModel::updateSettings,
                            onRefreshVoices = viewModel::refreshVoices,
                            onTestVoice = {
                                viewModel.speakText(
                                    "नमस्ते! मैं Nova Flow AI हूँ। आपकी आवाज़ और भाषा सेटिंग्स पूरी तरह से तैयार हैं।"
                                )
                            },
                            onToggleFloatingService = { start ->
                                if (start) {
                                    FloatingOrbService.start(
                                        context,
                                        showOrbImmediately = false
                                    )
                                } else {
                                    FloatingOrbService.stop(context)
                                }
                            },
                            onShowMessage = { msg ->
                                scope.launch { snackbarHostState.showSnackbar(msg) }
                            }
                        )
                    }
                }

                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 8.dp, start = 12.dp, end = 12.dp)
                )
            }
        }
    }

    // Confirmation Dialog for Sensitive Phone Actions (Dial / SMS)
    pendingConfirmation?.let { action ->
        when (action) {
            is PendingActionConfirmation.CallNumber -> {
                AlertDialog(
                    onDismissRequest = viewModel::dismissPendingAction,
                    title = { Text("Confirm Phone Call") },
                    text = {
                        Text("Open your phone dialer to call ${action.displayName} (${action.phoneNumber})?")
                    },
                    confirmButton = {
                        Button(onClick = viewModel::confirmPendingAction) {
                            Text("Open Dialer")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = viewModel::dismissPendingAction) {
                            Text("Cancel")
                        }
                    }
                )
            }
            is PendingActionConfirmation.PrepareSms -> {
                AlertDialog(
                    onDismissRequest = viewModel::dismissPendingAction,
                    title = { Text("Confirm SMS Draft") },
                    text = {
                        Text("Prepare SMS to ${action.displayName} (${action.phoneNumber}):\n\n\"${action.body}\"")
                    },
                    confirmButton = {
                        Button(onClick = viewModel::confirmPendingAction) {
                            Text("Open SMS App")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = viewModel::dismissPendingAction) {
                            Text("Cancel")
                        }
                    }
                )
            }
        }
    }
}
