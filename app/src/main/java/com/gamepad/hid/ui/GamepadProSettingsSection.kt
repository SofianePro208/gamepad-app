package com.gamepad.hid.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gamepad.hid.GamepadSettings
import com.gamepad.hid.hid.ControlId
import com.gamepad.hid.hid.GamepadButton
import com.gamepad.hid.hid.GamepadLayoutProfile
import com.gamepad.hid.hid.GamepadMacro
import com.gamepad.hid.hid.GamepadPresets
import com.gamepad.hid.hid.GyroStickMode
import com.gamepad.hid.hid.VolumeKeyMapping
import com.gamepad.hid.ui.theme.OledColors

private val TURBO_ASSIGNABLE_BUTTONS = listOf(
    GamepadButton.A,
    GamepadButton.B,
    GamepadButton.X,
    GamepadButton.Y,
    GamepadButton.LB,
    GamepadButton.RB,
    GamepadButton.LT,
    GamepadButton.RT,
)

/**
 * Modular Gamepad Pro settings card rendered inside [ConnectionDrawerOverlay].
 */
@Composable
fun GamepadProSettingsCard(
    settings: GamepadSettings,
    layoutProfile: GamepadLayoutProfile,
    customProfiles: List<GamepadLayoutProfile>,
    macro1: GamepadMacro,
    macro2: GamepadMacro,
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
) {
    var customNameInput by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(OledColors.SurfaceElevated)
            .border(1.dp, OledColors.OutlineSubtle, RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = "GAMEPAD PRO",
            color = OledColors.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.9.sp,
        )

        // 1. Interactive Layout Editor & Presets
        OutlinedButton(
            onClick = onOpenLayoutEditor,
            modifier = Modifier.fillMaxWidth().height(36.dp),
            shape = RoundedCornerShape(8.dp),
            border = androidx.compose.material3.ButtonDefaults.outlinedButtonBorder(enabled = true)
                .copy(brush = SolidColor(OledColors.White)),
            colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                contentColor = OledColors.White,
            ),
        ) {
            Text("Edit Layout (Drag / Pinch / Hide)", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            GamepadPresets.ALL.forEach { preset ->
                ProChip(
                    label = preset.name,
                    selected = layoutProfile.name.equals(preset.name, ignoreCase = true),
                    onClick = { onSelectLayoutProfile(preset) },
                )
            }
        }

        if (customProfiles.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Custom Profiles", color = OledColors.TextSecondary, fontSize = 10.sp)
                customProfiles.forEach { custom ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        ProChip(
                            label = custom.name,
                            selected = layoutProfile.name.equals(custom.name, ignoreCase = true),
                            onClick = { onSelectLayoutProfile(custom) },
                        )
                        Text(
                            text = "Delete",
                            color = OledColors.StatusError,
                            fontSize = 10.sp,
                            modifier = Modifier
                                .clickable { onDeleteCustomProfile(custom.name) }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = customNameInput,
                onValueChange = { customNameInput = it.take(18) },
                label = { Text("Save Profile Name", fontSize = 10.sp) },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = OledColors.White,
                    unfocusedBorderColor = OledColors.Outline,
                    focusedTextColor = OledColors.White,
                    unfocusedTextColor = OledColors.White,
                    cursorColor = OledColors.White,
                    focusedLabelColor = OledColors.White,
                    unfocusedLabelColor = OledColors.TextSecondary,
                ),
                modifier = Modifier.weight(1f),
            )
            ProChip(
                label = "Save",
                selected = false,
                onClick = {
                    onSaveCustomProfile(customNameInput)
                    customNameInput = ""
                },
            )
        }

        ProToggleRow(
            title = "Mirror / Left-Handed Layout",
            subtitle = "Flips controls horizontally across screen",
            checked = settings.mirrorLayout,
            onCheckedChange = onMirrorLayoutChange,
        )

        HorizontalDivider(color = OledColors.OutlineSubtle)

        // 2. Physical Volume Buttons
        Text("Volume Buttons Mapping", color = OledColors.White, fontSize = 12.sp)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            VolumeKeyMapping.entries.forEach { mapping ->
                ProChip(
                    label = mapping.label,
                    selected = mapping == settings.volumeKeyMapping,
                    onClick = { onVolumeKeyMappingChange(mapping) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Text(settings.volumeKeyMapping.hint, color = OledColors.TextSecondary, fontSize = 10.sp)

        HorizontalDivider(color = OledColors.OutlineSubtle)

        // 3. Floating Analog Sticks & Sensitivity Curve
        ProToggleRow(
            title = "Floating Analog Sticks",
            subtitle = "Stick spawns where thumb touches lower zone",
            checked = settings.floatingSticks,
            onCheckedChange = onFloatingSticksChange,
        )

        Column {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Stick Sensitivity Curve", color = OledColors.White, fontSize = 12.sp)
                Text(
                    text = "${"%.2f".format(settings.sensitivityCurve)} (${curveLabel(settings.sensitivityCurve)})",
                    color = OledColors.TextSecondary,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }
            Slider(
                value = settings.sensitivityCurve,
                onValueChange = onSensitivityCurveChange,
                valueRange = 0.5f..2.5f,
                colors = proSliderColors(),
            )
        }

        HorizontalDivider(color = OledColors.OutlineSubtle)

        // 4. Gyroscope Steering & Aiming
        Text("Gyro Steering / Aiming", color = OledColors.White, fontSize = 12.sp)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            GyroStickMode.entries.forEach { mode ->
                ProChip(
                    label = mode.label,
                    selected = mode == settings.gyroStickMode,
                    onClick = { onGyroStickModeChange(mode) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
        if (settings.gyroStickMode != GyroStickMode.OFF) {
            Column {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Gyro Sensitivity", color = OledColors.White, fontSize = 12.sp)
                    Text(
                        text = "${"%.1f".format(settings.gyroSensitivity)}x",
                        color = OledColors.TextSecondary,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
                Slider(
                    value = settings.gyroSensitivity,
                    onValueChange = onGyroSensitivityChange,
                    valueRange = 0.4f..3.0f,
                    colors = proSliderColors(),
                )
            }
            ProToggleRow(
                title = "Active only while holding LT",
                subtitle = "Great for ADS gyro aiming & brake-assist steering",
                checked = settings.gyroOnlyWhileLtHeld,
                onCheckedChange = onGyroOnlyWhileLtChange,
            )
        }

        HorizontalDivider(color = OledColors.OutlineSubtle)

        // 5. Trigger Hold & Turbo
        ProToggleRow(
            title = "Trigger Hold (Double-Tap Lock)",
            subtitle = "Double-tap LT/RT to lock on; tap once to unlock",
            checked = settings.triggerHoldEnabled,
            onCheckedChange = onTriggerHoldChange,
        )

        ProToggleRow(
            title = "Turbo Mode",
            subtitle = "Pulses assigned held buttons automatically",
            checked = settings.turboEnabled,
            onCheckedChange = onTurboEnabledChange,
        )
        if (settings.turboEnabled) {
            Column {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Turbo Rate", color = OledColors.White, fontSize = 12.sp)
                    Text(
                        text = "${settings.turboRateHz} Hz",
                        color = OledColors.TextSecondary,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
                Slider(
                    value = settings.turboRateHz.toFloat(),
                    onValueChange = { onTurboRateChange(it.toInt()) },
                    valueRange = 5f..20f,
                    steps = 14,
                    colors = proSliderColors(),
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                TURBO_ASSIGNABLE_BUTTONS.forEach { btn ->
                    ProChip(
                        label = btn.label,
                        selected = (settings.turboButtonsMask and btn.stateBit) != 0,
                        onClick = { onToggleTurboButton(btn) },
                    )
                }
            }
        }

        HorizontalDivider(color = OledColors.OutlineSubtle)

        // 6. Programmable Floating Macro Buttons (M1, M2)
        Text("Floating Macros (Hidden by Default)", color = OledColors.White, fontSize = 12.sp)
        MacroSlotRow(
            slot = 1,
            macro = macro1,
            visible = layoutProfile.placementFor(ControlId.MACRO_1).visible,
            onToggleVisible = { onToggleMacroVisibility(1) },
            onRecord = { onRecordMacro(1) },
            onClear = { onClearMacro(1) },
        )
        MacroSlotRow(
            slot = 2,
            macro = macro2,
            visible = layoutProfile.placementFor(ControlId.MACRO_2).visible,
            onToggleVisible = { onToggleMacroVisibility(2) },
            onRecord = { onRecordMacro(2) },
            onClear = { onClearMacro(2) },
        )

        HorizontalDivider(color = OledColors.OutlineSubtle)

        // 7. Wi-Fi XInput Rumble Feedback
        ProToggleRow(
            title = "Real Game Rumble (Wi-Fi Mode)",
            subtitle = "Proportional vibration from PC XInput motors",
            checked = settings.rumbleEnabled,
            onCheckedChange = onRumbleEnabledChange,
        )
        Spacer(Modifier.height(2.dp))
    }
}

@Composable
private fun MacroSlotRow(
    slot: Int,
    macro: GamepadMacro,
    visible: Boolean,
    onToggleVisible: () -> Unit,
    onRecord: () -> Unit,
    onClear: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text("M$slot", color = OledColors.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Text(
                text = if (macro.steps.isEmpty()) "Empty" else "${macro.steps.size} steps • ${macro.totalDurationMs()} ms",
                color = OledColors.TextSecondary,
                fontSize = 10.sp,
            )
        }
        ProChip(label = if (visible) "Hide" else "Show", selected = visible, onClick = onToggleVisible)
        ProChip(label = "Rec", selected = false, onClick = onRecord)
        if (macro.steps.isNotEmpty()) {
            ProChip(label = "Clear", selected = false, onClick = onClear)
        }
    }
}

@Composable
private fun ProChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(7.dp))
            .background(if (selected) OledColors.FillPressed else OledColors.Black)
            .border(
                width = 1.dp,
                color = if (selected) OledColors.White else OledColors.Outline,
                shape = RoundedCornerShape(7.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (selected) OledColors.White else OledColors.TextSecondary,
            fontSize = 10.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
        )
    }
}

@Composable
private fun ProToggleRow(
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
private fun proSliderColors() = SliderDefaults.colors(
    thumbColor = OledColors.White,
    activeTrackColor = OledColors.White,
    inactiveTrackColor = OledColors.OutlineSubtle,
)

private fun curveLabel(curve: Float): String = when {
    curve < 0.9f -> "Fast"
    curve > 1.15f -> "Precise"
    else -> "Linear"
}
