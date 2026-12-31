package com.gamepad.hid.ui

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gamepad.hid.R
import com.gamepad.hid.hid.CustomShortcut
import com.gamepad.hid.hid.HidKeycodes
import com.gamepad.hid.hid.HidModifiers
import com.gamepad.hid.hid.ProductivityShortcuts
import com.gamepad.hid.ui.theme.OledColors

private sealed interface QuickBarAction {
    data class Key(
        val label: String,
        val labelRes: Int? = null,
        val modifiers: Int,
        val keycode: Byte,
    ) : QuickBarAction

    data class Consumer(
        val labelRes: Int,
        val usage: Int,
    ) : QuickBarAction
}

private val BUILT_IN_SHORTCUTS: List<QuickBarAction> = listOf(
    QuickBarAction.Key("Lock PC", R.string.sc_lock_pc, ProductivityShortcuts.LOCK_PC.modifiers, ProductivityShortcuts.LOCK_PC.keycode),
    QuickBarAction.Key("Shot", R.string.sc_shot, ProductivityShortcuts.SCREENSHOT_SNIP.modifiers, ProductivityShortcuts.SCREENSHOT_SNIP.keycode),
    QuickBarAction.Key("PrtSc", null, ProductivityShortcuts.PRINT_SCREEN.modifiers, ProductivityShortcuts.PRINT_SCREEN.keycode),
    QuickBarAction.Key("Alt+Tab", null, ProductivityShortcuts.SWITCH_WINDOW.modifiers, ProductivityShortcuts.SWITCH_WINDOW.keycode),
    QuickBarAction.Consumer(R.string.sc_sys_mute, ProductivityShortcuts.SYSTEM_MUTE_CONSUMER),
    QuickBarAction.Key("Mic Mute", R.string.sc_mic_mute, ProductivityShortcuts.MUTE_MIC.modifiers, ProductivityShortcuts.MUTE_MIC.keycode),
    QuickBarAction.Key("Esc", null, HidModifiers.NONE, HidKeycodes.ESCAPE),
    QuickBarAction.Key("Tab", null, HidModifiers.NONE, HidKeycodes.TAB),
    QuickBarAction.Key("Win", null, HidModifiers.LEFT_GUI, HidKeycodes.NONE),
    QuickBarAction.Key("Alt+Shift", null, HidModifiers.LEFT_ALT or HidModifiers.LEFT_SHIFT, HidKeycodes.NONE),
    QuickBarAction.Key("Win+Space", null, HidModifiers.LEFT_GUI, HidKeycodes.SPACE),
    QuickBarAction.Key("Ctrl+C", null, HidModifiers.LEFT_CTRL, HidKeycodes.C),
    QuickBarAction.Key("Ctrl+V", null, HidModifiers.LEFT_CTRL, HidKeycodes.V),
    QuickBarAction.Key("Ctrl+Z", null, HidModifiers.LEFT_CTRL, HidKeycodes.Z),
    QuickBarAction.Key("Del", null, HidModifiers.NONE, HidKeycodes.DELETE),
    QuickBarAction.Key("Alt+F4", null, HidModifiers.LEFT_ALT, HidKeycodes.F4),
    QuickBarAction.Key("←", null, HidModifiers.NONE, HidKeycodes.LEFT_ARROW),
    QuickBarAction.Key("↑", null, HidModifiers.NONE, HidKeycodes.UP_ARROW),
    QuickBarAction.Key("↓", null, HidModifiers.NONE, HidKeycodes.DOWN_ARROW),
    QuickBarAction.Key("→", null, HidModifiers.NONE, HidKeycodes.RIGHT_ARROW),
)

/**
 * Shared OLED productivity action row (Clipboard Paste + Voice Mic) plus scrollable
 * PC/TV quick shortcuts including the 3 user-customizable shortcut slots.
 */
@Composable
fun ProductivityToolsBar(
    customShortcuts: List<CustomShortcut>,
    hapticsEnabled: Boolean,
    onPasteClipboard: () -> Unit,
    onVoiceInput: () -> Unit,
    onSendShortcut: (label: String, modifiers: Int, keycode: Byte) -> Unit,
    onSendConsumerTap: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current

    fun haptic() {
        if (hapticsEnabled) {
            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 1-tap Clipboard-to-HID Instant Paste
        Row(
            modifier = Modifier
                .height(38.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(OledColors.SurfaceElevated)
                .border(1.dp, OledColors.OutlinePressed, RoundedCornerShape(10.dp))
                .clickable {
                    haptic()
                    onPasteClipboard()
                }
                .padding(horizontal = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.ContentPaste,
                contentDescription = stringResource(R.string.quick_paste),
                tint = OledColors.White,
                modifier = Modifier.size(15.dp),
            )
            Text(stringResource(R.string.quick_paste), color = OledColors.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }

        // 1-tap Voice-to-HID Speech Input
        Row(
            modifier = Modifier
                .height(38.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(OledColors.SurfaceElevated)
                .border(1.dp, OledColors.OutlinePressed, RoundedCornerShape(10.dp))
                .clickable {
                    haptic()
                    onVoiceInput()
                }
                .padding(horizontal = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.Mic,
                contentDescription = stringResource(R.string.quick_voice),
                tint = OledColors.White,
                modifier = Modifier.size(16.dp),
            )
            Text(stringResource(R.string.quick_voice), color = OledColors.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }

        // 3 user-customizable shortcut slots (highlighted subtly when configured)
        for (custom in customShortcuts) {
            if (!custom.isConfigured) continue
            Box(
                modifier = Modifier
                    .height(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(OledColors.Black)
                    .border(1.dp, OledColors.StatusConnected.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
                    .clickable {
                        haptic()
                        onSendShortcut(custom.label, custom.modifiers, custom.keycode)
                    }
                    .padding(horizontal = 11.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = custom.label,
                    color = OledColors.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
        }

        // Built-in PC / TV shortcuts
        for (action in BUILT_IN_SHORTCUTS) {
            val label = when (action) {
                is QuickBarAction.Key -> action.labelRes?.let { stringResource(it) } ?: action.label
                is QuickBarAction.Consumer -> stringResource(action.labelRes)
            }
            Box(
                modifier = Modifier
                    .height(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(OledColors.Black)
                    .border(1.dp, OledColors.Outline, RoundedCornerShape(10.dp))
                    .clickable {
                        haptic()
                        when (action) {
                            is QuickBarAction.Key -> onSendShortcut(action.label, action.modifiers, action.keycode)
                            is QuickBarAction.Consumer -> onSendConsumerTap(action.usage)
                        }
                    }
                    .padding(horizontal = 11.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    color = OledColors.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }
    }
}
