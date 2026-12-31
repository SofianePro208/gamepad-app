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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gamepad.hid.R
import com.gamepad.hid.hid.ControlId
import com.gamepad.hid.hid.ControlPlacement
import com.gamepad.hid.hid.GamepadLayoutProfile
import com.gamepad.hid.hid.GamepadPresets
import com.gamepad.hid.ui.theme.OledColors
import kotlin.math.roundToInt

@Composable
internal fun localizedPresetName(name: String): String = when (name.lowercase()) {
    "default" -> stringResource(R.string.preset_default)
    "football" -> stringResource(R.string.preset_football)
    "racing" -> stringResource(R.string.preset_racing)
    "retro" -> stringResource(R.string.preset_retro)
    else -> name
}

/**
 * Compact translucent OLED floating toolbar displayed while editing the Gamepad layout.
 * Lets users adjust size, opacity, visibility, presets, mirroring, and save/reset cleanly.
 */
@Composable
fun LayoutEditorToolbar(
    profile: GamepadLayoutProfile,
    selectedControl: ControlId?,
    mirrorLayout: Boolean,
    onSelectPreset: (GamepadLayoutProfile) -> Unit,
    onToggleMirror: () -> Unit,
    onUpdatePlacement: (ControlId, ControlPlacement) -> Unit,
    onSaveCustomProfile: () -> Unit,
    onResetDefault: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(OledColors.Surface.copy(alpha = 0.94f))
            .border(1.dp, OledColors.Outline, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // Row 1: Presets, Mirror, Save, Reset, Done
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.editor_title),
                color = OledColors.StatusConnected,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.9.sp,
                modifier = Modifier.padding(end = 4.dp),
            )
            GamepadPresets.ALL.forEach { preset ->
                val isCurrent = profile.name.equals(preset.name, ignoreCase = true)
                EditorChip(
                    label = localizedPresetName(preset.name),
                    selected = isCurrent,
                    onClick = { onSelectPreset(preset) },
                )
            }
            EditorChip(
                label = stringResource(if (mirrorLayout) R.string.editor_mirrored else R.string.editor_mirror),
                selected = mirrorLayout,
                onClick = onToggleMirror,
            )
            EditorChip(label = stringResource(R.string.btn_save), selected = false, onClick = onSaveCustomProfile)
            EditorChip(label = stringResource(R.string.btn_reset), selected = false, onClick = onResetDefault)
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(OledColors.White)
                    .clickable(onClick = onDone)
                    .padding(horizontal = 12.dp, vertical = 5.dp),
            ) {
                Text(stringResource(R.string.btn_done), color = OledColors.Black, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }

        // Row 2: Selected control sliders (Size, Opacity, Show/Hide)
        if (selectedControl != null) {
            val p = profile.placementFor(selectedControl)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = selectedControl.label,
                    color = OledColors.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.width(58.dp),
                )

                Text(
                    text = "SZ ${(p.scale * 100f).roundToInt()}%",
                    color = OledColors.TextSecondary,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                )
                Slider(
                    value = p.scale,
                    onValueChange = { onUpdatePlacement(selectedControl, p.copy(scale = it)) },
                    valueRange = 0.6f..1.6f,
                    modifier = Modifier.weight(1f).height(24.dp),
                    colors = SliderDefaults.colors(
                        thumbColor = OledColors.White,
                        activeTrackColor = OledColors.White,
                        inactiveTrackColor = OledColors.OutlineSubtle,
                    ),
                )

                Text(
                    text = "OP ${(p.alpha * 100f).roundToInt()}%",
                    color = OledColors.TextSecondary,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                )
                Slider(
                    value = p.alpha,
                    onValueChange = { onUpdatePlacement(selectedControl, p.copy(alpha = it)) },
                    valueRange = 0.2f..1.0f,
                    modifier = Modifier.weight(1f).height(24.dp),
                    colors = SliderDefaults.colors(
                        thumbColor = OledColors.White,
                        activeTrackColor = OledColors.White,
                        inactiveTrackColor = OledColors.OutlineSubtle,
                    ),
                )

                EditorChip(
                    label = stringResource(if (p.visible) R.string.btn_hide else R.string.btn_show),
                    selected = !p.visible,
                    onClick = { onUpdatePlacement(selectedControl, p.copy(visible = !p.visible)) },
                )
            }
        } else {
            Text(
                text = stringResource(R.string.editor_hint),
                color = OledColors.TextSecondary,
                fontSize = 10.sp,
            )
        }
    }
}

@Composable
private fun EditorChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) OledColors.FillPressed else OledColors.Black)
            .border(
                width = 1.dp,
                color = if (selected) OledColors.White else OledColors.Outline,
                shape = RoundedCornerShape(8.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 5.dp),
    ) {
        Text(
            text = label,
            color = if (selected) OledColors.White else OledColors.TextSecondary,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
        )
    }
}
