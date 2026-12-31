package com.gamepad.hid

import android.bluetooth.BluetoothAdapter
import android.content.ActivityNotFoundException
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.speech.RecognizerIntent
import android.view.KeyEvent
import android.view.Surface
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Gamepad
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Mouse
import androidx.compose.material.icons.outlined.PresentToAll
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gamepad.hid.bluetooth.BluetoothPermissions
import com.gamepad.hid.bluetooth.HidConnectionState
import com.gamepad.hid.hid.ControlId
import com.gamepad.hid.hid.GamepadButton
import com.gamepad.hid.hid.PresenterKeys
import com.gamepad.hid.hid.VolumeKeyMapping
import com.gamepad.hid.ui.ConnectionDrawerOverlay
import com.gamepad.hid.ui.GamepadSurface
import com.gamepad.hid.ui.KeyboardModeScreen
import com.gamepad.hid.ui.LayoutEditorToolbar
import com.gamepad.hid.ui.MouseModeScreen
import com.gamepad.hid.ui.PresenterModeScreen
import com.gamepad.hid.ui.RemoteModeScreen
import com.gamepad.hid.ui.theme.GamepadTheme
import com.gamepad.hid.ui.theme.OledColors

class MainActivity : ComponentActivity() {
    private val viewModel: GamepadViewModel by viewModels()

    @Volatile
    private var interceptVolumeKeys: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        configureDisplayCutoutAndSystemBars()
        updateDisplayRotation()

        setContent {
            GamepadTheme {
                GamepadApp(
                    viewModel = viewModel,
                    onInterceptVolumeKeysChanged = { interceptVolumeKeys = it },
                    onApplyOrientation = { orientation ->
                        if (requestedOrientation != orientation) {
                            requestedOrientation = orientation
                        }
                    },
                    onRequestEnableBluetooth = { launchEnableBluetooth() },
                    onRequestDiscoverable = { launchDiscoverable() },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        hideSystemBars()
        updateDisplayRotation()
        viewModel.onForegroundChanged(true)
        viewModel.refreshBluetooth()
    }

    override fun onPause() {
        viewModel.onForegroundChanged(false)
        super.onPause()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        updateDisplayRotation()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            hideSystemBars()
            updateDisplayRotation()
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (interceptVolumeKeys) {
            val settings = viewModel.settings.value
            if (settings.controllerMode == ControllerMode.PRESENTER && settings.presenterVolumeKeys) {
                when (keyCode) {
                    KeyEvent.KEYCODE_VOLUME_UP -> {
                        if (event == null || event.repeatCount == 0) {
                            viewModel.sendPresenterKey("Next Slide", PresenterKeys.NEXT_SLIDE)
                        }
                        return true
                    }

                    KeyEvent.KEYCODE_VOLUME_DOWN -> {
                        if (event == null || event.repeatCount == 0) {
                            viewModel.sendPresenterKey("Prev Slide", PresenterKeys.PREV_SLIDE)
                        }
                        return true
                    }
                }
            }
            val mappedButton = mapGamepadVolumeKey(keyCode, settings)
            if (mappedButton != null) {
                if (event == null || event.repeatCount == 0) {
                    viewModel.setVolumeKeyButton(mappedButton, pressed = true)
                }
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        if (interceptVolumeKeys) {
            val settings = viewModel.settings.value
            if (settings.controllerMode == ControllerMode.PRESENTER && settings.presenterVolumeKeys) {
                if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
                    return true
                }
            }
            val mappedButton = mapGamepadVolumeKey(keyCode, settings)
            if (mappedButton != null) {
                viewModel.setVolumeKeyButton(mappedButton, pressed = false)
                return true
            }
        }
        return super.onKeyUp(keyCode, event)
    }

    private fun mapGamepadVolumeKey(keyCode: Int, settings: GamepadSettings): GamepadButton? {
        if (settings.controllerMode != ControllerMode.GAMEPAD) return null
        return when (settings.volumeKeyMapping) {
            VolumeKeyMapping.OFF -> null
            VolumeKeyMapping.BUMPERS -> when (keyCode) {
                KeyEvent.KEYCODE_VOLUME_DOWN -> GamepadButton.LB
                KeyEvent.KEYCODE_VOLUME_UP -> GamepadButton.RB
                else -> null
            }

            VolumeKeyMapping.TRIGGERS -> when (keyCode) {
                KeyEvent.KEYCODE_VOLUME_DOWN -> GamepadButton.LT
                KeyEvent.KEYCODE_VOLUME_UP -> GamepadButton.RT
                else -> null
            }
        }
    }

    private fun updateDisplayRotation() {
        val rotation = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            display?.rotation ?: Surface.ROTATION_90
        } else {
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.rotation
        }
        viewModel.setDisplayRotation(rotation)
    }

    private fun configureDisplayCutoutAndSystemBars() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        hideSystemBars()
    }

    private fun hideSystemBars() {
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    private fun launchEnableBluetooth() {
        if (!BluetoothPermissions.hasConnectPermission(this)) return
        try {
            startActivity(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
        } catch (_: Exception) {
        }
    }

    private fun launchDiscoverable() {
        if (!BluetoothPermissions.hasAdvertisePermission(this)) return
        try {
            val intent = Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).apply {
                putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 300)
            }
            startActivity(intent)
        } catch (_: Exception) {
        }
    }
}

@Composable
private fun GamepadApp(
    viewModel: GamepadViewModel,
    onInterceptVolumeKeysChanged: (Boolean) -> Unit,
    onApplyOrientation: (Int) -> Unit,
    onRequestEnableBluetooth: () -> Unit,
    onRequestDiscoverable: () -> Unit,
) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val btState by viewModel.bluetoothState.collectAsStateWithLifecycle()
    val udpState by viewModel.udpState.collectAsStateWithLifecycle()
    val layoutProfile by viewModel.layoutProfile.collectAsStateWithLifecycle()
    val customProfiles by viewModel.customProfiles.collectAsStateWithLifecycle()
    val macro1 by viewModel.macro1.collectAsStateWithLifecycle()
    val macro2 by viewModel.macro2.collectAsStateWithLifecycle()
    val customShortcuts by viewModel.customShortcuts.collectAsStateWithLifecycle()
    val recordingMacroSlot by viewModel.recordingMacroSlot.collectAsStateWithLifecycle()
    val ltLocked by viewModel.ltLocked.collectAsStateWithLifecycle()
    val rtLocked by viewModel.rtLocked.collectAsStateWithLifecycle()
    val airMouseEnabled by viewModel.airMouseEnabled.collectAsStateWithLifecycle()
    val lastKeyboardFeedback by viewModel.lastKeyboardFeedback.collectAsStateWithLifecycle()
    val keyboardFocusToken by viewModel.keyboardFocusRequest.collectAsStateWithLifecycle()

    var drawerOpen by rememberSaveable { mutableStateOf(false) }
    var editingLayout by rememberSaveable { mutableStateOf(false) }
    var selectedControl by rememberSaveable { mutableStateOf<ControlId?>(null) }
    var gamepadModeStripExpanded by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(
        settings.controllerMode,
        settings.volumeKeyMapping,
        settings.presenterVolumeKeys,
        drawerOpen,
        editingLayout,
    ) {
        val interceptGamepad = settings.controllerMode == ControllerMode.GAMEPAD &&
            settings.volumeKeyMapping != VolumeKeyMapping.OFF
        val interceptPresenter = settings.controllerMode == ControllerMode.PRESENTER &&
            settings.presenterVolumeKeys
        onInterceptVolumeKeysChanged((interceptGamepad || interceptPresenter) && !drawerOpen && !editingLayout)
    }

    LaunchedEffect(settings.controllerMode, settings.orientationMode) {
        val desired = when (settings.orientationMode) {
            OrientationMode.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            OrientationMode.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            OrientationMode.AUTO -> when (settings.controllerMode) {
                ControllerMode.GAMEPAD -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                ControllerMode.REMOTE,
                ControllerMode.MOUSE,
                ControllerMode.KEYBOARD,
                ControllerMode.PRESENTER -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
        }
        onApplyOrientation(desired)
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        viewModel.refreshBluetooth()
    }

    val scanPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        viewModel.refreshBluetooth()
        if (grants.values.all { it }) {
            viewModel.bluetoothEngine.toggleDiscovery()
        }
    }

    val speechLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
        val spoken = matches?.firstOrNull()?.trim().orEmpty()
        if (spoken.isNotEmpty()) {
            val sent = viewModel.sendStreamedText(spoken, sourceLabel = "Voice")
            Toast.makeText(context, "Voice → HID ($sent chars)", Toast.LENGTH_SHORT).show()
        }
    }

    fun triggerPasteClipboard() {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val text = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
        if (text.isEmpty()) {
            viewModel.reportFeedback("Clipboard empty")
            Toast.makeText(context, "Clipboard is empty", Toast.LENGTH_SHORT).show()
            return
        }
        val sent = viewModel.sendStreamedText(text, sourceLabel = "Paste")
        val msg = if (sent > 0) "Pasted $sent chars over HID" else "No printable ASCII chars in clipboard"
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
    }

    fun triggerVoiceInput() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to type via Bluetooth HID")
        }
        try {
            speechLauncher.launch(intent)
        } catch (_: ActivityNotFoundException) {
            viewModel.reportFeedback("Speech recognizer unavailable")
            Toast.makeText(context, "No speech recognition service found on device", Toast.LENGTH_SHORT).show()
        }
    }

    val indicatorColor = when {
        btState.connectionState == HidConnectionState.CONNECTED || udpState.isReachable ->
            OledColors.StatusConnected
        btState.connectionState == HidConnectionState.WAITING_FOR_HOST ||
            btState.connectionState == HidConnectionState.CONNECTING ||
            udpState.isStreaming -> OledColors.StatusWaiting
        btState.connectionState == HidConnectionState.ERROR ||
            btState.connectionState == HidConnectionState.PERMISSIONS_REQUIRED ->
            OledColors.StatusError
        else -> OledColors.StatusIdle
    }

    fun switchMode(mode: ControllerMode) {
        gamepadModeStripExpanded = false
        editingLayout = false
        selectedControl = null
        viewModel.setControllerMode(mode)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(OledColors.Black),
    ) {
        if (settings.controllerMode == ControllerMode.GAMEPAD) {
            GamepadSurface(
                stateProvider = { viewModel.gamepadState },
                onStateChanged = viewModel::onGamepadStateChanged,
                layoutProfile = layoutProfile,
                mirrorLayout = settings.mirrorLayout,
                floatingSticks = settings.floatingSticks,
                triggerHoldEnabled = settings.triggerHoldEnabled,
                ltLocked = ltLocked,
                rtLocked = rtLocked,
                onToggleTriggerLock = viewModel::toggleTriggerLock,
                onMacroTrigger = viewModel::playMacro,
                isEditingLayout = editingLayout,
                selectedControl = selectedControl,
                onSelectControl = { selectedControl = it },
                onUpdateControlPlacement = viewModel::updateControlPlacement,
                hapticsEnabled = settings.hapticsEnabled,
                touchEnabled = !drawerOpen && !editingLayout,
                showLiveDebug = settings.showLiveDebug,
                debugHex = btState.lastReportHex,
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.displayCutout),
            )

            if (editingLayout) {
                LayoutEditorToolbar(
                    profile = layoutProfile,
                    selectedControl = selectedControl,
                    mirrorLayout = settings.mirrorLayout,
                    onSelectPreset = viewModel::selectLayoutProfile,
                    onToggleMirror = { viewModel.setMirrorLayout(!settings.mirrorLayout) },
                    onUpdatePlacement = viewModel::updateControlPlacement,
                    onSaveCustomProfile = {
                        viewModel.saveCurrentLayoutAsCustom("Custom ${customProfiles.size + 1}")
                    },
                    onResetDefault = viewModel::resetLayoutToDefault,
                    onDone = {
                        editingLayout = false
                        selectedControl = null
                    },
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .windowInsetsPadding(WindowInsets.displayCutout),
                )
            }

            if (recordingMacroSlot != null && !editingLayout && !drawerOpen) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .windowInsetsPadding(WindowInsets.displayCutout)
                        .padding(top = 8.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(OledColors.Surface)
                        .border(1.5.dp, OledColors.StatusError, RoundedCornerShape(16.dp))
                        .clickable { viewModel.stopRecordingMacro(save = true) }
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(OledColors.StatusError),
                    )
                    Text(
                        text = "REC M$recordingMacroSlot • TAP TO STOP",
                        color = OledColors.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            if (!drawerOpen && !editingLayout) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .windowInsetsPadding(WindowInsets.displayCutout)
                        .padding(top = 6.dp, end = 6.dp)
                        .alpha(if (gamepadModeStripExpanded) 0.96f else 0.68f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    AnimatedVisibility(
                        visible = gamepadModeStripExpanded,
                        enter = expandHorizontally() + fadeIn(),
                        exit = shrinkHorizontally() + fadeOut(),
                    ) {
                        ModeSwitcherPillBar(
                            selectedMode = settings.controllerMode,
                            onSelectMode = ::switchMode,
                            compact = true,
                        )
                    }

                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(OledColors.Black.copy(alpha = 0.88f))
                            .border(1.dp, OledColors.OutlineSubtle, RoundedCornerShape(12.dp))
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = if (gamepadModeStripExpanded) {
                                Icons.Outlined.Close
                            } else {
                                modeIcon(settings.controllerMode)
                            },
                            contentDescription = "Switch controller mode",
                            tint = OledColors.White,
                            modifier = Modifier
                                .size(16.dp)
                                .clickable {
                                    gamepadModeStripExpanded = !gamepadModeStripExpanded
                                },
                        )
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(indicatorColor),
                        )
                        Icon(
                            imageVector = Icons.Outlined.Settings,
                            contentDescription = "Open settings and pairing drawer",
                            tint = OledColors.White,
                            modifier = Modifier
                                .size(16.dp)
                                .clickable {
                                    gamepadModeStripExpanded = false
                                    viewModel.resetAllInputs()
                                    viewModel.refreshBluetooth()
                                    drawerOpen = true
                                },
                        )
                    }
                }
            }
        } else {
            // Portrait modes: Remote, Mouse, Keyboard, and Presenter
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.displayCutout),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ModeSwitcherPillBar(
                        selectedMode = settings.controllerMode,
                        onSelectMode = ::switchMode,
                        compact = false,
                        modifier = Modifier.weight(1f),
                    )
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(OledColors.Black)
                            .border(1.dp, OledColors.OutlineSubtle, RoundedCornerShape(14.dp))
                            .clickable {
                                viewModel.resetAllInputs()
                                viewModel.refreshBluetooth()
                                drawerOpen = true
                            }
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(indicatorColor),
                        )
                        Icon(
                            imageVector = Icons.Outlined.Settings,
                            contentDescription = "Open settings and pairing drawer",
                            tint = OledColors.White,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }

                when (settings.controllerMode) {
                    ControllerMode.REMOTE -> {
                        RemoteModeScreen(
                            hapticsEnabled = settings.hapticsEnabled,
                            backSendsEscape = settings.remoteBackAsEscape,
                            customShortcuts = customShortcuts,
                            onPasteClipboard = ::triggerPasteClipboard,
                            onVoiceInput = ::triggerVoiceInput,
                            onSendShortcut = viewModel::sendKeyboardShortcut,
                            onArrowPress = viewModel::sendRemoteKeyPress,
                            onArrowRelease = viewModel::sendRemoteKeyRelease,
                            onBackTap = viewModel::sendRemoteBack,
                            onConsumerPress = viewModel::sendConsumerPress,
                            onConsumerRelease = viewModel::sendConsumerRelease,
                            onConsumerTap = viewModel::sendConsumerTap,
                            onOpenKeyboard = { switchMode(ControllerMode.KEYBOARD) },
                            modifier = Modifier.weight(1f),
                        )
                    }

                    ControllerMode.MOUSE -> {
                        MouseModeScreen(
                            sensitivity = settings.mouseSensitivity,
                            hapticsEnabled = settings.hapticsEnabled,
                            airMouseAvailable = viewModel.gyroMouse.isAvailable,
                            airMouseEnabled = airMouseEnabled,
                            onToggleAirMouse = viewModel::setAirMouseEnabled,
                            onMoveMouse = viewModel::moveMouse,
                            onSetMouseButtons = viewModel::setMouseButtons,
                            onMouseClick = viewModel::sendMouseClick,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    ControllerMode.KEYBOARD -> {
                        KeyboardModeScreen(
                            focusRequestToken = keyboardFocusToken,
                            hapticsEnabled = settings.hapticsEnabled,
                            lastFeedback = lastKeyboardFeedback,
                            customShortcuts = customShortcuts,
                            onPasteClipboard = ::triggerPasteClipboard,
                            onVoiceInput = ::triggerVoiceInput,
                            onSendText = viewModel::sendKeyboardText,
                            onSendBackspace = viewModel::sendBackspace,
                            onSendShortcut = viewModel::sendKeyboardShortcut,
                            onSendConsumerTap = viewModel::sendConsumerTap,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    ControllerMode.PRESENTER -> {
                        PresenterModeScreen(
                            hapticsEnabled = settings.hapticsEnabled,
                            airMouseAvailable = viewModel.gyroMouse.isAvailable,
                            airMouseEnabled = airMouseEnabled,
                            volumeKeysEnabled = settings.presenterVolumeKeys,
                            onToggleAirMouse = viewModel::setAirMouseEnabled,
                            onSendPresenterKey = viewModel::sendPresenterKey,
                            onTimerAlert = viewModel::playPresenterTimerAlert,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    ControllerMode.GAMEPAD -> Unit
                }
            }
        }

        ConnectionDrawerOverlay(
            visible = drawerOpen,
            settings = settings,
            btState = btState,
            udpState = udpState,
            layoutProfile = layoutProfile,
            customProfiles = customProfiles,
            macro1 = macro1,
            macro2 = macro2,
            customShortcuts = customShortcuts,
            onDismiss = { drawerOpen = false },
            onRequestPermissions = {
                val perms = BluetoothPermissions.requiredRuntimePermissions()
                if (perms.isNotEmpty()) {
                    permissionLauncher.launch(perms)
                }
            },
            onEnableBluetooth = onRequestEnableBluetooth,
            onRequestDiscoverable = onRequestDiscoverable,
            onToggleScan = {
                val appContext = viewModel.getApplication<android.app.Application>()
                if (BluetoothPermissions.hasScanPermission(appContext) &&
                    BluetoothPermissions.hasConnectPermission(appContext)
                ) {
                    viewModel.bluetoothEngine.toggleDiscovery()
                } else {
                    scanPermissionLauncher.launch(BluetoothPermissions.scanRuntimePermissions())
                }
            },
            onConnectDevice = viewModel.bluetoothEngine::connectToHost,
            onDisconnectHost = viewModel.bluetoothEngine::disconnectHost,
            onRefreshBonded = viewModel.bluetoothEngine::refreshBondedDevices,
            onControllerModeChange = { mode ->
                drawerOpen = false
                switchMode(mode)
            },
            onOrientationModeChange = viewModel::setOrientationMode,
            onConnectionModeChange = viewModel::setConnectionMode,
            onMappingProfileChange = viewModel::setMappingProfile,
            onAnalogTriggersChange = viewModel::setAnalogTriggersEnabled,
            onHapticsChange = viewModel::setHapticsEnabled,
            onDeadzoneChange = viewModel::setDeadzone,
            onRemoteBackAsEscapeChange = viewModel::setRemoteBackAsEscape,
            onMouseSensitivityChange = viewModel::setMouseSensitivity,
            onPasteDelayChange = viewModel::setPasteInterKeyDelayMs,
            onPresenterVolumeKeysChange = viewModel::setPresenterVolumeKeys,
            onSaveCustomShortcut = viewModel::saveCustomShortcut,
            onOpenLayoutEditor = {
                drawerOpen = false
                if (settings.controllerMode != ControllerMode.GAMEPAD) {
                    viewModel.setControllerMode(ControllerMode.GAMEPAD)
                }
                viewModel.resetAllInputs()
                editingLayout = true
            },
            onSelectLayoutProfile = viewModel::selectLayoutProfile,
            onSaveCustomProfile = viewModel::saveCurrentLayoutAsCustom,
            onDeleteCustomProfile = viewModel::deleteCustomProfile,
            onMirrorLayoutChange = viewModel::setMirrorLayout,
            onVolumeKeyMappingChange = viewModel::setVolumeKeyMapping,
            onFloatingSticksChange = viewModel::setFloatingSticks,
            onSensitivityCurveChange = viewModel::setSensitivityCurve,
            onGyroStickModeChange = viewModel::setGyroStickMode,
            onGyroSensitivityChange = viewModel::setGyroSensitivity,
            onGyroOnlyWhileLtChange = viewModel::setGyroOnlyWhileLtHeld,
            onTriggerHoldChange = viewModel::setTriggerHoldEnabled,
            onTurboEnabledChange = viewModel::setTurboEnabled,
            onTurboRateChange = viewModel::setTurboRateHz,
            onToggleTurboButton = viewModel::toggleTurboButton,
            onToggleMacroVisibility = { slot ->
                val cid = if (slot == 1) ControlId.MACRO_1 else ControlId.MACRO_2
                val p = layoutProfile.placementFor(cid)
                viewModel.updateControlPlacement(cid, p.copy(visible = !p.visible))
            },
            onRecordMacro = { slot ->
                drawerOpen = false
                if (settings.controllerMode != ControllerMode.GAMEPAD) {
                    viewModel.setControllerMode(ControllerMode.GAMEPAD)
                }
                viewModel.startRecordingMacro(slot)
            },
            onClearMacro = viewModel::clearMacro,
            onRumbleEnabledChange = viewModel::setRumbleEnabled,
            onUdpHostChange = viewModel::setUdpHost,
            onUdpPortChange = viewModel::setUdpPort,
            onToggleUdpStreaming = viewModel::toggleUdpStreaming,
            onShowLiveDebugChange = viewModel::setShowLiveDebug,
        )
    }
}

@Composable
private fun ModeSwitcherPillBar(
    selectedMode: ControllerMode,
    onSelectMode: (ControllerMode) -> Unit,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(OledColors.Black.copy(alpha = 0.92f))
            .border(1.dp, OledColors.OutlineSubtle, RoundedCornerShape(14.dp))
            .then(if (compact) Modifier.horizontalScroll(rememberScrollState()) else Modifier)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ControllerMode.entries.forEach { mode ->
            val selected = mode == selectedMode
            if (compact) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) OledColors.FillPressed else Color.Transparent)
                        .border(
                            width = if (selected) 1.dp else 0.dp,
                            color = if (selected) OledColors.Outline else Color.Transparent,
                            shape = RoundedCornerShape(10.dp),
                        )
                        .clickable { onSelectMode(mode) }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = modeIcon(mode),
                        contentDescription = mode.label,
                        tint = if (selected) OledColors.White else OledColors.TextSecondary,
                        modifier = Modifier.size(13.dp),
                    )
                    Text(
                        text = mode.label,
                        color = if (selected) OledColors.White else OledColors.TextSecondary,
                        fontSize = 10.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                    )
                }
            } else {
                // Stacked icon + label fits all 5 full mode names comfortably in portrait width.
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) OledColors.FillPressed else Color.Transparent)
                        .border(
                            width = if (selected) 1.dp else 0.dp,
                            color = if (selected) OledColors.Outline else Color.Transparent,
                            shape = RoundedCornerShape(10.dp),
                        )
                        .clickable { onSelectMode(mode) }
                        .padding(horizontal = 2.dp, vertical = 5.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Icon(
                        imageVector = modeIcon(mode),
                        contentDescription = mode.label,
                        tint = if (selected) OledColors.White else OledColors.TextSecondary,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = mode.label,
                        color = if (selected) OledColors.White else OledColors.TextSecondary,
                        fontSize = 9.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

private fun modeIcon(mode: ControllerMode): ImageVector = when (mode) {
    ControllerMode.GAMEPAD -> Icons.Outlined.Gamepad
    ControllerMode.REMOTE -> Icons.Outlined.Tv
    ControllerMode.MOUSE -> Icons.Outlined.Mouse
    ControllerMode.KEYBOARD -> Icons.Outlined.Keyboard
    ControllerMode.PRESENTER -> Icons.Outlined.PresentToAll
}
