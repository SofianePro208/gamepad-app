package com.gamepad.hid.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.BluetoothSearching
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gamepad.hid.ConnectionMode
import com.gamepad.hid.ControllerMode
import com.gamepad.hid.GamepadSettings
import com.gamepad.hid.OrientationMode
import com.gamepad.hid.R
import com.gamepad.hid.bluetooth.BluetoothDeviceInfo
import com.gamepad.hid.bluetooth.BluetoothUiState
import com.gamepad.hid.bluetooth.HidConnectionState
import com.gamepad.hid.hid.AppLanguage
import com.gamepad.hid.hid.ButtonMappingProfile
import com.gamepad.hid.hid.CustomShortcut
import com.gamepad.hid.hid.GamepadButton
import com.gamepad.hid.hid.GamepadLayoutProfile
import com.gamepad.hid.hid.GamepadMacro
import com.gamepad.hid.hid.GyroStickMode
import com.gamepad.hid.hid.HidProfileMode
import com.gamepad.hid.hid.OledTimeout
import com.gamepad.hid.hid.VolumeKeyMapping
import com.gamepad.hid.network.UdpUiState
import com.gamepad.hid.network.WolTarget
import com.gamepad.hid.ui.theme.OledColors
import kotlin.math.roundToInt

@Composable
internal fun localizedControllerModeLabel(mode: ControllerMode): String = appStr(
    when (mode) {
        ControllerMode.GAMEPAD -> R.string.mode_gamepad
        ControllerMode.REMOTE -> R.string.mode_remote
        ControllerMode.MOUSE -> R.string.mode_mouse
        ControllerMode.KEYBOARD -> R.string.mode_keyboard
        ControllerMode.PRESENTER -> R.string.mode_presenter
    },
)

@Composable
fun ConnectionDrawerOverlay(
    visible: Boolean,
    settings: GamepadSettings,
    btState: BluetoothUiState,
    udpState: UdpUiState,
    layoutProfile: GamepadLayoutProfile,
    customProfiles: List<GamepadLayoutProfile>,
    macro1: GamepadMacro,
    macro2: GamepadMacro,
    customShortcuts: List<CustomShortcut>,
    wolTargets: List<WolTarget>,
    wolStatusMessage: String?,
    onDismiss: () -> Unit,
    onRequestPermissions: () -> Unit,
    onEnableBluetooth: () -> Unit,
    onRequestDiscoverable: () -> Unit,
    onToggleScan: () -> Unit,
    onConnectDevice: (String) -> Unit,
    onDisconnectHost: () -> Unit,
    onRefreshBonded: () -> Unit,
    onAutoReconnectChange: (Boolean) -> Unit,
    onKeepConnectedChange: (Boolean) -> Unit,
    isIgnoringBatteryOptimizations: Boolean,
    onAllowBackgroundBattery: () -> Unit,
    onHidProfileModeChange: (HidProfileMode) -> Unit,
    onWakeWolTarget: (WolTarget) -> Unit,
    onAddWolTarget: (WolTarget) -> Unit,
    onDeleteWolTarget: (String) -> Unit,
    onControllerModeChange: (ControllerMode) -> Unit,
    onOrientationModeChange: (OrientationMode) -> Unit,
    onAppLanguageChange: (AppLanguage) -> Unit,
    onOledTimeoutChange: (OledTimeout) -> Unit,
    onConnectionModeChange: (ConnectionMode) -> Unit,
    onMappingProfileChange: (ButtonMappingProfile) -> Unit,
    onAnalogTriggersChange: (Boolean) -> Unit,
    onHapticsChange: (Boolean) -> Unit,
    onDeadzoneChange: (Float) -> Unit,
    onEdgeGuardMarginChange: (Int) -> Unit,
    onRemoteBackAsEscapeChange: (Boolean) -> Unit,
    onMouseSensitivityChange: (Float) -> Unit,
    onPasteDelayChange: (Int) -> Unit,
    onPresenterVolumeKeysChange: (Boolean) -> Unit,
    onSaveCustomShortcut: (CustomShortcut) -> Unit,
    onOpenLayoutEditor: () -> Unit,
    onSelectLayoutProfile: (GamepadLayoutProfile) -> Unit,
    onSaveCustomProfile: (String) -> Unit,
    onDeleteCustomProfile: (String) -> Unit,
    onMirrorLayoutChange: (Boolean) -> Unit,
    onVolumeKeyMappingChange: (VolumeKeyMapping) -> Unit,
    onFloatingSticksChange: (Boolean) -> Unit,
    onSensitivityCurveChange: (Float) -> Unit,
    onGyroStickModeChange: (GyroStickMode) -> Unit,
    onGyroSensitivityChange: (Float) -> Unit,
    onGyroOnlyWhileLtChange: (Boolean) -> Unit,
    onTriggerHoldChange: (Boolean) -> Unit,
    onTurboEnabledChange: (Boolean) -> Unit,
    onTurboRateChange: (Int) -> Unit,
    onToggleTurboButton: (GamepadButton) -> Unit,
    onToggleMacroVisibility: (Int) -> Unit,
    onRecordMacro: (Int) -> Unit,
    onClearMacro: (Int) -> Unit,
    onRumbleEnabledChange: (Boolean) -> Unit,
    onUdpHostChange: (String) -> Unit,
    onUdpPortChange: (String) -> Unit,
    onToggleUdpStreaming: () -> Unit,
    onShowLiveDebugChange: (Boolean) -> Unit,
) {
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.65f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
        )
    }

    AnimatedVisibility(
        visible = visible,
        enter = slideInHorizontally(initialOffsetX = { if (isRtl) -it else it }),
        exit = slideOutHorizontally(targetOffsetX = { if (isRtl) -it else it }),
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.CenterEnd) {
            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(350.dp)
                    .background(OledColors.Surface)
                    .border(width = 1.dp, color = OledColors.OutlineSubtle)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    )
                    .imePadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                DrawerHeader(
                    btState = btState,
                    udpState = udpState,
                    onDismiss = onDismiss,
                )

                Spacer(Modifier.height(10.dp))

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ControllerModeSelectorSection(
                        selected = settings.controllerMode,
                        onSelect = onControllerModeChange,
                    )

                    ModeSelectorSection(
                        selected = settings.connectionMode,
                        onSelect = onConnectionModeChange,
                    )

                    if (settings.connectionMode != ConnectionMode.UDP) {
                        BluetoothSection(
                            btState = btState,
                            selectedHidProfileMode = settings.hidProfileMode,
                            onHidProfileModeChange = onHidProfileModeChange,
                            autoReconnectEnabled = settings.autoReconnectLastDevice,
                            onAutoReconnectChange = onAutoReconnectChange,
                            keepConnectedEnabled = settings.keepConnectedInBackground,
                            onKeepConnectedChange = onKeepConnectedChange,
                            isIgnoringBatteryOptimizations = isIgnoringBatteryOptimizations,
                            onAllowBackgroundBattery = onAllowBackgroundBattery,
                            onRequestPermissions = onRequestPermissions,
                            onEnableBluetooth = onEnableBluetooth,
                            onRequestDiscoverable = onRequestDiscoverable,
                            onToggleScan = onToggleScan,
                            onConnectDevice = onConnectDevice,
                            onDisconnectHost = onDisconnectHost,
                            onRefreshBonded = onRefreshBonded,
                        )
                    }

                    if (settings.connectionMode != ConnectionMode.BLUETOOTH) {
                        UdpSection(
                            settings = settings,
                            udpState = udpState,
                            onHostChange = onUdpHostChange,
                            onPortChange = onUdpPortChange,
                            onToggleStreaming = onToggleUdpStreaming,
                        )
                    }

                    WakeOnLanCard(
                        targets = wolTargets,
                        statusMessage = wolStatusMessage,
                        onWakeTarget = onWakeWolTarget,
                        onAddTarget = onAddWolTarget,
                        onDeleteTarget = onDeleteWolTarget,
                    )

                    ProductivitySettingsCard(
                        settings = settings,
                        customShortcuts = customShortcuts,
                        onPasteDelayChange = onPasteDelayChange,
                        onPresenterVolumeKeysChange = onPresenterVolumeKeysChange,
                        onSaveCustomShortcut = onSaveCustomShortcut,
                    )

                    GamepadProSettingsCard(
                        settings = settings,
                        layoutProfile = layoutProfile,
                        customProfiles = customProfiles,
                        macro1 = macro1,
                        macro2 = macro2,
                        onOpenLayoutEditor = onOpenLayoutEditor,
                        onSelectLayoutProfile = onSelectLayoutProfile,
                        onSaveCustomProfile = onSaveCustomProfile,
                        onDeleteCustomProfile = onDeleteCustomProfile,
                        onMirrorLayoutChange = onMirrorLayoutChange,
                        onVolumeKeyMappingChange = onVolumeKeyMappingChange,
                        onFloatingSticksChange = onFloatingSticksChange,
                        onEdgeGuardMarginChange = onEdgeGuardMarginChange,
                        onSensitivityCurveChange = onSensitivityCurveChange,
                        onGyroStickModeChange = onGyroStickModeChange,
                        onGyroSensitivityChange = onGyroSensitivityChange,
                        onGyroOnlyWhileLtChange = onGyroOnlyWhileLtChange,
                        onTriggerHoldChange = onTriggerHoldChange,
                        onTurboEnabledChange = onTurboEnabledChange,
                        onTurboRateChange = onTurboRateChange,
                        onToggleTurboButton = onToggleTurboButton,
                        onToggleMacroVisibility = onToggleMacroVisibility,
                        onRecordMacro = onRecordMacro,
                        onClearMacro = onClearMacro,
                        onRumbleEnabledChange = onRumbleEnabledChange,
                    )

                    ControllerOptionsSection(
                        settings = settings,
                        btState = btState,
                        onOrientationModeChange = onOrientationModeChange,
                        onAppLanguageChange = onAppLanguageChange,
                        onOledTimeoutChange = onOledTimeoutChange,
                        onMappingProfileChange = onMappingProfileChange,
                        onAnalogTriggersChange = onAnalogTriggersChange,
                        onHapticsChange = onHapticsChange,
                        onDeadzoneChange = onDeadzoneChange,
                        onRemoteBackAsEscapeChange = onRemoteBackAsEscapeChange,
                        onMouseSensitivityChange = onMouseSensitivityChange,
                        onShowLiveDebugChange = onShowLiveDebugChange,
                    )

                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }
}

@Composable
private fun DrawerHeader(
    btState: BluetoothUiState,
    udpState: UdpUiState,
    onDismiss: () -> Unit,
) {
    val dotColor = when {
        btState.connectionState == HidConnectionState.CONNECTED || udpState.isReachable ->
            OledColors.StatusConnected
        btState.connectionState == HidConnectionState.WAITING_FOR_HOST ||
            btState.connectionState == HidConnectionState.CONNECTING ||
            udpState.isStreaming -> OledColors.StatusWaiting
        btState.connectionState == HidConnectionState.ERROR ||
            btState.connectionState == HidConnectionState.PERMISSIONS_REQUIRED -> OledColors.StatusError
        else -> OledColors.StatusIdle
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
            Text(
                text = appStr(R.string.settings_title),
                color = OledColors.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
            )
        }
        IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
            Icon(
                imageVector = Icons.Outlined.Close,
                contentDescription = appStr(R.string.cd_close_settings),
                tint = OledColors.White,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun ControllerModeSelectorSection(
    selected: ControllerMode,
    onSelect: (ControllerMode) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(
            text = appStr(R.string.active_mode_title),
            color = OledColors.TextSecondary,
            fontSize = 10.sp,
            letterSpacing = 0.8.sp,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(OledColors.Black)
                .border(1.dp, OledColors.OutlineSubtle, RoundedCornerShape(10.dp))
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            ControllerMode.entries.forEach { mode ->
                val isSelected = mode == selected
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(7.dp))
                        .background(if (isSelected) OledColors.FillPressed else Color.Transparent)
                        .border(
                            width = if (isSelected) 1.dp else 0.dp,
                            color = if (isSelected) OledColors.Outline else Color.Transparent,
                            shape = RoundedCornerShape(7.dp),
                        )
                        .clickable { onSelect(mode) }
                        .padding(vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = localizedControllerModeLabel(mode),
                        color = if (isSelected) OledColors.White else OledColors.TextSecondary,
                        fontSize = 10.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun ModeSelectorSection(
    selected: ConnectionMode,
    onSelect: (ConnectionMode) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(OledColors.Black)
            .border(1.dp, OledColors.OutlineSubtle, RoundedCornerShape(10.dp))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        ConnectionMode.entries.forEach { mode ->
            val isSelected = mode == selected
            val labelRes = when (mode) {
                ConnectionMode.BLUETOOTH -> R.string.conn_bluetooth
                ConnectionMode.UDP -> R.string.conn_udp
                ConnectionMode.BOTH -> R.string.conn_both
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(7.dp))
                    .background(if (isSelected) OledColors.FillPressed else Color.Transparent)
                    .border(
                        width = if (isSelected) 1.dp else 0.dp,
                        color = if (isSelected) OledColors.Outline else Color.Transparent,
                        shape = RoundedCornerShape(7.dp),
                    )
                    .clickable { onSelect(mode) }
                    .padding(vertical = 7.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = appStr(labelRes),
                    color = if (isSelected) OledColors.White else OledColors.TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun BluetoothSection(
    btState: BluetoothUiState,
    selectedHidProfileMode: HidProfileMode,
    onHidProfileModeChange: (HidProfileMode) -> Unit,
    autoReconnectEnabled: Boolean,
    onAutoReconnectChange: (Boolean) -> Unit,
    keepConnectedEnabled: Boolean,
    onKeepConnectedChange: (Boolean) -> Unit,
    isIgnoringBatteryOptimizations: Boolean,
    onAllowBackgroundBattery: () -> Unit,
    onRequestPermissions: () -> Unit,
    onEnableBluetooth: () -> Unit,
    onRequestDiscoverable: () -> Unit,
    onToggleScan: () -> Unit,
    onConnectDevice: (String) -> Unit,
    onDisconnectHost: () -> Unit,
    onRefreshBonded: () -> Unit,
) {
    SectionCard(title = appStr(R.string.bt_section_title), icon = {
        Icon(Icons.Outlined.Bluetooth, null, tint = OledColors.White, modifier = Modifier.size(16.dp))
    }) {
        Text(
            text = btState.statusMessage,
            color = OledColors.TextSecondary,
            fontSize = 12.sp,
        )
        // 1-line live diagnostic bar for Google TV / Android TV troubleshooting
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(6.dp))
                .background(OledColors.Black)
                .border(1.dp, OledColors.OutlineSubtle, RoundedCornerShape(6.dp))
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 5.dp),
        ) {
            Text(
                text = btState.diagnosticLine(),
                color = when (btState.registrationStatus) {
                    "OK" -> OledColors.StatusConnected
                    "FAIL" -> OledColors.StatusError
                    else -> OledColors.StatusWaiting
                },
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                softWrap = false,
            )
        }
        if (btState.connectedDevice != null || btState.reportsSent > 0) {
            Text(
                text = appStr(R.string.bt_reports_stats, btState.reportRateHz, btState.reportsSent),
                color = OledColors.StatusConnected,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = appStr(R.string.hid_profile_mode_title),
                color = OledColors.TextSecondary,
                fontSize = 10.sp,
                letterSpacing = 0.6.sp,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(OledColors.Black)
                    .border(1.dp, OledColors.OutlineSubtle, RoundedCornerShape(8.dp))
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                HidProfileMode.entries.forEach { mode ->
                    val isSelected = mode == selectedHidProfileMode
                    val labelRes = when (mode) {
                        HidProfileMode.COMPOSITE_4IN1 -> R.string.hid_profile_composite
                        HidProfileMode.GAMEPAD_ONLY -> R.string.hid_profile_gamepad_only
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (isSelected) OledColors.FillPressed else Color.Transparent)
                            .border(
                                width = if (isSelected) 1.dp else 0.dp,
                                color = if (isSelected) OledColors.Outline else Color.Transparent,
                                shape = RoundedCornerShape(6.dp),
                            )
                            .clickable { onHidProfileModeChange(mode) }
                            .padding(vertical = 6.dp, horizontal = 4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = appStr(labelRes),
                            color = if (isSelected) OledColors.White else OledColors.TextSecondary,
                            fontSize = 10.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Text(
                text = appStr(
                    when (selectedHidProfileMode) {
                        HidProfileMode.COMPOSITE_4IN1 -> R.string.hid_profile_hint_composite
                        HidProfileMode.GAMEPAD_ONLY -> R.string.hid_profile_hint_gamepad_only
                    },
                ),
                color = OledColors.TextSecondary,
                fontSize = 10.sp,
            )
        }

        ToggleRow(
            title = appStr(R.string.bt_keep_bg),
            subtitle = appStr(R.string.bt_keep_bg_sub),
            checked = keepConnectedEnabled,
            onCheckedChange = onKeepConnectedChange,
        )

        CompactOutlinedButton(
            text = appStr(
                if (isIgnoringBatteryOptimizations) R.string.bt_battery_allowed else R.string.bt_battery_allow,
            ),
            onClick = onAllowBackgroundBattery,
            modifier = Modifier.fillMaxWidth(),
        )

        ToggleRow(
            title = appStr(R.string.bt_auto_reconnect),
            subtitle = appStr(R.string.bt_auto_reconnect_sub),
            checked = autoReconnectEnabled,
            onCheckedChange = onAutoReconnectChange,
        )

        Spacer(Modifier.height(2.dp))

        when {
            !btState.isSupported -> {
                Text(appStr(R.string.bt_no_adapter), color = OledColors.StatusError, fontSize = 11.sp)
            }

            !btState.hasPermissions -> {
                CompactPrimaryButton(appStr(R.string.bt_grant_perms), onRequestPermissions)
            }

            !btState.isBluetoothEnabled -> {
                CompactPrimaryButton(appStr(R.string.bt_enable), onEnableBluetooth)
            }

            else -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CompactOutlinedButton(
                        text = appStr(
                            if (btState.isDiscoverable) R.string.bt_discoverable else R.string.bt_discoverable_5m,
                        ),
                        onClick = onRequestDiscoverable,
                        modifier = Modifier.weight(1f),
                    )
                    CompactOutlinedButton(
                        text = appStr(
                            if (btState.isScanning) R.string.bt_scan_stop else R.string.bt_scan_start,
                        ),
                        onClick = onToggleScan,
                        modifier = Modifier.weight(1f),
                    )
                }

                if (btState.connectedDevice != null) {
                    CompactOutlinedButton(
                        text = appStr(R.string.bt_disconnect_name, btState.connectedDevice.name),
                        onClick = onDisconnectHost,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                HorizontalDivider(color = OledColors.OutlineSubtle)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = appStr(R.string.bt_paired_hosts, btState.bondedDevices.size),
                        color = OledColors.TextSecondary,
                        fontSize = 10.sp,
                        letterSpacing = 0.8.sp,
                    )
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = null,
                        tint = OledColors.TextSecondary,
                        modifier = Modifier
                            .size(16.dp)
                            .clickable(onClick = onRefreshBonded),
                    )
                }

                if (btState.bondedDevices.isEmpty()) {
                    Text(
                        text = appStr(R.string.bt_paired_hint),
                        color = OledColors.TextSecondary,
                        fontSize = 11.sp,
                    )
                } else {
                    val disconnectLabel = appStr(R.string.bt_disconnect)
                    val connectLabel = appStr(R.string.bt_connect)
                    btState.bondedDevices.forEach { device ->
                        DeviceRow(
                            device = device,
                            actionLabel = if (device.isConnected) disconnectLabel else connectLabel,
                            onAction = {
                                if (device.isConnected) onDisconnectHost()
                                else onConnectDevice(device.address)
                            },
                        )
                    }
                }

                if (btState.discoveredDevices.isNotEmpty() || btState.isScanning) {
                    HorizontalDivider(color = OledColors.OutlineSubtle)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            Icons.AutoMirrored.Outlined.BluetoothSearching,
                            null,
                            tint = OledColors.TextSecondary,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = appStr(
                                if (btState.isScanning) R.string.bt_scanning else R.string.bt_nearby,
                            ),
                            color = OledColors.TextSecondary,
                            fontSize = 10.sp,
                            letterSpacing = 0.8.sp,
                        )
                    }
                    val pairLabel = appStr(R.string.bt_pair)
                    btState.discoveredDevices.forEach { device ->
                        DeviceRow(
                            device = device,
                            actionLabel = pairLabel,
                            onAction = { onConnectDevice(device.address) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DeviceRow(
    device: BluetoothDeviceInfo,
    actionLabel: String,
    onAction: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(OledColors.Black)
            .border(
                width = 1.dp,
                color = if (device.isConnected) OledColors.StatusConnected else OledColors.OutlineSubtle,
                shape = RoundedCornerShape(8.dp),
            )
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = device.name,
                color = OledColors.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = device.address,
                color = OledColors.TextSecondary,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = actionLabel,
            color = if (device.isConnected) OledColors.StatusConnected else OledColors.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .border(1.dp, OledColors.Outline, RoundedCornerShape(6.dp))
                .clickable(onClick = onAction)
                .padding(horizontal = 9.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun UdpSection(
    settings: GamepadSettings,
    udpState: UdpUiState,
    onHostChange: (String) -> Unit,
    onPortChange: (String) -> Unit,
    onToggleStreaming: () -> Unit,
) {
    SectionCard(title = appStr(R.string.udp_section_title), icon = {
        Icon(Icons.Outlined.Wifi, null, tint = OledColors.White, modifier = Modifier.size(16.dp))
    }) {
        Text(
            text = udpState.statusMessage,
            color = if (udpState.isReachable) OledColors.StatusConnected else OledColors.TextSecondary,
            fontSize = 11.sp,
        )
        if (udpState.isStreaming) {
            Text(
                text = appStr(R.string.udp_stats, udpState.sendRateHz, udpState.packetsSent),
                color = OledColors.TextSecondary,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
            )
        }

        val textFieldColors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = OledColors.White,
            unfocusedBorderColor = OledColors.Outline,
            focusedTextColor = OledColors.White,
            unfocusedTextColor = OledColors.White,
            cursorColor = OledColors.White,
            focusedLabelColor = OledColors.White,
            unfocusedLabelColor = OledColors.TextSecondary,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = settings.udpHost,
                onValueChange = onHostChange,
                label = { Text(appStr(R.string.udp_pc_ip), fontSize = 11.sp) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                colors = textFieldColors,
                modifier = Modifier.weight(2f),
            )
            OutlinedTextField(
                value = settings.udpPort,
                onValueChange = onPortChange,
                label = { Text(appStr(R.string.udp_port), fontSize = 11.sp) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                colors = textFieldColors,
                modifier = Modifier.weight(1f),
            )
        }

        CompactPrimaryButton(
            text = appStr(if (udpState.isStreaming) R.string.udp_stop else R.string.udp_start),
            onClick = onToggleStreaming,
        )

        Text(
            text = appStr(R.string.udp_hint),
            color = OledColors.TextSecondary,
            fontSize = 10.sp,
        )
    }
}

@Composable
private fun ControllerOptionsSection(
    settings: GamepadSettings,
    btState: BluetoothUiState,
    onOrientationModeChange: (OrientationMode) -> Unit,
    onAppLanguageChange: (AppLanguage) -> Unit,
    onOledTimeoutChange: (OledTimeout) -> Unit,
    onMappingProfileChange: (ButtonMappingProfile) -> Unit,
    onAnalogTriggersChange: (Boolean) -> Unit,
    onHapticsChange: (Boolean) -> Unit,
    onDeadzoneChange: (Float) -> Unit,
    onRemoteBackAsEscapeChange: (Boolean) -> Unit,
    onMouseSensitivityChange: (Float) -> Unit,
    onShowLiveDebugChange: (Boolean) -> Unit,
) {
    SectionCard(title = appStr(R.string.tuning_section_title)) {
        // In-app Language selector (System / العربية / English)
        Text(appStr(R.string.lang_section_title), color = OledColors.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(OledColors.Black)
                .border(1.dp, OledColors.OutlineSubtle, RoundedCornerShape(8.dp))
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            AppLanguage.entries.forEach { lang ->
                val selected = lang == settings.appLanguage
                val labelRes = when (lang) {
                    AppLanguage.SYSTEM -> R.string.lang_system
                    AppLanguage.ARABIC -> R.string.lang_arabic
                    AppLanguage.ENGLISH -> R.string.lang_english
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (selected) OledColors.FillPressed else Color.Transparent)
                        .border(
                            width = if (selected) 1.dp else 0.dp,
                            color = if (selected) OledColors.Outline else Color.Transparent,
                            shape = RoundedCornerShape(6.dp),
                        )
                        .clickable { onAppLanguageChange(lang) }
                        .padding(vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = appStr(labelRes),
                        color = if (selected) OledColors.White else OledColors.TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    )
                }
            }
        }
        Text(
            text = appStr(R.string.lang_hint),
            color = OledColors.TextSecondary,
            fontSize = 10.sp,
        )

        HorizontalDivider(color = OledColors.OutlineSubtle)

        // OLED Burn-In Auto-Blackout timeout
        Text(appStr(R.string.oled_protection_title), color = OledColors.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(OledColors.Black)
                .border(1.dp, OledColors.OutlineSubtle, RoundedCornerShape(8.dp))
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            OledTimeout.entries.forEach { timeout ->
                val selected = timeout == settings.oledTimeout
                val labelRes = when (timeout) {
                    OledTimeout.OFF -> R.string.oled_timeout_off
                    OledTimeout.SEC_30 -> R.string.oled_timeout_30s
                    OledTimeout.SEC_60 -> R.string.oled_timeout_60s
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (selected) OledColors.FillPressed else Color.Transparent)
                        .border(
                            width = if (selected) 1.dp else 0.dp,
                            color = if (selected) OledColors.Outline else Color.Transparent,
                            shape = RoundedCornerShape(6.dp),
                        )
                        .clickable { onOledTimeoutChange(timeout) }
                        .padding(vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = appStr(labelRes),
                        color = if (selected) OledColors.White else OledColors.TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    )
                }
            }
        }
        Text(
            text = appStr(R.string.oled_protection_sub),
            color = OledColors.TextSecondary,
            fontSize = 10.sp,
        )

        HorizontalDivider(color = OledColors.OutlineSubtle)

        // Screen orientation mode override
        Text(appStr(R.string.tuning_orientation), color = OledColors.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(OledColors.Black)
                .border(1.dp, OledColors.OutlineSubtle, RoundedCornerShape(8.dp))
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            OrientationMode.entries.forEach { mode ->
                val selected = mode == settings.orientationMode
                val labelRes = when (mode) {
                    OrientationMode.AUTO -> R.string.orient_auto
                    OrientationMode.LANDSCAPE -> R.string.orient_landscape
                    OrientationMode.PORTRAIT -> R.string.orient_portrait
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (selected) OledColors.FillPressed else Color.Transparent)
                        .border(
                            width = if (selected) 1.dp else 0.dp,
                            color = if (selected) OledColors.Outline else Color.Transparent,
                            shape = RoundedCornerShape(6.dp),
                        )
                        .clickable { onOrientationModeChange(mode) }
                        .padding(vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = appStr(labelRes),
                        color = if (selected) OledColors.White else OledColors.TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    )
                }
            }
        }
        Text(
            text = appStr(R.string.tuning_orientation_sub),
            color = OledColors.TextSecondary,
            fontSize = 10.sp,
        )

        HorizontalDivider(color = OledColors.OutlineSubtle)

        ToggleRow(
            title = appStr(R.string.tuning_remote_back),
            subtitle = appStr(R.string.tuning_remote_back_sub),
            checked = settings.remoteBackAsEscape,
            onCheckedChange = onRemoteBackAsEscapeChange,
        )

        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(appStr(R.string.tuning_mouse_sens), color = OledColors.White, fontSize = 12.sp)
                Text(
                    text = "${"%.1f".format(settings.mouseSensitivity)}x",
                    color = OledColors.TextSecondary,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }
            Slider(
                value = settings.mouseSensitivity,
                onValueChange = onMouseSensitivityChange,
                valueRange = 0.4f..3.5f,
                colors = SliderDefaults.colors(
                    thumbColor = OledColors.White,
                    activeTrackColor = OledColors.White,
                    inactiveTrackColor = OledColors.OutlineSubtle,
                ),
            )
        }

        HorizontalDivider(color = OledColors.OutlineSubtle)

        // Button mapping profile selector
        Text(appStr(R.string.tuning_button_profile), color = OledColors.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            ButtonMappingProfile.entries.forEach { profile ->
                val selected = profile == settings.mappingProfile
                val nameRes = when (profile) {
                    ButtonMappingProfile.ANDROID_LINUX_STANDARD -> R.string.profile_standard_name
                    ButtonMappingProfile.COMPACT_SEQUENTIAL -> R.string.profile_compact_name
                }
                val descRes = when (profile) {
                    ButtonMappingProfile.ANDROID_LINUX_STANDARD -> R.string.profile_standard_desc
                    ButtonMappingProfile.COMPACT_SEQUENTIAL -> R.string.profile_compact_desc
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (selected) OledColors.FillPressed else OledColors.Black)
                        .border(
                            1.dp,
                            if (selected) OledColors.White else OledColors.OutlineSubtle,
                            RoundedCornerShape(8.dp),
                        )
                        .clickable { onMappingProfileChange(profile) }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(appStr(nameRes), color = OledColors.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        Text(appStr(descRes), color = OledColors.TextSecondary, fontSize = 10.sp)
                    }
                }
            }
        }

        HorizontalDivider(color = OledColors.OutlineSubtle)

        ToggleRow(
            title = appStr(R.string.tuning_analog_triggers),
            subtitle = appStr(R.string.tuning_analog_triggers_sub),
            checked = settings.analogTriggersEnabled,
            onCheckedChange = onAnalogTriggersChange,
        )

        ToggleRow(
            title = appStr(R.string.tuning_haptics),
            subtitle = appStr(R.string.tuning_haptics_sub),
            checked = settings.hapticsEnabled,
            onCheckedChange = onHapticsChange,
        )

        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(appStr(R.string.tuning_deadzone), color = OledColors.White, fontSize = 12.sp)
                Text(
                    text = "${(settings.deadzone * 100f).roundToInt()}%",
                    color = OledColors.TextSecondary,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }
            Slider(
                value = settings.deadzone,
                onValueChange = onDeadzoneChange,
                valueRange = 0f..0.35f,
                colors = SliderDefaults.colors(
                    thumbColor = OledColors.White,
                    activeTrackColor = OledColors.White,
                    inactiveTrackColor = OledColors.OutlineSubtle,
                ),
            )
        }

        ToggleRow(
            title = appStr(R.string.tuning_debug),
            subtitle = appStr(R.string.tuning_debug_sub),
            checked = settings.showLiveDebug,
            onCheckedChange = onShowLiveDebugChange,
        )

        if (settings.showLiveDebug) {
            Text(
                text = "HID IN ${btState.lastReportHex}",
                color = OledColors.White,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(OledColors.Black)
                    .border(1.dp, OledColors.OutlineSubtle, RoundedCornerShape(6.dp))
                    .padding(8.dp),
            )
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    icon: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(OledColors.SurfaceElevated)
            .border(1.dp, OledColors.OutlineSubtle, RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (icon != null) icon()
            Text(
                text = title,
                color = OledColors.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.9.sp,
            )
        }
        content()
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, color = OledColors.White, fontSize = 12.sp)
            Text(subtitle, color = OledColors.TextSecondary, fontSize = 10.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = OledColors.Black,
                checkedTrackColor = OledColors.White,
                uncheckedThumbColor = OledColors.TextSecondary,
                uncheckedTrackColor = OledColors.Black,
                uncheckedBorderColor = OledColors.Outline,
            ),
        )
    }
}

@Composable
private fun CompactPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth(),
) {
    Button(
        onClick = onClick,
        modifier = modifier.height(36.dp),
        shape = RoundedCornerShape(8.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = OledColors.White,
            contentColor = OledColors.Black,
        ),
    ) {
        Text(text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun CompactOutlinedButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.height(34.dp),
        shape = RoundedCornerShape(8.dp),
        border = ButtonDefaults.outlinedButtonBorder(enabled = true).copy(
            brush = SolidColor(OledColors.Outline),
        ),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = OledColors.White),
    ) {
        Text(text, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
