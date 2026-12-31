package com.gamepad.hid

import android.app.Application
import android.content.Context
import com.gamepad.hid.bluetooth.BluetoothHidEngine
import com.gamepad.hid.hid.AppLanguage
import com.gamepad.hid.network.UdpGamepadClient
import com.gamepad.hid.sensor.RumbleController
import com.gamepad.hid.service.ControllerConnectionPolicy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Custom Application entry point owning the process-wide Bluetooth HID engine, Wi-Fi UDP client,
 * and rumble controller so connections survive Activity recreation, Home, screen lock, and
 * swiping the app from Recents when "Keep Connected in Background" is enabled.
 */
class GamepadApplication : Application() {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val rumbleController: RumbleController by lazy { RumbleController(this) }
    val bluetoothEngine: BluetoothHidEngine by lazy { BluetoothHidEngine(this) }
    val udpClient: UdpGamepadClient by lazy {
        UdpGamepadClient { rumble ->
            rumbleController.applyRumble(rumble.largeMotor, rumble.smallMotor)
        }
    }

    val activeControllerMode = MutableStateFlow(ControllerMode.GAMEPAD)
    val activeAppLanguage = MutableStateFlow(AppLanguage.SYSTEM)
    val explicitDisconnectFlag = AtomicBoolean(false)

    override fun onCreate() {
        CrashReporter.install(this)
        super.onCreate()
        loadInitialMetadata()
    }

    fun readKeepConnectedFromPrefs(): Boolean = try {
        val prefs = getSharedPreferences(ControllerConnectionPolicy.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.getBoolean(
            ControllerConnectionPolicy.KEY_KEEP_CONNECTED_BG,
            ControllerConnectionPolicy.DEFAULT_KEEP_CONNECTED_BG,
        )
    } catch (_: Throwable) {
        ControllerConnectionPolicy.DEFAULT_KEEP_CONNECTED_BG
    }

    /**
     * Triggered when the user taps **Disconnect** inside the persistent notification.
     * Transmits a neutral release report first, then disconnects HID/Wi-Fi and unregisters HID
     * so hosts like Google TV do not immediately auto-reconnect.
     */
    fun explicitDisconnectFromNotification() {
        explicitDisconnectFlag.set(true)
        rumbleController.cancel()
        bluetoothEngine.resetAllReports(forceNeutralIfConnected = true)
        appScope.launch {
            try {
                // Brief window so the neutral Gamepad report flushes before tearing down L2CAP.
                delay(40L)
            } catch (_: Throwable) {
            }
            try {
                udpClient.stop()
            } catch (_: Throwable) {
            }
            try {
                bluetoothEngine.disconnectAndUnregister()
            } catch (_: Throwable) {
            }
        }
    }

    private fun loadInitialMetadata() {
        try {
            val prefs = getSharedPreferences(ControllerConnectionPolicy.PREFS_NAME, Context.MODE_PRIVATE)
            val modeName = prefs.getString("controller_mode", null)
            activeControllerMode.value = ControllerMode.entries.find { it.name == modeName }
                ?: ControllerMode.GAMEPAD
            activeAppLanguage.value = AppLanguage.fromName(prefs.getString("app_language", null))
        } catch (_: Throwable) {
        }
    }
}
