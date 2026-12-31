package com.gamepad.hid.service

import android.app.ForegroundServiceStartNotAllowedException
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.gamepad.hid.ControllerMode
import com.gamepad.hid.GamepadApplication
import com.gamepad.hid.MainActivity
import com.gamepad.hid.R
import com.gamepad.hid.bluetooth.BluetoothPermissions
import com.gamepad.hid.ui.localizedStr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Persistent `connectedDevice` Foreground Service keeping the Application-scoped
 * Bluetooth HID and Wi-Fi XInput connections alive across Home, app switching, screen lock,
 * and Recents swipe-away.
 *
 * All Android 12–15 foreground service restrictions are handled safely so `startForeground`
 * can never crash with `SecurityException` or `ForegroundServiceStartNotAllowedException`.
 */
class ControllerConnectionService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observerJob: Job? = null
    private var isForegroundActive = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as? GamepadApplication ?: run {
            stopSelfSafely()
            return START_NOT_STICKY
        }

        val action = intent?.action

        // Handle notification Disconnect action cleanly without requiring a new foreground start.
        if (action == ACTION_DISCONNECT) {
            Log.i(TAG, "Explicit Disconnect action received from notification")
            app.explicitDisconnectFromNotification()
            stopForegroundAndSelf()
            return START_NOT_STICKY
        }

        if (action == ACTION_STOP) {
            Log.i(TAG, "Stop action received — removing notification without dropping active foreground session")
            stopForegroundAndSelf()
            return START_NOT_STICKY
        }

        // Handle sticky OS restart (intent == null) or explicit start/update.
        val keepEnabled = app.readKeepConnectedFromPrefs()
        if (!keepEnabled) {
            stopForegroundAndSelf()
            return START_NOT_STICKY
        }

        if (!promoteToForegroundSafely(app)) {
            stopSelfSafely()
            return START_NOT_STICKY
        }

        startObservingSession(app)
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        val app = application as? GamepadApplication ?: return
        val keepEnabled = app.readKeepConnectedFromPrefs()
        val isBtConnected = app.bluetoothEngine.uiState.value.connectedDevice != null
        val isUdpStreaming = app.udpClient.uiState.value.isStreaming

        if (ControllerConnectionPolicy.shouldKeepAliveOnTaskRemoved(
                keepConnectedInBackground = keepEnabled,
                isBtConnected = isBtConnected,
                isUdpStreaming = isUdpStreaming,
            )
        ) {
            Log.i(TAG, "Task removed from Recents — keeping active controller session alive")
            // Ensure notification reflects current live state.
            try {
                if (isForegroundActive) {
                    updateNotification(app)
                }
            } catch (_: Throwable) {
            }
            return
        }

        Log.i(TAG, "Task removed with no active connected device — stopping service cleanly")
        app.bluetoothEngine.resetAllReports(forceNeutralIfConnected = true)
        if (!keepEnabled) {
            app.udpClient.stop()
            app.bluetoothEngine.release()
        }
        stopForegroundAndSelf()
    }

    override fun onDestroy() {
        observerJob?.cancel()
        observerJob = null
        serviceScope.cancel()
        isForegroundActive = false
        super.onDestroy()
    }

    private fun startObservingSession(app: GamepadApplication) {
        if (observerJob?.isActive == true) {
            updateNotification(app)
            return
        }
        observerJob = serviceScope.launch {
            combine(
                app.bluetoothEngine.uiState,
                app.udpClient.uiState,
                app.activeControllerMode,
                app.activeAppLanguage,
            ) { _, _, _, _ -> Unit }
                .collect {
                    if (isForegroundActive) {
                        updateNotification(app)
                    }
                }
        }
    }

    private fun promoteToForegroundSafely(app: GamepadApplication): Boolean {
        // CRITICAL (Android 14/15): connectedDevice FGS requires BLUETOOTH_CONNECT runtime permission.
        if (!BluetoothPermissions.hasConnectPermission(this)) {
            Log.w(TAG, "Skipping startForeground(connectedDevice): BLUETOOTH_CONNECT not granted")
            return false
        }

        ensureNotificationChannel()
        val notification = buildNotification(app)

        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
                )
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            isForegroundActive = true
            true
        } catch (e: SecurityException) {
            Log.w(TAG, "SecurityException in startForeground(connectedDevice)", e)
            isForegroundActive = false
            false
        } catch (e: Throwable) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                e is ForegroundServiceStartNotAllowedException
            ) {
                Log.w(TAG, "ForegroundServiceStartNotAllowedException in startForeground", e)
            } else {
                Log.w(TAG, "Unexpected error in startForeground", e)
            }
            isForegroundActive = false
            false
        }
    }

    private fun updateNotification(app: GamepadApplication) {
        try {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            nm.notify(NOTIFICATION_ID, buildNotification(app))
        } catch (e: Throwable) {
            Log.w(TAG, "Failed to update notification", e)
        }
    }

    private fun buildNotification(app: GamepadApplication): Notification {
        val bt = app.bluetoothEngine.uiState.value
        val udp = app.udpClient.uiState.value
        val mode = app.activeControllerMode.value
        val lang = app.activeAppLanguage.value

        val btName = bt.connectedDevice?.name
        val title = when (
            ControllerConnectionPolicy.resolveNotificationTitleState(
                connectedBtDeviceName = btName,
                isUdpStreaming = udp.isStreaming,
            )
        ) {
            ControllerConnectionPolicy.NotificationTitleState.BT_CONNECTED ->
                localizedStr(lang, R.string.notif_title_connected, btName ?: "Host")

            ControllerConnectionPolicy.NotificationTitleState.UDP_ACTIVE ->
                localizedStr(lang, R.string.notif_title_udp)

            ControllerConnectionPolicy.NotificationTitleState.READY_BACKGROUND ->
                localizedStr(lang, R.string.notif_title_ready)
        }

        val modeLabel = localizedStr(
            lang,
            when (mode) {
                ControllerMode.GAMEPAD -> R.string.mode_gamepad
                ControllerMode.REMOTE -> R.string.mode_remote
                ControllerMode.MOUSE -> R.string.mode_mouse
                ControllerMode.KEYBOARD -> R.string.mode_keyboard
                ControllerMode.PRESENTER -> R.string.mode_presenter
            },
        )
        val contentText = if (btName != null && udp.isStreaming) {
            "$modeLabel • ${localizedStr(lang, R.string.conn_udp)}"
        } else {
            localizedStr(lang, R.string.notif_text_mode, modeLabel)
        }

        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_NEW_TASK
        }
        val openPendingIntent = PendingIntent.getActivity(
            this,
            REQ_OPEN_APP,
            openAppIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        // Use regular getService so tapping Disconnect never triggers a fresh startForeground requirement.
        val disconnectIntent = Intent(this, ControllerConnectionService::class.java).apply {
            action = ACTION_DISCONNECT
        }
        val disconnectPendingIntent = PendingIntent.getService(
            this,
            REQ_DISCONNECT,
            disconnectIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_gamepad)
            .setContentTitle(title)
            .setContentText(contentText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openPendingIntent)
            .addAction(
                0,
                localizedStr(lang, R.string.notif_action_disconnect),
                disconnectPendingIntent,
            )
            .build()
    }

    private fun ensureNotificationChannel() {
        try {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val existing = nm.getNotificationChannel(CHANNEL_ID)
            if (existing != null) return
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = getString(R.string.notif_channel_desc)
                setShowBadge(false)
                enableLights(false)
                enableVibration(false)
                setSound(null, null)
            }
            nm.createNotificationChannel(channel)
        } catch (e: Throwable) {
            Log.w(TAG, "Failed to create notification channel", e)
        }
    }

    private fun stopForegroundAndSelf() {
        isForegroundActive = false
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
        } catch (_: Throwable) {
        }
        stopSelfSafely()
    }

    private fun stopSelfSafely() {
        try {
            stopSelf()
        } catch (_: Throwable) {
        }
    }

    companion object {
        private const val TAG = "ControllerConnService"
        const val CHANNEL_ID = "hid_connection_channel"
        const val NOTIFICATION_ID = 4102

        const val ACTION_START_OR_UPDATE = "com.gamepad.hid.action.START_OR_UPDATE"
        const val ACTION_DISCONNECT = "com.gamepad.hid.action.DISCONNECT"
        const val ACTION_STOP = "com.gamepad.hid.action.STOP"

        private const val REQ_OPEN_APP = 101
        private const val REQ_DISCONNECT = 102

        fun startOrUpdate(context: Context) {
            val appCtx = context.applicationContext
            // Check BLUETOOTH_CONNECT before invoking startForegroundService on API 34+
            if (!BluetoothPermissions.hasConnectPermission(appCtx)) return
            try {
                val intent = Intent(appCtx, ControllerConnectionService::class.java).apply {
                    action = ACTION_START_OR_UPDATE
                }
                ContextCompat.startForegroundService(appCtx, intent)
            } catch (e: SecurityException) {
                Log.w(TAG, "SecurityException starting foreground service", e)
            } catch (e: Throwable) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    e is ForegroundServiceStartNotAllowedException
                ) {
                    Log.w(TAG, "Cannot start foreground service from background", e)
                } else {
                    Log.w(TAG, "Failed to start ControllerConnectionService", e)
                }
            }
        }

        fun stop(context: Context) {
            val appCtx = context.applicationContext
            try {
                val intent = Intent(appCtx, ControllerConnectionService::class.java).apply {
                    action = ACTION_STOP
                }
                appCtx.stopService(intent)
            } catch (e: Throwable) {
                Log.w(TAG, "Failed to stop ControllerConnectionService", e)
            }
        }

        fun isIgnoringBatteryOptimizations(context: Context): Boolean = try {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm?.isIgnoringBatteryOptimizations(context.packageName) == true
        } catch (_: Throwable) {
            false
        }

        /**
         * Opens Android's per-app battery optimization exemption prompt with safe fallbacks to
         * the global battery optimization list and app details screen.
         */
        fun openBatteryOptimizationSettings(context: Context) {
            val pkg = context.packageName
            val candidates = if (isIgnoringBatteryOptimizations(context)) {
                listOf(
                    Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")),
                )
            } else {
                listOf(
                    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$pkg")),
                    Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")),
                )
            }

            for (intent in candidates) {
                try {
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(intent)
                    return
                } catch (_: ActivityNotFoundException) {
                } catch (_: SecurityException) {
                } catch (_: Throwable) {
                }
            }
        }
    }
}
