package com.gamepad.hid.ui

import android.os.SystemClock
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Sensors
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gamepad.hid.R
import com.gamepad.hid.hid.MouseButtons
import com.gamepad.hid.ui.theme.OledColors
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Portrait OLED Mouse / Trackpad mode supporting:
 * - 1-finger drag: relative cursor movement (with sensitivity scaling & fractional accumulation)
 * - 1-finger tap: Left Click
 * - 2-finger tap: Right Click
 * - 2-finger vertical drag: Scroll Wheel
 * - Double-tap and hold: Drag & Drop (holds Left Click until release)
 * - Dedicated Left / Middle / Right physical button row (supports simultaneous thumb drag)
 * - Optional gyroscope Air Mouse toggle
 */
@Composable
fun MouseModeScreen(
    sensitivity: Float,
    hapticsEnabled: Boolean,
    airMouseAvailable: Boolean,
    airMouseEnabled: Boolean,
    onToggleAirMouse: (Boolean) -> Unit,
    onMoveMouse: (dx: Int, dy: Int, wheel: Int) -> Unit,
    onSetMouseButtons: (Int) -> Unit,
    onMouseClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val curSensitivity by rememberUpdatedState(sensitivity)
    val curHaptics by rememberUpdatedState(hapticsEnabled)
    val curOnMove by rememberUpdatedState(onMoveMouse)
    val curOnSetButtons by rememberUpdatedState(onSetMouseButtons)
    val curOnClick by rememberUpdatedState(onMouseClick)

    var trackpadDragActive by remember { mutableStateOf(false) }
    var dedicatedButtonsMask by remember { mutableIntStateOf(MouseButtons.NONE) }
    var isDragHolding by remember { mutableStateOf(false) }

    fun publishButtons() {
        val combined = dedicatedButtonsMask or (if (isDragHolding) MouseButtons.LEFT else 0)
        curOnSetButtons(combined)
    }

    DisposableEffect(Unit) {
        onDispose {
            curOnSetButtons(MouseButtons.NONE)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(OledColors.Black)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Header strip: Air Mouse toggle + gesture hint
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .alpha(if (airMouseAvailable) 1f else 0.45f)
                    .clip(RoundedCornerShape(18.dp))
                    .background(if (airMouseEnabled) OledColors.FillPressed else OledColors.Black)
                    .border(
                        width = if (airMouseEnabled) 1.5.dp else 1.dp,
                        color = if (airMouseEnabled) OledColors.White else OledColors.Outline,
                        shape = RoundedCornerShape(18.dp),
                    )
                    .clickable(enabled = airMouseAvailable) {
                        if (curHaptics) {
                            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        }
                        onToggleAirMouse(!airMouseEnabled)
                    }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Sensors,
                    contentDescription = "Toggle Air Mouse",
                    tint = if (airMouseEnabled) OledColors.StatusConnected else OledColors.White,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = when {
                        !airMouseAvailable -> stringResource(R.string.mouse_air_na)
                        airMouseEnabled -> stringResource(R.string.mouse_air_on)
                        else -> stringResource(R.string.mouse_air_off)
                    },
                    color = OledColors.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.6.sp,
                )
            }

            Text(
                text = if (isDragHolding) stringResource(R.string.mouse_dragging) else "SENS ${"%.1f".format(sensitivity)}x",
                color = if (isDragHolding) OledColors.StatusConnected else OledColors.TextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.8.sp,
            )
        }

        // Large pure-black multi-touch trackpad surface
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(22.dp))
                .background(OledColors.Black)
                .border(
                    width = if (trackpadDragActive || isDragHolding) 2.dp else 1.5.dp,
                    color = if (isDragHolding) OledColors.White else OledColors.Outline,
                    shape = RoundedCornerShape(22.dp),
                )
                .pointerInput(Unit) {
                    val lastPositions = mutableMapOf<PointerId, Offset>()
                    var gestureStartTimeMs = 0L
                    var maxPointersInGesture = 0
                    var totalTravelPx = 0f
                    var lastSingleTapUpMs = 0L
                    var dragHoldThisGesture = false
                    var accumDx = 0f
                    var accumDy = 0f
                    var accumScroll = 0f

                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            val nowMs = SystemClock.uptimeMillis()
                            val wasEmpty = lastPositions.isEmpty()

                            val activeNow = event.changes.filter { it.pressed }
                            if (wasEmpty && activeNow.isNotEmpty()) {
                                gestureStartTimeMs = nowMs
                                maxPointersInGesture = activeNow.size
                                totalTravelPx = 0f
                                accumDx = 0f
                                accumDy = 0f
                                accumScroll = 0f
                                // Double-tap & hold starts drag immediately on the second touchdown.
                                if (activeNow.size == 1 && (nowMs - lastSingleTapUpMs) <= DOUBLE_TAP_WINDOW_MS) {
                                    dragHoldThisGesture = true
                                    isDragHolding = true
                                    if (curHaptics) {
                                        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                                    }
                                    publishButtons()
                                } else {
                                    dragHoldThisGesture = false
                                }
                                trackpadDragActive = true
                            }

                            if (activeNow.size > maxPointersInGesture) {
                                maxPointersInGesture = activeNow.size
                                // Cancel drag-hold if a second finger joins to scroll/right-click.
                                if (dragHoldThisGesture) {
                                    dragHoldThisGesture = false
                                    isDragHolding = false
                                    publishButtons()
                                }
                            }

                            if (activeNow.size == 1 && maxPointersInGesture == 1) {
                                val change = activeNow[0]
                                val prev = lastPositions[change.id]
                                if (prev != null) {
                                    val dxPx = change.position.x - prev.x
                                    val dyPx = change.position.y - prev.y
                                    totalTravelPx += hypot(dxPx, dyPx)

                                    val factor = BASE_CURSOR_SCALE * curSensitivity
                                    accumDx += dxPx * factor
                                    accumDy += dyPx * factor
                                    val sendDx = accumDx.roundToInt()
                                    val sendDy = accumDy.roundToInt()
                                    if (sendDx != 0 || sendDy != 0) {
                                        accumDx -= sendDx
                                        accumDy -= sendDy
                                        curOnMove(sendDx, sendDy, 0)
                                    }
                                }
                                change.consume()
                            } else if (activeNow.size == 2) {
                                // Two-finger vertical drag -> Scroll Wheel
                                var sumDy = 0f
                                var count = 0
                                for (change in activeNow) {
                                    val prev = lastPositions[change.id]
                                    if (prev != null) {
                                        val dxPx = change.position.x - prev.x
                                        val dyPx = change.position.y - prev.y
                                        totalTravelPx += hypot(dxPx, dyPx)
                                        sumDy += dyPx
                                        count++
                                    }
                                    change.consume()
                                }
                                if (count > 0) {
                                    val avgDy = sumDy / count
                                    // Scroll up when fingers move down (standard PC wheel polarity: positive = up)
                                    accumScroll += avgDy / SCROLL_PX_PER_NOTCH
                                    val wheelDelta = accumScroll.toInt()
                                    if (wheelDelta != 0) {
                                        accumScroll -= wheelDelta
                                        curOnMove(0, 0, wheelDelta)
                                    }
                                }
                            } else if (activeNow.isNotEmpty()) {
                                activeNow.forEach { it.consume() }
                            }

                            lastPositions.clear()
                            for (change in activeNow) {
                                lastPositions[change.id] = change.position
                            }

                            // Gesture completed when all fingers lift
                            if (!wasEmpty && activeNow.isEmpty()) {
                                val elapsed = nowMs - gestureStartTimeMs
                                trackpadDragActive = false

                                if (dragHoldThisGesture) {
                                    dragHoldThisGesture = false
                                    isDragHolding = false
                                    publishButtons()
                                    lastSingleTapUpMs = 0L
                                } else if (maxPointersInGesture == 1 &&
                                    elapsed <= TAP_TIMEOUT_MS &&
                                    totalTravelPx <= TAP_SLOP_PX
                                ) {
                                    if (curHaptics) {
                                        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                                    }
                                    curOnClick(MouseButtons.LEFT)
                                    lastSingleTapUpMs = nowMs
                                } else if (maxPointersInGesture == 2 &&
                                    elapsed <= TWO_FINGER_TAP_TIMEOUT_MS &&
                                    totalTravelPx <= TWO_FINGER_TAP_SLOP_PX
                                ) {
                                    if (curHaptics) {
                                        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                                    }
                                    curOnClick(MouseButtons.RIGHT)
                                    lastSingleTapUpMs = 0L
                                } else {
                                    lastSingleTapUpMs = 0L
                                }
                            }
                        }
                    }
                },
        ) {
            // Subtle OLED crosshair & scroll guide ticks
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width / 2f
                val cy = size.height / 2f
                val arm = 16.dp.toPx()
                drawLine(
                    color = OledColors.OutlineSubtle,
                    start = Offset(cx - arm, cy),
                    end = Offset(cx + arm, cy),
                    strokeWidth = 1.5.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = OledColors.OutlineSubtle,
                    start = Offset(cx, cy - arm),
                    end = Offset(cx, cy + arm),
                    strokeWidth = 1.5.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                // Right-edge minimal scroll tick strip indicator
                val railX = size.width - 14.dp.toPx()
                drawLine(
                    color = OledColors.OutlineSubtle,
                    start = Offset(railX, size.height * 0.28f),
                    end = Offset(railX, size.height * 0.72f),
                    strokeWidth = 1.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }

            Text(
                text = stringResource(R.string.mouse_hint),
                color = OledColors.TextSecondary.copy(alpha = 0.65f),
                fontSize = 10.sp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 14.dp),
            )
        }

        // Bottom row: Dedicated Left Click, Middle, Right Click buttons
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(78.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MouseClickButton(
                label = stringResource(R.string.mouse_left),
                hapticsEnabled = hapticsEnabled,
                onPress = {
                    dedicatedButtonsMask = dedicatedButtonsMask or MouseButtons.LEFT
                    publishButtons()
                },
                onRelease = {
                    dedicatedButtonsMask = dedicatedButtonsMask and MouseButtons.LEFT.inv()
                    publishButtons()
                },
                modifier = Modifier.weight(2f),
            )
            MouseClickButton(
                label = stringResource(R.string.mouse_mid),
                hapticsEnabled = hapticsEnabled,
                onPress = {
                    dedicatedButtonsMask = dedicatedButtonsMask or MouseButtons.MIDDLE
                    publishButtons()
                },
                onRelease = {
                    dedicatedButtonsMask = dedicatedButtonsMask and MouseButtons.MIDDLE.inv()
                    publishButtons()
                },
                modifier = Modifier.weight(1f),
            )
            MouseClickButton(
                label = stringResource(R.string.mouse_right),
                hapticsEnabled = hapticsEnabled,
                onPress = {
                    dedicatedButtonsMask = dedicatedButtonsMask or MouseButtons.RIGHT
                    publishButtons()
                },
                onRelease = {
                    dedicatedButtonsMask = dedicatedButtonsMask and MouseButtons.RIGHT.inv()
                    publishButtons()
                },
                modifier = Modifier.weight(2f),
            )
        }
    }
}

@Composable
private fun MouseClickButton(
    label: String,
    hapticsEnabled: Boolean,
    onPress: () -> Unit,
    onRelease: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    var pressed by remember { mutableStateOf(false) }
    val curHaptics by rememberUpdatedState(hapticsEnabled)
    val curOnPress by rememberUpdatedState(onPress)
    val curOnRelease by rememberUpdatedState(onRelease)

    Box(
        modifier = modifier
            .height(78.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (pressed) OledColors.FillPressed else OledColors.Black)
            .border(
                width = if (pressed) 2.dp else 1.5.dp,
                color = if (pressed) OledColors.OutlinePressed else OledColors.Outline,
                shape = RoundedCornerShape(16.dp),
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
        Text(
            text = label,
            color = OledColors.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.sp,
        )
    }
}

private const val BASE_CURSOR_SCALE = 0.65f
private const val SCROLL_PX_PER_NOTCH = 36f
private const val TAP_TIMEOUT_MS = 220L
private const val TWO_FINGER_TAP_TIMEOUT_MS = 260L
private const val TAP_SLOP_PX = 20f
private const val TWO_FINGER_TAP_SLOP_PX = 36f
private const val DOUBLE_TAP_WINDOW_MS = 280L
