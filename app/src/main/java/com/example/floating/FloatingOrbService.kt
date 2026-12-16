package com.example.floating

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.example.MainActivity
import com.example.R
import com.example.avatar.NovaOrb3D
import com.example.avatar.OrbStateHolder
import com.example.core.AppContainer
import com.example.domain.AppSettings
import com.example.ui.theme.NovaFlowTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class FloatingOrbService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var windowManager: WindowManager
    private lateinit var appContainer: AppContainer
    private var overlayView: ComposeView? = null
    private var overlayLifecycleOwner: OverlayLifecycleOwner? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var isOrbShown = false

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        appContainer = AppContainer.getInstance(applicationContext)
        createNotificationChannel()
        OrbStateHolder.setServiceRunning(true)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_SERVICE -> {
                serviceScope.launch {
                    appContainer.settingsDataStore.updateSettings {
                        it.copy(floatingOrbEnabled = false, backgroundServiceEnabled = false)
                    }
                    stopSelf()
                }
                return START_NOT_STICKY
            }
            ACTION_HIDE_ORB -> {
                promoteToForeground()
                removeOverlayView()
                return START_STICKY
            }
            ACTION_SHOW_ORB -> {
                promoteToForeground()
                showOverlayIfPermitted()
                return START_STICKY
            }
            else -> {
                promoteToForeground()
                serviceScope.launch {
                    val settings = appContainer.settingsDataStore.settingsFlow.first()
                    if (settings.floatingOrbEnabled &&
                        Settings.canDrawOverlays(this@FloatingOrbService) &&
                        !OrbStateHolder.isAppInForeground.value
                    ) {
                        showOverlayIfPermitted()
                    }
                }
                return START_STICKY
            }
        }
    }

    private fun promoteToForeground() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun showOverlayIfPermitted() {
        if (!Settings.canDrawOverlays(this) || isOrbShown || OrbStateHolder.isAppInForeground.value) return

        serviceScope.launch {
            val saved = appContainer.settingsDataStore.settingsFlow.first()
            val owner = OverlayLifecycleOwner().also {
                it.onCreate()
                it.onStart()
                it.onResume()
            }
            overlayLifecycleOwner = owner

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = saved.orbPosX
                y = saved.orbPosY
            }
            layoutParams = params

            val composeView = ComposeView(this@FloatingOrbService).apply {
                setViewTreeLifecycleOwner(owner)
                setViewTreeSavedStateRegistryOwner(owner)
                setViewTreeViewModelStoreOwner(owner)
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                setContent {
                    val currentSettings by appContainer.settingsDataStore.settingsFlow
                        .collectAsStateWithLifecycle(initialValue = AppSettings())
                    val orbState by OrbStateHolder.orbState.collectAsStateWithLifecycle()
                    val audioLevel by OrbStateHolder.audioLevel.collectAsStateWithLifecycle()

                    NovaFlowTheme(themeMode = currentSettings.themeMode) {
                        FloatingOrbOverlayContent(
                            settings = currentSettings,
                            orbState = orbState,
                            audioLevel = audioLevel,
                            onDrag = { dx, dy ->
                                this@FloatingOrbService.layoutParams?.let { lp ->
                                    lp.x += dx.roundToInt()
                                    lp.y += dy.roundToInt()
                                    runCatching { windowManager.updateViewLayout(this@apply, lp) }
                                }
                            },
                            onDragEnd = {
                                this@FloatingOrbService.layoutParams?.let { lp ->
                                    serviceScope.launch {
                                        appContainer.settingsDataStore.saveOrbPosition(lp.x, lp.y)
                                    }
                                }
                            },
                            onOpenApp = { startVoice ->
                                val openIntent = Intent(this@FloatingOrbService, MainActivity::class.java).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                                    if (startVoice) {
                                        putExtra(EXTRA_START_VOICE, true)
                                    }
                                }
                                startActivity(openIntent)
                            },
                            onMinimizeOrb = {
                                removeOverlayView()
                            },
                            onCloseFloatingMode = {
                                serviceScope.launch {
                                    appContainer.settingsDataStore.updateSettings {
                                        it.copy(
                                            floatingOrbEnabled = false,
                                            showOrbOnMinimize = false
                                        )
                                    }
                                }
                                removeOverlayView()
                                if (!currentSettings.backgroundServiceEnabled) {
                                    stopSelf()
                                }
                            }
                        )
                    }
                }
            }

            runCatching {
                windowManager.addView(composeView, params)
                overlayView = composeView
                isOrbShown = true
            }
        }
    }

    private fun removeOverlayView() {
        overlayView?.let { view ->
            runCatching { windowManager.removeView(view) }
        }
        overlayView = null
        overlayLifecycleOwner?.onDestroy()
        overlayLifecycleOwner = null
        isOrbShown = false
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.orb_notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.orb_notification_channel_desc)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openPending = PendingIntent.getActivity(
            this,
            100,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val showOrbPending = PendingIntent.getService(
            this,
            101,
            Intent(this, FloatingOrbService::class.java).setAction(ACTION_SHOW_ORB),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopPending = PendingIntent.getService(
            this,
            102,
            Intent(this, FloatingOrbService::class.java).setAction(ACTION_STOP_SERVICE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.orb_notification_title))
            .setContentText(getString(R.string.orb_notification_text))
            .setContentIntent(openPending)
            .setOngoing(true)
            .addAction(0, "Show Orb", showOrbPending)
            .addAction(0, "Stop", stopPending)
            .build()
    }

    override fun onDestroy() {
        removeOverlayView()
        OrbStateHolder.setServiceRunning(false)
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val CHANNEL_ID = "nova_flow_assistant_channel"
        const val NOTIFICATION_ID = 4021
        const val ACTION_SHOW_ORB = "com.example.floating.ACTION_SHOW_ORB"
        const val ACTION_HIDE_ORB = "com.example.floating.ACTION_HIDE_ORB"
        const val ACTION_STOP_SERVICE = "com.example.floating.ACTION_STOP_SERVICE"
        const val EXTRA_START_VOICE = "extra_start_voice"

        fun start(context: Context, showOrbImmediately: Boolean) {
            val intent = Intent(context, FloatingOrbService::class.java).apply {
                action = if (showOrbImmediately) ACTION_SHOW_ORB else null
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun hideOrb(context: Context) {
            val intent = Intent(context, FloatingOrbService::class.java).apply {
                action = ACTION_HIDE_ORB
            }
            runCatching { context.startService(intent) }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, FloatingOrbService::class.java))
        }
    }
}

@Composable
private fun FloatingOrbOverlayContent(
    settings: AppSettings,
    orbState: com.example.domain.OrbState,
    audioLevel: Float,
    onDrag: (Float, Float) -> Unit,
    onDragEnd: () -> Unit,
    onOpenApp: (Boolean) -> Unit,
    onMinimizeOrb: () -> Unit,
    onCloseFloatingMode: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        NovaOrb3D(
            orbState = orbState,
            audioLevel = audioLevel,
            animationsEnabled = settings.orbAnimationsEnabled,
            size = settings.orbSize.dpValue.dp,
            modifier = Modifier
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragEnd = { onDragEnd() },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            onDrag(dragAmount.x, dragAmount.y)
                        }
                    )
                }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { expanded = !expanded },
                        onDoubleTap = { onOpenApp(false) }
                    )
                }
        )

        AnimatedVisibility(visible = expanded) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = Color(0xEA0E1324),
                border = BorderStroke(1.dp, Color(0xFF4F46E5).copy(alpha = 0.65f)),
                shadowElevation = 10.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    IconButton(
                        onClick = {
                            expanded = false
                            onOpenApp(true)
                        },
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Mic,
                            contentDescription = "Voice ask Nova Flow",
                            tint = Color(0xFF22D3EE)
                        )
                    }
                    IconButton(
                        onClick = {
                            expanded = false
                            onOpenApp(false)
                        },
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.OpenInNew,
                            contentDescription = "Open Nova Flow AI",
                            tint = Color(0xFFC4B5FD)
                        )
                    }
                    IconButton(
                        onClick = {
                            expanded = false
                            onMinimizeOrb()
                        },
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.VisibilityOff,
                            contentDescription = "Minimize orb to notification",
                            tint = Color(0xFF94A3B8)
                        )
                    }
                    IconButton(
                        onClick = {
                            expanded = false
                            onCloseFloatingMode()
                        },
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Close floating mode",
                            tint = Color(0xFFEF4444)
                        )
                    }
                }
            }
        }
    }
}

private class OverlayLifecycleOwner :
    LifecycleOwner,
    SavedStateRegistryOwner,
    ViewModelStoreOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateRegistryController = SavedStateRegistryController.create(this)
    private val store = ViewModelStore()

    override val lifecycle: Lifecycle
        get() = lifecycleRegistry

    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateRegistryController.savedStateRegistry

    override val viewModelStore: ViewModelStore
        get() = store

    fun onCreate() {
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
    }

    fun onStart() {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
    }

    fun onResume() {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    }

    fun onDestroy() {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        store.clear()
    }
}
