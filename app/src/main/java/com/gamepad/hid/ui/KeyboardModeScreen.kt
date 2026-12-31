package com.gamepad.hid.ui

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.res.stringResource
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
import com.gamepad.hid.R
import com.gamepad.hid.hid.CustomShortcut
import com.gamepad.hid.ui.theme.OledColors
import kotlinx.coroutines.delay

private const val IME_SENTINEL = "\u200B"

/**
 * Portrait OLED Keyboard mode that auto-opens Android's soft keyboard and streams typed ASCII
 * characters directly as HID keystrokes (Report ID 3), plus shared Paste/Voice/Custom shortcuts bar.
 */
@Composable
fun KeyboardModeScreen(
    focusRequestToken: Int,
    hapticsEnabled: Boolean,
    lastFeedback: String,
    customShortcuts: List<CustomShortcut>,
    onPasteClipboard: () -> Unit,
    onVoiceInput: () -> Unit,
    onSendText: (String) -> Unit,
    onSendBackspace: () -> Unit,
    onSendShortcut: (label: String, modifiers: Int, keycode: Byte) -> Unit,
    onSendConsumerTap: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current

    var fieldValue by remember {
        mutableStateOf(TextFieldValue(text = IME_SENTINEL, selection = TextRange(IME_SENTINEL.length)))
    }
    var recentBuffer by remember { mutableStateOf("") }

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
                    text = stringResource(R.string.kb_title),
                    color = OledColors.TextSecondary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 1.sp,
                )
                Text(
                    text = stringResource(R.string.kb_clear),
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
                text = recentBuffer.ifEmpty { stringResource(R.string.kb_placeholder) },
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

        // Shared Paste / Voice / Custom Slots / PC & TV Quick Shortcuts Bar
        ProductivityToolsBar(
            customShortcuts = customShortcuts,
            hapticsEnabled = hapticsEnabled,
            onPasteClipboard = onPasteClipboard,
            onVoiceInput = onVoiceInput,
            onSendShortcut = onSendShortcut,
            onSendConsumerTap = onSendConsumerTap,
        )

        // Live streaming input bar + Backspace / Keyboard controls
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
                        text = stringResource(R.string.kb_tap_hint),
                        color = OledColors.TextSecondary,
                        fontSize = 13.sp,
                    )
                }
                BasicTextField(
                    value = fieldValue,
                    onValueChange = { incoming ->
                        val prevRaw = fieldValue.text
                        val nextRaw = incoming.text
                        val prevClean = prevRaw.replace(IME_SENTINEL, "")
                        val nextClean = nextRaw.replace(IME_SENTINEL, "")

                        when {
                            !nextRaw.contains(IME_SENTINEL) && nextClean.length <= prevClean.length -> {
                                triggerHaptic()
                                onSendBackspace()
                                if (recentBuffer.isNotEmpty()) {
                                    recentBuffer = recentBuffer.dropLast(1)
                                }
                            }

                            nextClean != prevClean -> {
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
