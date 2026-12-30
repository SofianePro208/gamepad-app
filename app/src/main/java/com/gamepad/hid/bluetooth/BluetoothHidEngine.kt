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
import com.gamepad.hid.hid.GamepadState
import com.gamepad.hid.hid.HidReportDescriptor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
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
    val lastReportHex: String = "00 00 08 00 00 00 00 00 00",
)

/**
 * Manages the Android [BluetoothHidDevice] profile, SDP gamepad registration, device pairing/bonding,
 * and a dedicated low-latency report sender thread.
 *
 * Edge changes (button press/release, D-pad change, stick snap to center) wake the sender thread
 * immediately with zero throttling. Continuous analog motion is paced at 125 Hz (8 ms interval)
 * so the Bluetooth L2CAP queue stays unsaturated while exceeding 60 Hz+ polling comfortably.
 */
class BluetoothHidEngine(context: Context) {
    private val appContext = context.applicationContext
    private val bluetoothManager =
        appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val bluetoothAdapter: BluetoothAdapter? = bluetoothManager?.adapter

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
        ),
    )
    val uiState: StateFlow<BluetoothUiState> = _uiState.asStateFlow()

    @Volatile
    private var hidDevice: BluetoothHidDevice? = null

    @Volatile
    private var hostDevice: BluetoothDevice? = null

    @Volatile
    private var isAppRegistered: Boolean = false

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
    private var transportEnabled: Boolean = true

    // Lock-free-style condition signaling for the dedicated HID sender thread.
    private val senderLock = ReentrantLock()
    private val senderCondition = senderLock.newCondition()

    @Volatile
    private var senderRunning = false
    private var senderThread: Thread? = null
    private var pendingState: GamepadState = GamepadState.NEUTRAL
    private var pendingVersion: Long = 0L
    private var sentVersion: Long = 0L
    private var lastSentState: GamepadState = GamepadState.NEUTRAL
    private var lastSentTimeNs: Long = 0L
    private var forceSendOnce: Boolean = false

    // Rolling rate telemetry (updated at most every 500ms).
    private var totalReportsSent: Long = 0L
    private var windowReportsSent: Int = 0
    private var windowStartNs: Long = 0L

    private val sdpSettings = BluetoothHidDeviceAppSdpSettings(
        "Wireless HID Gamepad",
        "Bluetooth HID Gamepad Controller",
        "Android HID Gamepad",
        BluetoothHidDevice.SUBCLASS2_GAMEPAD,
        HidReportDescriptor.DESCRIPTOR,
    )

    private val hidCallback = object : BluetoothHidDevice.Callback() {
        override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, registered: Boolean) {
            Log.i(TAG, "onAppStatusChanged: registered=$registered, plugged=${pluggedDevice?.address}")
            isAppRegistered = registered

            if (!registered) {
                hostDevice = null
                _uiState.update {
                    it.copy(
                        isProfileReady = false,
                        connectedDevice = null,
                        connectionState = resolveIdleState(),
                        statusMessage = if (it.isBluetoothEnabled) {
                            "HID profile unregistered"
                        } else {
                            "Bluetooth is turned off"
                        },
                    )
                }
                return
            }

            if (pluggedDevice != null) {
                hostDevice = pluggedDevice
                val info = toDeviceInfo(pluggedDevice, isConnected = true)
                _uiState.update {
                    it.copy(
                        isProfileReady = true,
                        connectedDevice = info,
                        connectionState = HidConnectionState.CONNECTED,
                        statusMessage = "Connected to ${info.name}",
                    )
                }
                refreshBondedDevices()
                requestImmediateSend()
            } else {
                _uiState.update {
                    it.copy(
                        isProfileReady = true,
                        connectionState = HidConnectionState.WAITING_FOR_HOST,
                        statusMessage = "Ready — pair or tap a host device",
                    )
                }
                refreshBondedDevices()
            }
        }

        override fun onConnectionStateChanged(device: BluetoothDevice?, state: Int) {
            Log.i(TAG, "onConnectionStateChanged: device=${device?.address}, state=$state")
            when (state) {
                BluetoothProfile.STATE_CONNECTED -> {
                    hostDevice = device
                    val info = device?.let { toDeviceInfo(it, isConnected = true) }
                    _uiState.update {
                        it.copy(
                            connectedDevice = info,
                            connectionState = HidConnectionState.CONNECTED,
                            statusMessage = "Connected to ${info?.name ?: "Host"}",
                        )
                    }
                    refreshBondedDevices()
                    requestImmediateSend()
                }

                BluetoothProfile.STATE_CONNECTING -> {
                    val name = safeDeviceName(device)
                    _uiState.update {
                        it.copy(
                            connectionState = HidConnectionState.CONNECTING,
                            statusMessage = "Connecting to $name…",
                        )
                    }
                }

                BluetoothProfile.STATE_DISCONNECTING -> {
                    val name = safeDeviceName(device)
                    _uiState.update {
                        it.copy(
                            statusMessage = "Disconnecting from $name…",
                        )
                    }
                }

                BluetoothProfile.STATE_DISCONNECTED -> {
                    if (hostDevice?.address == device?.address) {
                        hostDevice = null
                    }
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
                        )
                    }
                    refreshBondedDevices()
                }
            }
        }

        override fun onGetReport(device: BluetoothDevice?, type: Byte, id: Byte, bufferSize: Int) {
            val proxy = hidDevice ?: return
            if (device == null) return
            if (!BluetoothPermissions.hasConnectPermission(appContext)) return
            try {
                if (type == BluetoothHidDevice.REPORT_TYPE_INPUT &&
                    id.toInt() == HidReportDescriptor.REPORT_ID
                ) {
                    val snapshot = senderLock.withLock { pendingState }
                    val payload = HidReportDescriptor.encodeInputReport(
                        state = snapshot,
                        mappingProfile = mappingProfile,
                        analogTriggersEnabled = analogTriggersEnabled,
                        deadzone = deadzone,
                    )
                    proxy.replyReport(device, type, id, payload)
                } else {
                    proxy.reportError(device, BluetoothHidDevice.ERROR_RSP_INVALID_RPT_ID)
                }
            } catch (e: SecurityException) {
                Log.w(TAG, "SecurityException in onGetReport", e)
            }
        }

        override fun onSetReport(device: BluetoothDevice?, type: Byte, id: Byte, data: ByteArray?) {
            val proxy = hidDevice ?: return
            if (device == null || !BluetoothPermissions.hasConnectPermission(appContext)) return
            try {
                proxy.reportError(device, BluetoothHidDevice.ERROR_RSP_UNSUPPORTED_REQ)
            } catch (e: SecurityException) {
                Log.w(TAG, "SecurityException in onSetReport", e)
            }
        }

        override fun onSetProtocol(device: BluetoothDevice?, protocol: Byte) {
            Log.d(TAG, "onSetProtocol: protocol=$protocol")
        }

        override fun onVirtualCableUnplug(device: BluetoothDevice?) {
            Log.i(TAG, "onVirtualCableUnplug: device=${device?.address}")
            if (hostDevice?.address == device?.address) {
                hostDevice = null
            }
            _uiState.update {
                it.copy(
                    connectedDevice = null,
                    connectionState = resolveIdleState(),
                    statusMessage = "Host unplugged controller",
                )
            }
            refreshBondedDevices()
        }
    }

    private val profileListener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile?) {
            if (profile != BluetoothProfile.HID_DEVICE) return
            Log.i(TAG, "HID_DEVICE profile proxy connected")
            hidDevice = proxy as? BluetoothHidDevice
            registerHidApp()
        }

        override fun onServiceDisconnected(profile: Int) {
            if (profile != BluetoothProfile.HID_DEVICE) return
            Log.i(TAG, "HID_DEVICE profile proxy disconnected")
            hidDevice = null
            hostDevice = null
            isAppRegistered = false
            _uiState.update {
                it.copy(
                    isProfileReady = false,
                    connectedDevice = null,
                    connectionState = resolveIdleState(),
                    statusMessage = "HID service disconnected",
                )
            }
        }
    }

    private val bluetoothReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                BluetoothAdapter.ACTION_STATE_CHANGED -> {
                    val state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                    when (state) {
                        BluetoothAdapter.STATE_ON -> {
                            _uiState.update {
                                it.copy(
                                    isBluetoothEnabled = true,
                                    connectionState = HidConnectionState.INITIALIZING,
                                    statusMessage = "Bluetooth enabled — registering HID…",
                                )
                            }
                            acquireHidProxy()
                            refreshBondedDevices()
                        }

                        BluetoothAdapter.STATE_OFF, BluetoothAdapter.STATE_TURNING_OFF -> {
                            hostDevice = null
                            isAppRegistered = false
                            hidDevice = null
                            _uiState.update {
                                it.copy(
                                    isBluetoothEnabled = false,
                                    isProfileReady = false,
                                    isDiscoverable = false,
                                    isScanning = false,
                                    connectedDevice = null,
                                    reportRateHz = 0,
                                    connectionState = HidConnectionState.BLUETOOTH_OFF,
                                    statusMessage = "Bluetooth is turned off",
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
                        _uiState.update { state ->
                            state.copy(
                                discoveredDevices = state.discoveredDevices.filterNot {
                                    it.address == device.address
                                },
                                statusMessage = "Paired with ${safeDeviceName(device)}",
                            )
                        }
                    }
                }

                BluetoothDevice.ACTION_FOUND -> {
                    val device = extractBluetoothDevice(intent) ?: return
                    if (!BluetoothPermissions.hasConnectPermission(appContext)) return
                    val info = toDeviceInfo(device, isConnected = hostDevice?.address == device.address)
                    if (info.isBonded) return
                    // Filter out devices with no meaningful name unless already listed.
                    if (info.name == device.address) return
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
        }
    }

    fun start() {
        if (isStarted) {
            refreshState()
            return
        }
        isStarted = true
        registerReceiverIfNeeded()
        startSenderThread()
        refreshState()
    }

    fun refreshState() {
        val adapter = bluetoothAdapter
        if (adapter == null) {
            _uiState.update {
                it.copy(
                    isSupported = false,
                    connectionState = HidConnectionState.UNSUPPORTED,
                    statusMessage = "Bluetooth is not supported on this device",
                )
            }
            return
        }

        val hasPerms = BluetoothPermissions.hasAllCorePermissions(appContext)
        if (!hasPerms) {
            _uiState.update {
                it.copy(
                    hasPermissions = false,
                    connectionState = HidConnectionState.PERMISSIONS_REQUIRED,
                    statusMessage = "Bluetooth permissions required",
                )
            }
            return
        }

        val enabled = try {
            adapter.isEnabled
        } catch (e: SecurityException) {
            false
        }

        if (!enabled) {
            _uiState.update {
                it.copy(
                    hasPermissions = true,
                    isBluetoothEnabled = false,
                    isProfileReady = false,
                    connectionState = HidConnectionState.BLUETOOTH_OFF,
                    statusMessage = "Turn on Bluetooth to connect",
                )
            }
            return
        }

        val discoverable = try {
            adapter.scanMode == BluetoothAdapter.SCAN_MODE_CONNECTABLE_DISCOVERABLE
        } catch (e: SecurityException) {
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
        } else if (!isAppRegistered) {
            registerHidApp()
        }
    }

    fun updateSettings(
        mappingProfile: ButtonMappingProfile,
        analogTriggersEnabled: Boolean,
        deadzone: Float,
        transportEnabled: Boolean,
    ) {
        val changed = this.mappingProfile != mappingProfile ||
            this.analogTriggersEnabled != analogTriggersEnabled ||
            this.deadzone != deadzone
        this.mappingProfile = mappingProfile
        this.analogTriggersEnabled = analogTriggersEnabled
        this.deadzone = deadzone
        this.transportEnabled = transportEnabled
        if (changed) {
            requestImmediateSend()
        }
    }

    fun updateState(state: GamepadState) {
        senderLock.withLock {
            pendingState = state
            pendingVersion++
            senderCondition.signalAll()
        }
    }

    @SuppressLint("MissingPermission")
    fun connectToHost(address: String) {
        val adapter = bluetoothAdapter ?: return
        val proxy = hidDevice
        if (!BluetoothPermissions.hasConnectPermission(appContext)) {
            _uiState.update { it.copy(statusMessage = "Grant Bluetooth permissions first") }
            return
        }
        if (proxy == null || !isAppRegistered) {
            _uiState.update { it.copy(statusMessage = "HID profile is not ready yet") }
            acquireHidProxy()
            return
        }

        try {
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
                    )
                }
                return
            }

            // Disconnect any previous host first so single-host switching feels instant.
            val current = hostDevice
            if (current != null && current.address != device.address) {
                proxy.disconnect(current)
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
                )
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "SecurityException in connectToHost", e)
            _uiState.update { it.copy(statusMessage = "Missing BLUETOOTH_CONNECT permission") }
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "Invalid Bluetooth address: $address", e)
        }
    }

    @SuppressLint("MissingPermission")
    fun disconnectHost() {
        val proxy = hidDevice ?: return
        val device = hostDevice ?: return
        if (!BluetoothPermissions.hasConnectPermission(appContext)) return
        try {
            proxy.disconnect(device)
        } catch (e: SecurityException) {
            Log.w(TAG, "SecurityException in disconnectHost", e)
        }
    }

    @SuppressLint("MissingPermission")
    fun toggleDiscovery() {
        val adapter = bluetoothAdapter ?: return
        if (!BluetoothPermissions.hasScanPermission(appContext) ||
            !BluetoothPermissions.hasConnectPermission(appContext)
        ) {
            _uiState.update { it.copy(statusMessage = "Grant Bluetooth scan permission first") }
            return
        }
        try {
            if (adapter.isDiscovering) {
                adapter.cancelDiscovery()
            } else {
                _uiState.update { it.copy(discoveredDevices = emptyList()) }
                val started = adapter.startDiscovery()
                if (!started) {
                    _uiState.update { it.copy(statusMessage = "Could not start Bluetooth scan") }
                }
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "SecurityException in toggleDiscovery", e)
        }
    }

    @SuppressLint("MissingPermission")
    fun stopDiscovery() {
        val adapter = bluetoothAdapter ?: return
        if (!BluetoothPermissions.hasScanPermission(appContext)) return
        try {
            if (adapter.isDiscovering) {
                adapter.cancelDiscovery()
            }
        } catch (_: SecurityException) {
        }
    }

    @SuppressLint("MissingPermission")
    fun refreshBondedDevices() {
        val adapter = bluetoothAdapter ?: return
        if (!BluetoothPermissions.hasConnectPermission(appContext)) return
        try {
            val connectedAddr = hostDevice?.address
            val bonded = adapter.bondedDevices
                .orEmpty()
                .map { toDeviceInfo(it, isConnected = it.address == connectedAddr) }
                .sortedWith(
                    compareByDescending<BluetoothDeviceInfo> { it.isConnected }
                        .thenBy { it.name.lowercase() },
                )
            _uiState.update { it.copy(bondedDevices = bonded) }
        } catch (e: SecurityException) {
            Log.w(TAG, "SecurityException reading bondedDevices", e)
        }
    }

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
            } catch (_: SecurityException) {
            }
            try {
                adapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, proxy)
            } catch (_: Exception) {
            }
        }
        hidDevice = null
        hostDevice = null
        isAppRegistered = false
        callbackExecutor.shutdownNow()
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
                        connectionState = HidConnectionState.ERROR,
                        statusMessage = "Device does not support Bluetooth HID Device profile",
                    )
                }
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "SecurityException in getProfileProxy", e)
            _uiState.update {
                it.copy(
                    connectionState = HidConnectionState.PERMISSIONS_REQUIRED,
                    statusMessage = "Bluetooth permission required",
                )
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun registerHidApp() {
        val proxy = hidDevice ?: return
        if (!BluetoothPermissions.hasConnectPermission(appContext)) return
        try {
            // Passing null for inQos/outQos avoids strict OEM Bluetooth stack rejections
            // while allowing immediate best-effort interrupt IN report delivery.
            val success = proxy.registerApp(
                sdpSettings,
                null,
                null,
                callbackExecutor,
                hidCallback,
            )
            if (!success) {
                _uiState.update {
                    it.copy(
                        connectionState = HidConnectionState.ERROR,
                        statusMessage = "Failed to register HID gamepad SDP profile",
                    )
                }
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "SecurityException in registerApp", e)
            _uiState.update {
                it.copy(
                    connectionState = HidConnectionState.PERMISSIONS_REQUIRED,
                    statusMessage = "Bluetooth permission required",
                )
            }
        }
    }

    private fun requestImmediateSend() {
        senderLock.withLock {
            forceSendOnce = true
            senderCondition.signalAll()
        }
    }

    private fun startSenderThread() {
        if (senderRunning) return
        senderRunning = true
        senderThread = Thread({ senderLoop() }, "HidReportSender").apply {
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
        senderThread?.join(250)
        senderThread = null
    }

    private fun senderLoop() {
        val reportBuffer = ByteArray(HidReportDescriptor.REPORT_SIZE_BYTES)
        windowStartNs = SystemClock.elapsedRealtimeNanos()

        while (senderRunning) {
            val stateToSend: GamepadState
            val versionToSend: Long
            val forced: Boolean

            senderLock.withLock {
                while (senderRunning && pendingVersion == sentVersion && !forceSendOnce) {
                    senderCondition.await()
                }
                if (!senderRunning) return

                val nowNs = SystemClock.elapsedRealtimeNanos()
                val candidate = pendingState
                val isEdge = forceSendOnce || candidate.hasImmediateEdgeFrom(lastSentState)

                if (!isEdge) {
                    val elapsedNs = nowNs - lastSentTimeNs
                    val remainingNs = MIN_ANALOG_INTERVAL_NS - elapsedNs
                    if (remainingNs > 0L) {
                        senderCondition.awaitNanos(remainingNs)
                        if (!senderRunning) return
                    }
                }

                stateToSend = pendingState
                versionToSend = pendingVersion
                forced = forceSendOnce
                forceSendOnce = false
            }

            HidReportDescriptor.encodeInputReport(
                state = stateToSend,
                mappingProfile = mappingProfile,
                analogTriggersEnabled = analogTriggersEnabled,
                deadzone = deadzone,
                out = reportBuffer,
            )

            val proxy = hidDevice
            val host = hostDevice
            val shouldSend = transportEnabled && isAppRegistered && proxy != null && host != null
            var delivered = false

            if (shouldSend && BluetoothPermissions.hasConnectPermission(appContext)) {
                try {
                    delivered = proxy!!.sendReport(
                        host!!,
                        HidReportDescriptor.REPORT_ID,
                        reportBuffer,
                    )
                } catch (e: SecurityException) {
                    Log.w(TAG, "SecurityException in sendReport", e)
                }
            }

            val nowNs = SystemClock.elapsedRealtimeNanos()
            senderLock.withLock {
                sentVersion = versionToSend
                lastSentState = stateToSend
                lastSentTimeNs = nowNs
            }

            if (delivered) {
                totalReportsSent++
                windowReportsSent++
            }

            // Publish debug hex & TX rate at most every 250ms (or on forced send) to stay light on UI.
            val windowElapsedNs = nowNs - windowStartNs
            if (forced || windowElapsedNs >= RATE_WINDOW_NS) {
                val hz = if (windowElapsedNs > 0L) {
                    ((windowReportsSent * 1_000_000_000L) / windowElapsedNs).toInt()
                } else {
                    0
                }
                windowReportsSent = 0
                windowStartNs = nowNs
                val hex = HidReportDescriptor.formatHex(reportBuffer)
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

    private fun resolveIdleState(): HidConnectionState = when {
        bluetoothAdapter == null -> HidConnectionState.UNSUPPORTED
        !BluetoothPermissions.hasAllCorePermissions(appContext) -> HidConnectionState.PERMISSIONS_REQUIRED
        !_uiState.value.isBluetoothEnabled -> HidConnectionState.BLUETOOTH_OFF
        isAppRegistered -> HidConnectionState.WAITING_FOR_HOST
        else -> HidConnectionState.INITIALIZING
    }

    private fun registerReceiverIfNeeded() {
        if (isReceiverRegistered) return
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
    }

    private fun unregisterReceiverIfNeeded() {
        if (!isReceiverRegistered) return
        try {
            appContext.unregisterReceiver(bluetoothReceiver)
        } catch (_: IllegalArgumentException) {
        }
        isReceiverRegistered = false
    }

    @SuppressLint("MissingPermission")
    private fun toDeviceInfo(device: BluetoothDevice, isConnected: Boolean): BluetoothDeviceInfo {
        val bonded = try {
            device.bondState == BluetoothDevice.BOND_BONDED
        } catch (_: SecurityException) {
            false
        }
        return BluetoothDeviceInfo(
            address = device.address,
            name = safeDeviceName(device),
            isBonded = bonded,
            isConnected = isConnected,
        )
    }

    @SuppressLint("MissingPermission")
    private fun safeDeviceName(device: BluetoothDevice?): String {
        if (device == null) return "Unknown Device"
        return try {
            val raw = device.name
            if (!raw.isNullOrBlank()) raw else {
                val hint = when (device.bluetoothClass?.majorDeviceClass) {
                    BluetoothClass.Device.Major.COMPUTER -> "PC"
                    BluetoothClass.Device.Major.AUDIO_VIDEO -> "TV / Media"
                    BluetoothClass.Device.Major.PHONE -> "Phone"
                    else -> "Device"
                }
                "$hint (${device.address.takeLast(5)})"
            }
        } catch (_: SecurityException) {
            device.address
        }
    }

    private fun extractBluetoothDevice(intent: Intent): BluetoothDevice? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        }

    companion object {
        private const val TAG = "BluetoothHidEngine"

        // 8 ms spacing between continuous analog reports (~125 Hz ceiling).
        private const val MIN_ANALOG_INTERVAL_NS = 8_000_000L
        private const val RATE_WINDOW_NS = 250_000_000L
    }
}
