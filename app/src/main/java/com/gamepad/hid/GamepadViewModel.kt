package com.gamepad.hid

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import com.gamepad.hid.bluetooth.BluetoothHidEngine
import com.gamepad.hid.bluetooth.BluetoothUiState
import com.gamepad.hid.hid.ButtonMappingProfile
import com.gamepad.hid.hid.GamepadState
import com.gamepad.hid.network.UdpGamepadClient
import com.gamepad.hid.network.UdpUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class ConnectionMode(val label: String) {
    BLUETOOTH("Bluetooth HID"),
    UDP("Wi-Fi XInput"),
    BOTH("Both"),
}

data class GamepadSettings(
    val connectionMode: ConnectionMode = ConnectionMode.BLUETOOTH,
    val mappingProfile: ButtonMappingProfile = ButtonMappingProfile.ANDROID_LINUX_STANDARD,
    val analogTriggersEnabled: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val deadzone: Float = 0.08f,
    val udpHost: String = "192.168.1.100",
    val udpPort: String = "5050",
    val showLiveDebug: Boolean = false,
)

class GamepadViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = application.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    val bluetoothEngine = BluetoothHidEngine(application)
    val udpClient = UdpGamepadClient()

    val bluetoothState: StateFlow<BluetoothUiState> = bluetoothEngine.uiState
    val udpState: StateFlow<UdpUiState> = udpClient.uiState

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<GamepadSettings> = _settings.asStateFlow()

    /**
     * Read strictly inside Compose draw scopes (Canvas) so high-frequency multi-touch updates
     * never trigger composable recomposition or layout passes during gameplay.
     */
    var gamepadState by mutableStateOf(GamepadState.NEUTRAL)
        private set

    init {
        val current = _settings.value
        bluetoothEngine.updateSettings(
            mappingProfile = current.mappingProfile,
            analogTriggersEnabled = current.analogTriggersEnabled,
            deadzone = current.deadzone,
            transportEnabled = current.connectionMode != ConnectionMode.UDP,
        )
        bluetoothEngine.start()
    }

    fun onGamepadStateChanged(newState: GamepadState) {
        if (newState == gamepadState) return
        gamepadState = newState
        val mode = _settings.value.connectionMode
        if (mode == ConnectionMode.BLUETOOTH || mode == ConnectionMode.BOTH) {
            bluetoothEngine.updateState(newState)
        }
        if (mode == ConnectionMode.UDP || mode == ConnectionMode.BOTH) {
            udpClient.updateState(newState)
        }
    }

    fun resetGamepadState() {
        onGamepadStateChanged(GamepadState.NEUTRAL)
    }

    fun setConnectionMode(mode: ConnectionMode) {
        updateSettings { it.copy(connectionMode = mode) }
        if (mode == ConnectionMode.BLUETOOTH) {
            udpClient.stop()
        }
    }

    fun setMappingProfile(profile: ButtonMappingProfile) {
        updateSettings { it.copy(mappingProfile = profile) }
    }

    fun setAnalogTriggersEnabled(enabled: Boolean) {
        updateSettings { it.copy(analogTriggersEnabled = enabled) }
    }

    fun setHapticsEnabled(enabled: Boolean) {
        updateSettings { it.copy(hapticsEnabled = enabled) }
    }

    fun setDeadzone(deadzone: Float) {
        val clamped = deadzone.coerceIn(0f, 0.25f)
        updateSettings { it.copy(deadzone = clamped) }
    }

    fun setUdpHost(host: String) {
        updateSettings { it.copy(udpHost = host) }
    }

    fun setUdpPort(port: String) {
        val filtered = port.filter { it.isDigit() }.take(5)
        updateSettings { it.copy(udpPort = filtered) }
    }

    fun setShowLiveDebug(show: Boolean) {
        updateSettings { it.copy(showLiveDebug = show) }
    }

    fun toggleUdpStreaming() {
        if (udpState.value.isStreaming) {
            udpClient.stop()
        } else {
            val current = _settings.value
            val port = current.udpPort.toIntOrNull()?.coerceIn(1, 65535) ?: DEFAULT_UDP_PORT
            if (current.connectionMode == ConnectionMode.BLUETOOTH) {
                updateSettings { it.copy(connectionMode = ConnectionMode.BOTH) }
            }
            udpClient.start(current.udpHost, port, current.deadzone)
        }
    }

    fun refreshBluetooth() {
        bluetoothEngine.refreshState()
    }

    private fun updateSettings(transform: (GamepadSettings) -> GamepadSettings) {
        _settings.update { old ->
            val updated = transform(old)
            persistSettings(updated)
            bluetoothEngine.updateSettings(
                mappingProfile = updated.mappingProfile,
                analogTriggersEnabled = updated.analogTriggersEnabled,
                deadzone = updated.deadzone,
                transportEnabled = updated.connectionMode != ConnectionMode.UDP,
            )
            udpClient.updateDeadzone(updated.deadzone)
            updated
        }
    }

    private fun loadSettings(): GamepadSettings {
        val mode = prefs.getString(KEY_CONNECTION_MODE, null)
            ?.let { name -> ConnectionMode.entries.find { it.name == name } }
            ?: ConnectionMode.BLUETOOTH
        val profile = prefs.getString(KEY_MAPPING_PROFILE, null)
            ?.let { name -> ButtonMappingProfile.entries.find { it.name == name } }
            ?: ButtonMappingProfile.ANDROID_LINUX_STANDARD
        return GamepadSettings(
            connectionMode = mode,
            mappingProfile = profile,
            analogTriggersEnabled = prefs.getBoolean(KEY_ANALOG_TRIGGERS, true),
            hapticsEnabled = prefs.getBoolean(KEY_HAPTICS, true),
            deadzone = prefs.getFloat(KEY_DEADZONE, 0.08f).coerceIn(0f, 0.25f),
            udpHost = prefs.getString(KEY_UDP_HOST, "192.168.1.100") ?: "192.168.1.100",
            udpPort = prefs.getString(KEY_UDP_PORT, DEFAULT_UDP_PORT.toString())
                ?: DEFAULT_UDP_PORT.toString(),
            showLiveDebug = prefs.getBoolean(KEY_SHOW_DEBUG, false),
        )
    }

    private fun persistSettings(settings: GamepadSettings) {
        prefs.edit()
            .putString(KEY_CONNECTION_MODE, settings.connectionMode.name)
            .putString(KEY_MAPPING_PROFILE, settings.mappingProfile.name)
            .putBoolean(KEY_ANALOG_TRIGGERS, settings.analogTriggersEnabled)
            .putBoolean(KEY_HAPTICS, settings.hapticsEnabled)
            .putFloat(KEY_DEADZONE, settings.deadzone)
            .putString(KEY_UDP_HOST, settings.udpHost)
            .putString(KEY_UDP_PORT, settings.udpPort)
            .putBoolean(KEY_SHOW_DEBUG, settings.showLiveDebug)
            .apply()
    }

    override fun onCleared() {
        udpClient.stop()
        bluetoothEngine.release()
        super.onCleared()
    }

    companion object {
        private const val PREFS_NAME = "gamepad_settings"
        private const val DEFAULT_UDP_PORT = 5050
        private const val KEY_CONNECTION_MODE = "connection_mode"
        private const val KEY_MAPPING_PROFILE = "mapping_profile"
        private const val KEY_ANALOG_TRIGGERS = "analog_triggers"
        private const val KEY_HAPTICS = "haptics"
        private const val KEY_DEADZONE = "deadzone"
        private const val KEY_UDP_HOST = "udp_host"
        private const val KEY_UDP_PORT = "udp_port"
        private const val KEY_SHOW_DEBUG = "show_debug"
    }
}
