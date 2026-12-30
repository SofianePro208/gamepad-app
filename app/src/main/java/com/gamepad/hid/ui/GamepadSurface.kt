package com.gamepad.hid.ui

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import com.gamepad.hid.hid.DpadDirection
import com.gamepad.hid.hid.GamepadButton
import com.gamepad.hid.hid.GamepadState
import com.gamepad.hid.ui.theme.OledColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

private enum class StickSide { LEFT, RIGHT }

private sealed interface PointerAssignment {
    data class SingleButton(val button: GamepadButton) : PointerAssignment
    data class DpadCluster(val directions: Set<DpadDirection>) : PointerAssignment
    data class FaceCluster(val buttons: Set<GamepadButton>) : PointerAssignment
    data class Stick(val side: StickSide, val nx: Float, val ny: Float) : PointerAssignment
}

/**
 * Full-screen OLED gamepad surface with a unified `awaitPointerEventScope` multi-touch engine.
 *
 * Locking every `PointerId` to its initial control prevents cross-interference while allowing
 * simultaneous triggers, both analog sticks, diagonal D-Pad thumb rolls, and face button chords.
 */
@Composable
fun GamepadSurface(
    stateProvider: () -> GamepadState,
    onStateChanged: (GamepadState) -> Unit,
    hapticsEnabled: Boolean,
    touchEnabled: Boolean,
    showLiveDebug: Boolean,
    debugHex: String,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()

    val currentOnStateChanged by rememberUpdatedState(onStateChanged)
    val currentHapticsEnabled by rememberUpdatedState(hapticsEnabled)
    val currentTouchEnabled by rememberUpdatedState(touchEnabled)

    // Precomputed normalized grip dot coordinates for analog thumbstick cap texture.
    val gripDots = remember { buildThumbstickTexturePoints() }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(OledColors.Black),
    ) {
        val widthPx = with(density) { maxWidth.toPx() }
        val heightPx = with(density) { maxHeight.toPx() }
        val layout = remember(widthPx, heightPx) {
            GamepadLayout.compute(widthPx, heightPx)
        }

        // Pre-measured crisp text styles scaled proportionally to screen height.
        val labelFontSp = with(density) { (layout.unit * 0.056f).toSp() }
        val faceFontSp = with(density) { (layout.unit * 0.068f).toSp() }
        val smallFontSp = with(density) { (layout.unit * 0.050f).toSp() }
        val debugFontSp = with(density) { (layout.unit * 0.032f).toSp() }

        val shoulderStyle = remember(labelFontSp) {
            TextStyle(
                color = OledColors.White,
                fontSize = labelFontSp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.6.sp,
            )
        }
        val faceStyle = remember(faceFontSp) {
            TextStyle(
                color = OledColors.White,
                fontSize = faceFontSp,
                fontWeight = FontWeight.Bold,
            )
        }
        val thumbStyle = remember(smallFontSp) {
            TextStyle(
                color = OledColors.White,
                fontSize = smallFontSp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.4.sp,
            )
        }
        val debugStyle = remember(debugFontSp) {
            TextStyle(
                color = OledColors.TextSecondary,
                fontSize = debugFontSp,
                fontFamily = FontFamily.Monospace,
            )
        }

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(layout) {
                    val assignments = mutableMapOf<PointerId, PointerAssignment>()
                    var lastButtonsMask = 0
                    var lastDpadMask = 0

                    fun triggerHaptic() {
                        if (currentHapticsEnabled) {
                            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        }
                    }

                    fun publishState() {
                        var buttonsMask = 0
                        var dpadMask = 0
                        var leftX = 0f
                        var leftY = 0f
                        var rightX = 0f
                        var rightY = 0f

                        for (assignment in assignments.values) {
                            when (assignment) {
                                is PointerAssignment.SingleButton -> {
                                    buttonsMask = buttonsMask or assignment.button.stateBit
                                }

                                is PointerAssignment.DpadCluster -> {
                                    for (dir in assignment.directions) {
                                        dpadMask = dpadMask or dir.bit
                                    }
                                }

                                is PointerAssignment.FaceCluster -> {
                                    for (btn in assignment.buttons) {
                                        buttonsMask = buttonsMask or btn.stateBit
                                    }
                                }

                                is PointerAssignment.Stick -> {
                                    if (assignment.side == StickSide.LEFT) {
                                        leftX = assignment.nx
                                        leftY = assignment.ny
                                    } else {
                                        rightX = assignment.nx
                                        rightY = assignment.ny
                                    }
                                }
                            }
                        }

                        val newPressedButtons = buttonsMask and lastButtonsMask.inv()
                        val newPressedDpad = dpadMask and lastDpadMask.inv()
                        if (newPressedButtons != 0 || newPressedDpad != 0) {
                            triggerHaptic()
                        }
                        lastButtonsMask = buttonsMask
                        lastDpadMask = dpadMask

                        val lt = if ((buttonsMask and GamepadButton.LT.stateBit) != 0) 1f else 0f
                        val rt = if ((buttonsMask and GamepadButton.RT.stateBit) != 0) 1f else 0f

                        currentOnStateChanged(
                            GamepadState(
                                buttonsMask = buttonsMask,
                                dpadMask = dpadMask,
                                leftX = leftX,
                                leftY = leftY,
                                rightX = rightX,
                                rightY = rightY,
                                leftTrigger = lt,
                                rightTrigger = rt,
                            ),
                        )
                    }

                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            if (!currentTouchEnabled) {
                                if (assignments.isNotEmpty()) {
                                    assignments.clear()
                                    publishState()
                                }
                                continue
                            }

                            var changed = false
                            for (change in event.changes) {
                                val id = change.id
                                if (!change.pressed) {
                                    if (assignments.remove(id) != null) {
                                        changed = true
                                    }
                                    change.consume()
                                    continue
                                }

                                val pos = change.position
                                val existing = assignments[id]
                                if (existing == null) {
                                    val resolved = hitTestInitialPointer(layout, pos)
                                    if (resolved != null) {
                                        assignments[id] = resolved
                                        changed = true
                                        change.consume()
                                    }
                                } else {
                                    when (existing) {
                                        is PointerAssignment.Stick -> {
                                            val target = if (existing.side == StickSide.LEFT) {
                                                layout.leftStick
                                            } else {
                                                layout.rightStick
                                            }
                                            val (nx, ny) = computeStickVector(target, pos)
                                            if (nx != existing.nx || ny != existing.ny) {
                                                assignments[id] = existing.copy(nx = nx, ny = ny)
                                                changed = true
                                            }
                                            change.consume()
                                        }

                                        is PointerAssignment.DpadCluster -> {
                                            val dirs = hitTestDpad(layout, pos)
                                            if (dirs != existing.directions) {
                                                assignments[id] = PointerAssignment.DpadCluster(dirs)
                                                changed = true
                                            }
                                            change.consume()
                                        }

                                        is PointerAssignment.FaceCluster -> {
                                            val btns = hitTestFaceCluster(layout, pos)
                                            if (btns != existing.buttons) {
                                                assignments[id] = PointerAssignment.FaceCluster(btns)
                                                changed = true
                                            }
                                            change.consume()
                                        }

                                        is PointerAssignment.SingleButton -> {
                                            change.consume()
                                        }
                                    }
                                }
                            }

                            if (changed) {
                                publishState()
                            }
                        }
                    }
                },
        ) {
            // Read GamepadState inside the draw lambda for zero recomposition overhead.
            val state = stateProvider()

            // Top-left & top-right circular shoulder/trigger buttons (LT, LB, RB, RT)
            for (button in listOf(GamepadButton.LT, GamepadButton.LB, GamepadButton.RB, GamepadButton.RT)) {
                val target = layout.singleButtons.getValue(button)
                drawLabeledCircle(
                    target = target,
                    label = button.label,
                    pressed = state.isPressed(button),
                    strokeWidth = layout.strokeWidth,
                    textMeasurer = textMeasurer,
                    textStyle = shoulderStyle,
                )
            }

            // Bottom-left L3 & bottom-right R3 circular buttons
            for (button in listOf(GamepadButton.L3, GamepadButton.R3)) {
                val target = layout.singleButtons.getValue(button)
                drawLabeledCircle(
                    target = target,
                    label = button.label,
                    pressed = state.isPressed(button),
                    strokeWidth = layout.strokeWidth,
                    textMeasurer = textMeasurer,
                    textStyle = thumbStyle,
                )
            }

            // Top-center row: Select/Back pill (<-), Home/Guide circle (gamepad icon), Start pill (->)
            layout.pillButtons.getValue(GamepadButton.BACK).let { pill ->
                drawArrowPill(
                    target = pill,
                    pointingRight = false,
                    pressed = state.isPressed(GamepadButton.BACK),
                    strokeWidth = layout.strokeWidth,
                )
            }
            layout.singleButtons.getValue(GamepadButton.HOME).let { home ->
                drawHomeCircle(
                    target = home,
                    pressed = state.isPressed(GamepadButton.HOME),
                    strokeWidth = layout.strokeWidth,
                )
            }
            layout.pillButtons.getValue(GamepadButton.START).let { pill ->
                drawArrowPill(
                    target = pill,
                    pointingRight = true,
                    pressed = state.isPressed(GamepadButton.START),
                    strokeWidth = layout.strokeWidth,
                )
            }

            // Mid-left: 4 separate circular D-Pad buttons (^, v, <, >)
            for ((direction, target) in layout.dpadButtons) {
                drawDpadCircle(
                    target = target,
                    direction = direction,
                    pressed = state.isDpadPressed(direction),
                    strokeWidth = layout.strokeWidth,
                )
            }

            // Mid-right: Diamond layout Xbox face buttons (Y top, X left, B right, A bottom)
            for ((button, target) in layout.faceButtons) {
                drawLabeledCircle(
                    target = target,
                    label = button.label,
                    pressed = state.isPressed(button),
                    strokeWidth = layout.strokeWidth,
                    textMeasurer = textMeasurer,
                    textStyle = faceStyle,
                )
            }

            // Large Left & Right Analog Sticks with draggable grey textured inner cap
            drawAnalogStick(
                target = layout.leftStick,
                nx = state.leftX,
                ny = state.leftY,
                strokeWidth = layout.strokeWidth,
                gripDots = gripDots,
            )
            drawAnalogStick(
                target = layout.rightStick,
                nx = state.rightX,
                ny = state.rightY,
                strokeWidth = layout.strokeWidth,
                gripDots = gripDots,
            )

            // Optional minimalist bottom-center raw HID report hex monitor (hidden by default)
            if (showLiveDebug) {
                val measured = textMeasurer.measure(debugHex, debugStyle)
                val x = (layout.width - measured.size.width) / 2f
                val y = layout.height - measured.size.height - (layout.unit * 0.045f)
                drawRoundRect(
                    color = OledColors.Surface,
                    topLeft = Offset(x - 14f, y - 6f),
                    size = Size(measured.size.width + 28f, measured.size.height + 12f),
                    cornerRadius = CornerRadius(10f, 10f),
                )
                drawRoundRect(
                    color = OledColors.OutlineSubtle,
                    topLeft = Offset(x - 14f, y - 6f),
                    size = Size(measured.size.width + 28f, measured.size.height + 12f),
                    cornerRadius = CornerRadius(10f, 10f),
                    style = Stroke(width = 1f),
                )
                drawText(measured, topLeft = Offset(x, y))
            }
        }
    }
}

private fun hitTestInitialPointer(layout: GamepadLayout, pos: Offset): PointerAssignment? {
    // 1. Analog sticks get priority when touched inside their socket ring.
    val inLeftStick = layout.leftStick.contains(pos, hitScale = 1.08f)
    val inRightStick = layout.rightStick.contains(pos, hitScale = 1.08f)
    if (inLeftStick || inRightStick) {
        val leftDist = hypot(pos.x - layout.leftStick.center.x, pos.y - layout.leftStick.center.y)
        val rightDist = hypot(pos.x - layout.rightStick.center.x, pos.y - layout.rightStick.center.y)
        return if (inLeftStick && (!inRightStick || leftDist <= rightDist)) {
            val (nx, ny) = computeStickVector(layout.leftStick, pos)
            PointerAssignment.Stick(StickSide.LEFT, nx, ny)
        } else {
            val (nx, ny) = computeStickVector(layout.rightStick, pos)
            PointerAssignment.Stick(StickSide.RIGHT, nx, ny)
        }
    }

    // 2. D-Pad cluster (allows thumb sliding between adjacent circles for diagonals).
    if (hypot(pos.x - layout.dpadClusterCenter.x, pos.y - layout.dpadClusterCenter.y) <= layout.dpadClusterRadius) {
        val dirs = hitTestDpad(layout, pos)
        if (dirs.isNotEmpty()) {
            return PointerAssignment.DpadCluster(dirs)
        }
    }

    // 3. Face button diamond cluster (allows thumb rolling across A+B, X+Y, etc.).
    if (hypot(pos.x - layout.faceClusterCenter.x, pos.y - layout.faceClusterCenter.y) <= layout.faceClusterRadius) {
        val btns = hitTestFaceCluster(layout, pos)
        if (btns.isNotEmpty()) {
            return PointerAssignment.FaceCluster(btns)
        }
    }

    // 4. Pill buttons (Back / Start).
    for ((button, pill) in layout.pillButtons) {
        if (pill.contains(pos)) {
            return PointerAssignment.SingleButton(button)
        }
    }

    // 5. Individual circular buttons (LT, LB, RB, RT, Home, L3, R3) — pick nearest on overlap.
    var bestButton: GamepadButton? = null
    var bestDist = Float.MAX_VALUE
    for ((button, target) in layout.singleButtons) {
        if (target.contains(pos, hitScale = 1.2f)) {
            val d = target.distanceTo(pos)
            if (d < bestDist) {
                bestDist = d
                bestButton = button
            }
        }
    }
    if (bestButton != null) {
        return PointerAssignment.SingleButton(bestButton)
    }

    return null
}

private fun hitTestDpad(layout: GamepadLayout, pos: Offset): Set<DpadDirection> {
    val result = mutableSetOf<DpadDirection>()
    for ((direction, target) in layout.dpadButtons) {
        if (target.contains(pos, hitScale = 1.32f)) {
            result.add(direction)
        }
    }
    // If finger sits in the dead center gap between orthogonal circles, pick closest direction(s).
    if (result.isEmpty()) {
        val dx = pos.x - layout.dpadClusterCenter.x
        val dy = pos.y - layout.dpadClusterCenter.y
        val dist = hypot(dx, dy)
        if (dist <= layout.dpadClusterRadius && dist > layout.unit * 0.02f) {
            if (kotlin.math.abs(dy) >= kotlin.math.abs(dx) * 0.55f) {
                result.add(if (dy < 0f) DpadDirection.UP else DpadDirection.DOWN)
            }
            if (kotlin.math.abs(dx) >= kotlin.math.abs(dy) * 0.55f) {
                result.add(if (dx < 0f) DpadDirection.LEFT else DpadDirection.RIGHT)
            }
        }
    }
    return result
}

private fun hitTestFaceCluster(layout: GamepadLayout, pos: Offset): Set<GamepadButton> {
    val result = mutableSetOf<GamepadButton>()
    for ((button, target) in layout.faceButtons) {
        if (target.contains(pos, hitScale = 1.24f)) {
            result.add(button)
        }
    }
    return result
}

private fun computeStickVector(target: StickTarget, pos: Offset): Pair<Float, Float> {
    val dx = pos.x - target.center.x
    val dy = pos.y - target.center.y
    val dist = hypot(dx, dy)
    if (dist <= 0.001f || target.maxTravel <= 0.001f) return 0f to 0f
    val clamped = dist.coerceAtMost(target.maxTravel)
    val scale = clamped / dist
    val nx = ((dx * scale) / target.maxTravel).coerceIn(-1f, 1f)
    val ny = ((dy * scale) / target.maxTravel).coerceIn(-1f, 1f)
    return nx to ny
}

private fun DrawScope.drawLabeledCircle(
    target: CircleTarget,
    label: String,
    pressed: Boolean,
    strokeWidth: Float,
    textMeasurer: TextMeasurer,
    textStyle: TextStyle,
) {
    if (pressed) {
        drawCircle(
            color = OledColors.White.copy(alpha = 0.08f),
            radius = target.radius * 1.14f,
            center = target.center,
        )
    }
    drawCircle(
        color = if (pressed) OledColors.FillPressed else OledColors.Black,
        radius = target.radius,
        center = target.center,
    )
    drawCircle(
        color = if (pressed) OledColors.OutlinePressed else OledColors.Outline,
        radius = target.radius,
        center = target.center,
        style = Stroke(width = if (pressed) strokeWidth * 1.35f else strokeWidth),
    )

    val measured = textMeasurer.measure(label, textStyle)
    drawText(
        textLayoutResult = measured,
        topLeft = Offset(
            target.center.x - measured.size.width / 2f,
            target.center.y - measured.size.height / 2f,
        ),
    )
}

private fun DrawScope.drawDpadCircle(
    target: CircleTarget,
    direction: DpadDirection,
    pressed: Boolean,
    strokeWidth: Float,
) {
    if (pressed) {
        drawCircle(
            color = OledColors.White.copy(alpha = 0.08f),
            radius = target.radius * 1.14f,
            center = target.center,
        )
    }
    drawCircle(
        color = if (pressed) OledColors.FillPressed else OledColors.Black,
        radius = target.radius,
        center = target.center,
    )
    drawCircle(
        color = if (pressed) OledColors.OutlinePressed else OledColors.Outline,
        radius = target.radius,
        center = target.center,
        style = Stroke(width = if (pressed) strokeWidth * 1.35f else strokeWidth),
    )

    // Razor-sharp geometric chevron (^, v, <, >) matching OLED minimalist styling.
    val arm = target.radius * 0.30f
    val c = target.center
    val path = Path().apply {
        when (direction) {
            DpadDirection.UP -> {
                moveTo(c.x - arm, c.y + arm * 0.45f)
                lineTo(c.x, c.y - arm * 0.55f)
                lineTo(c.x + arm, c.y + arm * 0.45f)
            }

            DpadDirection.DOWN -> {
                moveTo(c.x - arm, c.y - arm * 0.45f)
                lineTo(c.x, c.y + arm * 0.55f)
                lineTo(c.x + arm, c.y - arm * 0.45f)
            }

            DpadDirection.LEFT -> {
                moveTo(c.x + arm * 0.45f, c.y - arm)
                lineTo(c.x - arm * 0.55f, c.y)
                lineTo(c.x + arm * 0.45f, c.y + arm)
            }

            DpadDirection.RIGHT -> {
                moveTo(c.x - arm * 0.45f, c.y - arm)
                lineTo(c.x + arm * 0.55f, c.y)
                lineTo(c.x - arm * 0.45f, c.y + arm)
            }
        }
    }
    drawPath(
        path = path,
        color = OledColors.White,
        style = Stroke(
            width = strokeWidth * 1.35f,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        ),
    )
}

private fun DrawScope.drawArrowPill(
    target: PillTarget,
    pointingRight: Boolean,
    pressed: Boolean,
    strokeWidth: Float,
) {
    val corner = CornerRadius(target.height / 2f, target.height / 2f)
    if (pressed) {
        drawRoundRect(
            color = OledColors.White.copy(alpha = 0.08f),
            topLeft = Offset(target.rect.left - 4f, target.rect.top - 4f),
            size = Size(target.width + 8f, target.height + 8f),
            cornerRadius = CornerRadius(corner.x + 4f, corner.y + 4f),
        )
    }
    drawRoundRect(
        color = if (pressed) OledColors.FillPressed else OledColors.Black,
        topLeft = target.rect.topLeft,
        size = target.rect.size,
        cornerRadius = corner,
    )
    drawRoundRect(
        color = if (pressed) OledColors.OutlinePressed else OledColors.Outline,
        topLeft = target.rect.topLeft,
        size = target.rect.size,
        cornerRadius = corner,
        style = Stroke(width = if (pressed) strokeWidth * 1.35f else strokeWidth),
    )

    // Crisp horizontal arrow shaft + head.
    val halfShaft = target.height * 0.30f
    val head = target.height * 0.19f
    val cx = target.center.x
    val cy = target.center.y
    val dir = if (pointingRight) 1f else -1f

    drawLine(
        color = OledColors.White,
        start = Offset(cx - halfShaft * dir, cy),
        end = Offset(cx + halfShaft * dir, cy),
        strokeWidth = strokeWidth * 1.25f,
        cap = StrokeCap.Round,
    )
    val headPath = Path().apply {
        moveTo(cx + (halfShaft - head) * dir, cy - head)
        lineTo(cx + halfShaft * dir, cy)
        lineTo(cx + (halfShaft - head) * dir, cy + head)
    }
    drawPath(
        path = headPath,
        color = OledColors.White,
        style = Stroke(
            width = strokeWidth * 1.25f,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        ),
    )
}

private fun DrawScope.drawHomeCircle(
    target: CircleTarget,
    pressed: Boolean,
    strokeWidth: Float,
) {
    if (pressed) {
        drawCircle(
            color = OledColors.White.copy(alpha = 0.08f),
            radius = target.radius * 1.14f,
            center = target.center,
        )
    }
    drawCircle(
        color = if (pressed) OledColors.FillPressed else OledColors.Black,
        radius = target.radius,
        center = target.center,
    )
    drawCircle(
        color = if (pressed) OledColors.OutlinePressed else OledColors.Outline,
        radius = target.radius,
        center = target.center,
        style = Stroke(width = if (pressed) strokeWidth * 1.35f else strokeWidth),
    )

    // Minimalist monochrome gamepad glyph centered inside the Home/Guide circle.
    val s = target.radius * 0.56f
    val cx = target.center.x
    val cy = target.center.y
    val body = Path().apply {
        moveTo(cx - s * 0.52f, cy - s * 0.38f)
        cubicTo(
            cx - s * 0.90f, cy - s * 0.38f,
            cx - s * 1.06f, cy + s * 0.05f,
            cx - s * 0.98f, cy + s * 0.45f,
        )
        cubicTo(
            cx - s * 0.92f, cy + s * 0.68f,
            cx - s * 0.68f, cy + s * 0.68f,
            cx - s * 0.48f, cy + s * 0.34f,
        )
        lineTo(cx + s * 0.48f, cy + s * 0.34f)
        cubicTo(
            cx + s * 0.68f, cy + s * 0.68f,
            cx + s * 0.92f, cy + s * 0.68f,
            cx + s * 0.98f, cy + s * 0.45f,
        )
        cubicTo(
            cx + s * 1.06f, cy + s * 0.05f,
            cx + s * 0.90f, cy - s * 0.38f,
            cx + s * 0.52f, cy - s * 0.38f,
        )
        close()
    }
    drawPath(
        path = body,
        color = OledColors.White,
        style = Stroke(
            width = strokeWidth * 1.05f,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        ),
    )
    // Mini D-pad cross on left of icon
    val dx = cx - s * 0.42f
    val dy = cy - s * 0.02f
    val arm = s * 0.16f
    drawLine(OledColors.White, Offset(dx - arm, dy), Offset(dx + arm, dy), strokeWidth = strokeWidth * 0.9f, cap = StrokeCap.Round)
    drawLine(OledColors.White, Offset(dx, dy - arm), Offset(dx, dy + arm), strokeWidth = strokeWidth * 0.9f, cap = StrokeCap.Round)
    // Mini face button dots on right of icon
    val fx = cx + s * 0.42f
    val fy = cy - s * 0.02f
    val dotR = (strokeWidth * 0.62f).coerceAtLeast(1.8f)
    drawCircle(OledColors.White, dotR, Offset(fx, fy - arm * 0.75f))
    drawCircle(OledColors.White, dotR, Offset(fx, fy + arm * 0.75f))
    drawCircle(OledColors.White, dotR, Offset(fx - arm * 0.75f, fy))
    drawCircle(OledColors.White, dotR, Offset(fx + arm * 0.75f, fy))
}

private fun DrawScope.drawAnalogStick(
    target: StickTarget,
    nx: Float,
    ny: Float,
    strokeWidth: Float,
    gripDots: List<Offset>,
) {
    val active = nx != 0f || ny != 0f

    // Outer socket ring
    drawCircle(
        color = OledColors.StickBaseFill,
        radius = target.outerRadius,
        center = target.center,
    )
    drawCircle(
        color = if (active) Color(0xFF777777) else OledColors.Outline,
        radius = target.outerRadius,
        center = target.center,
        style = Stroke(width = strokeWidth),
    )

    // Subtle cardinal guide ticks on the outer bezel
    val tickInner = target.outerRadius * 0.87f
    val tickOuter = target.outerRadius * 0.95f
    for (angleDeg in intArrayOf(0, 90, 180, 270)) {
        val rad = angleDeg * (PI / 180.0)
        val c = cos(rad).toFloat()
        val s = sin(rad).toFloat()
        drawLine(
            color = OledColors.OutlineSubtle,
            start = Offset(target.center.x + c * tickInner, target.center.y + s * tickInner),
            end = Offset(target.center.x + c * tickOuter, target.center.y + s * tickOuter),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round,
        )
    }

    val capCenter = Offset(
        target.center.x + nx * target.maxTravel,
        target.center.y + ny * target.maxTravel,
    )

    // Subtle recessed collar line when deflected from center
    if (active) {
        drawLine(
            color = OledColors.OutlineSubtle,
            start = target.center,
            end = capCenter,
            strokeWidth = strokeWidth * 1.4f,
            cap = StrokeCap.Round,
        )
    }

    // Draggable grey textured inner thumbstick cap
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(OledColors.StickCapInner, OledColors.StickCapOuter),
            center = Offset(capCenter.x - target.capRadius * 0.18f, capCenter.y - target.capRadius * 0.18f),
            radius = target.capRadius * 1.25f,
        ),
        radius = target.capRadius,
        center = capCenter,
    )

    // Concentric knurled thumb-grip grooves
    drawCircle(
        color = OledColors.StickTexture,
        radius = target.capRadius * 0.78f,
        center = capCenter,
        style = Stroke(width = strokeWidth * 0.9f),
    )
    drawCircle(
        color = OledColors.StickTexture.copy(alpha = 0.65f),
        radius = target.capRadius * 0.56f,
        center = capCenter,
        style = Stroke(width = strokeWidth * 0.7f),
    )

    // Micro-dimple grip dot texture inside the inner thumb cap
    val dotRadius = (target.capRadius * 0.036f).coerceAtLeast(1.4f)
    for (pt in gripDots) {
        drawCircle(
            color = OledColors.StickTexture.copy(alpha = 0.9f),
            radius = dotRadius,
            center = Offset(
                capCenter.x + pt.x * target.capRadius,
                capCenter.y + pt.y * target.capRadius,
            ),
        )
    }

    // Outer cap rim highlights white subtly while dragged
    drawCircle(
        color = if (active) OledColors.White else Color(0xFF707070),
        radius = target.capRadius,
        center = capCenter,
        style = Stroke(width = if (active) strokeWidth * 1.3f else strokeWidth),
    )
}

private fun buildThumbstickTexturePoints(): List<Offset> {
    val points = mutableListOf<Offset>()
    val rings = listOf(
        0.22f to 6,
        0.40f to 12,
        0.67f to 18,
    )
    for ((r, count) in rings) {
        for (i in 0 until count) {
            val angle = (2.0 * PI * i) / count
            points.add(Offset((cos(angle) * r).toFloat(), (sin(angle) * r).toFloat()))
        }
    }
    return points
}
