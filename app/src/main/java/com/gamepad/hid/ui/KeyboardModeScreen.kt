package com.gamepad.hid.ui

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.KeyboardHide
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gamepad.hid.hid.HidKeycodes
import com.gamepad.hid.hid.HidModifiers
import com.gamepad.hid.ui.theme.OledColors
import kotlinx.coroutines.delay

private data class ShortcutChip(
    val label: String,
    val modifiers: Int = HidModifiers.NONE,
    val keycode: Byte = HidKeycodes.NONE,
)

private val QUICK_SHORTCUTS = listOf(
    ShortcutChip("Esc", HidModifiers.NONE, HidKeycodes.ESCAPE),
    ShortcutChip("Tab", HidModifiers.NONE, HidKeycodes.TAB),
    ShortcutChip("Win", HidModifiers.LEFT_GUI, HidKeycodes.NONE),
    ShortcutChip("Alt+Tab", HidModifiers.LEFT_ALT, HidKeycodes.TAB),
    ShortcutChip("Alt+Shift", HidModifiers.LEFT_ALT or HidModifiers.LEFT_SHIFT, HidKeycodes.NONE),
    ShortcutChip("Win+Space", HidModifiers.LEFT_GUI, HidKeycodes.SPACE),
    ShortcutChip("Ctrl+C", HidModifiers.LEFT_CTRL, HidKeycodes.C),
    ShortcutChip("Ctrl+V", HidModifiers.LEFT_CTRL, HidKeycodes.V),
    ShortcutChip("Ctrl+Z", HidModifiers.LEFT_CTRL, HidKeycodes.Z),
    ShortcutChip("Del", HidModifiers.NONE, HidKeycodes.DELETE),
    ShortcutChip("Alt+F4", HidModifiers.LEFT_ALT, HidKeycodes.F4),
    ShortcutChip("←", HidModifiers.NONE, HidKeycodes.LEFT_ARROW),
    ShortcutChip("↑", HidModifiers.NONE, HidKeycodes.UP_ARROW),
    ShortcutChip("↓", HidModifiers.NONE, HidKeycodes.DOWN_ARROW),
    ShortcutChip("→", HidModifiers.NONE, HidKeycodes.RIGHT_ARROW),
)

// Single-character sentinel keeps the soft-keyboard buffer non-empty so pressing Backspace
// always triggers onValueChange even when no visible characters remain.
private const val IME_SENTINEL = "\u200B"

/**
 * Portrait OLED Keyboard mode that auto-opens Android's soft keyboard and streams typed ASCII
 * characters directly as HID keystrokes (Report ID 3), plus a scrollable quick-shortcut bar.
 */
@Composable
fun KeyboardModeScreen(
    focusRequestToken: Int,
    hapticsEnabled: Boolean,
    lastFeedback: String,
    onSendText: (String) -> Unit,
    onSendBackspace: () -> Unit,
    onSendShortcut: (label: String, modifiers: Int, keycode: Byte) -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current

    var fieldValue by remember {
        mutableStateOf(TextFieldValue(text = IME_SENTINEL, selection = TextRange(IME_SENTINEL.length)))
    }
    var recentBuffer by remember { mutableStateOf("") }

    // Auto-focus and open the native soft keyboard when entering Keyboard mode.
    LaunchedEffect(focusRequestToken) {
        delay(180)
        try {
            focusRequester.requestFocus()
            keyboardController?.show()
        } catch (_: IllegalStateException) {
        }
    }

    fun triggerHaptic() {
        if (hapticsEnabled) {
            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(OledColors.Black)
            .imePadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Status & live preview header
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(18.dp))
                .background(OledColors.Surface)
                .border(1.dp, OledColors.OutlineSubtle, RoundedCornerShape(18.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "HID KEYBOARD (US-QWERTY)",
                    color = OledColors.TextSecondary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 1.sp,
                )
                Text(
                    text = "CLEAR",
                    color = OledColors.TextSecondary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .border(1.dp, OledColors.OutlineSubtle, RoundedCornerShape(6.dp))
                        .clickable {
                            recentBuffer = ""
                            fieldValue = TextFieldValue(IME_SENTINEL, TextRange(IME_SENTINEL.length))
                        }
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }

            Text(
                text = recentBuffer.ifEmpty { "Start typing on your soft keyboard…" },
                color = if (recentBuffer.isEmpty()) OledColors.TextSecondary.copy(alpha = 0.6f) else OledColors.White,
                fontSize = 15.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 4,
            )

            Text(
                text = lastFeedback,
                color = OledColors.StatusConnected,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
            )
        }

        // Scrollable quick-shortcut bar (PC & TV Box controls)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (chip in QUICK_SHORTCUTS) {
                Box(
                    modifier = Modifier
                        .height(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(OledColors.Black)
                        .border(1.dp, OledColors.Outline, RoundedCornerShape(10.dp))
                        .clickable {
                            triggerHaptic()
                            onSendShortcut(chip.label, chip.modifiers, chip.keycode)
                        }
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = chip.label,
                        color = OledColors.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
        }

        // Live streaming input bar + Show/Hide keyboard & Backspace buttons
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(OledColors.SurfaceElevated)
                    .border(1.5.dp, OledColors.Outline, RoundedCornerShape(14.dp))
                    .clickable {
                        focusRequester.requestFocus()
                        keyboardController?.show()
                    }
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (fieldValue.text == IME_SENTINEL) {
                    Text(
                        text = "Tap to stream keystrokes…",
                        color = OledColors.TextSecondary,
                        fontSize = 13.sp,
                    )
                }
                BasicTextField(
                    value = fieldValue,
                    onValueChange = { incoming ->
                        val prevRaw = fieldValue.text
                        val nextRaw = incoming.text

                        // Strip sentinel anywhere so even index-0 edits stream cleanly.
                        val prevClean = prevRaw.replace(IME_SENTINEL, "")
                        val nextClean = nextRaw.replace(IME_SENTINEL, "")

                        when {
                            !nextRaw.contains(IME_SENTINEL) && nextClean.length <= prevClean.length -> {
                                // User tapped Backspace on the sentinel buffer.
                                triggerHaptic()
                                onSendBackspace()
                                if (recentBuffer.isNotEmpty()) {
                                    recentBuffer = recentBuffer.dropLast(1)
                                }
                            }

                            nextClean != prevClean -> {
                                // Compute common prefix so IME autocorrect/word edits emit exact deltas.
                                var common = 0
                                val minLen = minOf(prevClean.length, nextClean.length)
                                while (common < minLen && prevClean[common] == nextClean[common]) {
                                    common++
                                }
                                val removed = prevClean.length - common
                                val added = nextClean.substring(common)

                                if (removed > 0 || added.isNotEmpty()) {
                                    triggerHaptic()
                                }
                                repeat(removed) {
                                    onSendBackspace()
                                    if (recentBuffer.isNotEmpty()) {
                                        recentBuffer = recentBuffer.dropLast(1)
                                    }
                                }
                                if (added.isNotEmpty()) {
                                    onSendText(added)
                                    recentBuffer = (recentBuffer + added).takeLast(120)
                                }
                            }
                        }

                        // Immediately re-arm the sentinel so Enter/Backspace always keep firing.
                        fieldValue = TextFieldValue(
                            text = IME_SENTINEL,
                            selection = TextRange(IME_SENTINEL.length),
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                    textStyle = TextStyle(color = OledColors.White, fontSize = 14.sp),
                    cursorBrush = SolidColor(OledColors.White),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Ascii,
                        imeAction = ImeAction.Default,
                    ),
                )
            }

            // Dedicated quick Backspace
            Box(
                modifier = Modifier
                    .size(50.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(OledColors.Black)
                    .border(1.5.dp, OledColors.Outline, RoundedCornerShape(14.dp))
                    .clickable {
                        triggerHaptic()
                        onSendBackspace()
                        if (recentBuffer.isNotEmpty()) {
                            recentBuffer = recentBuffer.dropLast(1)
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.Backspace,
                    contentDescription = "Backspace",
                    tint = OledColors.White,
                    modifier = Modifier.size(20.dp),
                )
            }

            // Show soft keyboard toggle
            Box(
                modifier = Modifier
                    .size(50.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(OledColors.Black)
                    .border(1.5.dp, OledColors.Outline, RoundedCornerShape(14.dp))
                    .clickable {
                        focusRequester.requestFocus()
                        keyboardController?.show()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Keyboard,
                    contentDescription = "Show soft keyboard",
                    tint = OledColors.White,
                    modifier = Modifier.size(20.dp),
                )
            }

            // Hide soft keyboard button
            Box(
                modifier = Modifier
                    .size(50.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(OledColors.Black)
                    .border(1.dp, OledColors.OutlineSubtle, RoundedCornerShape(14.dp))
                    .clickable { keyboardController?.hide() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.KeyboardHide,
                    contentDescription = "Hide soft keyboard",
                    tint = OledColors.TextSecondary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Spacer(Modifier.height(2.dp))
    }
}
