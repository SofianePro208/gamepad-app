package com.gamepad.hid

import android.app.Application
import android.content.Context
import android.os.SystemClock
import android.view.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.gamepad.hid.bluetooth.BluetoothHidEngine
import com.gamepad.hid.bluetooth.BluetoothUiState
import com.gamepad.hid.bluetooth.HidConnectionState
import com.gamepad.hid.bluetooth.RecentHost
import com.gamepad.hid.bluetooth.RecentHostsStore
import com.gamepad.hid.hid.AppLanguage
import com.gamepad.hid.hid.ButtonMappingProfile
import com.gamepad.hid.hid.ConsumerUsage
import com.gamepad.hid.hid.ControlId
import com.gamepad.hid.hid.ControlPlacement
import com.gamepad.hid.hid.CustomShortcut
import com.gamepad.hid.hid.EdgeMistouchGuard
import com.gamepad.hid.hid.GamepadButton
import com.gamepad.hid.hid.GamepadLayoutProfile
import com.gamepad.hid.hid.GamepadMacro
import com.gamepad.hid.hid.GamepadPresets
import com.gamepad.hid.hid.GamepadState
import com.gamepad.hid.hid.GyroStickMode
import com.gamepad.hid.hid.HidKeycodes
import com.gamepad.hid.hid.HidModifiers
import com.gamepad.hid.hid.HidProfileMode
import com.gamepad.hid.hid.MacroStep
import com.gamepad.hid.hid.OledTimeout
import com.gamepad.hid.hid.VolumeKeyMapping
import com.gamepad.hid.network.UdpGamepadClient
import com.gamepad.hid.network.UdpUiState
import com.gamepad.hid.network.WakeOnLan
import com.gamepad.hid.network.WolTarget
import com.gamepad.hid.sensor.GyroGamepadController
import com.gamepad.hid.sensor.GyroMouseController
import com.gamepad.hid.sensor.RumbleController
import com.gamepad.hid.service.ControllerConnectionPolicy
import com.gamepad.hid.service.ControllerConnectionService
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ControllerMode(val label: String) {
    GAMEPAD("Gamepad"),
    REMOTE("Remote"),
    MOUSE("Mouse"),
    KEYBOARD("Keyboard"),
    PRESENTER("Presenter"),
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

private data class ServiceSyncKey(
    val keepBg: Boolean,
    val btReady: Boolean,
    val btConnected: Boolean,
    val udpStreaming: Boolean,
)

data class GamepadSettings(
    val controllerMode: ControllerMode = ControllerMode.GAMEPAD,
    val orientationMode: OrientationMode = OrientationMode.AUTO,
    val connectionMode: ConnectionMode = ConnectionMode.BLUETOOTH,
    val hidProfileMode: HidProfileMode = HidProfileMode.COMPOSITE_4IN1,
    val mappingProfile: ButtonMappingProfile = ButtonMappingProfile.ANDROID_LINUX_STANDARD,
    val analogTriggersEnabled: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val rumbleEnabled: Boolean = true,
    val deadzone: Float = 0.08f,
    val sensitivityCurve: Float = 1.0f,
    val floatingSticks: Boolean = false,
    val volumeKeyMapping: VolumeKeyMapping = VolumeKeyMapping.OFF,
    val gyroStickMode: GyroStickMode = GyroStickMode.OFF,
    val gyroSensitivity: Float = 1.4f,
    val gyroOnlyWhileLtHeld: Boolean = false,
    val triggerHoldEnabled: Boolean = false,
    val turboEnabled: Boolean = false,
    val turboRateHz: Int = 12,
    val turboButtonsMask: Int = GamepadButton.A.stateBit or GamepadButton.B.stateBit,
    val mirrorLayout: Boolean = false,
    val remoteBackAsEscape: Boolean = false,
    val mouseSensitivity: Float = 1.4f,
    val pasteInterKeyDelayMs: Int = 15,
    val presenterVolumeKeys: Boolean = true,
    val autoReconnectLastDevice: Boolean = true,
    val keepConnectedInBackground: Boolean = ControllerConnectionPolicy.DEFAULT_KEEP_CONNECTED_BG,
    val oledTimeout: OledTimeout = OledTimeout.OFF,
    val edgeGuardMarginDp: Int = 0,
    val appLanguage: AppLanguage = AppLanguage.SYSTEM,
    val udpHost: String = "192.168.1.100",
    val udpPort: String = "5050",
    val showLiveDebug: Boolean = false,
)

class GamepadViewModel(application: Application) : AndroidViewModel(application) {
    private val appRef = application as? GamepadApplication

    private val prefs = try {
        application.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    } catch (_: Throwable) {
        null
    }

    val rumbleController: RumbleController = appRef?.rumbleController ?: RumbleController(application)
    val bluetoothEngine: BluetoothHidEngine = appRef?.bluetoothEngine ?: BluetoothHidEngine(application)
    val udpClient: UdpGamepadClient = appRef?.udpClient ?: UdpGamepadClient { rumble ->
        rumbleController.applyRumble(rumble.largeMotor, rumble.smallMotor)
    }
    val gyroMouse = GyroMouseController(application) { dx, dy ->
        bluetoothEngine.moveMouse(dx, dy, 0)
    }
    val gyroGamepad = GyroGamepadController(application) { mode, x, y ->
        onGyroGamepadAxes(mode, x, y)
    }

    val bluetoothState: StateFlow<BluetoothUiState> = bluetoothEngine.uiState
    val udpState: StateFlow<UdpUiState> = udpClient.uiState

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<GamepadSettings> = _settings.asStateFlow()

    private val _layoutProfile = MutableStateFlow(loadActiveLayout())
    val layoutProfile: StateFlow<GamepadLayoutProfile> = _layoutProfile.asStateFlow()

    private val _customProfiles = MutableStateFlow(loadCustomProfiles())
    val customProfiles: StateFlow<List<GamepadLayoutProfile>> = _customProfiles.asStateFlow()

    private val _macro1 = MutableStateFlow(loadMacro(1))
    val macro1: StateFlow<GamepadMacro> = _macro1.asStateFlow()

    private val _macro2 = MutableStateFlow(loadMacro(2))
    val macro2: StateFlow<GamepadMacro> = _macro2.asStateFlow()

    private val _customShortcuts = MutableStateFlow(loadCustomShortcuts())
    val customShortcuts: StateFlow<List<CustomShortcut>> = _customShortcuts.asStateFlow()

    private val _recentHosts = MutableStateFlow(loadRecentHosts())
    val recentHosts: StateFlow<List<RecentHost>> = _recentHosts.asStateFlow()

    private val _wolTargets = MutableStateFlow(loadWolTargets())
    val wolTargets: StateFlow<List<WolTarget>> = _wolTargets.asStateFlow()

    private val _wolStatusMessage = MutableStateFlow<String?>(null)
    val wolStatusMessage: StateFlow<String?> = _wolStatusMessage.asStateFlow()

    private val _recordingMacroSlot = MutableStateFlow<Int?>(null)
    val recordingMacroSlot: StateFlow<Int?> = _recordingMacroSlot.asStateFlow()

    private val _ltLocked = MutableStateFlow(false)
    val ltLocked: StateFlow<Boolean> = _ltLocked.asStateFlow()

    private val _rtLocked = MutableStateFlow(false)
    val rtLocked: StateFlow<Boolean> = _rtLocked.asStateFlow()

    private val _airMouseEnabled = MutableStateFlow(false)
    val airMouseEnabled: StateFlow<Boolean> = _airMouseEnabled.asStateFlow()

    private val _lastKeyboardFeedback = MutableStateFlow("Ready")
    val lastKeyboardFeedback: StateFlow<String> = _lastKeyboardFeedback.asStateFlow()

    private val _keyboardFocusRequest = MutableStateFlow(0)
    val keyboardFocusRequest: StateFlow<Int> = _keyboardFocusRequest.asStateFlow()

    @Volatile
    private var autoReconnectAttempted: Boolean = false

    @Volatile
    private var isForeground: Boolean = false

    @Volatile
    private var backgroundNeutralSent: Boolean = false

    @Volatile
    private var displayRotation: Int = Surface.ROTATION_90

    // Independent input layers merged into final outgoing GamepadState.
    private var touchGamepadState: GamepadState = GamepadState.NEUTRAL
    private var hardwareVolumeButtonsMask: Int = 0
    private var gyroAxesX: Float = 0f
    private var gyroAxesY: Float = 0f
    private var macroButtonsMask: Int = 0
    private var macroDpadMask: Int = 0
    private var turboPulseOn: Boolean = true

    // Macro recording state
    private val recordedSteps = mutableListOf<MacroStep>()
    private var recordLastEventMs: Long = 0L
    private var recordStartMs: Long = 0L
    private var lastRecordedButtons: Int = 0
    private var lastRecordedDpad: Int = 0

    private var turboJob: Job? = null
    private var macroPlaybackJob: Job? = null

    /**
     * Read strictly inside Compose draw scopes (Canvas) so high-frequency multi-touch updates
     * never trigger composable recomposition or layout passes during gameplay.
     */
    var gamepadState by mutableStateOf(GamepadState.NEUTRAL)
        private set

    init {
        val current = _settings.value
        try {
            appRef?.activeControllerMode?.value = current.controllerMode
            appRef?.activeAppLanguage?.value = current.appLanguage
            gyroMouse.setSensitivity(current.mouseSensitivity)
            gyroGamepad.updateConfig(current.gyroStickMode, current.gyroSensitivity, displayRotation)
            rumbleController.setEnabled(current.rumbleEnabled)
            bluetoothEngine.setHidProfileMode(current.hidProfileMode)
            bluetoothEngine.updateSettings(
                mappingProfile = current.mappingProfile,
                analogTriggersEnabled = current.analogTriggersEnabled,
                deadzone = current.deadzone,
                sensitivityCurve = current.sensitivityCurve,
                transportEnabled = current.connectionMode != ConnectionMode.UDP,
            )
            bluetoothEngine.start()
        } catch (_: Throwable) {
        }

        // Automatically start/update the persistent Foreground Service whenever BT registers/connects
        // or Wi-Fi XInput connects while "Keep connected in background" is enabled.
        viewModelScope.launch {
            combine(
                _settings,
                bluetoothEngine.uiState,
                udpClient.uiState,
            ) { s, bt, udp ->
                ServiceSyncKey(
                    keepBg = s.keepConnectedInBackground,
                    btReady = bt.isProfileReady,
                    btConnected = bt.connectedDevice != null,
                    udpStreaming = udp.isStreaming,
                )
            }.distinctUntilChanged().collect { key ->
                try {
                    if (ControllerConnectionPolicy.shouldRunForegroundService(
                            keepConnectedInBackground = key.keepBg,
                            isBtRegistered = key.btReady,
                            isBtConnected = key.btConnected,
                            isUdpStreaming = key.udpStreaming,
                        ) && appRef?.explicitDisconnectFlag?.get() != true
                    ) {
                        ControllerConnectionService.startOrUpdate(getApplication())
                    }
                } catch (_: Throwable) {
                }
            }
        }

        // Track recently connected hosts and optionally auto-reconnect to last host on launch.
        viewModelScope.launch {
            var lastRecordedAddress: String? = null
            bluetoothEngine.uiState.collect { bt ->
                try {
                    val connected = bt.connectedDevice
                    if (connected != null) {
                        autoReconnectAttempted = true
                        appRef?.explicitDisconnectFlag?.set(false)
                        if (connected.address != lastRecordedAddress) {
                            lastRecordedAddress = connected.address
                            val updated = RecentHostsStore.recordConnection(
                                existing = _recentHosts.value,
                                address = connected.address,
                                name = connected.name,
                                timestampMs = System.currentTimeMillis(),
                            )
                            _recentHosts.value = updated
                            persistRecentHosts(updated)
                        }
                    } else {
                        lastRecordedAddress = null
                        val shouldAutoReconnect = _settings.value.autoReconnectLastDevice &&
                            !autoReconnectAttempted &&
                            appRef?.explicitDisconnectFlag?.get() != true &&
                            bt.hasPermissions &&
                            bt.isProfileReady &&
                            bt.isBluetoothEnabled &&
                            bt.connectionState == HidConnectionState.WAITING_FOR_HOST &&
                            _settings.value.connectionMode != ConnectionMode.UDP
                        if (shouldAutoReconnect) {
                            val lastHost = _recentHosts.value.firstOrNull { entry ->
                                bt.bondedDevices.any { it.address.equals(entry.address, ignoreCase = true) }
                            }
                            if (lastHost != null) {
                                autoReconnectAttempted = true
                                bluetoothEngine.connectToHost(lastHost.address)
                            }
                        }
                    }
                } catch (_: Throwable) {
                }
            }
        }
    }

    fun onForegroundChanged(foreground: Boolean) {
        isForeground = foreground
        syncMotionSensors()
        if (foreground) {
            backgroundNeutralSent = false
        } else {
            rumbleController.cancel()
            backgroundNeutralSent = ControllerConnectionPolicy.handleBackgroundTransition(
                alreadySentNeutralForPause = backgroundNeutralSent,
            ) {
                resetAllInputs(forceNeutralIfConnected = true)
            }
        }
    }

    fun onStopped() {
        rumbleController.cancel()
        backgroundNeutralSent = ControllerConnectionPolicy.handleBackgroundTransition(
            alreadySentNeutralForPause = backgroundNeutralSent,
        ) {
            resetAllInputs(forceNeutralIfConnected = true)
        }
    }

    fun setDisplayRotation(rotation: Int) {
        displayRotation = rotation
        gyroGamepad.setDisplayRotation(rotation)
    }

    fun setControllerMode(mode: ControllerMode, requestKeyboardFocus: Boolean = (mode == ControllerMode.KEYBOARD)) {
        val previous = _settings.value.controllerMode
        if (previous == mode) {
            if (requestKeyboardFocus && mode == ControllerMode.KEYBOARD) {
                _keyboardFocusRequest.update { it + 1 }
            }
            return
        }

        resetAllInputs()
        if (mode != ControllerMode.MOUSE && mode != ControllerMode.PRESENTER && _airMouseEnabled.value) {
            _airMouseEnabled.value = false
        }
        appRef?.activeControllerMode?.value = mode
        updateSettings { it.copy(controllerMode = mode) }
        syncMotionSensors()
        if (requestKeyboardFocus && mode == ControllerMode.KEYBOARD) {
            _keyboardFocusRequest.update { it + 1 }
        }
    }

    fun setOrientationMode(mode: OrientationMode) {
        updateSettings { it.copy(orientationMode = mode) }
    }

    fun onGamepadStateChanged(newState: GamepadState) {
        if (newState == touchGamepadState) return
        touchGamepadState = newState
        maybeRecordMacroEvent(newState.buttonsMask or hardwareVolumeButtonsMask, newState.dpadMask)
        emitMergedGamepadState()
        syncTurboJob()
    }

    fun setVolumeKeyButton(button: GamepadButton, pressed: Boolean) {
        val nextMask = if (pressed) {
            hardwareVolumeButtonsMask or button.stateBit
        } else {
            hardwareVolumeButtonsMask and button.stateBit.inv()
        }
        if (nextMask == hardwareVolumeButtonsMask) return
        hardwareVolumeButtonsMask = nextMask
        maybeRecordMacroEvent(touchGamepadState.buttonsMask or hardwareVolumeButtonsMask, touchGamepadState.dpadMask)
        emitMergedGamepadState()
        syncTurboJob()
    }

    fun toggleTriggerLock(button: GamepadButton) {
        when (button) {
            GamepadButton.LT -> _ltLocked.update { !it }
            GamepadButton.RT -> _rtLocked.update { !it }
            else -> return
        }
        emitMergedGamepadState()
    }

    fun resetGamepadState() {
        touchGamepadState = GamepadState.NEUTRAL
        hardwareVolumeButtonsMask = 0
        gyroAxesX = 0f
        gyroAxesY = 0f
        emitMergedGamepadState()
    }

    fun resetAllInputs(forceNeutralIfConnected: Boolean = false) {
        macroPlaybackJob?.cancel()
        macroPlaybackJob = null
        turboJob?.cancel()
        turboJob = null
        touchGamepadState = GamepadState.NEUTRAL
        hardwareVolumeButtonsMask = 0
        gyroAxesX = 0f
        gyroAxesY = 0f
        macroButtonsMask = 0
        macroDpadMask = 0
        turboPulseOn = true
        _ltLocked.value = false
        _rtLocked.value = false
        if (_recordingMacroSlot.value != null) {
            stopRecordingMacro(save = false)
        }
        gamepadState = GamepadState.NEUTRAL
        val mode = _settings.value.connectionMode
        if (mode == ConnectionMode.UDP || mode == ConnectionMode.BOTH) {
            udpClient.updateState(GamepadState.NEUTRAL)
        }
        bluetoothEngine.resetAllReports(forceNeutralIfConnected = forceNeutralIfConnected)
    }

    private fun onGyroGamepadAxes(mode: GyroStickMode, x: Float, y: Float) {
        if (_settings.value.gyroStickMode != mode) return
        gyroAxesX = x
        gyroAxesY = y
        emitMergedGamepadState()
    }

    private fun emitMergedGamepadState() {
        val s = _settings.value
        val lockedMask =
            (if (_ltLocked.value) GamepadButton.LT.stateBit else 0) or
                (if (_rtLocked.value) GamepadButton.RT.stateBit else 0)

        var mergedButtons = touchGamepadState.buttonsMask or
            hardwareVolumeButtonsMask or
            lockedMask or
            macroButtonsMask

        // Apply Turbo pulsing to currently held buttons flagged in turboButtonsMask.
        if (s.turboEnabled && !turboPulseOn) {
            mergedButtons = mergedButtons and s.turboButtonsMask.inv()
        }

        val mergedDpad = touchGamepadState.dpadMask or macroDpadMask

        val ltHeld = (mergedButtons and GamepadButton.LT.stateBit) != 0
        val allowGyro = !s.gyroOnlyWhileLtHeld || ltHeld

        var lx = touchGamepadState.leftX
        var ly = touchGamepadState.leftY
        var rx = touchGamepadState.rightX
        var ry = touchGamepadState.rightY

        if (allowGyro && s.gyroStickMode == GyroStickMode.STEERING) {
            lx = (lx + gyroAxesX).coerceIn(-1f, 1f)
        } else if (allowGyro && s.gyroStickMode == GyroStickMode.AIMING) {
            rx = (rx + gyroAxesX).coerceIn(-1f, 1f)
            ry = (ry + gyroAxesY).coerceIn(-1f, 1f)
        }

        val lt = if (ltHeld) 1f else 0f
        val rt = if ((mergedButtons and GamepadButton.RT.stateBit) != 0) 1f else 0f

        val merged = GamepadState(
            buttonsMask = mergedButtons,
            dpadMask = mergedDpad,
            leftX = lx,
            leftY = ly,
            rightX = rx,
            rightY = ry,
            leftTrigger = lt,
            rightTrigger = rt,
        )
        if (merged == gamepadState) return
        gamepadState = merged
        val mode = s.connectionMode
        if (mode == ConnectionMode.BLUETOOTH || mode == ConnectionMode.BOTH) {
            bluetoothEngine.updateState(merged)
        }
        if (mode == ConnectionMode.UDP || mode == ConnectionMode.BOTH) {
            udpClient.updateState(merged)
        }
    }

    private fun syncTurboJob() {
        val s = _settings.value
        val heldRaw = touchGamepadState.buttonsMask or hardwareVolumeButtonsMask or macroButtonsMask
        val shouldPulse = s.turboEnabled && (heldRaw and s.turboButtonsMask) != 0
        if (!shouldPulse) {
            if (turboJob != null) {
                turboJob?.cancel()
                turboJob = null
                if (!turboPulseOn) {
                    turboPulseOn = true
                    emitMergedGamepadState()
                }
            }
            return
        }
        if (turboJob?.isActive == true) return
        turboJob = viewModelScope.launch {
            turboPulseOn = true
            while (true) {
                val hz = _settings.value.turboRateHz.coerceIn(5, 20)
                val halfPeriodMs = (500L / hz).coerceAtLeast(25L)
                delay(halfPeriodMs)
                turboPulseOn = !turboPulseOn
                emitMergedGamepadState()
            }
        }
    }

    // ---- Layout Editor & Profiles ----
    fun selectLayoutProfile(profile: GamepadLayoutProfile) {
        _layoutProfile.value = profile
        persistActiveLayout(profile)
    }

    fun updateControlPlacement(id: ControlId, placement: ControlPlacement) {
        val updated = _layoutProfile.value.withPlacement(id, placement)
        _layoutProfile.value = updated
        persistActiveLayout(updated)
    }

    fun saveCurrentLayoutAsCustom(rawName: String) {
        val name = rawName.trim().ifBlank { "Custom ${_customProfiles.value.size + 1}" }
        val saved = _layoutProfile.value.copy(name = name)
        _layoutProfile.value = saved
        persistActiveLayout(saved)
        val updatedList = _customProfiles.value.filterNot {
            it.name.equals(name, ignoreCase = true)
        } + saved
        _customProfiles.value = updatedList
        persistCustomProfiles(updatedList)
    }

    fun deleteCustomProfile(name: String) {
        val updated = _customProfiles.value.filterNot { it.name.equals(name, ignoreCase = true) }
        _customProfiles.value = updated
        persistCustomProfiles(updated)
    }

    fun resetLayoutToDefault() {
        selectLayoutProfile(GamepadPresets.DEFAULT)
        updateSettings { it.copy(mirrorLayout = false) }
    }

    // ---- Macro Recording & Playback ----
    fun startRecordingMacro(slot: Int) {
        if (slot != 1 && slot != 2) return
        macroPlaybackJob?.cancel()
        recordedSteps.clear()
        val now = SystemClock.uptimeMillis()
        recordStartMs = now
        recordLastEventMs = now
        lastRecordedButtons = 0
        lastRecordedDpad = 0
        _recordingMacroSlot.value = slot
        // Ensure the macro floating button becomes visible once recorded.
        val cid = if (slot == 1) ControlId.MACRO_1 else ControlId.MACRO_2
        val currentPlacement = _layoutProfile.value.placementFor(cid)
        if (!currentPlacement.visible) {
            updateControlPlacement(cid, currentPlacement.copy(visible = true))
        }
    }

    fun stopRecordingMacro(save: Boolean = true) {
        val slot = _recordingMacroSlot.value ?: return
        _recordingMacroSlot.value = null
        if (!save || recordedSteps.isEmpty()) {
            recordedSteps.clear()
            return
        }
        // Append final neutral release if the last recorded frame still held a button.
        val last = recordedSteps.last()
        if (last.buttonsMask != 0 || last.dpadMask != 0) {
            recordedSteps.add(MacroStep(0, 0, 50L))
        }
        val macro = GamepadMacro(slot = slot, name = "M$slot", steps = recordedSteps.toList())
        recordedSteps.clear()
        if (slot == 1) _macro1.value = macro else _macro2.value = macro
        persistMacro(macro)
    }

    fun clearMacro(slot: Int) {
        val empty = GamepadMacro(slot, "M$slot", emptyList())
        if (slot == 1) _macro1.value = empty else _macro2.value = empty
        persistMacro(empty)
    }

    fun playMacro(slot: Int) {
        val macro = if (slot == 1) _macro1.value else _macro2.value
        if (macro.steps.isEmpty() || _recordingMacroSlot.value != null) return
        macroPlaybackJob?.cancel()
        macroPlaybackJob = viewModelScope.launch {
            try {
                for (step in macro.steps) {
                    if (step.delayMs > 0L) delay(step.delayMs)
                    macroButtonsMask = step.buttonsMask
                    macroDpadMask = step.dpadMask
                    emitMergedGamepadState()
                }
            } finally {
                macroButtonsMask = 0
                macroDpadMask = 0
                emitMergedGamepadState()
            }
        }
    }

    private fun maybeRecordMacroEvent(buttons: Int, dpad: Int) {
        if (_recordingMacroSlot.value == null) return
        if (buttons == lastRecordedButtons && dpad == lastRecordedDpad) return
        val now = SystemClock.uptimeMillis()
        if (recordedSteps.size >= GamepadMacro.MAX_STEPS ||
            (now - recordStartMs) >= GamepadMacro.MAX_DURATION_MS
        ) {
            stopRecordingMacro(save = true)
            return
        }
        val delayMs = if (recordedSteps.isEmpty()) 0L else (now - recordLastEventMs).coerceAtLeast(0L)
        recordedSteps.add(MacroStep(buttons, dpad, delayMs))
        recordLastEventMs = now
        lastRecordedButtons = buttons
        lastRecordedDpad = dpad
    }

    // ---- Remote helpers ----
    fun sendRemoteKeyPress(keycode: Byte, label: String? = null) {
        bluetoothEngine.sendKeyReport(HidModifiers.NONE, byteArrayOf(keycode))
        if (label != null) _lastKeyboardFeedback.value = label
    }

    fun sendRemoteKeyRelease() = bluetoothEngine.sendKeyReport(HidModifiers.NONE, ByteArray(0))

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
        syncMotionSensors()
    }

    fun moveMouse(dx: Int, dy: Int, wheel: Int = 0) = bluetoothEngine.moveMouse(dx, dy, wheel)
    fun setMouseButtons(mask: Int) = bluetoothEngine.setMouseButtons(mask)
    fun sendMouseClick(mask: Int) = bluetoothEngine.sendMouseClick(mask)

    // ---- Keyboard, Clipboard, Voice & Presenter helpers ----
    fun sendKeyboardText(text: String) {
        if (text.isEmpty()) return
        bluetoothEngine.sendText(text, interKeyDelayMs = _settings.value.pasteInterKeyDelayMs.toLong())
        val preview = text.replace("\n", "↵").replace("\t", "⇥").replace(" ", "␣")
        _lastKeyboardFeedback.value = "Typed: $preview"
    }

    fun sendStreamedText(text: String, sourceLabel: String): Int {
        if (text.isEmpty()) return 0
        val count = bluetoothEngine.sendText(
            text = text,
            interKeyDelayMs = _settings.value.pasteInterKeyDelayMs.toLong(),
        )
        _lastKeyboardFeedback.value = if (count > 0) {
            "$sourceLabel: $count chars"
        } else {
            "$sourceLabel: no ASCII chars"
        }
        return count
    }

    fun reportFeedback(message: String) {
        _lastKeyboardFeedback.value = message
    }

    fun sendKeyboardShortcut(label: String, modifiers: Int, keycode: Byte = HidKeycodes.NONE) {
        if (keycode == HidKeycodes.NONE) {
            bluetoothEngine.sendModifierTap(modifiers)
        } else {
            bluetoothEngine.sendKeyTap(modifiers, keycode)
        }
        _lastKeyboardFeedback.value = "Sent: $label"
    }

    fun sendPresenterKey(label: String, keycode: Byte) {
        bluetoothEngine.sendKeyTap(HidModifiers.NONE, keycode)
        _lastKeyboardFeedback.value = label
    }

    fun playPresenterTimerAlert() {
        rumbleController.playTimerAlert()
    }

    fun sendBackspace() {
        bluetoothEngine.sendKeyTap(HidModifiers.NONE, HidKeycodes.BACKSPACE)
        _lastKeyboardFeedback.value = "Sent: Backspace"
    }

    fun saveCustomShortcut(shortcut: CustomShortcut) {
        val updated = _customShortcuts.value
            .filterNot { it.slot == shortcut.slot }
            .plus(shortcut)
            .sortedBy { it.slot }
        _customShortcuts.value = updated
        persistCustomShortcuts(updated)
    }

    // ---- Host Switching & Wake-on-LAN ----
    fun connectHost(address: String) {
        autoReconnectAttempted = true
        appRef?.explicitDisconnectFlag?.set(false)
        bluetoothEngine.connectToHost(address)
    }

    fun disconnectHost() {
        autoReconnectAttempted = true
        appRef?.explicitDisconnectFlag?.set(true)
        bluetoothEngine.resetAllReports(forceNeutralIfConnected = true)
        bluetoothEngine.disconnectHost()
        if (!udpClient.uiState.value.isStreaming) {
            ControllerConnectionService.stop(getApplication())
        }
    }

    fun addWolTarget(target: WolTarget) {
        val updated = _wolTargets.value
            .filterNot { it.id == target.id }
            .plus(target)
        _wolTargets.value = updated
        persistWolTargets(updated)
    }

    fun deleteWolTarget(id: String) {
        val updated = _wolTargets.value.filterNot { it.id == id }
        _wolTargets.value = updated
        persistWolTargets(updated)
    }

    fun sendWolPacket(target: WolTarget, onResult: (ok: Boolean, error: String?) -> Unit) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val result = try {
                WakeOnLan.sendMagicPacket(target)
            } catch (t: Throwable) {
                Result.failure(t)
            }
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                if (result.isSuccess) {
                    _wolStatusMessage.value = "WoL → ${target.name} (${target.mac})"
                    onResult(true, null)
                } else {
                    val err = result.exceptionOrNull()?.message ?: "network error"
                    _wolStatusMessage.value = "WoL failed: $err"
                    onResult(false, err)
                }
            }
        }
    }

    // ---- Settings setters ----
    fun setConnectionMode(mode: ConnectionMode) {
        updateSettings { it.copy(connectionMode = mode) }
        if (mode == ConnectionMode.BLUETOOTH) {
            udpClient.stop()
        }
    }

    fun setHidProfileMode(mode: HidProfileMode) {
        if (_settings.value.hidProfileMode == mode) return
        resetAllInputs()
        updateSettings { old ->
            val nextControllerMode = if (mode == HidProfileMode.GAMEPAD_ONLY &&
                old.controllerMode != ControllerMode.GAMEPAD
            ) {
                ControllerMode.GAMEPAD
            } else {
                old.controllerMode
            }
            old.copy(hidProfileMode = mode, controllerMode = nextControllerMode)
        }
        bluetoothEngine.setHidProfileMode(mode)
        syncMotionSensors()
    }

    fun setMappingProfile(profile: ButtonMappingProfile) = updateSettings { it.copy(mappingProfile = profile) }
    fun setAnalogTriggersEnabled(enabled: Boolean) = updateSettings { it.copy(analogTriggersEnabled = enabled) }
    fun setHapticsEnabled(enabled: Boolean) = updateSettings { it.copy(hapticsEnabled = enabled) }

    fun setRumbleEnabled(enabled: Boolean) {
        rumbleController.setEnabled(enabled)
        updateSettings { it.copy(rumbleEnabled = enabled) }
    }

    fun setDeadzone(deadzone: Float) = updateSettings { it.copy(deadzone = deadzone.coerceIn(0f, 0.35f)) }
    fun setSensitivityCurve(curve: Float) = updateSettings { it.copy(sensitivityCurve = curve.coerceIn(0.5f, 2.5f)) }
    fun setFloatingSticks(enabled: Boolean) = updateSettings { it.copy(floatingSticks = enabled) }
    fun setVolumeKeyMapping(mapping: VolumeKeyMapping) = updateSettings { it.copy(volumeKeyMapping = mapping) }
    fun setPasteInterKeyDelayMs(delayMs: Int) = updateSettings { it.copy(pasteInterKeyDelayMs = delayMs.coerceIn(5, 50)) }
    fun setPresenterVolumeKeys(enabled: Boolean) = updateSettings { it.copy(presenterVolumeKeys = enabled) }
    fun setAutoReconnectLastDevice(enabled: Boolean) = updateSettings { it.copy(autoReconnectLastDevice = enabled) }

    fun setKeepConnectedInBackground(enabled: Boolean) {
        updateSettings { it.copy(keepConnectedInBackground = enabled) }
        if (enabled) {
            appRef?.explicitDisconnectFlag?.set(false)
            val bt = bluetoothEngine.uiState.value
            val udp = udpClient.uiState.value
            if (ControllerConnectionPolicy.shouldRunForegroundService(
                    keepConnectedInBackground = true,
                    isBtRegistered = bt.isProfileReady,
                    isBtConnected = bt.connectedDevice != null,
                    isUdpStreaming = udp.isStreaming,
                )
            ) {
                ControllerConnectionService.startOrUpdate(getApplication())
            }
        } else {
            // Stop foreground service notification without dropping the live session while in foreground.
            ControllerConnectionService.stop(getApplication())
        }
    }

    fun setOledTimeout(timeout: OledTimeout) = updateSettings { it.copy(oledTimeout = timeout) }
    fun setEdgeGuardMarginDp(marginDp: Int) = updateSettings {
        it.copy(edgeGuardMarginDp = marginDp.coerceIn(EdgeMistouchGuard.MIN_MARGIN_DP, EdgeMistouchGuard.MAX_MARGIN_DP))
    }
    fun setAppLanguage(language: AppLanguage) {
        appRef?.activeAppLanguage?.value = language
        updateSettings { it.copy(appLanguage = language) }
    }

    fun setGyroStickMode(mode: GyroStickMode) {
        updateSettings { it.copy(gyroStickMode = mode) }
        gyroAxesX = 0f
        gyroAxesY = 0f
        gyroGamepad.updateConfig(mode, _settings.value.gyroSensitivity, displayRotation)
        syncMotionSensors()
        emitMergedGamepadState()
    }

    fun setGyroSensitivity(sensitivity: Float) {
        val clamped = sensitivity.coerceIn(0.4f, 3.0f)
        updateSettings { it.copy(gyroSensitivity = clamped) }
        gyroGamepad.updateConfig(_settings.value.gyroStickMode, clamped, displayRotation)
    }

    fun setGyroOnlyWhileLtHeld(onlyWhileLt: Boolean) {
        updateSettings { it.copy(gyroOnlyWhileLtHeld = onlyWhileLt) }
        emitMergedGamepadState()
    }

    fun setTriggerHoldEnabled(enabled: Boolean) {
        if (!enabled) {
            _ltLocked.value = false
            _rtLocked.value = false
        }
        updateSettings { it.copy(triggerHoldEnabled = enabled) }
        emitMergedGamepadState()
    }

    fun setTurboEnabled(enabled: Boolean) {
        updateSettings { it.copy(turboEnabled = enabled) }
        syncTurboJob()
    }

    fun setTurboRateHz(hz: Int) = updateSettings { it.copy(turboRateHz = hz.coerceIn(5, 20)) }

    fun toggleTurboButton(button: GamepadButton) {
        updateSettings { old ->
            val toggled = if ((old.turboButtonsMask and button.stateBit) != 0) {
                old.turboButtonsMask and button.stateBit.inv()
            } else {
                old.turboButtonsMask or button.stateBit
            }
            old.copy(turboButtonsMask = toggled)
        }
        syncTurboJob()
    }

    fun setMirrorLayout(mirror: Boolean) = updateSettings { it.copy(mirrorLayout = mirror) }
    fun setRemoteBackAsEscape(asEscape: Boolean) = updateSettings { it.copy(remoteBackAsEscape = asEscape) }

    fun setMouseSensitivity(sensitivity: Float) {
        val clamped = sensitivity.coerceIn(0.4f, 3.5f)
        gyroMouse.setSensitivity(clamped)
        updateSettings { it.copy(mouseSensitivity = clamped) }
    }

    fun setUdpHost(host: String) = updateSettings { it.copy(udpHost = host) }
    fun setUdpPort(port: String) = updateSettings { it.copy(udpPort = port.filter { c -> c.isDigit() }.take(5)) }
    fun setShowLiveDebug(show: Boolean) = updateSettings { it.copy(showLiveDebug = show) }

    fun toggleUdpStreaming() {
        if (udpState.value.isStreaming) {
            udpClient.stop()
            if (bluetoothEngine.uiState.value.connectedDevice == null) {
                ControllerConnectionService.stop(getApplication())
            }
        } else {
            val current = _settings.value
            val port = current.udpPort.toIntOrNull()?.coerceIn(1, 65535) ?: DEFAULT_UDP_PORT
            appRef?.explicitDisconnectFlag?.set(false)
            if (current.connectionMode == ConnectionMode.BLUETOOTH) {
                updateSettings { it.copy(connectionMode = ConnectionMode.BOTH) }
            }
            udpClient.start(current.udpHost, port, current.deadzone, current.sensitivityCurve)
        }
    }

    fun refreshBluetooth() = bluetoothEngine.refreshState()

    private fun syncMotionSensors() {
        val mode = _settings.value.controllerMode
        val runAirMouse = isForeground &&
            (mode == ControllerMode.MOUSE || mode == ControllerMode.PRESENTER) &&
            _airMouseEnabled.value &&
            gyroMouse.isAvailable
        if (runAirMouse) gyroMouse.start() else gyroMouse.stop()

        val runGyroGamepad = isForeground && mode == ControllerMode.GAMEPAD && _settings.value.gyroStickMode != GyroStickMode.OFF
        if (runGyroGamepad) gyroGamepad.startIfNeeded() else gyroGamepad.stop()
    }

    private fun updateSettings(transform: (GamepadSettings) -> GamepadSettings) {
        _settings.update { old ->
            val updated = transform(old)
            persistSettings(updated)
            bluetoothEngine.updateSettings(
                mappingProfile = updated.mappingProfile,
                analogTriggersEnabled = updated.analogTriggersEnabled,
                deadzone = updated.deadzone,
                sensitivityCurve = updated.sensitivityCurve,
                transportEnabled = updated.connectionMode != ConnectionMode.UDP,
            )
            udpClient.updateTuning(updated.deadzone, updated.sensitivityCurve)
            updated
        }
    }

    // ---- SharedPreferences Safe Helpers & Persistence ----
    private fun safeGetString(key: String, default: String? = null): String? = try {
        prefs?.getString(key, default) ?: default
    } catch (_: Throwable) {
        default
    }

    private fun safeGetBoolean(key: String, default: Boolean): Boolean = try {
        prefs?.getBoolean(key, default) ?: default
    } catch (_: Throwable) {
        default
    }

    private fun safeGetInt(key: String, default: Int): Int = try {
        prefs?.getInt(key, default) ?: default
    } catch (_: Throwable) {
        default
    }

    private fun safeGetFloat(key: String, default: Float): Float = try {
        val v = prefs?.getFloat(key, default) ?: default
        if (v.isFinite()) v else default
    } catch (_: Throwable) {
        default
    }

    private fun safeEdit(block: android.content.SharedPreferences.Editor.() -> Unit) {
        try {
            val p = prefs ?: return
            p.edit().apply(block).apply()
        } catch (_: Throwable) {
        }
    }

    private fun loadActiveLayout(): GamepadLayoutProfile = try {
        GamepadLayoutProfile.deserialize(safeGetString(KEY_ACTIVE_LAYOUT))
            ?: GamepadPresets.DEFAULT
    } catch (_: Throwable) {
        GamepadPresets.DEFAULT
    }

    private fun persistActiveLayout(profile: GamepadLayoutProfile) = safeEdit {
        putString(KEY_ACTIVE_LAYOUT, profile.serialize())
    }

    private fun loadCustomProfiles(): List<GamepadLayoutProfile> = try {
        val raw = safeGetString(KEY_CUSTOM_PROFILES) ?: return emptyList()
        raw.split("\n").mapNotNull { GamepadLayoutProfile.deserialize(it) }
    } catch (_: Throwable) {
        emptyList()
    }

    private fun persistCustomProfiles(list: List<GamepadLayoutProfile>) = safeEdit {
        putString(KEY_CUSTOM_PROFILES, list.joinToString("\n") { it.serialize() })
    }

    private fun loadMacro(slot: Int): GamepadMacro = try {
        GamepadMacro.deserialize(safeGetString(if (slot == 1) KEY_MACRO_1 else KEY_MACRO_2), slot)
            ?: GamepadMacro(slot, "M$slot")
    } catch (_: Throwable) {
        GamepadMacro(slot, "M$slot")
    }

    private fun persistMacro(macro: GamepadMacro) = safeEdit {
        putString(if (macro.slot == 1) KEY_MACRO_1 else KEY_MACRO_2, macro.serialize())
    }

    private fun loadCustomShortcuts(): List<CustomShortcut> = try {
        val defaults = CustomShortcut.defaults()
        val raw = safeGetString(KEY_CUSTOM_SHORTCUTS) ?: return defaults
        val parsed = raw.split("\n").mapIndexedNotNull { idx, line ->
            CustomShortcut.deserialize(line, fallbackSlot = idx + 1)
        }
        if (parsed.isEmpty()) defaults else {
            defaults.map { def -> parsed.find { it.slot == def.slot } ?: def }
        }
    } catch (_: Throwable) {
        CustomShortcut.defaults()
    }

    private fun persistCustomShortcuts(list: List<CustomShortcut>) = safeEdit {
        putString(KEY_CUSTOM_SHORTCUTS, list.joinToString("\n") { it.serialize() })
    }

    private fun loadRecentHosts(): List<RecentHost> = try {
        RecentHostsStore.deserializeList(safeGetString(KEY_RECENT_HOSTS))
    } catch (_: Throwable) {
        emptyList()
    }

    private fun persistRecentHosts(list: List<RecentHost>) = safeEdit {
        putString(KEY_RECENT_HOSTS, RecentHostsStore.serializeList(list))
    }

    private fun loadWolTargets(): List<WolTarget> = try {
        WakeOnLan.deserializeList(safeGetString(KEY_WOL_TARGETS))
    } catch (_: Throwable) {
        emptyList()
    }

    private fun persistWolTargets(list: List<WolTarget>) = safeEdit {
        putString(KEY_WOL_TARGETS, WakeOnLan.serializeList(list))
    }

    private fun loadSettings(): GamepadSettings = try {
        val controllerMode = safeGetString(KEY_CONTROLLER_MODE)
            ?.let { name -> ControllerMode.entries.find { it.name == name } }
            ?: ControllerMode.GAMEPAD
        val orientationMode = safeGetString(KEY_ORIENTATION_MODE)
            ?.let { name -> OrientationMode.entries.find { it.name == name } }
            ?: OrientationMode.AUTO
        val connectionMode = safeGetString(KEY_CONNECTION_MODE)
            ?.let { name -> ConnectionMode.entries.find { it.name == name } }
            ?: ConnectionMode.BLUETOOTH
        val hidProfileMode = HidProfileMode.fromName(safeGetString(KEY_HID_PROFILE_MODE))
        val profile = safeGetString(KEY_MAPPING_PROFILE)
            ?.let { name -> ButtonMappingProfile.entries.find { it.name == name } }
            ?: ButtonMappingProfile.ANDROID_LINUX_STANDARD
        val volumeMap = safeGetString(KEY_VOLUME_MAP)
            ?.let { name -> VolumeKeyMapping.entries.find { it.name == name } }
            ?: VolumeKeyMapping.OFF
        val gyroMode = safeGetString(KEY_GYRO_MODE)
            ?.let { name -> GyroStickMode.entries.find { it.name == name } }
            ?: GyroStickMode.OFF
        GamepadSettings(
            controllerMode = controllerMode,
            orientationMode = orientationMode,
            connectionMode = connectionMode,
            hidProfileMode = hidProfileMode,
            mappingProfile = profile,
            analogTriggersEnabled = safeGetBoolean(KEY_ANALOG_TRIGGERS, true),
            hapticsEnabled = safeGetBoolean(KEY_HAPTICS, true),
            rumbleEnabled = safeGetBoolean(KEY_RUMBLE, true),
            deadzone = safeGetFloat(KEY_DEADZONE, 0.08f).coerceIn(0f, 0.35f),
            sensitivityCurve = safeGetFloat(KEY_SENS_CURVE, 1.0f).coerceIn(0.5f, 2.5f),
            floatingSticks = safeGetBoolean(KEY_FLOATING_STICKS, false),
            volumeKeyMapping = volumeMap,
            gyroStickMode = gyroMode,
            gyroSensitivity = safeGetFloat(KEY_GYRO_SENS, 1.4f).coerceIn(0.4f, 3.0f),
            gyroOnlyWhileLtHeld = safeGetBoolean(KEY_GYRO_LT_ONLY, false),
            triggerHoldEnabled = safeGetBoolean(KEY_TRIGGER_HOLD, false),
            turboEnabled = safeGetBoolean(KEY_TURBO_ENABLED, false),
            turboRateHz = safeGetInt(KEY_TURBO_HZ, 12).coerceIn(5, 20),
            turboButtonsMask = safeGetInt(KEY_TURBO_MASK, GamepadButton.A.stateBit or GamepadButton.B.stateBit),
            mirrorLayout = safeGetBoolean(KEY_MIRROR_LAYOUT, false),
            remoteBackAsEscape = safeGetBoolean(KEY_REMOTE_BACK_ESC, false),
            mouseSensitivity = safeGetFloat(KEY_MOUSE_SENSITIVITY, 1.4f).coerceIn(0.4f, 3.5f),
            pasteInterKeyDelayMs = safeGetInt(KEY_PASTE_DELAY_MS, 15).coerceIn(5, 50),
            presenterVolumeKeys = safeGetBoolean(KEY_PRESENTER_VOL_KEYS, true),
            autoReconnectLastDevice = safeGetBoolean(KEY_AUTO_RECONNECT, true),
            keepConnectedInBackground = ControllerConnectionPolicy.resolveKeepConnectedSetting(
                safeGetBoolean(
                    KEY_KEEP_CONNECTED_BG,
                    ControllerConnectionPolicy.DEFAULT_KEEP_CONNECTED_BG,
                ),
            ),
            oledTimeout = OledTimeout.fromName(safeGetString(KEY_OLED_TIMEOUT)),
            edgeGuardMarginDp = safeGetInt(KEY_EDGE_GUARD_DP, 0)
                .coerceIn(EdgeMistouchGuard.MIN_MARGIN_DP, EdgeMistouchGuard.MAX_MARGIN_DP),
            appLanguage = AppLanguage.fromName(safeGetString(KEY_APP_LANGUAGE)),
            udpHost = safeGetString(KEY_UDP_HOST, "192.168.1.100") ?: "192.168.1.100",
            udpPort = safeGetString(KEY_UDP_PORT, DEFAULT_UDP_PORT.toString())
                ?: DEFAULT_UDP_PORT.toString(),
            showLiveDebug = safeGetBoolean(KEY_SHOW_DEBUG, false),
        )
    } catch (_: Throwable) {
        GamepadSettings()
    }

    private fun persistSettings(s: GamepadSettings) = safeEdit {
        putString(KEY_CONTROLLER_MODE, s.controllerMode.name)
        putString(KEY_ORIENTATION_MODE, s.orientationMode.name)
        putString(KEY_CONNECTION_MODE, s.connectionMode.name)
        putString(KEY_HID_PROFILE_MODE, s.hidProfileMode.name)
        putString(KEY_MAPPING_PROFILE, s.mappingProfile.name)
        putBoolean(KEY_ANALOG_TRIGGERS, s.analogTriggersEnabled)
        putBoolean(KEY_HAPTICS, s.hapticsEnabled)
        putBoolean(KEY_RUMBLE, s.rumbleEnabled)
        putFloat(KEY_DEADZONE, s.deadzone)
        putFloat(KEY_SENS_CURVE, s.sensitivityCurve)
        putBoolean(KEY_FLOATING_STICKS, s.floatingSticks)
        putString(KEY_VOLUME_MAP, s.volumeKeyMapping.name)
        putString(KEY_GYRO_MODE, s.gyroStickMode.name)
        putFloat(KEY_GYRO_SENS, s.gyroSensitivity)
        putBoolean(KEY_GYRO_LT_ONLY, s.gyroOnlyWhileLtHeld)
        putBoolean(KEY_TRIGGER_HOLD, s.triggerHoldEnabled)
        putBoolean(KEY_TURBO_ENABLED, s.turboEnabled)
        putInt(KEY_TURBO_HZ, s.turboRateHz)
        putInt(KEY_TURBO_MASK, s.turboButtonsMask)
        putBoolean(KEY_MIRROR_LAYOUT, s.mirrorLayout)
        putBoolean(KEY_REMOTE_BACK_ESC, s.remoteBackAsEscape)
        putFloat(KEY_MOUSE_SENSITIVITY, s.mouseSensitivity)
        putInt(KEY_PASTE_DELAY_MS, s.pasteInterKeyDelayMs)
        putBoolean(KEY_PRESENTER_VOL_KEYS, s.presenterVolumeKeys)
        putBoolean(KEY_AUTO_RECONNECT, s.autoReconnectLastDevice)
        putBoolean(KEY_KEEP_CONNECTED_BG, s.keepConnectedInBackground)
        putString(KEY_OLED_TIMEOUT, s.oledTimeout.name)
        putInt(KEY_EDGE_GUARD_DP, s.edgeGuardMarginDp)
        putString(KEY_APP_LANGUAGE, s.appLanguage.name)
        putString(KEY_UDP_HOST, s.udpHost)
        putString(KEY_UDP_PORT, s.udpPort)
        putBoolean(KEY_SHOW_DEBUG, s.showLiveDebug)
    }

    override fun onCleared() {
        gyroMouse.stop()
        gyroGamepad.stop()
        rumbleController.cancel()
        if (ControllerConnectionPolicy.shouldReleaseOnViewModelCleared(
                keepConnectedInBackground = _settings.value.keepConnectedInBackground,
            )
        ) {
            udpClient.stop()
            bluetoothEngine.release()
            ControllerConnectionService.stop(getApplication())
        }
        super.onCleared()
    }

    companion object {
        private const val PREFS_NAME = ControllerConnectionPolicy.PREFS_NAME
        private const val DEFAULT_UDP_PORT = 5050
        private const val KEY_CONTROLLER_MODE = "controller_mode"
        private const val KEY_ORIENTATION_MODE = "orientation_mode"
        private const val KEY_CONNECTION_MODE = "connection_mode"
        private const val KEY_HID_PROFILE_MODE = "hid_profile_mode"
        private const val KEY_MAPPING_PROFILE = "mapping_profile"
        private const val KEY_ANALOG_TRIGGERS = "analog_triggers"
        private const val KEY_HAPTICS = "haptics"
        private const val KEY_RUMBLE = "rumble_enabled"
        private const val KEY_DEADZONE = "deadzone"
        private const val KEY_SENS_CURVE = "sensitivity_curve"
        private const val KEY_FLOATING_STICKS = "floating_sticks"
        private const val KEY_VOLUME_MAP = "volume_map"
        private const val KEY_GYRO_MODE = "gyro_stick_mode"
        private const val KEY_GYRO_SENS = "gyro_sensitivity"
        private const val KEY_GYRO_LT_ONLY = "gyro_lt_only"
        private const val KEY_TRIGGER_HOLD = "trigger_hold"
        private const val KEY_TURBO_ENABLED = "turbo_enabled"
        private const val KEY_TURBO_HZ = "turbo_hz"
        private const val KEY_TURBO_MASK = "turbo_mask"
        private const val KEY_MIRROR_LAYOUT = "mirror_layout"
        private const val KEY_REMOTE_BACK_ESC = "remote_back_esc"
        private const val KEY_MOUSE_SENSITIVITY = "mouse_sensitivity"
        private const val KEY_PASTE_DELAY_MS = "paste_delay_ms"
        private const val KEY_PRESENTER_VOL_KEYS = "presenter_vol_keys"
        private const val KEY_AUTO_RECONNECT = "auto_reconnect_last"
        private const val KEY_KEEP_CONNECTED_BG = ControllerConnectionPolicy.KEY_KEEP_CONNECTED_BG
        private const val KEY_OLED_TIMEOUT = "oled_timeout"
        private const val KEY_EDGE_GUARD_DP = "edge_guard_dp"
        private const val KEY_APP_LANGUAGE = "app_language"
        private const val KEY_UDP_HOST = "udp_host"
        private const val KEY_UDP_PORT = "udp_port"
        private const val KEY_SHOW_DEBUG = "show_debug"
        private const val KEY_ACTIVE_LAYOUT = "active_layout"
        private const val KEY_CUSTOM_PROFILES = "custom_profiles"
        private const val KEY_MACRO_1 = "macro_1"
        private const val KEY_MACRO_2 = "macro_2"
        private const val KEY_CUSTOM_SHORTCUTS = "custom_shortcuts"
        private const val KEY_RECENT_HOSTS = "recent_hosts"
        private const val KEY_WOL_TARGETS = "wol_targets"
    }
}
