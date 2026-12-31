package com.gamepad.hid.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gamepad.hid.GamepadSettings
import com.gamepad.hid.R
import com.gamepad.hid.hid.CustomShortcut
import com.gamepad.hid.hid.HidModifiers
import com.gamepad.hid.ui.theme.OledColors

private val MODIFIER_OPTIONS = listOf(
    "Ctrl" to HidModifiers.LEFT_CTRL,
    "Shift" to HidModifiers.LEFT_SHIFT,
    "Alt" to HidModifiers.LEFT_ALT,
    "Win" to HidModifiers.LEFT_GUI,
)

/**
 * Settings card for Phase 2 productivity features:
 * - Clipboard / Voice inter-key delay (5–50 ms, default 15 ms)
 * - Presenter volume buttons toggle (Vol+ = Next Slide, Vol− = Prev Slide)
 * - 3 user-customizable shortcut slots (label + modifiers + key)
 */
@Composable
fun ProductivitySettingsCard(
    settings: GamepadSettings,
    customShortcuts: List<CustomShortcut>,
    onPasteDelayChange: (Int) -> Unit,
    onPresenterVolumeKeysChange: (Boolean) -> Unit,
    onSaveCustomShortcut: (CustomShortcut) -> Unit,
) {
    var editingSlot by remember { mutableIntStateOf(1) }
    val activeSlot = customShortcuts.find { it.slot == editingSlot } ?: CustomShortcut(editingSlot, "Custom $editingSlot")

    var labelDraft by remember(editingSlot, activeSlot.label) { mutableStateOf(activeSlot.label) }
    var modsDraft by remember(editingSlot, activeSlot.modifiers) { mutableIntStateOf(activeSlot.modifiers) }
    var keyDraft by remember(editingSlot, activeSlot.keycode) { mutableStateOf(activeSlot.keycode) }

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
            text = stringResource(R.string.prod_section_title),
            color = OledColors.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.9.sp,
        )

        Column {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(stringResource(R.string.prod_key_delay), color = OledColors.White, fontSize = 12.sp)
                Text(
                    text = "${settings.pasteInterKeyDelayMs} ms",
                    color = OledColors.TextSecondary,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }
            Slider(
                value = settings.pasteInterKeyDelayMs.toFloat(),
                onValueChange = { onPasteDelayChange(it.toInt()) },
                valueRange = 5f..50f,
                colors = SliderDefaults.colors(
                    thumbColor = OledColors.White,
                    activeTrackColor = OledColors.White,
                    inactiveTrackColor = OledColors.OutlineSubtle,
                ),
            )
            Text(
                text = stringResource(R.string.prod_key_delay_sub),
                color = OledColors.TextSecondary,
                fontSize = 10.sp,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                Text(stringResource(R.string.prod_presenter_vol), color = OledColors.White, fontSize = 12.sp)
                Text(stringResource(R.string.prod_presenter_vol_sub), color = OledColors.TextSecondary, fontSize = 10.sp)
            }
            Switch(
                checked = settings.presenterVolumeKeys,
                onCheckedChange = onPresenterVolumeKeysChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = OledColors.Black,
                    checkedTrackColor = OledColors.White,
                    uncheckedThumbColor = OledColors.TextSecondary,
                    uncheckedTrackColor = OledColors.Black,
                    uncheckedBorderColor = OledColors.Outline,
                ),
            )
        }

        HorizontalDivider(color = OledColors.OutlineSubtle)

        Text(stringResource(R.string.prod_custom_slots), color = OledColors.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(1, 2, 3).forEach { slot ->
                val slotItem = customShortcuts.find { it.slot == slot }
                SlotChip(
                    label = slotItem?.label?.take(10) ?: "Slot $slot",
                    selected = editingSlot == slot,
                    onClick = { editingSlot = slot },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        OutlinedTextField(
            value = labelDraft,
            onValueChange = { labelDraft = it.take(14) },
            label = { Text(stringResource(R.string.prod_slot_label), fontSize = 10.sp) },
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
            modifier = Modifier.fillMaxWidth(),
        )

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            MODIFIER_OPTIONS.forEach { (name, bit) ->
                val active = (modsDraft and bit) != 0
                SlotChip(
                    label = name,
                    selected = active,
                    onClick = {
                        modsDraft = if (active) modsDraft and bit.inv() else modsDraft or bit
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        Text(stringResource(R.string.prod_slot_key), color = OledColors.TextSecondary, fontSize = 10.sp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            CustomShortcut.KEY_OPTIONS.forEach { option ->
                SlotChip(
                    label = option.label,
                    selected = keyDraft == option.keycode,
                    onClick = { keyDraft = option.keycode },
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(OledColors.White)
                .clickable {
                    onSaveCustomShortcut(
                        CustomShortcut(
                            slot = editingSlot,
                            label = labelDraft.trim().ifBlank { "Custom $editingSlot" },
                            modifiers = modsDraft,
                            keycode = keyDraft,
                        ),
                    )
                }
                .padding(vertical = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(R.string.prod_save_slot, editingSlot),
                color = OledColors.Black,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun SlotChip(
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
