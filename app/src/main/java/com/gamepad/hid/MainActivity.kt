package com.gamepad.hid

import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Gamepad
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Mouse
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gamepad.hid.bluetooth.BluetoothPermissions
import com.gamepad.hid.bluetooth.HidConnectionState
import com.gamepad.hid.ui.ConnectionDrawerOverlay
import com.gamepad.hid.ui.GamepadSurface
import com.gamepad.hid.ui.KeyboardModeScreen
import com.gamepad.hid.ui.MouseModeScreen
import com.gamepad.hid.ui.RemoteModeScreen
import com.gamepad.hid.ui.theme.GamepadTheme
import com.gamepad.hid.ui.theme.OledColors

class MainActivity : ComponentActivity() {
    private val viewModel: GamepadViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        // Keep OLED display awake continuously during use.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        configureDisplayCutoutAndSystemBars()

        setContent {
            GamepadTheme {
                GamepadApp(
                    viewModel = viewModel,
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
        viewModel.onForegroundChanged(true)
        viewModel.refreshBluetooth()
    }

    override fun onPause() {
        // Release all active inputs and stop gyroscope when leaving the foreground.
        viewModel.onForegroundChanged(false)
        super.onPause()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            hideSystemBars()
        }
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
    onApplyOrientation: (Int) -> Unit,
    onRequestEnableBluetooth: () -> Unit,
    onRequestDiscoverable: () -> Unit,
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val btState by viewModel.bluetoothState.collectAsStateWithLifecycle()
    val udpState by viewModel.udpState.collectAsStateWithLifecycle()
    val airMouseEnabled by viewModel.airMouseEnabled.collectAsStateWithLifecycle()
    val lastKeyboardFeedback by viewModel.lastKeyboardFeedback.collectAsStateWithLifecycle()
    val keyboardFocusToken by viewModel.keyboardFocusRequest.collectAsStateWithLifecycle()

    var drawerOpen by rememberSaveable { mutableStateOf(false) }
    var gamepadModeStripExpanded by rememberSaveable { mutableStateOf(false) }

    // Smart orientation: Landscape for Gamepad, Portrait for Remote / Mouse / Keyboard
    // (or explicit user override from Settings).
    LaunchedEffect(settings.controllerMode, settings.orientationMode) {
        val desired = when (settings.orientationMode) {
            OrientationMode.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            OrientationMode.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            OrientationMode.AUTO -> when (settings.controllerMode) {
                ControllerMode.GAMEPAD -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                ControllerMode.REMOTE,
                ControllerMode.MOUSE,
                ControllerMode.KEYBOARD -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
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
        viewModel.setControllerMode(mode)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(OledColors.Black),
    ) {
        if (settings.controllerMode == ControllerMode.GAMEPAD) {
            // Exact original fullscreen Landscape OLED multi-touch Gamepad surface
            GamepadSurface(
                stateProvider = { viewModel.gamepadState },
                onStateChanged = viewModel::onGamepadStateChanged,
                hapticsEnabled = settings.hapticsEnabled,
                touchEnabled = !drawerOpen,
                showLiveDebug = settings.showLiveDebug,
                debugHex = btState.lastReportHex,
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.displayCutout),
            )

            // Compact unobtrusive top-right mode-switcher + status/settings pill in Gamepad mode
            if (!drawerOpen) {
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
            // Portrait modes: Remote, Mouse/Trackpad, and Keyboard share a sleek top switcher bar
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.displayCutout),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                            .padding(horizontal = 9.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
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
                            onSendText = viewModel::sendKeyboardText,
                            onSendBackspace = viewModel::sendBackspace,
                            onSendShortcut = viewModel::sendKeyboardShortcut,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    ControllerMode.GAMEPAD -> Unit
                }
            }
        }

        // Slide-over connection & tuning drawer
        ConnectionDrawerOverlay(
            visible = drawerOpen,
            settings = settings,
            btState = btState,
            udpState = udpState,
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
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ControllerMode.entries.forEach { mode ->
            val selected = mode == selectedMode
            Row(
                modifier = Modifier
                    .then(if (compact) Modifier else Modifier.weight(1f))
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (selected) OledColors.FillPressed else Color.Transparent)
                    .border(
                        width = if (selected) 1.dp else 0.dp,
                        color = if (selected) OledColors.Outline else Color.Transparent,
                        shape = RoundedCornerShape(10.dp),
                    )
                    .clickable { onSelectMode(mode) }
                    .padding(horizontal = if (compact) 8.dp else 4.dp, vertical = if (compact) 4.dp else 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
            ) {
                Icon(
                    imageVector = modeIcon(mode),
                    contentDescription = mode.label,
                    tint = if (selected) OledColors.White else OledColors.TextSecondary,
                    modifier = Modifier.size(if (compact) 13.dp else 14.dp),
                )
                Text(
                    text = mode.label,
                    color = if (selected) OledColors.White else OledColors.TextSecondary,
                    fontSize = if (compact) 10.sp else 11.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                )
            }
        }
    }
}

private fun modeIcon(mode: ControllerMode): ImageVector = when (mode) {
    ControllerMode.GAMEPAD -> Icons.Outlined.Gamepad
    ControllerMode.REMOTE -> Icons.Outlined.Tv
    ControllerMode.MOUSE -> Icons.Outlined.Mouse
    ControllerMode.KEYBOARD -> Icons.Outlined.Keyboard
}
