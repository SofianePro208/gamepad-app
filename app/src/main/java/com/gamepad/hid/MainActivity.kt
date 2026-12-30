package com.gamepad.hid

import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gamepad.hid.bluetooth.BluetoothPermissions
import com.gamepad.hid.bluetooth.HidConnectionState
import com.gamepad.hid.ui.ConnectionDrawerOverlay
import com.gamepad.hid.ui.GamepadSurface
import com.gamepad.hid.ui.theme.GamepadTheme
import com.gamepad.hid.ui.theme.OledColors

class MainActivity : ComponentActivity() {
    private val viewModel: GamepadViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        // Keep OLED display awake continuously during gameplay.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        configureDisplayCutoutAndSystemBars()

        setContent {
            GamepadTheme {
                GamepadApp(
                    viewModel = viewModel,
                    onRequestEnableBluetooth = { launchEnableBluetooth() },
                    onRequestDiscoverable = { launchDiscoverable() },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        hideSystemBars()
        viewModel.refreshBluetooth()
    }

    override fun onPause() {
        // Release all virtual buttons/sticks when leaving the foreground so nothing gets stuck.
        viewModel.resetGamepadState()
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
    onRequestEnableBluetooth: () -> Unit,
    onRequestDiscoverable: () -> Unit,
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val btState by viewModel.bluetoothState.collectAsStateWithLifecycle()
    val udpState by viewModel.udpState.collectAsStateWithLifecycle()
    var drawerOpen by rememberSaveable { mutableStateOf(false) }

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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(OledColors.Black),
    ) {
        // Pure OLED controller surface respects display cutout horizontally so buttons aren't clipped.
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

        // Tiny subtle top-corner connection/settings trigger pill (stays unobtrusive during gameplay).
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

        if (!drawerOpen) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .windowInsetsPadding(WindowInsets.displayCutout)
                    .padding(top = 6.dp, end = 6.dp)
                    .alpha(0.68f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(OledColors.Black.copy(alpha = 0.85f))
                    .border(1.dp, OledColors.OutlineSubtle, RoundedCornerShape(12.dp))
                    .clickable {
                        viewModel.resetGamepadState()
                        viewModel.refreshBluetooth()
                        drawerOpen = true
                    }
                    .padding(horizontal = 7.dp, vertical = 4.dp),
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
            onConnectionModeChange = viewModel::setConnectionMode,
            onMappingProfileChange = viewModel::setMappingProfile,
            onAnalogTriggersChange = viewModel::setAnalogTriggersEnabled,
            onHapticsChange = viewModel::setHapticsEnabled,
            onDeadzoneChange = viewModel::setDeadzone,
            onUdpHostChange = viewModel::setUdpHost,
            onUdpPortChange = viewModel::setUdpPort,
            onToggleUdpStreaming = viewModel::toggleUdpStreaming,
            onShowLiveDebugChange = viewModel::setShowLiveDebug,
        )
    }
}
