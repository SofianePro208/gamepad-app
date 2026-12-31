package com.gamepad.hid.ui

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.VolumeDown
import androidx.compose.material.icons.automirrored.outlined.VolumeMute
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gamepad.hid.R
import com.gamepad.hid.hid.ConsumerUsage
import com.gamepad.hid.hid.CustomShortcut
import com.gamepad.hid.hid.HidKeycodes
import com.gamepad.hid.ui.theme.OledColors

/**
 * Portrait OLED TV Box & Media Remote mode.
 * - D-Pad & OK emit standard Keyboard Arrow + Enter keys for universal Android TV & PC navigation.
 * - Power, Mute, Volume, Media, Home, and Back emit Consumer Control usages (with Escape toggle for Back).
 * - Includes shared Paste Clipboard, Voice-to-HID, and customizable quick-shortcuts bar.
 */
@Composable
fun RemoteModeScreen(
    hapticsEnabled: Boolean,
    backSendsEscape: Boolean,
    customShortcuts: List<CustomShortcut>,
    onPasteClipboard: () -> Unit,
    onVoiceInput: () -> Unit,
    onSendShortcut: (label: String, modifiers: Int, keycode: Byte) -> Unit,
    onArrowPress: (Byte, String) -> Unit,
    onArrowRelease: () -> Unit,
    onBackTap: () -> Unit,
    onConsumerPress: (Int) -> Unit,
    onConsumerRelease: () -> Unit,
    onConsumerTap: (Int) -> Unit,
    onOpenKeyboard: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(OledColors.Black)
            .padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        // Top row: Power / Sleep & Mute
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OledHoldButton(
                size = 56.dp,
                shape = CircleShape,
                pressedBorderColor = OledColors.StatusError,
                hapticsEnabled = hapticsEnabled,
                onPress = { onConsumerTap(ConsumerUsage.POWER) },
                onRelease = {},
            ) {
                Icon(
                    imageVector = Icons.Outlined.PowerSettingsNew,
                    contentDescription = "Power / Sleep",
                    tint = OledColors.White,
                    modifier = Modifier.size(24.dp),
                )
            }

            Text(
                text = stringResource(R.string.remote_title),
                color = OledColors.TextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 1.6.sp,
            )

            OledHoldButton(
                size = 56.dp,
                shape = CircleShape,
                hapticsEnabled = hapticsEnabled,
                onPress = { onConsumerTap(ConsumerUsage.MUTE) },
                onRelease = {},
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.VolumeMute,
                    contentDescription = stringResource(R.string.sc_sys_mute),
                    tint = OledColors.White,
                    modifier = Modifier.size(24.dp),
                )
            }
        }

        // Center hero: Large circular D-Pad (Arrow keys) + central OK (Enter)
        Box(
            modifier = Modifier.size(264.dp),
            contentAlignment = Alignment.Center,
        ) {
            // Subtle outer ring outline
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
                    .background(OledColors.Black)
                    .border(1.5.dp, OledColors.Outline, CircleShape),
            )

            // Up
            OledHoldButton(
                size = 66.dp,
                shape = CircleShape,
                showBorder = false,
                hapticsEnabled = hapticsEnabled,
                onPress = { onArrowPress(HidKeycodes.UP_ARROW, "Up") },
                onRelease = onArrowRelease,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 12.dp),
            ) {
                Icon(Icons.Outlined.KeyboardArrowUp, "Up", tint = OledColors.White, modifier = Modifier.size(34.dp))
            }

            // Down
            OledHoldButton(
                size = 66.dp,
                shape = CircleShape,
                showBorder = false,
                hapticsEnabled = hapticsEnabled,
                onPress = { onArrowPress(HidKeycodes.DOWN_ARROW, "Down") },
                onRelease = onArrowRelease,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
            ) {
                Icon(Icons.Outlined.KeyboardArrowDown, "Down", tint = OledColors.White, modifier = Modifier.size(34.dp))
            }

            // Left
            OledHoldButton(
                size = 66.dp,
                shape = CircleShape,
                showBorder = false,
                hapticsEnabled = hapticsEnabled,
                onPress = { onArrowPress(HidKeycodes.LEFT_ARROW, "Left") },
                onRelease = onArrowRelease,
                modifier = Modifier.align(Alignment.CenterStart).padding(start = 12.dp),
            ) {
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, "Left", tint = OledColors.White, modifier = Modifier.size(34.dp))
            }

            // Right
            OledHoldButton(
                size = 66.dp,
                shape = CircleShape,
                showBorder = false,
                hapticsEnabled = hapticsEnabled,
                onPress = { onArrowPress(HidKeycodes.RIGHT_ARROW, "Right") },
                onRelease = onArrowRelease,
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = 12.dp),
            ) {
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, "Right", tint = OledColors.White, modifier = Modifier.size(34.dp))
            }

            // Center OK (Enter)
            OledHoldButton(
                size = 92.dp,
                shape = CircleShape,
                hapticsEnabled = hapticsEnabled,
                onPress = { onArrowPress(HidKeycodes.ENTER, "OK / Enter") },
                onRelease = onArrowRelease,
            ) {
                Text(
                    text = stringResource(R.string.remote_ok),
                    color = OledColors.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                )
            }
        }

        // Below D-Pad: Back, Home, Menu
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RemoteLabeledCircle(
                icon = Icons.AutoMirrored.Outlined.ArrowBack,
                label = stringResource(if (backSendsEscape) R.string.remote_esc else R.string.remote_back),
                hapticsEnabled = hapticsEnabled,
                onPress = onBackTap,
                onRelease = {},
            )
            RemoteLabeledCircle(
                icon = Icons.Outlined.Home,
                label = stringResource(R.string.remote_home),
                hapticsEnabled = hapticsEnabled,
                onPress = { onConsumerTap(ConsumerUsage.AC_HOME) },
                onRelease = {},
            )
            RemoteLabeledCircle(
                icon = Icons.Outlined.Menu,
                label = stringResource(R.string.remote_menu),
                hapticsEnabled = hapticsEnabled,
                onPress = { onArrowPress(HidKeycodes.APPLICATION_MENU, "Menu") },
                onRelease = onArrowRelease,
            )
        }

        // Shared Paste / Voice / Custom Slots / PC & TV Quick Shortcuts Bar
        ProductivityToolsBar(
            customShortcuts = customShortcuts,
            hapticsEnabled = hapticsEnabled,
            onPasteClipboard = onPasteClipboard,
            onVoiceInput = onVoiceInput,
            onSendShortcut = onSendShortcut,
            onSendConsumerTap = onConsumerTap,
        )

        // Bottom: Volume rocker pill + Media controls + quick Keyboard shortcut
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Volume Down / Up pill rocker
            Row(
                modifier = Modifier
                    .width(236.dp)
                    .height(54.dp)
                    .clip(RoundedCornerShape(27.dp))
                    .background(OledColors.Black)
                    .border(1.5.dp, OledColors.Outline, RoundedCornerShape(27.dp)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OledHoldRectButton(
                    hapticsEnabled = hapticsEnabled,
                    onPress = { onConsumerPress(ConsumerUsage.VOLUME_DOWN) },
                    onRelease = onConsumerRelease,
                    modifier = Modifier.weight(1f).height(54.dp),
                ) {
                    Icon(Icons.AutoMirrored.Outlined.VolumeDown, "Volume Down", tint = OledColors.White, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("−", color = OledColors.White, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                }
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(26.dp)
                        .background(OledColors.OutlineSubtle),
                )
                OledHoldRectButton(
                    hapticsEnabled = hapticsEnabled,
                    onPress = { onConsumerPress(ConsumerUsage.VOLUME_UP) },
                    onRelease = onConsumerRelease,
                    modifier = Modifier.weight(1f).height(54.dp),
                ) {
                    Text("+", color = OledColors.White, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.width(4.dp))
                    Icon(Icons.AutoMirrored.Outlined.VolumeUp, "Volume Up", tint = OledColors.White, modifier = Modifier.size(22.dp))
                }
            }

            // Media transport row + quick keyboard button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OledHoldButton(
                    size = 54.dp,
                    shape = CircleShape,
                    hapticsEnabled = hapticsEnabled,
                    onPress = { onConsumerTap(ConsumerUsage.PREV_TRACK) },
                    onRelease = {},
                ) {
                    Icon(Icons.Outlined.SkipPrevious, "Previous Track", tint = OledColors.White, modifier = Modifier.size(24.dp))
                }
                OledHoldButton(
                    size = 62.dp,
                    shape = CircleShape,
                    hapticsEnabled = hapticsEnabled,
                    onPress = { onConsumerTap(ConsumerUsage.PLAY_PAUSE) },
                    onRelease = {},
                ) {
                    Icon(Icons.Outlined.PlayArrow, "Play / Pause", tint = OledColors.White, modifier = Modifier.size(28.dp))
                }
                OledHoldButton(
                    size = 54.dp,
                    shape = CircleShape,
                    hapticsEnabled = hapticsEnabled,
                    onPress = { onConsumerTap(ConsumerUsage.NEXT_TRACK) },
                    onRelease = {},
                ) {
                    Icon(Icons.Outlined.SkipNext, "Next Track", tint = OledColors.White, modifier = Modifier.size(24.dp))
                }
                OledHoldButton(
                    size = 54.dp,
                    shape = CircleShape,
                    hapticsEnabled = hapticsEnabled,
                    onPress = onOpenKeyboard,
                    onRelease = {},
                ) {
                    Icon(Icons.Outlined.Keyboard, "Open Keyboard Mode", tint = OledColors.White, modifier = Modifier.size(22.dp))
                }
            }
        }
    }
}

@Composable
private fun RemoteLabeledCircle(
    icon: ImageVector,
    label: String,
    hapticsEnabled: Boolean,
    onPress: () -> Unit,
    onRelease: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        OledHoldButton(
            size = 60.dp,
            shape = CircleShape,
            hapticsEnabled = hapticsEnabled,
            onPress = onPress,
            onRelease = onRelease,
        ) {
            Icon(icon, label, tint = OledColors.White, modifier = Modifier.size(24.dp))
        }
        Text(
            text = label,
            color = OledColors.TextSecondary,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.8.sp,
        )
    }
}

@Composable
private fun OledHoldButton(
    size: Dp,
    shape: Shape,
    hapticsEnabled: Boolean,
    onPress: () -> Unit,
    onRelease: () -> Unit,
    modifier: Modifier = Modifier,
    showBorder: Boolean = true,
    pressedBorderColor: Color = OledColors.OutlinePressed,
    content: @Composable () -> Unit,
) {
    val view = LocalView.current
    var pressed by remember { mutableStateOf(false) }
    val curHaptics by rememberUpdatedState(hapticsEnabled)
    val curOnPress by rememberUpdatedState(onPress)
    val curOnRelease by rememberUpdatedState(onRelease)

    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(if (pressed) OledColors.FillPressed else Color.Transparent)
            .then(
                if (showBorder) {
                    Modifier.border(
                        width = if (pressed) 2.dp else 1.5.dp,
                        color = if (pressed) pressedBorderColor else OledColors.Outline,
                        shape = shape,
                    )
                } else {
                    Modifier
                },
            )
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    pressed = true
                    if (curHaptics) {
                        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    }
                    curOnPress()
                    waitForUpOrCancellation()
                    pressed = false
                    curOnRelease()
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
private fun OledHoldRectButton(
    hapticsEnabled: Boolean,
    onPress: () -> Unit,
    onRelease: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val view = LocalView.current
    var pressed by remember { mutableStateOf(false) }
    val curHaptics by rememberUpdatedState(hapticsEnabled)
    val curOnPress by rememberUpdatedState(onPress)
    val curOnRelease by rememberUpdatedState(onRelease)

    Row(
        modifier = modifier
            .background(if (pressed) OledColors.FillPressed else Color.Transparent)
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    pressed = true
                    if (curHaptics) {
                        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    }
                    curOnPress()
                    waitForUpOrCancellation()
                    pressed = false
                    curOnRelease()
                }
            },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        content()
    }
}
