package com.gamepad.hid.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gamepad.hid.R
import com.gamepad.hid.bluetooth.BluetoothDeviceInfo
import com.gamepad.hid.ui.theme.OledColors

/**
 * Slim 1-tap horizontal quick-switch host strip for Portrait modes (Remote, Mouse, Keyboard, Presenter).
 */
@Composable
fun QuickDeviceBar(
    devices: List<BluetoothDeviceInfo>,
    onConnectDevice: (String) -> Unit,
    onDisconnectHost: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Outlined.Bluetooth,
            contentDescription = stringResource(R.string.quick_hosts_title),
            tint = OledColors.TextSecondary,
            modifier = Modifier.size(14.dp),
        )
        if (devices.isEmpty()) {
            Text(
                text = stringResource(R.string.quick_hosts_none),
                color = OledColors.TextSecondary,
                fontSize = 10.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .border(1.dp, OledColors.OutlineSubtle, RoundedCornerShape(10.dp))
                    .clickable(onClick = onOpenSettings)
                    .padding(horizontal = 9.dp, vertical = 4.dp),
            )
        } else {
            devices.forEach { device ->
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (device.isConnected) OledColors.FillPressed else OledColors.Black)
                        .border(
                            width = 1.dp,
                            color = if (device.isConnected) OledColors.StatusConnected else OledColors.OutlineSubtle,
                            shape = RoundedCornerShape(10.dp),
                        )
                        .clickable {
                            if (device.isConnected) onDisconnectHost() else onConnectDevice(device.address)
                        }
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(
                                if (device.isConnected) OledColors.StatusConnected else OledColors.StatusIdle,
                            ),
                    )
                    Text(
                        text = device.name,
                        color = if (device.isConnected) OledColors.White else OledColors.TextSecondary,
                        fontSize = 10.sp,
                        fontWeight = if (device.isConnected) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * Compact OLED quick-switch sheet opened by tapping the connection dot in Gamepad mode
 * so users can swap between recently paired HID hosts (TV Box, PC) in 1 tap.
 */
@Composable
fun QuickDeviceSheetOverlay(
    visible: Boolean,
    devices: List<BluetoothDeviceInfo>,
    onConnectDevice: (String) -> Unit,
    onDisconnectHost: () -> Unit,
    onOpenFullSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.6f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .padding(top = 24.dp, start = 16.dp, end = 16.dp)
                    .width(340.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(OledColors.Surface)
                    .border(1.dp, OledColors.Outline, RoundedCornerShape(16.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    )
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Bluetooth,
                            contentDescription = null,
                            tint = OledColors.White,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = stringResource(R.string.quick_hosts_title),
                            color = OledColors.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                        )
                    }
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.cd_close_settings),
                        tint = OledColors.TextSecondary,
                        modifier = Modifier
                            .size(18.dp)
                            .clickable(onClick = onDismiss),
                    )
                }

                if (devices.isEmpty()) {
                    Text(
                        text = stringResource(R.string.quick_hosts_empty),
                        color = OledColors.TextSecondary,
                        fontSize = 11.sp,
                    )
                } else {
                    devices.forEach { device ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(OledColors.Black)
                                .border(
                                    width = 1.dp,
                                    color = if (device.isConnected) OledColors.StatusConnected else OledColors.OutlineSubtle,
                                    shape = RoundedCornerShape(10.dp),
                                )
                                .clickable {
                                    if (device.isConnected) onDisconnectHost()
                                    else onConnectDevice(device.address)
                                    onDismiss()
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (device.isConnected) OledColors.StatusConnected else OledColors.StatusIdle,
                                        ),
                                )
                                Column {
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
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(
                                    if (device.isConnected) R.string.bt_disconnect else R.string.bt_connect,
                                ),
                                color = if (device.isConnected) OledColors.StatusConnected else OledColors.White,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(2.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(9.dp))
                        .background(OledColors.SurfaceElevated)
                        .border(1.dp, OledColors.OutlineSubtle, RoundedCornerShape(9.dp))
                        .clickable {
                            onDismiss()
                            onOpenFullSettings()
                        }
                        .padding(vertical = 7.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Settings,
                        contentDescription = null,
                        tint = OledColors.TextSecondary,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.quick_hosts_open_settings),
                        color = OledColors.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }
}
