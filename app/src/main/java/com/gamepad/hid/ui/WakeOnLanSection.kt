package com.gamepad.hid.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gamepad.hid.R
import com.gamepad.hid.network.WakeOnLan
import com.gamepad.hid.network.WolTarget
import com.gamepad.hid.ui.theme.OledColors
import java.util.UUID

/**
 * Wake-on-LAN (WoL) PC management card inside ConnectionDrawer.
 * Lets users save multiple PCs (Name, MAC, Broadcast IP, UDP port 9) and send a 102-byte magic packet in 1 tap.
 */
@Composable
fun WakeOnLanCard(
    targets: List<WolTarget>,
    statusMessage: String?,
    onWakeTarget: (WolTarget) -> Unit,
    onAddTarget: (WolTarget) -> Unit,
    onDeleteTarget: (String) -> Unit,
) {
    var nameInput by remember { mutableStateOf("") }
    var macInput by remember { mutableStateOf("") }
    var ipInput by remember { mutableStateOf(WakeOnLan.DEFAULT_BROADCAST_IP) }
    var portInput by remember { mutableStateOf(WakeOnLan.DEFAULT_PORT.toString()) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val invalidMacText = stringResource(R.string.wol_invalid_mac)
    val textFieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = OledColors.White,
        unfocusedBorderColor = OledColors.Outline,
        focusedTextColor = OledColors.White,
        unfocusedTextColor = OledColors.White,
        cursorColor = OledColors.White,
        focusedLabelColor = OledColors.White,
        unfocusedLabelColor = OledColors.TextSecondary,
    )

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
            Icon(
                imageVector = Icons.Outlined.PowerSettingsNew,
                contentDescription = null,
                tint = OledColors.White,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = stringResource(R.string.wol_section_title),
                color = OledColors.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.9.sp,
            )
        }

        Text(
            text = stringResource(R.string.wol_subtitle),
            color = OledColors.TextSecondary,
            fontSize = 10.sp,
        )

        if (!statusMessage.isNullOrBlank()) {
            Text(
                text = statusMessage,
                color = OledColors.StatusConnected,
                fontSize = 11.sp,
            )
        }

        if (targets.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                targets.forEach { target ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(OledColors.Black)
                            .border(1.dp, OledColors.OutlineSubtle, RoundedCornerShape(8.dp))
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = target.name,
                                color = OledColors.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${target.mac} • ${target.broadcastIp}:${target.port}",
                                color = OledColors.TextSecondary,
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(OledColors.White)
                                .clickable { onWakeTarget(target) }
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.wol_wake_btn),
                                color = OledColors.Black,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = stringResource(R.string.btn_delete),
                            tint = OledColors.StatusError,
                            modifier = Modifier
                                .size(18.dp)
                                .clickable { onDeleteTarget(target.id) },
                        )
                    }
                }
            }
            HorizontalDivider(color = OledColors.OutlineSubtle)
        }

        OutlinedTextField(
            value = nameInput,
            onValueChange = { nameInput = it.take(20) },
            label = { Text(stringResource(R.string.wol_pc_name), fontSize = 10.sp) },
            singleLine = true,
            colors = textFieldColors,
            modifier = Modifier.fillMaxWidth(),
        )

        OutlinedTextField(
            value = macInput,
            onValueChange = {
                macInput = it.take(17)
                errorMsg = null
            },
            label = { Text(stringResource(R.string.wol_mac_label), fontSize = 10.sp) },
            placeholder = { Text("AA:BB:CC:DD:EE:FF", fontSize = 11.sp, color = OledColors.TextSecondary) },
            singleLine = true,
            colors = textFieldColors,
            modifier = Modifier.fillMaxWidth(),
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = ipInput,
                onValueChange = { ipInput = it.take(40) },
                label = { Text(stringResource(R.string.wol_broadcast_ip), fontSize = 10.sp) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                colors = textFieldColors,
                modifier = Modifier.weight(2f),
            )
            OutlinedTextField(
                value = portInput,
                onValueChange = { portInput = it.filter { c -> c.isDigit() }.take(5) },
                label = { Text(stringResource(R.string.wol_port), fontSize = 10.sp) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                colors = textFieldColors,
                modifier = Modifier.weight(1f),
            )
        }

        if (errorMsg != null) {
            Text(
                text = errorMsg!!,
                color = OledColors.StatusError,
                fontSize = 10.sp,
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .clip(RoundedCornerShape(8.dp))
                .border(1.dp, OledColors.Outline, RoundedCornerShape(8.dp))
                .clickable {
                    val normalizedMac = WakeOnLan.normalizeMac(macInput)
                    if (normalizedMac == null) {
                        errorMsg = invalidMacText
                        return@clickable
                    }
                    val target = WolTarget(
                        id = UUID.randomUUID().toString(),
                        name = nameInput.trim().ifBlank { "PC ${targets.size + 1}" },
                        mac = normalizedMac,
                        broadcastIp = ipInput.trim().ifBlank { WakeOnLan.DEFAULT_BROADCAST_IP },
                        port = portInput.toIntOrNull()?.coerceIn(1, 65535) ?: WakeOnLan.DEFAULT_PORT,
                    )
                    onAddTarget(target)
                    nameInput = ""
                    macInput = ""
                    errorMsg = null
                },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(R.string.wol_add_pc),
                color = OledColors.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}
