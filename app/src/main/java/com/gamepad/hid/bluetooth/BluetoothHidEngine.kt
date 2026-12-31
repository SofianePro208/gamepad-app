package com.gamepad.hid.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import com.gamepad.hid.hid.ButtonMappingProfile
import com.gamepad.hid.hid.ConsumerUsage
import com.gamepad.hid.hid.GamepadState
import com.gamepad.hid.hid.HidModifiers
import com.gamepad.hid.hid.HidProfileMode
import com.gamepad.hid.hid.HidReportDescriptor
import com.gamepad.hid.hid.MouseButtons
import com.gamepad.hid.hid.UsQwertyMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.ArrayDeque
import java.util.concurrent.Executors
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

enum class HidConnectionState {
    UNSUPPORTED,
    PERMISSIONS_REQUIRED,
    BLUETOOTH_OFF,
    INITIALIZING,
    WAITING_FOR_HOST,
    CONNECTING,
    CONNECTED,
    ERROR,
}

data class BluetoothDeviceInfo(
    val address: String,
    val name: String,
    val isBonded: Boolean,
    val isConnected: Boolean = false,
)

data class BluetoothUiState(
    val isSupported: Boolean = true,
    val hasPermissions: Boolean = false,
    val isBluetoothEnabled: Boolean = false,
    val isProfileReady: Boolean = false,
    val isDiscoverable: Boolean = false,
    val isScanning: Boolean = false,
    val connectionState: HidConnectionState = HidConnectionState.INITIALIZING,
    val connectedDevice: BluetoothDeviceInfo? = null,
    val bondedDevices: List<BluetoothDeviceInfo> = emptyList(),
    val discoveredDevices: List<BluetoothDeviceInfo> = emptyList(),
    val statusMessage: String = "Initializing Bluetooth HID…",
    val reportsSent: Long = 0L,
    val reportRateHz: Int = 0,
    val lastReportHex: String = "[01] 00 00 08 00 00 00 00 00 00",
    val hidProfileMode: HidProfileMode = HidProfileMode.COMPOSITE_4IN1,
    val registrationStatus: String = "WAIT",
    val lastConnectResult: Boolean? = null,
    val lastStateEvent: String = "INIT",
) {
    fun diagnosticLine(): String {
        val connectStr = lastConnectResult?.toString() ?: "—"
        return "Reg: $registrationStatus | Mode: ${hidProfileMode.shortLabel} | connect(): $connectStr | LastState: $lastStateEvent"
    }
}

private data class QueuedReport(
    val reportId: Int,
    val payload: ByteArray,
    val minDelayAfterMs: Long = 0L,
)

/**
 * Manages a persistent Android [BluetoothHidDevice] connection supporting two selectable profiles:
 *   - [HidProfileMode.COMPOSITE_4IN1]: Report IDs 1..4 (`SUBCLASS1_COMBO`) for Gamepad, Mouse,
 *     Boot Keyboard, and Consumer Control without reconnecting.
 *   - [HidProfileMode.GAMEPAD_ONLY]: Single standard Gamepad descriptor with NO Report ID
 *     (`reportId = 0`, `SUBCLASS2_GAMEPAD`) for Google TV / Android TV boxes that reject composite HID.
 *
 * CRITICAL: Android's `BluetoothHidDevice.sendReport(host, reportId, payload)` and
 * `replyReport(host, type, reportId, payload)` automatically prepend `reportId` when `reportId > 0`.
 * Payload arrays therefore NEVER include the Report ID byte at index 0.
 */
class BluetoothHidEngine(context: Context) {
    private val appContext = context.applicationContext
    private val bluetoothManager: BluetoothManager? = try {
        appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    } catch (_: Throwable) {
        null
    }
    private val bluetoothAdapter: BluetoothAdapter? = try {
        bluetoothManager?.adapter
    } catch (_: Throwable) {
        null
    }

    private val callbackExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "BtHidCallback").apply { isDaemon = true }
    }

    private val _uiState = MutableStateFlow(
        BluetoothUiState(
            isSupported = bluetoothAdapter != null,
            connectionState = if (bluetoothAdapter == null) {
                HidConnectionState.UNSUPPORTED
            } else {
                HidConnectionState.INITIALIZING
            },
            statusMessage = if (bluetoothAdapter == null) {
                "Bluetooth is not available on this device"
            } else {
                "Initializing Bluetooth HID…"
            },
            lastStateEvent = if (bluetoothAdapter == null) "UNSUPPORTED" else "INIT",
        ),
    )
    val uiState: StateFlow<BluetoothUiState> = _uiState.asStateFlow()

    @Volatile
    private var hidDevice: BluetoothHidDevice? = null

    @Volatile
    private var hostDevice: BluetoothDevice? = null

    @Volatile
    private var isHostConnected: Boolean = false

    @Volatile
    private var isAppRegistered: Boolean = false

    @Volatile
    private var pendingReregister: Boolean = false

    @Volatile
    private var activeProfileMode: HidProfileMode = HidProfileMode.COMPOSITE_4IN1

    @Volatile
    private var isStarted: Boolean = false

    @Volatile
    private var isReceiverRegistered: Boolean = false

    @Volatile
    private var mappingProfile: ButtonMappingProfile = ButtonMappingProfile.ANDROID_LINUX_STANDARD

    @Volatile
    private var analogTriggersEnabled: Boolean = true

    @Volatile
    private var deadzone: Float = 0.08f

    @Volatile
    private var sensitivityCurve: Float = 1.0f

    @Volatile
    private var transportEnabled: Boolean = true

    private val senderLock = ReentrantLock()
    private val senderCondition = senderLock.newCondition()

    @Volatile
    private var senderRunning = false
    private var senderThread: Thread? = null

    // Gamepad state (Report ID 1 in Composite mode, Report ID 0 in Gamepad-Only mode)
    private var pendingGamepadState: GamepadState = GamepadState.NEUTRAL
    private var pendingGamepadVersion: Long = 0L
    private var sentGamepadVersion: Long = 0L
    private var lastSentGamepadState: GamepadState = GamepadState.NEUTRAL
    private var lastGamepadSendNs: Long = 0L
    private var forceGamepadSend: Boolean = false

    // Report ID 2: Mouse accumulators & held buttons
    private var mouseButtons: Int = MouseButtons.NONE
    private var pendingMouseDx: Int = 0
    private var pendingMouseDy: Int = 0
    private var pendingMouseWheel: Int = 0
    private var lastMouseMoveSendNs: Long = 0L

    // Report ID 3 & 4 snapshots for onGetReport / resetAllReports
    private var currentKeyboardReport: ByteArray = ByteArray(HidReportDescriptor.KEYBOARD_REPORT_SIZE)
    private var currentConsumerUsage: Int = ConsumerUsage.NONE

    // Ordered FIFO queue for discrete Keyboard, Consumer, Mouse button, and Reset reports
    private val discreteQueue = ArrayDeque<QueuedReport>()
    private var nextDiscreteAllowedNs: Long = 0L

    // Rolling rate telemetry
    private var totalReportsSent: Long = 0L
    private var windowReportsSent: Int = 0
    private var windowStartNs: Long = 0L
    private var lastTelemetryUpdateNs: Long = 0L

    private fun sdpSettingsFor(mode: HidProfileMode): BluetoothHidDeviceAppSdpSettings = when (mode) {
        HidProfileMode.COMPOSITE_4IN1 -> BluetoothHidDeviceAppSdpSettings(
            "Wireless HID Controller",
            "4-in-1 Composite HID (Gamepad, Remote, Mouse, Keyboard)",
            "Android HID Controller",
            BluetoothHidDevice.SUBCLASS1_COMBO,
            HidReportDescriptor.DESCRIPTOR,
        )

        HidProfileMode.GAMEPAD_ONLY -> BluetoothHidDeviceAppSdpSettings(
            "Wireless HID Gamepad",
            "Standard Bluetooth HID Gamepad",
            "Android HID Controller",
            BluetoothHidDevice.SUBCLASS2_GAMEPAD,
            HidReportDescriptor.GAMEPAD_ONLY_DESCRIPTOR,
        )
    }

    private val hidCallback = object : BluetoothHidDevice.Callback() {
        override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, registered: Boolean) {
            try {
                Log.i(TAG, "onAppStatusChanged: registered=$registered, plugged=${pluggedDevice?.address}, mode=${activeProfileMode.shortLabel}")
                isAppRegistered = registered

                if (!registered) {
                    isHostConnected = false
                    hostDevice = null
                    clearLocalInputState()
                    if (pendingReregister && hidDevice != null && _uiState.value.isBluetoothEnabled) {
                        pendingReregister = false
                        _uiState.update {
                            it.copy(
                                isProfileReady = false,
                                registrationStatus = "WAIT",
                                connectedDevice = null,
                                connectionState = HidConnectionState.INITIALIZING,
                                statusMessage = "Switching HID mode to ${activeProfileMode.shortLabel}…",
                                lastStateEvent = "REREGISTER",
                            )
                        }
                        registerHidApp()
                        return
                    }
                    pendingReregister = false
                    _uiState.update {
                        it.copy(
                            isProfileReady = false,
                            registrationStatus = "FAIL",
                            connectedDevice = null,
                            connectionState = resolveIdleState(),
                            statusMessage = if (it.isBluetoothEnabled) {
                                "HID profile unregistered"
                            } else {
                                "Bluetooth is turned off"
                            },
                            lastStateEvent = "UNREG",
                        )
                    }
                    return
                }

                pendingReregister = false
                val pluggedActuallyConnected = pluggedDevice != null && isDeviceProfileConnected(pluggedDevice)
                if (pluggedDevice != null && pluggedActuallyConnected) {
                    hostDevice = pluggedDevice
                    isHostConnected = true
                    val info = toDeviceInfo(pluggedDevice, isConnected = true)
                    _uiState.update {
                        it.copy(
                            isProfileReady = true,
                            registrationStatus = "OK",
                            connectedDevice = info,
                            connectionState = HidConnectionState.CONNECTED,
                            statusMessage = "Connected to ${info.name}",
                            lastStateEvent = "PLUGGED_CONNECTED",
                        )
                    }
                    refreshBondedDevices()
                    requestImmediateGamepadSend()
                } else {
                    isHostConnected = false
                    hostDevice = null
                    _uiState.update {
                        it.copy(
                            isProfileReady = true,
                            registrationStatus = "OK",
                            connectedDevice = null,
                            connectionState = HidConnectionState.WAITING_FOR_HOST,
                            statusMessage = "Ready — pair or tap a host device",
                            lastStateEvent = "REG_OK",
                        )
                    }
                    refreshBondedDevices()
                }
            } catch (e: Throwable) {
                Log.w(TAG, "Error in onAppStatusChanged", e)
            }
        }

        override fun onConnectionStateChanged(device: BluetoothDevice?, state: Int) {
            try {
                Log.i(TAG, "onConnectionStateChanged: device=${device?.address}, state=$state")
                when (state) {
                    BluetoothProfile.STATE_CONNECTED -> {
                        hostDevice = device
                        isHostConnected = device != null
                        val info = device?.let { toDeviceInfo(it, isConnected = true) }
                        _uiState.update {
                            it.copy(
                                connectedDevice = info,
                                connectionState = HidConnectionState.CONNECTED,
                                statusMessage = "Connected to ${info?.name ?: "Host"}",
                                lastStateEvent = "CONNECTED",
                            )
                        }
                        refreshBondedDevices()
                        // Send strictly a single neutral Gamepad report on connect (avoid multi-report burst).
                        clearLocalInputState()
                        requestImmediateGamepadSend()
                    }

                    BluetoothProfile.STATE_CONNECTING -> {
                        isHostConnected = false
                        val name = safeDeviceName(device)
                        _uiState.update {
                            it.copy(
                                connectionState = HidConnectionState.CONNECTING,
                                statusMessage = "Connecting to $name…",
                                lastStateEvent = "CONNECTING",
                            )
                        }
                    }

                    BluetoothProfile.STATE_DISCONNECTING -> {
                        isHostConnected = false
                        clearLocalInputState()
                        val name = safeDeviceName(device)
                        _uiState.update {
                            it.copy(
                                statusMessage = "Disconnecting from $name…",
                                lastStateEvent = "DISCONNECTING",
                            )
                        }
                    }

                    BluetoothProfile.STATE_DISCONNECTED -> {
                        isHostConnected = false
                        val devAddr = try { device?.address } catch (_: Throwable) { null }
                        if (hostDevice?.address == devAddr || devAddr == null) {
                            hostDevice = null
                        }
                        clearLocalInputState()
                        _uiState.update {
                            it.copy(
                                connectedDevice = null,
                                connectionState = resolveIdleState(),
                                reportRateHz = 0,
                                statusMessage = if (isAppRegistered) {
                                    "Disconnected — ready to connect"
                                } else {
                                    "Disconnected"
                                },
                                lastStateEvent = "DISCONNECTED",
                            )
                        }
                        refreshBondedDevices()
                    }
                }
            } catch (e: Throwable) {
                Log.w(TAG, "Error in onConnectionStateChanged", e)
            }
        }

        override fun onGetReport(device: BluetoothDevice?, type: Byte, id: Byte, bufferSize: Int) {
            val proxy = hidDevice ?: return
            if (device == null || !BluetoothPermissions.hasConnectPermission(appContext)) return
            try {
                val reportId = id.toInt() and 0xFF
                Log.d(TAG, "onGetReport: type=$type, id=$reportId, buf=$bufferSize, mode=${activeProfileMode.shortLabel}")
                when (type) {
                    BluetoothHidDevice.REPORT_TYPE_INPUT -> {
                        val payload: ByteArray? = senderLock.withLock {
                            when (activeProfileMode) {
                                HidProfileMode.GAMEPAD_ONLY -> {
                                    if (reportId == HidReportDescriptor.REPORT_ID_NONE) {
                                        HidReportDescriptor.encodeInputReport(
                                            state = pendingGamepadState,
                                            mappingProfile = mappingProfile,
                                            analogTriggersEnabled = analogTriggersEnabled,
                                            deadzone = deadzone,
                                            sensitivityCurve = sensitivityCurve,
                                        )
                                    } else {
                                        null
                                    }
                                }

                                HidProfileMode.COMPOSITE_4IN1 -> when (reportId) {
                                    HidReportDescriptor.REPORT_ID_GAMEPAD ->
                                        HidReportDescriptor.encodeInputReport(
                                            state = pendingGamepadState,
                                            mappingProfile = mappingProfile,
                                            analogTriggersEnabled = analogTriggersEnabled,
                                            deadzone = deadzone,
                                            sensitivityCurve = sensitivityCurve,
                                        )

                                    HidReportDescriptor.REPORT_ID_MOUSE ->
                                        HidReportDescriptor.encodeMouseReport(mouseButtons, 0, 0, 0)

                                    HidReportDescriptor.REPORT_ID_KEYBOARD ->
                                        currentKeyboardReport.copyOf()

                                    HidReportDescriptor.REPORT_ID_CONSUMER ->
                                        HidReportDescriptor.encodeConsumerReport(currentConsumerUsage)

                                    else -> null
                                }
                            }
                        }
                        if (payload != null) {
                            // Never prepend reportId inside payload; replyReport takes id separately.
                            val sized = if (bufferSize > 0 && payload.size > bufferSize) {
                                payload.copyOf(bufferSize)
                            } else {
                                payload
                            }
                            proxy.replyReport(device, type, id, sized)
                        } else {
                            proxy.reportError(device, BluetoothHidDevice.ERROR_RSP_INVALID_RPT_ID)
                        }
                    }

                    BluetoothHidDevice.REPORT_TYPE_OUTPUT -> {
                        // Return neutral LED/output byte so strict Google TV handshakes succeed.
                        val reply = byteArrayOf(0x00)
                        proxy.replyReport(device, type, id, reply)
                    }

                    else -> {
                        proxy.reportError(device, BluetoothHidDevice.ERROR_RSP_UNSUPPORTED_REQ)
                    }
                }
            } catch (e: Throwable) {
                Log.w(TAG, "Error in onGetReport", e)
            }
        }

        override fun onSetReport(device: BluetoothDevice?, type: Byte, id: Byte, data: ByteArray?) {
            val proxy = hidDevice ?: return
            if (device == null || !BluetoothPermissions.hasConnectPermission(appContext)) return
            try {
                Log.d(TAG, "onSetReport: type=$type, id=${id.toInt() and 0xFF}, len=${data?.size ?: 0}")
                // Acknowledge SET_REPORT with SUCCESS so Google TV / Android TV hosts do not drop the link.
                proxy.reportError(device, BluetoothHidDevice.ERROR_RSP_SUCCESS)
            } catch (e: Throwable) {
                Log.w(TAG, "Error in onSetReport", e)
            }
        }

        override fun onSetProtocol(device: BluetoothDevice?, protocol: Byte) {
            val proxy = hidDevice ?: return
            if (device == null || !BluetoothPermissions.hasConnectPermission(appContext)) return
            try {
                Log.d(TAG, "onSetProtocol: protocol=$protocol")
                // Acknowledge SET_PROTOCOL with SUCCESS for strict HID host state machines.
                proxy.reportError(device, BluetoothHidDevice.ERROR_RSP_SUCCESS)
            } catch (e: Throwable) {
                Log.w(TAG, "Error in onSetProtocol", e)
            }
        }

        override fun onVirtualCableUnplug(device: BluetoothDevice?) {
            try {
                Log.i(TAG, "onVirtualCableUnplug: device=${device?.address}")
                isHostConnected = false
                if (hostDevice?.address == device?.address) {
                    hostDevice = null
                }
                clearLocalInputState()
                _uiState.update {
                    it.copy(
                        connectedDevice = null,
                        connectionState = resolveIdleState(),
                        reportRateHz = 0,
                        statusMessage = "Host unplugged controller",
                        lastStateEvent = "UNPLUG",
                    )
                }
                refreshBondedDevices()
            } catch (e: Throwable) {
                Log.w(TAG, "Error in onVirtualCableUnplug", e)
            }
        }
    }

    private val profileListener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile?) {
            try {
                if (profile != BluetoothProfile.HID_DEVICE) return
                Log.i(TAG, "HID_DEVICE profile proxy connected")
                hidDevice = proxy as? BluetoothHidDevice
                _uiState.update {
                    it.copy(
                        registrationStatus = "WAIT",
                        lastStateEvent = "PROXY_OK",
                    )
                }
                registerHidApp()
            } catch (e: Throwable) {
                Log.w(TAG, "Error in onServiceConnected", e)
            }
        }

        override fun onServiceDisconnected(profile: Int) {
            try {
                if (profile != BluetoothProfile.HID_DEVICE) return
                Log.i(TAG, "HID_DEVICE profile proxy disconnected")
                hidDevice = null
                hostDevice = null
                isHostConnected = false
                isAppRegistered = false
                pendingReregister = false
                clearLocalInputState()
                _uiState.update {
                    it.copy(
                        isProfileReady = false,
                        registrationStatus = "FAIL",
                        connectedDevice = null,
                        reportRateHz = 0,
                        connectionState = resolveIdleState(),
                        statusMessage = "HID service disconnected",
                        lastStateEvent = "PROXY_DISC",
                    )
                }
            } catch (e: Throwable) {
                Log.w(TAG, "Error in onServiceDisconnected", e)
            }
        }
    }

    private val bluetoothReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            try {
                when (intent?.action) {
                    BluetoothAdapter.ACTION_STATE_CHANGED -> {
                        val state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                        when (state) {
                            BluetoothAdapter.STATE_ON -> {
                                _uiState.update {
                                    it.copy(
                                        isBluetoothEnabled = true,
                                        registrationStatus = "WAIT",
                                        connectionState = HidConnectionState.INITIALIZING,
                                        statusMessage = "Bluetooth enabled — registering HID…",
                                        lastStateEvent = "BT_ON",
                                    )
                                }
                                acquireHidProxy()
                                refreshBondedDevices()
                            }

                            BluetoothAdapter.STATE_OFF, BluetoothAdapter.STATE_TURNING_OFF -> {
                                hostDevice = null
                                isHostConnected = false
                                isAppRegistered = false
                                pendingReregister = false
                                hidDevice = null
                                clearLocalInputState()
                                _uiState.update {
                                    it.copy(
                                        isBluetoothEnabled = false,
                                        isProfileReady = false,
                                        registrationStatus = "OFF",
                                        isDiscoverable = false,
                                        isScanning = false,
                                        connectedDevice = null,
                                        reportRateHz = 0,
                                        connectionState = HidConnectionState.BLUETOOTH_OFF,
                                        statusMessage = "Bluetooth is turned off",
                                        lastStateEvent = "BT_OFF",
                                    )
                                }
                            }
                        }
                    }

                    BluetoothAdapter.ACTION_SCAN_MODE_CHANGED -> {
                        val mode = intent.getIntExtra(
                            BluetoothAdapter.EXTRA_SCAN_MODE,
                            BluetoothAdapter.SCAN_MODE_NONE,
                        )
                        _uiState.update {
                            it.copy(
                                isDiscoverable = mode == BluetoothAdapter.SCAN_MODE_CONNECTABLE_DISCOVERABLE,
                            )
                        }
                    }

                    BluetoothDevice.ACTION_BOND_STATE_CHANGED -> {
                        val device = extractBluetoothDevice(intent)
                        val bondState = intent.getIntExtra(
                            BluetoothDevice.EXTRA_BOND_STATE,
                            BluetoothDevice.BOND_NONE,
                        )
                        refreshBondedDevices()
                        if (device != null && bondState == BluetoothDevice.BOND_BONDED) {
                            val devAddr = try { device.address } catch (_: Throwable) { null }
                            _uiState.update { state ->
                                state.copy(
                                    discoveredDevices = state.discoveredDevices.filterNot {
                                        it.address == devAddr
                                    },
                                    statusMessage = "Paired with ${safeDeviceName(device)}",
                                    lastStateEvent = "BONDED",
                                )
                            }
                        }
                    }

                    BluetoothDevice.ACTION_FOUND -> {
                        val device = extractBluetoothDevice(intent) ?: return
                        if (!BluetoothPermissions.hasConnectPermission(appContext)) return
                        val info = toDeviceInfo(device, isConnected = isHostConnected && hostDevice?.address == device.address)
                        if (info.isBonded || info.name == info.address) return
                        _uiState.update { state ->
                            if (state.discoveredDevices.any { it.address == info.address }) {
                                state
                            } else {
                                state.copy(discoveredDevices = state.discoveredDevices + info)
                            }
                        }
                    }

                    BluetoothAdapter.ACTION_DISCOVERY_STARTED -> {
                        _uiState.update {
                            it.copy(isScanning = true, statusMessage = "Scanning for nearby devices…")
                        }
                    }

                    BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                        _uiState.update {
                            it.copy(
                                isScanning = false,
                                statusMessage = if (it.connectedDevice != null) {
                                    "Connected to ${it.connectedDevice.name}"
                                } else {
                                    "Scan complete"
                                },
                            )
                        }
                    }
                }
            } catch (e: Throwable) {
                Log.w(TAG, "Error in bluetoothReceiver", e)
            }
        }
    }

    fun start() {
        try {
            if (isStarted) {
                refreshState()
                return
            }
            isStarted = true
            registerReceiverIfNeeded()
            startSenderThread()
            refreshState()
        } catch (e: Throwable) {
            Log.w(TAG, "Error in start()", e)
        }
    }

    fun refreshState() {
        try {
            val adapter = bluetoothAdapter
            if (adapter == null) {
                _uiState.update {
                    it.copy(
                        isSupported = false,
                        registrationStatus = "FAIL",
                        connectionState = HidConnectionState.UNSUPPORTED,
                        statusMessage = "Bluetooth is not supported on this device",
                        lastStateEvent = "UNSUPPORTED",
                    )
                }
                return
            }

            val hasPerms = BluetoothPermissions.hasAllCorePermissions(appContext)
            if (!hasPerms) {
                _uiState.update {
                    it.copy(
                        hasPermissions = false,
                        registrationStatus = "WAIT",
                        connectionState = HidConnectionState.PERMISSIONS_REQUIRED,
                        statusMessage = "Bluetooth permissions required",
                        lastStateEvent = "NO_PERM",
                    )
                }
                return
            }

            val enabled = try {
                adapter.isEnabled
            } catch (_: Throwable) {
                false
            }

            if (!enabled) {
                _uiState.update {
                    it.copy(
                        hasPermissions = true,
                        isBluetoothEnabled = false,
                        isProfileReady = false,
                        registrationStatus = "OFF",
                        connectionState = HidConnectionState.BLUETOOTH_OFF,
                        statusMessage = "Turn on Bluetooth to connect",
                        lastStateEvent = "BT_OFF",
                    )
                }
                return
            }

            val discoverable = try {
                adapter.scanMode == BluetoothAdapter.SCAN_MODE_CONNECTABLE_DISCOVERABLE
            } catch (_: Throwable) {
                false
            }

            _uiState.update {
                it.copy(
                    hasPermissions = true,
                    isBluetoothEnabled = true,
                    isDiscoverable = discoverable,
                )
            }

            refreshBondedDevices()

            if (hidDevice == null) {
                acquireHidProxy()
            } else if (!isAppRegistered && !pendingReregister) {
                registerHidApp()
            }
        } catch (e: Throwable) {
            Log.w(TAG, "Error in refreshState()", e)
            _uiState.update {
                it.copy(
                    connectionState = HidConnectionState.ERROR,
                    statusMessage = "Bluetooth error: ${e.message ?: "unavailable"}",
                    lastStateEvent = "REFRESH_ERR",
                )
            }
        }
    }

    /**
     * Switches between [HidProfileMode.COMPOSITE_4IN1] (Report IDs 1..4, SUBCLASS1_COMBO) and
     * [HidProfileMode.GAMEPAD_ONLY] (no Report ID, reportId=0, SUBCLASS2_GAMEPAD).
     * Cleanly unregisters and re-registers the active HID app when already registered.
     */
    @SuppressLint("MissingPermission")
    fun setHidProfileMode(mode: HidProfileMode) {
        if (activeProfileMode == mode) return
        activeProfileMode = mode
        clearLocalInputState()

        val proxy = hidDevice
        val canControlBt = BluetoothPermissions.hasConnectPermission(appContext) &&
            _uiState.value.isBluetoothEnabled

        val defaultHex = "[%02X] %s".format(
            mode.gamepadReportId,
            HidReportDescriptor.formatHex(ByteArray(HidReportDescriptor.GAMEPAD_REPORT_SIZE)),
        )

        if (proxy != null && isAppRegistered && canControlBt) {
            isHostConnected = false
            hostDevice = null
            pendingReregister = true
            _uiState.update {
                it.copy(
                    hidProfileMode = mode,
                    isProfileReady = false,
                    registrationStatus = "WAIT",
                    connectedDevice = null,
                    reportRateHz = 0,
                    lastReportHex = defaultHex,
                    connectionState = HidConnectionState.INITIALIZING,
                    statusMessage = "Switching HID mode to ${mode.shortLabel}…",
                    lastStateEvent = "UNREG_SWITCH",
                )
            }
            val startedUnregister = try {
                proxy.unregisterApp()
            } catch (e: Throwable) {
                Log.w(TAG, "Error in unregisterApp() while switching HID mode", e)
                false
            }
            if (!startedUnregister) {
                pendingReregister = false
                isAppRegistered = false
                registerHidApp()
            }
            return
        }

        _uiState.update {
            it.copy(
                hidProfileMode = mode,
                lastReportHex = defaultHex,
                lastStateEvent = if (proxy == null) "MODE_${mode.shortLabel}" else it.lastStateEvent,
            )
        }
        if (proxy != null && !isAppRegistered && !pendingReregister && canControlBt) {
            registerHidApp()
        }
    }

    fun updateSettings(
        mappingProfile: ButtonMappingProfile,
        analogTriggersEnabled: Boolean,
        deadzone: Float,
        sensitivityCurve: Float = 1.0f,
        transportEnabled: Boolean,
    ) {
        val changed = this.mappingProfile != mappingProfile ||
            this.analogTriggersEnabled != analogTriggersEnabled ||
            this.deadzone != deadzone ||
            this.sensitivityCurve != sensitivityCurve
        this.mappingProfile = mappingProfile
        this.analogTriggersEnabled = analogTriggersEnabled
        this.deadzone = deadzone
        this.sensitivityCurve = sensitivityCurve
        this.transportEnabled = transportEnabled
        if (changed) {
            requestImmediateGamepadSend()
        }
    }

    // =========================================================================
    // Report ID 1: Gamepad
    // =========================================================================
    fun updateState(state: GamepadState) {
        senderLock.withLock {
            pendingGamepadState = state
            pendingGamepadVersion++
            senderCondition.signalAll()
        }
    }

    // =========================================================================
    // Report ID 2: Mouse / Trackpad
    // =========================================================================
    fun setMouseButtons(newMask: Int) {
        val clamped = newMask and 0x07
        senderLock.withLock {
            if (clamped == mouseButtons) return
            mouseButtons = clamped
            discreteQueue.addLast(
                QueuedReport(
                    reportId = HidReportDescriptor.REPORT_ID_MOUSE,
                    payload = HidReportDescriptor.encodeMouseReport(clamped, 0, 0, 0),
                    minDelayAfterMs = 2L,
                ),
            )
            senderCondition.signalAll()
        }
    }

    fun moveMouse(dx: Int, dy: Int, wheel: Int = 0) {
        if (dx == 0 && dy == 0 && wheel == 0) return
        senderLock.withLock {
            pendingMouseDx = (pendingMouseDx + dx).coerceIn(-1000, 1000)
            pendingMouseDy = (pendingMouseDy + dy).coerceIn(-1000, 1000)
            pendingMouseWheel = (pendingMouseWheel + wheel).coerceIn(-200, 200)
            senderCondition.signalAll()
        }
    }

    fun sendMouseClick(buttonMask: Int) {
        val mask = buttonMask and 0x07
        if (mask == 0) return
        senderLock.withLock {
            discreteQueue.addLast(
                QueuedReport(
                    reportId = HidReportDescriptor.REPORT_ID_MOUSE,
                    payload = HidReportDescriptor.encodeMouseReport(mouseButtons or mask, 0, 0, 0),
                    minDelayAfterMs = KEY_HOLD_MS,
                ),
            )
            discreteQueue.addLast(
                QueuedReport(
                    reportId = HidReportDescriptor.REPORT_ID_MOUSE,
                    payload = HidReportDescriptor.encodeMouseReport(mouseButtons, 0, 0, 0),
                    minDelayAfterMs = KEY_GAP_MS,
                ),
            )
            senderCondition.signalAll()
        }
    }

    // =========================================================================
    // Report ID 3: Standard Boot-Compatible Keyboard
    // =========================================================================
    fun sendKeyReport(modifiers: Int = HidModifiers.NONE, keycodes: ByteArray = ByteArray(0)) {
        val payload = HidReportDescriptor.encodeKeyboardReport(modifiers, keycodes)
        senderLock.withLock {
            currentKeyboardReport = payload.copyOf()
            discreteQueue.addLast(
                QueuedReport(
                    reportId = HidReportDescriptor.REPORT_ID_KEYBOARD,
                    payload = payload,
                    minDelayAfterMs = KEY_GAP_MS,
                ),
            )
            senderCondition.signalAll()
        }
    }

    fun sendKeyTap(modifiers: Int = HidModifiers.NONE, keycode: Byte) {
        val down = HidReportDescriptor.encodeKeyboardReport(modifiers, byteArrayOf(keycode))
        val up = HidReportDescriptor.encodeKeyboardReport(HidModifiers.NONE, ByteArray(0))
        senderLock.withLock {
            currentKeyboardReport = up.copyOf()
            discreteQueue.addLast(
                QueuedReport(
                    reportId = HidReportDescriptor.REPORT_ID_KEYBOARD,
                    payload = down,
                    minDelayAfterMs = KEY_HOLD_MS,
                ),
            )
            discreteQueue.addLast(
                QueuedReport(
                    reportId = HidReportDescriptor.REPORT_ID_KEYBOARD,
                    payload = up,
                    minDelayAfterMs = KEY_GAP_MS,
                ),
            )
            senderCondition.signalAll()
        }
    }

    fun sendModifierTap(modifiers: Int) {
        if (modifiers == 0) return
        val down = HidReportDescriptor.encodeKeyboardReport(modifiers, ByteArray(0))
        val up = HidReportDescriptor.encodeKeyboardReport(HidModifiers.NONE, ByteArray(0))
        senderLock.withLock {
            currentKeyboardReport = up.copyOf()
            discreteQueue.addLast(
                QueuedReport(
                    reportId = HidReportDescriptor.REPORT_ID_KEYBOARD,
                    payload = down,
                    minDelayAfterMs = KEY_HOLD_MS,
                ),
            )
            discreteQueue.addLast(
                QueuedReport(
                    reportId = HidReportDescriptor.REPORT_ID_KEYBOARD,
                    payload = up,
                    minDelayAfterMs = KEY_GAP_MS,
                ),
            )
            senderCondition.signalAll()
        }
    }

    fun sendText(text: String, interKeyDelayMs: Long = STREAM_KEY_GAP_MS): Int {
        val sequence = UsQwertyMap.toHidSequence(text)
        if (sequence.isEmpty()) return 0
        val gapMs = interKeyDelayMs.coerceIn(4L, 60L)
        val holdMs = minOf(STREAM_KEY_HOLD_MS, gapMs)
        val up = HidReportDescriptor.encodeKeyboardReport(HidModifiers.NONE, ByteArray(0))
        senderLock.withLock {
            for (chord in sequence) {
                val down = HidReportDescriptor.encodeKeyboardReport(
                    modifiers = chord.modifiers,
                    keycodes = byteArrayOf(chord.keycode),
                )
                discreteQueue.addLast(
                    QueuedReport(
                        reportId = HidReportDescriptor.REPORT_ID_KEYBOARD,
                        payload = down,
                        minDelayAfterMs = holdMs,
                    ),
                )
                discreteQueue.addLast(
                    QueuedReport(
                        reportId = HidReportDescriptor.REPORT_ID_KEYBOARD,
                        payload = up.copyOf(),
                        minDelayAfterMs = gapMs,
                    ),
                )
            }
            currentKeyboardReport = up.copyOf()
            senderCondition.signalAll()
        }
        return sequence.size
    }

    // =========================================================================
    // Report ID 4: Consumer Control (TV Remote & Media)
    // =========================================================================
    fun sendConsumerPress(usage: Int) {
        val payload = HidReportDescriptor.encodeConsumerReport(usage)
        senderLock.withLock {
            currentConsumerUsage = usage
            discreteQueue.addLast(
                QueuedReport(
                    reportId = HidReportDescriptor.REPORT_ID_CONSUMER,
                    payload = payload,
                    minDelayAfterMs = KEY_GAP_MS,
                ),
            )
            senderCondition.signalAll()
        }
    }

    fun sendConsumerRelease() {
        val payload = HidReportDescriptor.encodeConsumerReport(ConsumerUsage.NONE)
        senderLock.withLock {
            currentConsumerUsage = ConsumerUsage.NONE
            discreteQueue.addLast(
                QueuedReport(
                    reportId = HidReportDescriptor.REPORT_ID_CONSUMER,
                    payload = payload,
                    minDelayAfterMs = KEY_GAP_MS,
                ),
            )
            senderCondition.signalAll()
        }
    }

    fun sendConsumerTap(usage: Int) {
        val down = HidReportDescriptor.encodeConsumerReport(usage)
        val up = HidReportDescriptor.encodeConsumerReport(ConsumerUsage.NONE)
        senderLock.withLock {
            currentConsumerUsage = ConsumerUsage.NONE
            discreteQueue.addLast(
                QueuedReport(
                    reportId = HidReportDescriptor.REPORT_ID_CONSUMER,
                    payload = down,
                    minDelayAfterMs = KEY_HOLD_MS,
                ),
            )
            discreteQueue.addLast(
                QueuedReport(
                    reportId = HidReportDescriptor.REPORT_ID_CONSUMER,
                    payload = up,
                    minDelayAfterMs = KEY_GAP_MS,
                ),
            )
            senderCondition.signalAll()
        }
    }

    /**
     * Resets active inputs to neutral so no key, button, mouse drag, or Consumer Control action
     * stays stuck across mode switches or app pauses. Avoids sending reports when disconnected,
     * and avoids non-Gamepad reports in [HidProfileMode.GAMEPAD_ONLY] mode.
     */
    fun resetAllReports(forceNeutralIfConnected: Boolean = false) {
        senderLock.withLock {
            discreteQueue.clear()
            val hadGamepadActivity = pendingGamepadState != GamepadState.NEUTRAL ||
                lastSentGamepadState != GamepadState.NEUTRAL
            val hadMouseButtons = mouseButtons != MouseButtons.NONE
            val hadKeys = currentKeyboardReport.any { it != 0.toByte() }
            val hadConsumer = currentConsumerUsage != ConsumerUsage.NONE

            pendingGamepadState = GamepadState.NEUTRAL
            pendingGamepadVersion++

            mouseButtons = MouseButtons.NONE
            pendingMouseDx = 0
            pendingMouseDy = 0
            pendingMouseWheel = 0

            val emptyKeyboard = ByteArray(HidReportDescriptor.KEYBOARD_REPORT_SIZE)
            currentKeyboardReport = emptyKeyboard
            currentConsumerUsage = ConsumerUsage.NONE

            if (!isHostConnected) {
                sentGamepadVersion = pendingGamepadVersion
                lastSentGamepadState = GamepadState.NEUTRAL
                forceGamepadSend = false
                return
            }

            if (hadGamepadActivity || forceNeutralIfConnected) {
                forceGamepadSend = true
            }

            if (activeProfileMode == HidProfileMode.COMPOSITE_4IN1) {
                if (hadMouseButtons) {
                    discreteQueue.addLast(
                        QueuedReport(
                            reportId = HidReportDescriptor.REPORT_ID_MOUSE,
                            payload = HidReportDescriptor.encodeMouseReport(0, 0, 0, 0),
                        ),
                    )
                }
                if (hadKeys) {
                    discreteQueue.addLast(
                        QueuedReport(
                            reportId = HidReportDescriptor.REPORT_ID_KEYBOARD,
                            payload = emptyKeyboard.copyOf(),
                        ),
                    )
                }
                if (hadConsumer) {
                    discreteQueue.addLast(
                        QueuedReport(
                            reportId = HidReportDescriptor.REPORT_ID_CONSUMER,
                            payload = HidReportDescriptor.encodeConsumerReport(ConsumerUsage.NONE),
                        ),
                    )
                }
            }
            nextDiscreteAllowedNs = 0L
            senderCondition.signalAll()
        }
    }

    private fun clearLocalInputState() {
        senderLock.withLock {
            discreteQueue.clear()
            pendingGamepadState = GamepadState.NEUTRAL
            pendingGamepadVersion++
            sentGamepadVersion = pendingGamepadVersion
            lastSentGamepadState = GamepadState.NEUTRAL
            forceGamepadSend = false
            mouseButtons = MouseButtons.NONE
            pendingMouseDx = 0
            pendingMouseDy = 0
            pendingMouseWheel = 0
            currentKeyboardReport = ByteArray(HidReportDescriptor.KEYBOARD_REPORT_SIZE)
            currentConsumerUsage = ConsumerUsage.NONE
        }
    }

    @SuppressLint("MissingPermission")
    fun connectToHost(address: String) {
        try {
            val adapter = bluetoothAdapter ?: return
            val proxy = hidDevice
            if (!BluetoothPermissions.hasConnectPermission(appContext)) {
                _uiState.update {
                    it.copy(
                        statusMessage = "Grant Bluetooth permissions first",
                        lastStateEvent = "NO_PERM",
                    )
                }
                return
            }
            if (proxy == null || !isAppRegistered) {
                _uiState.update {
                    it.copy(
                        statusMessage = "HID profile is not registered yet",
                        lastStateEvent = "NOT_REG",
                    )
                }
                if (proxy == null) {
                    acquireHidProxy()
                } else if (!pendingReregister) {
                    registerHidApp()
                }
                return
            }

            stopDiscovery()
            val device = adapter.getRemoteDevice(address)
            if (device.bondState != BluetoothDevice.BOND_BONDED) {
                val started = device.createBond()
                _uiState.update {
                    it.copy(
                        statusMessage = if (started) {
                            "Pairing with ${safeDeviceName(device)}…"
                        } else {
                            "Could not start pairing with ${safeDeviceName(device)}"
                        },
                        lastStateEvent = if (started) "PAIRING" else "PAIR_FAIL",
                    )
                }
                return
            }

            val current = hostDevice
            if (isHostConnected && current != null && current.address != device.address) {
                try {
                    proxy.disconnect(current)
                } catch (_: Throwable) {
                }
            }

            val ok = proxy.connect(device)
            _uiState.update {
                it.copy(
                    connectionState = if (ok) HidConnectionState.CONNECTING else HidConnectionState.ERROR,
                    statusMessage = if (ok) {
                        "Connecting to ${safeDeviceName(device)}…"
                    } else {
                        "Connection request rejected by ${safeDeviceName(device)}"
                    },
                    lastConnectResult = ok,
                    lastStateEvent = if (ok) "CONNECT_TRUE" else "CONNECT_FALSE",
                )
            }
        } catch (e: Throwable) {
            Log.w(TAG, "Error in connectToHost($address)", e)
            _uiState.update {
                it.copy(
                    connectionState = resolveIdleState(),
                    statusMessage = "Connect error: ${e.message ?: "Bluetooth unavailable"}",
                    lastConnectResult = false,
                    lastStateEvent = "CONNECT_ERR",
                )
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun disconnectHost() {
        try {
            val proxy = hidDevice ?: return
            val device = hostDevice ?: return
            if (!BluetoothPermissions.hasConnectPermission(appContext)) return
            proxy.disconnect(device)
        } catch (e: Throwable) {
            Log.w(TAG, "Error in disconnectHost", e)
        }
    }

    /**
     * Explicitly disconnects any active HID host and unregisters the HID SDP app (used by the
     * notification Disconnect action) so hosts such as Google TV do not immediately auto-reconnect.
     * Leaves the proxy and callback executor intact for clean re-registration on next app open.
     */
    @SuppressLint("MissingPermission")
    fun disconnectAndUnregister() {
        val proxy = hidDevice
        if (proxy != null && BluetoothPermissions.hasConnectPermission(appContext)) {
            try {
                hostDevice?.let { proxy.disconnect(it) }
            } catch (e: Throwable) {
                Log.w(TAG, "Error disconnecting host in disconnectAndUnregister", e)
            }
            try {
                if (isAppRegistered) {
                    proxy.unregisterApp()
                }
            } catch (e: Throwable) {
                Log.w(TAG, "Error unregistering app in disconnectAndUnregister", e)
            }
        }
        hostDevice = null
        isHostConnected = false
        isAppRegistered = false
        pendingReregister = false
        clearLocalInputState()
        _uiState.update {
            it.copy(
                isProfileReady = false,
                registrationStatus = "WAIT",
                connectedDevice = null,
                reportRateHz = 0,
                connectionState = resolveIdleState(),
                statusMessage = "Disconnected",
                lastStateEvent = "USER_DISCONNECT",
            )
        }
        refreshBondedDevices()
    }

    @SuppressLint("MissingPermission")
    fun toggleDiscovery() {
        try {
            val adapter = bluetoothAdapter ?: return
            if (!BluetoothPermissions.hasScanPermission(appContext) ||
                !BluetoothPermissions.hasConnectPermission(appContext)
            ) {
                _uiState.update { it.copy(statusMessage = "Grant Bluetooth scan permission first") }
                return
            }
            if (adapter.isDiscovering) {
                adapter.cancelDiscovery()
            } else {
                _uiState.update { it.copy(discoveredDevices = emptyList()) }
                val started = adapter.startDiscovery()
                if (!started) {
                    _uiState.update { it.copy(statusMessage = "Could not start Bluetooth scan") }
                }
            }
        } catch (e: Throwable) {
            Log.w(TAG, "Error in toggleDiscovery", e)
            _uiState.update { it.copy(isScanning = false, statusMessage = "Scan unavailable") }
        }
    }

    @SuppressLint("MissingPermission")
    fun stopDiscovery() {
        try {
            val adapter = bluetoothAdapter ?: return
            if (!BluetoothPermissions.hasScanPermission(appContext)) return
            if (adapter.isDiscovering) {
                adapter.cancelDiscovery()
            }
        } catch (_: Throwable) {
        }
    }

    @SuppressLint("MissingPermission")
    fun refreshBondedDevices() {
        val adapter = bluetoothAdapter ?: return
        if (!BluetoothPermissions.hasConnectPermission(appContext)) return
        try {
            val connectedAddr = if (isHostConnected) hostDevice?.address else null
            val bonded = adapter.bondedDevices
                .orEmpty()
                .mapNotNull { dev ->
                    try {
                        toDeviceInfo(dev, isConnected = connectedAddr != null && dev.address == connectedAddr)
                    } catch (_: Throwable) {
                        null
                    }
                }
                .sortedWith(
                    compareByDescending<BluetoothDeviceInfo> { it.isConnected }
                        .thenBy { it.name.lowercase() },
                )
            _uiState.update { it.copy(bondedDevices = bonded) }
        } catch (e: Throwable) {
            Log.w(TAG, "Error reading bondedDevices", e)
        }
    }

    /**
     * Tears down the active Bluetooth HID session cleanly while keeping `callbackExecutor` alive
     * so this Application-scoped engine can safely restart if the user reopens the app in the same
     * OS process.
     */
    fun release() {
        isStarted = false
        stopDiscovery()
        stopSenderThread()
        unregisterReceiverIfNeeded()
        val adapter = bluetoothAdapter
        val proxy = hidDevice
        if (proxy != null) {
            try {
                if (BluetoothPermissions.hasConnectPermission(appContext)) {
                    hostDevice?.let { proxy.disconnect(it) }
                    if (isAppRegistered) {
                        proxy.unregisterApp()
                    }
                }
            } catch (_: Throwable) {
            }
            try {
                adapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, proxy)
            } catch (_: Throwable) {
            }
        }
        hidDevice = null
        hostDevice = null
        isHostConnected = false
        isAppRegistered = false
        pendingReregister = false
        clearLocalInputState()
        _uiState.update {
            it.copy(
                isProfileReady = false,
                registrationStatus = "WAIT",
                connectedDevice = null,
                reportRateHz = 0,
                connectionState = resolveIdleState(),
                statusMessage = "Disconnected",
                lastStateEvent = "RELEASED",
            )
        }
    }

    private fun acquireHidProxy() {
        val adapter = bluetoothAdapter ?: return
        if (!BluetoothPermissions.hasConnectPermission(appContext)) return
        try {
            val requested = adapter.getProfileProxy(
                appContext,
                profileListener,
                BluetoothProfile.HID_DEVICE,
            )
            if (!requested) {
                _uiState.update {
                    it.copy(
                        registrationStatus = "FAIL",
                        connectionState = HidConnectionState.ERROR,
                        statusMessage = "Device does not support Bluetooth HID Device profile",
                        lastStateEvent = "PROXY_FAIL",
                    )
                }
            }
        } catch (e: Throwable) {
            Log.w(TAG, "Error in getProfileProxy", e)
            _uiState.update {
                it.copy(
                    registrationStatus = "FAIL",
                    connectionState = HidConnectionState.ERROR,
                    statusMessage = "HID profile unavailable: ${e.message ?: "error"}",
                    lastStateEvent = "PROXY_ERR",
                )
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun registerHidApp() {
        val proxy = hidDevice ?: return
        if (!BluetoothPermissions.hasConnectPermission(appContext)) return
        val mode = activeProfileMode
        try {
            val success = proxy.registerApp(
                sdpSettingsFor(mode),
                null,
                null,
                callbackExecutor,
                hidCallback,
            )
            if (!success) {
                _uiState.update {
                    it.copy(
                        isProfileReady = false,
                        registrationStatus = "FAIL",
                        connectionState = HidConnectionState.ERROR,
                        statusMessage = "Failed to register ${mode.shortLabel} HID profile",
                        lastStateEvent = "REG_CALL_FAIL",
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        registrationStatus = "WAIT",
                        lastStateEvent = "REG_REQUESTED",
                    )
                }
            }
        } catch (e: Throwable) {
            Log.w(TAG, "Error in registerApp", e)
            _uiState.update {
                it.copy(
                    isProfileReady = false,
                    registrationStatus = "FAIL",
                    connectionState = HidConnectionState.ERROR,
                    statusMessage = "HID registration error: ${e.message ?: "error"}",
                    lastStateEvent = "REG_ERR",
                )
            }
        }
    }

    private fun requestImmediateGamepadSend() {
        senderLock.withLock {
            forceGamepadSend = true
            senderCondition.signalAll()
        }
    }

    private fun startSenderThread() {
        if (senderRunning) return
        senderRunning = true
        senderThread = Thread({
            try {
                senderLoop()
            } catch (e: Throwable) {
                Log.w(TAG, "Sender thread exited safely", e)
            }
        }, "HidReportSender").apply {
            isDaemon = true
            priority = Thread.NORM_PRIORITY + 2
            start()
        }
    }

    private fun stopSenderThread() {
        senderRunning = false
        senderLock.withLock {
            senderCondition.signalAll()
        }
        try {
            senderThread?.join(250)
        } catch (_: Throwable) {
        }
        senderThread = null
    }

    private fun senderLoop() {
        val gamepadBuffer = ByteArray(HidReportDescriptor.GAMEPAD_REPORT_SIZE)
        val mouseBuffer = ByteArray(HidReportDescriptor.MOUSE_REPORT_SIZE)
        val nowInit = SystemClock.elapsedRealtimeNanos()
        windowStartNs = nowInit
        lastTelemetryUpdateNs = nowInit

        while (senderRunning) {
            var reportId = 0
            var payloadToSend: ByteArray? = null
            var modeAtSend = activeProfileMode
            var forceTelemetry = false
            var waitNs = Long.MAX_VALUE

            senderLock.withLock {
                while (senderRunning) {
                    val nowNs = SystemClock.elapsedRealtimeNanos()
                    val currentMode = activeProfileMode

                    // Never send or accumulate queued reports while disconnected.
                    if (!isHostConnected) {
                        discreteQueue.clear()
                        pendingMouseDx = 0
                        pendingMouseDy = 0
                        pendingMouseWheel = 0
                        sentGamepadVersion = pendingGamepadVersion
                        forceGamepadSend = false
                        senderCondition.await()
                        waitNs = Long.MAX_VALUE
                        continue
                    }

                    // 1. Highest priority: ordered discrete reports (Keyboard, Consumer, Mouse buttons, Reset)
                    if (discreteQueue.isNotEmpty()) {
                        val nextItem = discreteQueue.peekFirst()
                        if (nextItem != null &&
                            currentMode == HidProfileMode.GAMEPAD_ONLY &&
                            nextItem.reportId != HidReportDescriptor.REPORT_ID_NONE
                        ) {
                            discreteQueue.removeFirst()
                            continue
                        }
                        val remaining = nextDiscreteAllowedNs - nowNs
                        if (remaining <= 0L) {
                            val item = discreteQueue.removeFirst()
                            reportId = item.reportId
                            payloadToSend = item.payload
                            modeAtSend = currentMode
                            nextDiscreteAllowedNs = nowNs + (item.minDelayAfterMs * 1_000_000L)
                            forceTelemetry = true
                            break
                        } else {
                            waitNs = minOf(waitNs, remaining)
                        }
                    }

                    // 2. Pending Gamepad report (Report ID 1 in Composite, Report ID 0 in Gamepad-Only)
                    if (pendingGamepadVersion != sentGamepadVersion || forceGamepadSend) {
                        val candidate = pendingGamepadState
                        val isEdge = forceGamepadSend || candidate.hasImmediateEdgeFrom(lastSentGamepadState)
                        val remaining = if (isEdge) 0L else MIN_ANALOG_INTERVAL_NS - (nowNs - lastGamepadSendNs)
                        if (remaining <= 0L) {
                            HidReportDescriptor.encodeInputReport(
                                state = candidate,
                                mappingProfile = mappingProfile,
                                analogTriggersEnabled = analogTriggersEnabled,
                                deadzone = deadzone,
                                sensitivityCurve = sensitivityCurve,
                                out = gamepadBuffer,
                            )
                            sentGamepadVersion = pendingGamepadVersion
                            lastSentGamepadState = candidate
                            lastGamepadSendNs = nowNs
                            forceTelemetry = forceGamepadSend
                            forceGamepadSend = false
                            reportId = currentMode.gamepadReportId
                            payloadToSend = gamepadBuffer
                            modeAtSend = currentMode
                            break
                        } else {
                            waitNs = minOf(waitNs, remaining)
                        }
                    }

                    // 3. Accumulated Mouse movement / scroll deltas (Report ID 2, Composite mode only)
                    if (pendingMouseDx != 0 || pendingMouseDy != 0 || pendingMouseWheel != 0) {
                        if (currentMode == HidProfileMode.GAMEPAD_ONLY) {
                            pendingMouseDx = 0
                            pendingMouseDy = 0
                            pendingMouseWheel = 0
                        } else {
                            val remaining = MIN_ANALOG_INTERVAL_NS - (nowNs - lastMouseMoveSendNs)
                            if (remaining <= 0L) {
                                val dx = pendingMouseDx.coerceIn(-127, 127)
                                val dy = pendingMouseDy.coerceIn(-127, 127)
                                val wheel = pendingMouseWheel.coerceIn(-127, 127)
                                pendingMouseDx -= dx
                                pendingMouseDy -= dy
                                pendingMouseWheel -= wheel
                                lastMouseMoveSendNs = nowNs
                                HidReportDescriptor.encodeMouseReport(
                                    buttonsMask = mouseButtons,
                                    dx = dx,
                                    dy = dy,
                                    wheel = wheel,
                                    out = mouseBuffer,
                                )
                                reportId = HidReportDescriptor.REPORT_ID_MOUSE
                                payloadToSend = mouseBuffer
                                modeAtSend = currentMode
                                break
                            } else {
                                waitNs = minOf(waitNs, remaining)
                            }
                        }
                    }

                    if (waitNs == Long.MAX_VALUE) {
                        senderCondition.await()
                    } else {
                        senderCondition.awaitNanos(waitNs)
                    }
                    waitNs = Long.MAX_VALUE
                }
            }

            if (!senderRunning) return
            val payload = payloadToSend ?: continue

            val proxy = hidDevice
            val host = hostDevice
            val expectedSize = HidReportDescriptor.expectedPayloadSize(modeAtSend, reportId)
            val isGamepad = reportId == modeAtSend.gamepadReportId
            val allowedByTransport = if (isGamepad) transportEnabled else true
            val connectedNow = isHostConnected && host != null && isDeviceProfileConnected(host)
            val shouldSend = expectedSize != null &&
                payload.size == expectedSize &&
                allowedByTransport &&
                isAppRegistered &&
                proxy != null &&
                host != null &&
                connectedNow
            var delivered = false

            if (shouldSend && BluetoothPermissions.hasConnectPermission(appContext)) {
                try {
                    // Android prepends reportId when reportId > 0; payload NEVER contains reportId.
                    delivered = proxy.sendReport(host, reportId, payload)
                    if (!delivered) {
                        Log.w(TAG, "sendReport returned false: mode=${modeAtSend.shortLabel}, id=$reportId, len=${payload.size}")
                    }
                } catch (e: Throwable) {
                    Log.w(TAG, "Error in sendReport(id=$reportId)", e)
                }
            }

            if (delivered) {
                totalReportsSent++
                windowReportsSent++
                val nowNs = SystemClock.elapsedRealtimeNanos()
                val elapsedSinceUpdate = nowNs - lastTelemetryUpdateNs
                if (forceTelemetry && elapsedSinceUpdate >= MIN_DISCRETE_UI_UPDATE_NS ||
                    (nowNs - windowStartNs) >= RATE_WINDOW_NS
                ) {
                    val windowElapsed = (nowNs - windowStartNs).coerceAtLeast(1L)
                    val hz = ((windowReportsSent * 1_000_000_000L) / windowElapsed).toInt()
                    if ((nowNs - windowStartNs) >= RATE_WINDOW_NS) {
                        windowReportsSent = 0
                        windowStartNs = nowNs
                    }
                    lastTelemetryUpdateNs = nowNs
                    val hex = "[%02X] %s".format(reportId, HidReportDescriptor.formatHex(payload))
                    _uiState.update {
                        it.copy(
                            reportsSent = totalReportsSent,
                            reportRateHz = hz,
                            lastReportHex = hex,
                        )
                    }
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun isDeviceProfileConnected(device: BluetoothDevice?): Boolean {
        if (device == null) return false
        val proxy = hidDevice ?: return false
        if (!BluetoothPermissions.hasConnectPermission(appContext)) return false
        return try {
            proxy.getConnectionState(device) == BluetoothProfile.STATE_CONNECTED
        } catch (_: Throwable) {
            false
        }
    }

    private fun resolveIdleState(): HidConnectionState = when {
        bluetoothAdapter == null -> HidConnectionState.UNSUPPORTED
        !BluetoothPermissions.hasAllCorePermissions(appContext) -> HidConnectionState.PERMISSIONS_REQUIRED
        !_uiState.value.isBluetoothEnabled -> HidConnectionState.BLUETOOTH_OFF
        isAppRegistered -> HidConnectionState.WAITING_FOR_HOST
        else -> HidConnectionState.INITIALIZING
    }

    private fun registerReceiverIfNeeded() {
        if (isReceiverRegistered) return
        try {
            val filter = IntentFilter().apply {
                addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
                addAction(BluetoothAdapter.ACTION_SCAN_MODE_CHANGED)
                addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
                addAction(BluetoothDevice.ACTION_FOUND)
                addAction(BluetoothAdapter.ACTION_DISCOVERY_STARTED)
                addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
            }
            ContextCompat.registerReceiver(
                appContext,
                bluetoothReceiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED,
            )
            isReceiverRegistered = true
        } catch (e: Throwable) {
            Log.w(TAG, "Error registering Bluetooth receiver", e)
            isReceiverRegistered = false
        }
    }

    private fun unregisterReceiverIfNeeded() {
        if (!isReceiverRegistered) return
        try {
            appContext.unregisterReceiver(bluetoothReceiver)
        } catch (_: Throwable) {
        }
        isReceiverRegistered = false
    }

    @SuppressLint("MissingPermission")
    private fun toDeviceInfo(device: BluetoothDevice, isConnected: Boolean): BluetoothDeviceInfo {
        val addr = try {
            device.address ?: "00:00:00:00:00:00"
        } catch (_: Throwable) {
            "00:00:00:00:00:00"
        }
        val bonded = if (BluetoothPermissions.hasConnectPermission(appContext)) {
            try {
                device.bondState == BluetoothDevice.BOND_BONDED
            } catch (_: Throwable) {
                false
            }
        } else {
            false
        }
        return BluetoothDeviceInfo(
            address = addr,
            name = safeDeviceName(device),
            isBonded = bonded,
            isConnected = isConnected,
        )
    }

    @SuppressLint("MissingPermission")
    private fun safeDeviceName(device: BluetoothDevice?): String {
        if (device == null) return "Unknown Device"
        val fallbackAddr = try {
            device.address ?: "Unknown"
        } catch (_: Throwable) {
            "Unknown"
        }
        if (!BluetoothPermissions.hasConnectPermission(appContext)) {
            return fallbackAddr
        }
        return try {
            val raw = device.name
            if (!raw.isNullOrBlank()) raw else {
                val hint = when (device.bluetoothClass?.majorDeviceClass) {
                    BluetoothClass.Device.Major.COMPUTER -> "PC"
                    BluetoothClass.Device.Major.AUDIO_VIDEO -> "TV / Media"
                    BluetoothClass.Device.Major.PHONE -> "Phone"
                    else -> "Device"
                }
                "$hint (${fallbackAddr.takeLast(5)})"
            }
        } catch (_: Throwable) {
            fallbackAddr
        }
    }

    private fun extractBluetoothDevice(intent: Intent): BluetoothDevice? = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        }
    } catch (_: Throwable) {
        null
    }

    companion object {
        private const val TAG = "BluetoothHidEngine"

        // 8 ms spacing between continuous analog/mouse reports (~125 Hz ceiling).
        private const val MIN_ANALOG_INTERVAL_NS = 8_000_000L
        private const val RATE_WINDOW_NS = 250_000_000L
        private const val MIN_DISCRETE_UI_UPDATE_NS = 30_000_000L

        // Discrete report pacing keeps rapid keyboard/consumer taps reliable across TV & PC hosts.
        private const val KEY_HOLD_MS = 16L
        private const val KEY_GAP_MS = 10L
        private const val STREAM_KEY_HOLD_MS = 8L
        private const val STREAM_KEY_GAP_MS = 8L
    }
}
