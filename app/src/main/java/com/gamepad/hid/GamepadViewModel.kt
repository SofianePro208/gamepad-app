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
import com.gamepad.hid.hid.ConsumerUsage
import com.gamepad.hid.hid.GamepadState
import com.gamepad.hid.hid.HidKeycodes
import com.gamepad.hid.hid.HidModifiers
import com.gamepad.hid.network.UdpGamepadClient
import com.gamepad.hid.network.UdpUiState
import com.gamepad.hid.sensor.GyroMouseController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class ControllerMode(val label: String) {
    GAMEPAD("Gamepad"),
    REMOTE("Remote"),
    MOUSE("Mouse"),
    KEYBOARD("Keyboard"),
}

enum class OrientationMode(val label: String) {
    AUTO("Auto"),
    LANDSCAPE("Landscape"),
    PORTRAIT("Portrait"),
}

enum class ConnectionMode(val label: String) {
    BLUETOOTH("Bluetooth HID"),
    UDP("Wi-Fi XInput"),
    BOTH("Both"),
}

data class GamepadSettings(
    val controllerMode: ControllerMode = ControllerMode.GAMEPAD,
    val orientationMode: OrientationMode = OrientationMode.AUTO,
    val connectionMode: ConnectionMode = ConnectionMode.BLUETOOTH,
    val mappingProfile: ButtonMappingProfile = ButtonMappingProfile.ANDROID_LINUX_STANDARD,
    val analogTriggersEnabled: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val deadzone: Float = 0.08f,
    val remoteBackAsEscape: Boolean = false,
    val mouseSensitivity: Float = 1.4f,
    val udpHost: String = "192.168.1.100",
    val udpPort: String = "5050",
    val showLiveDebug: Boolean = false,
)

class GamepadViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = application.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    val bluetoothEngine = BluetoothHidEngine(application)
    val udpClient = UdpGamepadClient()
    val gyroMouse = GyroMouseController(application) { dx, dy ->
        bluetoothEngine.moveMouse(dx, dy, 0)
    }

    val bluetoothState: StateFlow<BluetoothUiState> = bluetoothEngine.uiState
    val udpState: StateFlow<UdpUiState> = udpClient.uiState

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<GamepadSettings> = _settings.asStateFlow()

    private val _airMouseEnabled = MutableStateFlow(false)
    val airMouseEnabled: StateFlow<Boolean> = _airMouseEnabled.asStateFlow()

    private val _lastKeyboardFeedback = MutableStateFlow("Ready")
    val lastKeyboardFeedback: StateFlow<String> = _lastKeyboardFeedback.asStateFlow()

    private val _keyboardFocusRequest = MutableStateFlow(0)
    val keyboardFocusRequest: StateFlow<Int> = _keyboardFocusRequest.asStateFlow()

    @Volatile
    private var isForeground: Boolean = false

    /**
     * Read strictly inside Compose draw scopes (Canvas) so high-frequency multi-touch updates
     * never trigger composable recomposition or layout passes during gameplay.
     */
    var gamepadState by mutableStateOf(GamepadState.NEUTRAL)
        private set

    init {
        val current = _settings.value
        gyroMouse.setSensitivity(current.mouseSensitivity)
        bluetoothEngine.updateSettings(
            mappingProfile = current.mappingProfile,
            analogTriggersEnabled = current.analogTriggersEnabled,
            deadzone = current.deadzone,
            transportEnabled = current.connectionMode != ConnectionMode.UDP,
        )
        bluetoothEngine.start()
    }

    fun onForegroundChanged(foreground: Boolean) {
        isForeground = foreground
        syncGyroState()
        if (!foreground) {
            resetAllInputs()
        }
    }

    fun setControllerMode(mode: ControllerMode, requestKeyboardFocus: Boolean = (mode == ControllerMode.KEYBOARD)) {
        val previous = _settings.value.controllerMode
        if (previous == mode) {
            if (requestKeyboardFocus && mode == ControllerMode.KEYBOARD) {
                _keyboardFocusRequest.update { it + 1 }
            }
            return
        }

        // Always reset active HID reports on mode switches so no key/button stays stuck.
        resetAllInputs()
        if (mode != ControllerMode.MOUSE && _airMouseEnabled.value) {
            _airMouseEnabled.value = false
        }
        updateSettings { it.copy(controllerMode = mode) }
        syncGyroState()
        if (requestKeyboardFocus && mode == ControllerMode.KEYBOARD) {
            _keyboardFocusRequest.update { it + 1 }
        }
    }

    fun setOrientationMode(mode: OrientationMode) {
        updateSettings { it.copy(orientationMode = mode) }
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

    fun resetAllInputs() {
        gamepadState = GamepadState.NEUTRAL
        val mode = _settings.value.connectionMode
        if (mode == ConnectionMode.UDP || mode == ConnectionMode.BOTH) {
            udpClient.updateState(GamepadState.NEUTRAL)
        }
        bluetoothEngine.resetAllReports()
    }

    // ---- Remote helpers ----
    fun sendRemoteKeyPress(keycode: Byte, label: String? = null) {
        bluetoothEngine.sendKeyReport(HidModifiers.NONE, byteArrayOf(keycode))
        if (label != null) _lastKeyboardFeedback.value = label
    }

    fun sendRemoteKeyRelease() {
        bluetoothEngine.sendKeyReport(HidModifiers.NONE, ByteArray(0))
    }

    fun sendRemoteBack() {
        if (_settings.value.remoteBackAsEscape) {
            bluetoothEngine.sendKeyTap(HidModifiers.NONE, HidKeycodes.ESCAPE)
            _lastKeyboardFeedback.value = "Esc"
        } else {
            bluetoothEngine.sendConsumerTap(ConsumerUsage.AC_BACK)
            _lastKeyboardFeedback.value = "AC Back"
        }
    }

    fun sendConsumerPress(usage: Int) = bluetoothEngine.sendConsumerPress(usage)
    fun sendConsumerRelease() = bluetoothEngine.sendConsumerRelease()
    fun sendConsumerTap(usage: Int) = bluetoothEngine.sendConsumerTap(usage)

    // ---- Mouse helpers ----
    fun setAirMouseEnabled(enabled: Boolean) {
        if (enabled && !gyroMouse.isAvailable) return
        _airMouseEnabled.value = enabled
        syncGyroState()
    }

    fun moveMouse(dx: Int, dy: Int, wheel: Int = 0) = bluetoothEngine.moveMouse(dx, dy, wheel)
    fun setMouseButtons(mask: Int) = bluetoothEngine.setMouseButtons(mask)
    fun sendMouseClick(mask: Int) = bluetoothEngine.sendMouseClick(mask)

    // ---- Keyboard helpers ----
    fun sendKeyboardText(text: String) {
        if (text.isEmpty()) return
        bluetoothEngine.sendText(text)
        val preview = text
            .replace("\n", "↵")
            .replace("\t", "⇥")
            .replace(" ", "␣")
        _lastKeyboardFeedback.value = "Typed: $preview"
    }

    fun sendKeyboardShortcut(label: String, modifiers: Int, keycode: Byte = HidKeycodes.NONE) {
        if (keycode == HidKeycodes.NONE) {
            bluetoothEngine.sendModifierTap(modifiers)
        } else {
            bluetoothEngine.sendKeyTap(modifiers, keycode)
        }
        _lastKeyboardFeedback.value = "Sent: $label"
    }

    fun sendBackspace() {
        bluetoothEngine.sendKeyTap(HidModifiers.NONE, HidKeycodes.BACKSPACE)
        _lastKeyboardFeedback.value = "Sent: Backspace"
    }

    // ---- Settings setters ----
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
        updateSettings { it.copy(deadzone = deadzone.coerceIn(0f, 0.25f)) }
    }

    fun setRemoteBackAsEscape(asEscape: Boolean) {
        updateSettings { it.copy(remoteBackAsEscape = asEscape) }
    }

    fun setMouseSensitivity(sensitivity: Float) {
        val clamped = sensitivity.coerceIn(0.4f, 3.5f)
        gyroMouse.setSensitivity(clamped)
        updateSettings { it.copy(mouseSensitivity = clamped) }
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

    private fun syncGyroState() {
        val shouldRun = isForeground &&
            _settings.value.controllerMode == ControllerMode.MOUSE &&
            _airMouseEnabled.value &&
            gyroMouse.isAvailable
        if (shouldRun) gyroMouse.start() else gyroMouse.stop()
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
        val controllerMode = prefs.getString(KEY_CONTROLLER_MODE, null)
            ?.let { name -> ControllerMode.entries.find { it.name == name } }
            ?: ControllerMode.GAMEPAD
        val orientationMode = prefs.getString(KEY_ORIENTATION_MODE, null)
            ?.let { name -> OrientationMode.entries.find { it.name == name } }
            ?: OrientationMode.AUTO
        val connectionMode = prefs.getString(KEY_CONNECTION_MODE, null)
            ?.let { name -> ConnectionMode.entries.find { it.name == name } }
            ?: ConnectionMode.BLUETOOTH
        val profile = prefs.getString(KEY_MAPPING_PROFILE, null)
            ?.let { name -> ButtonMappingProfile.entries.find { it.name == name } }
            ?: ButtonMappingProfile.ANDROID_LINUX_STANDARD
        return GamepadSettings(
            controllerMode = controllerMode,
            orientationMode = orientationMode,
            connectionMode = connectionMode,
            mappingProfile = profile,
            analogTriggersEnabled = prefs.getBoolean(KEY_ANALOG_TRIGGERS, true),
            hapticsEnabled = prefs.getBoolean(KEY_HAPTICS, true),
            deadzone = prefs.getFloat(KEY_DEADZONE, 0.08f).coerceIn(0f, 0.25f),
            remoteBackAsEscape = prefs.getBoolean(KEY_REMOTE_BACK_ESC, false),
            mouseSensitivity = prefs.getFloat(KEY_MOUSE_SENSITIVITY, 1.4f).coerceIn(0.4f, 3.5f),
            udpHost = prefs.getString(KEY_UDP_HOST, "192.168.1.100") ?: "192.168.1.100",
            udpPort = prefs.getString(KEY_UDP_PORT, DEFAULT_UDP_PORT.toString())
                ?: DEFAULT_UDP_PORT.toString(),
            showLiveDebug = prefs.getBoolean(KEY_SHOW_DEBUG, false),
        )
    }

    private fun persistSettings(settings: GamepadSettings) {
        prefs.edit()
            .putString(KEY_CONTROLLER_MODE, settings.controllerMode.name)
            .putString(KEY_ORIENTATION_MODE, settings.orientationMode.name)
            .putString(KEY_CONNECTION_MODE, settings.connectionMode.name)
            .putString(KEY_MAPPING_PROFILE, settings.mappingProfile.name)
            .putBoolean(KEY_ANALOG_TRIGGERS, settings.analogTriggersEnabled)
            .putBoolean(KEY_HAPTICS, settings.hapticsEnabled)
            .putFloat(KEY_DEADZONE, settings.deadzone)
            .putBoolean(KEY_REMOTE_BACK_ESC, settings.remoteBackAsEscape)
            .putFloat(KEY_MOUSE_SENSITIVITY, settings.mouseSensitivity)
            .putString(KEY_UDP_HOST, settings.udpHost)
            .putString(KEY_UDP_PORT, settings.udpPort)
            .putBoolean(KEY_SHOW_DEBUG, settings.showLiveDebug)
            .apply()
    }

    override fun onCleared() {
        gyroMouse.stop()
        udpClient.stop()
        bluetoothEngine.release()
        super.onCleared()
    }

    companion object {
        private const val PREFS_NAME = "gamepad_settings"
        private const val DEFAULT_UDP_PORT = 5050
        private const val KEY_CONTROLLER_MODE = "controller_mode"
        private const val KEY_ORIENTATION_MODE = "orientation_mode"
        private const val KEY_CONNECTION_MODE = "connection_mode"
        private const val KEY_MAPPING_PROFILE = "mapping_profile"
        private const val KEY_ANALOG_TRIGGERS = "analog_triggers"
        private const val KEY_HAPTICS = "haptics"
        private const val KEY_DEADZONE = "deadzone"
        private const val KEY_REMOTE_BACK_ESC = "remote_back_esc"
        private const val KEY_MOUSE_SENSITIVITY = "mouse_sensitivity"
        private const val KEY_UDP_HOST = "udp_host"
        private const val KEY_UDP_PORT = "udp_port"
        private const val KEY_SHOW_DEBUG = "show_debug"
    }
}
