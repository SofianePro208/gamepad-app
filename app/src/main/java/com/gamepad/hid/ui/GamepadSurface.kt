package com.gamepad.hid.ui

import android.os.SystemClock
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gamepad.hid.hid.ControlId
import com.gamepad.hid.hid.ControlPlacement
import com.gamepad.hid.hid.DpadDirection
import com.gamepad.hid.hid.EdgeMistouchGuard
import com.gamepad.hid.hid.GamepadButton
import com.gamepad.hid.hid.GamepadLayoutProfile
import com.gamepad.hid.hid.GamepadPresets
import com.gamepad.hid.hid.GamepadState
import com.gamepad.hid.ui.theme.OledColors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

private enum class StickSide { LEFT, RIGHT }

private sealed interface PointerAssignment {
    data class SingleButton(val button: GamepadButton) : PointerAssignment
    data class MacroButton(val slot: Int) : PointerAssignment
    data class DpadCluster(val directions: Set<DpadDirection>) : PointerAssignment
    data class FaceCluster(val buttons: Set<GamepadButton>) : PointerAssignment
    data class Stick(val side: StickSide, val origin: Offset, val nx: Float, val ny: Float) : PointerAssignment
}

/**
 * Full-screen OLED gamepad surface with unified `awaitPointerEventScope` multi-touch:
 * - Supports layout presets, left-handed mirroring, per-control scale/opacity/visibility
 * - Supports Floating Analog Sticks (center spawns under thumb in lower-left / lower-right zone)
 * - Supports Trigger Hold (double-tap lock on LT/RT with emerald lock ring)
 * - Supports optional floating Macro buttons (M1, M2)
 * - Supports Interactive Layout Editor (1-finger drag to move, 2-finger pinch to resize)
 */
@Composable
fun GamepadSurface(
    stateProvider: () -> GamepadState,
    onStateChanged: (GamepadState) -> Unit,
    layoutProfile: GamepadLayoutProfile = GamepadPresets.DEFAULT,
    mirrorLayout: Boolean = false,
    floatingSticks: Boolean = false,
    edgeGuardMarginDp: Int = 0,
    triggerHoldEnabled: Boolean = false,
    ltLocked: Boolean = false,
    rtLocked: Boolean = false,
    onToggleTriggerLock: (GamepadButton) -> Unit = {},
    onMacroTrigger: (Int) -> Unit = {},
    isEditingLayout: Boolean = false,
    selectedControl: ControlId? = null,
    onSelectControl: (ControlId?) -> Unit = {},
    onUpdateControlPlacement: (ControlId, ControlPlacement) -> Unit = { _, _ -> },
    hapticsEnabled: Boolean = true,
    touchEnabled: Boolean = true,
    showLiveDebug: Boolean = false,
    debugHex: String = "",
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()

    val curOnStateChanged by rememberUpdatedState(onStateChanged)
    val curHaptics by rememberUpdatedState(hapticsEnabled)
    val curTouchEnabled by rememberUpdatedState(touchEnabled)
    val curFloatingSticks by rememberUpdatedState(floatingSticks)
    val curEdgeGuardPx by rememberUpdatedState(with(density) { edgeGuardMarginDp.coerceIn(0, 36).dp.toPx() })
    val curTriggerHold by rememberUpdatedState(triggerHoldEnabled)
    val curLtLocked by rememberUpdatedState(ltLocked)
    val curRtLocked by rememberUpdatedState(rtLocked)
    val curOnToggleLock by rememberUpdatedState(onToggleTriggerLock)
    val curOnMacro by rememberUpdatedState(onMacroTrigger)
    val curEditing by rememberUpdatedState(isEditingLayout)
    val curProfile by rememberUpdatedState(layoutProfile)
    val curMirror by rememberUpdatedState(mirrorLayout)
    val curSelected by rememberUpdatedState(selectedControl)
    val curOnSelect by rememberUpdatedState(onSelectControl)
    val curOnUpdatePlacement by rememberUpdatedState(onUpdateControlPlacement)

    // Floating stick origins updated without recomposition (read inside Canvas draw scope).
    var floatingLeftOrigin by remember { mutableStateOf<Offset?>(null) }
    var floatingRightOrigin by remember { mutableStateOf<Offset?>(null) }

    val gripDots = remember { buildThumbstickTexturePoints() }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(OledColors.Black),
    ) {
        val widthPx = with(density) { maxWidth.toPx() }
        val heightPx = with(density) { maxHeight.toPx() }
        val layout = remember(widthPx, heightPx, layoutProfile, mirrorLayout) {
            GamepadLayout.compute(widthPx, heightPx, layoutProfile, mirrorLayout)
        }
        val curLayout by rememberUpdatedState(layout)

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
                .pointerInput(widthPx, heightPx) {
                    val assignments = mutableMapOf<PointerId, PointerAssignment>()
                    var lastButtonsMask = 0
                    var lastDpadMask = 0
                    var lastLtUpMs = 0L
                    var lastRtUpMs = 0L

                    // Edit-mode drag/pinch tracking
                    var draggingControl: ControlId? = null
                    var dragStartPointer = Offset.Zero
                    var dragStartPlacement: ControlPlacement? = null
                    var lastPinchDist = 0f

                    fun triggerHaptic() {
                        if (curHaptics) {
                            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        }
                    }

                    fun publishGameplayState() {
                        var buttonsMask = 0
                        var dpadMask = 0
                        var leftX = 0f
                        var leftY = 0f
                        var rightX = 0f
                        var rightY = 0f
                        var newLeftOrigin: Offset? = null
                        var newRightOrigin: Offset? = null

                        for (assignment in assignments.values) {
                            when (assignment) {
                                is PointerAssignment.SingleButton -> {
                                    buttonsMask = buttonsMask or assignment.button.stateBit
                                }

                                is PointerAssignment.MacroButton -> Unit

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
                                        newLeftOrigin = assignment.origin
                                    } else {
                                        rightX = assignment.nx
                                        rightY = assignment.ny
                                        newRightOrigin = assignment.origin
                                    }
                                }
                            }
                        }

                        floatingLeftOrigin = if (curFloatingSticks) newLeftOrigin else null
                        floatingRightOrigin = if (curFloatingSticks) newRightOrigin else null

                        val newPressedButtons = buttonsMask and lastButtonsMask.inv()
                        val newPressedDpad = dpadMask and lastDpadMask.inv()
                        if (newPressedButtons != 0 || newPressedDpad != 0) {
                            triggerHaptic()
                        }
                        lastButtonsMask = buttonsMask
                        lastDpadMask = dpadMask

                        val lt = if ((buttonsMask and GamepadButton.LT.stateBit) != 0) 1f else 0f
                        val rt = if ((buttonsMask and GamepadButton.RT.stateBit) != 0) 1f else 0f

                        curOnStateChanged(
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
                            val activeLayout = curLayout

                            // ================= EDIT LAYOUT MODE =================
                            if (curEditing) {
                                if (assignments.isNotEmpty()) {
                                    assignments.clear()
                                    floatingLeftOrigin = null
                                    floatingRightOrigin = null
                                    publishGameplayState()
                                }
                                val pressed = event.changes.filter { it.pressed }
                                if (pressed.size >= 2) {
                                    draggingControl = null
                                    val targetId = curSelected
                                    val dist = hypot(
                                        pressed[0].position.x - pressed[1].position.x,
                                        pressed[0].position.y - pressed[1].position.y,
                                    )
                                    if (targetId != null && lastPinchDist > 10f && dist > 10f) {
                                        val ratio = dist / lastPinchDist
                                        val current = curProfile.placementFor(targetId)
                                        curOnUpdatePlacement(
                                            targetId,
                                            current.copy(scale = (current.scale * ratio).coerceIn(0.6f, 1.6f)),
                                        )
                                    }
                                    lastPinchDist = dist
                                    pressed.forEach { it.consume() }
                                } else if (pressed.size == 1) {
                                    lastPinchDist = 0f
                                    val ch = pressed[0]
                                    if (draggingControl == null) {
                                        val hit = hitTestEditControl(activeLayout, ch.position)
                                        if (hit != null) {
                                            draggingControl = hit
                                            dragStartPointer = ch.position
                                            dragStartPlacement = curProfile.placementFor(hit)
                                            curOnSelect(hit)
                                            triggerHaptic()
                                            ch.consume()
                                        }
                                    } else {
                                        val id = draggingControl!!
                                        val start = dragStartPlacement
                                        if (start != null && activeLayout.width > 0f && activeLayout.height > 0f) {
                                            val rawDx = (ch.position.x - dragStartPointer.x) / activeLayout.width
                                            val dy = (ch.position.y - dragStartPointer.y) / activeLayout.height
                                            // If mirrored, drag delta in X maps inverted into base profile coordinates.
                                            val dx = if (curMirror) -rawDx else rawDx
                                            curOnUpdatePlacement(
                                                id,
                                                start.copy(
                                                    xFrac = start.xFrac + dx,
                                                    yFrac = start.yFrac + dy,
                                                ),
                                            )
                                        }
                                        ch.consume()
                                    }
                                } else {
                                    lastPinchDist = 0f
                                    draggingControl = null
                                    dragStartPlacement = null
                                }
                                continue
                            }

                            // ================= GAMEPLAY MULTI-TOUCH MODE =================
                            if (!curTouchEnabled) {
                                if (assignments.isNotEmpty()) {
                                    assignments.clear()
                                    floatingLeftOrigin = null
                                    floatingRightOrigin = null
                                    publishGameplayState()
                                }
                                continue
                            }

                            val nowMs = SystemClock.uptimeMillis()
                            var changed = false
                            for (change in event.changes) {
                                val id = change.id
                                if (!change.pressed) {
                                    val removed = assignments.remove(id)
                                    if (removed != null) {
                                        if (removed is PointerAssignment.SingleButton) {
                                            if (removed.button == GamepadButton.LT) lastLtUpMs = nowMs
                                            if (removed.button == GamepadButton.RT) lastRtUpMs = nowMs
                                        }
                                        changed = true
                                    }
                                    change.consume()
                                    continue
                                }

                                val pos = change.position
                                val existing = assignments[id]
                                if (existing == null) {
                                    if (curEdgeGuardPx > 0f &&
                                        EdgeMistouchGuard.isInsideMargin(
                                            x = pos.x,
                                            y = pos.y,
                                            width = activeLayout.width,
                                            height = activeLayout.height,
                                            marginPx = curEdgeGuardPx,
                                        )
                                    ) {
                                        continue
                                    }
                                    val resolved = hitTestInitialPointer(
                                        layout = activeLayout,
                                        pos = pos,
                                        floatingSticks = curFloatingSticks,
                                        hasLeftStickActive = assignments.values.any { it is PointerAssignment.Stick && it.side == StickSide.LEFT },
                                        hasRightStickActive = assignments.values.any { it is PointerAssignment.Stick && it.side == StickSide.RIGHT },
                                    )
                                    if (resolved != null) {
                                        // Handle double-tap Trigger Hold lock/unlock on LT/RT
                                        if (curTriggerHold && resolved is PointerAssignment.SingleButton) {
                                            val btn = resolved.button
                                            if (btn == GamepadButton.LT) {
                                                if (curLtLocked) {
                                                    curOnToggleLock(GamepadButton.LT)
                                                    triggerHaptic()
                                                    lastLtUpMs = 0L
                                                } else if ((nowMs - lastLtUpMs) <= DOUBLE_TAP_LOCK_MS) {
                                                    curOnToggleLock(GamepadButton.LT)
                                                    triggerHaptic()
                                                    lastLtUpMs = 0L
                                                }
                                            } else if (btn == GamepadButton.RT) {
                                                if (curRtLocked) {
                                                    curOnToggleLock(GamepadButton.RT)
                                                    triggerHaptic()
                                                    lastRtUpMs = 0L
                                                } else if ((nowMs - lastRtUpMs) <= DOUBLE_TAP_LOCK_MS) {
                                                    curOnToggleLock(GamepadButton.RT)
                                                    triggerHaptic()
                                                    lastRtUpMs = 0L
                                                }
                                            }
                                        }
                                        if (resolved is PointerAssignment.MacroButton) {
                                            triggerHaptic()
                                            curOnMacro(resolved.slot)
                                        }
                                        assignments[id] = resolved
                                        changed = true
                                        change.consume()
                                    }
                                } else {
                                    when (existing) {
                                        is PointerAssignment.Stick -> {
                                            val target = if (existing.side == StickSide.LEFT) {
                                                activeLayout.leftStick
                                            } else {
                                                activeLayout.rightStick
                                            }
                                            val (nx, ny) = computeStickVector(existing.origin, target.maxTravel, pos)
                                            if (nx != existing.nx || ny != existing.ny) {
                                                assignments[id] = existing.copy(nx = nx, ny = ny)
                                                changed = true
                                            }
                                            change.consume()
                                        }

                                        is PointerAssignment.DpadCluster -> {
                                            val dirs = hitTestDpad(activeLayout, pos)
                                            if (dirs != existing.directions) {
                                                assignments[id] = PointerAssignment.DpadCluster(dirs)
                                                changed = true
                                            }
                                            change.consume()
                                        }

                                        is PointerAssignment.FaceCluster -> {
                                            val btns = hitTestFaceCluster(activeLayout, pos)
                                            if (btns != existing.buttons) {
                                                assignments[id] = PointerAssignment.FaceCluster(btns)
                                                changed = true
                                            }
                                            change.consume()
                                        }

                                        is PointerAssignment.SingleButton,
                                        is PointerAssignment.MacroButton -> {
                                            change.consume()
                                        }
                                    }
                                }
                            }

                            if (changed) {
                                publishGameplayState()
                            }
                        }
                    }
                },
        ) {
            val state = stateProvider()
            val editing = isEditingLayout

            fun effectiveAlpha(id: ControlId): Float {
                val style = layout.styles[id] ?: return 1f
                return if (editing && !style.visible) 0.28f else style.alpha
            }

            fun shouldDraw(id: ControlId): Boolean = editing || layout.isVisible(id)

            // Shoulder / Trigger / Thumb buttons (LT, LB, RB, RT, L3, R3)
            for (button in listOf(
                GamepadButton.LT,
                GamepadButton.LB,
                GamepadButton.RB,
                GamepadButton.RT,
                GamepadButton.L3,
                GamepadButton.R3,
            )) {
                val cid = GamepadLayout.controlIdFor(button) ?: continue
                if (!shouldDraw(cid)) continue
                val target = layout.singleButtons.getValue(button)
                val locked = (button == GamepadButton.LT && ltLocked) ||
                    (button == GamepadButton.RT && rtLocked)
                drawLabeledCircle(
                    target = target,
                    label = button.label,
                    pressed = state.isPressed(button) || locked,
                    locked = locked,
                    alpha = effectiveAlpha(cid),
                    strokeWidth = layout.strokeWidth,
                    textMeasurer = textMeasurer,
                    textStyle = if (button == GamepadButton.L3 || button == GamepadButton.R3) thumbStyle else shoulderStyle,
                )
            }

            // Top-center row: Select/Back pill, Home circle, Start pill
            if (shouldDraw(ControlId.BACK)) {
                drawArrowPill(
                    target = layout.pillButtons.getValue(GamepadButton.BACK),
                    pointingRight = false,
                    pressed = state.isPressed(GamepadButton.BACK),
                    alpha = effectiveAlpha(ControlId.BACK),
                    strokeWidth = layout.strokeWidth,
                )
            }
            if (shouldDraw(ControlId.HOME)) {
                drawHomeCircle(
                    target = layout.singleButtons.getValue(GamepadButton.HOME),
                    pressed = state.isPressed(GamepadButton.HOME),
                    alpha = effectiveAlpha(ControlId.HOME),
                    strokeWidth = layout.strokeWidth,
                )
            }
            if (shouldDraw(ControlId.START)) {
                drawArrowPill(
                    target = layout.pillButtons.getValue(GamepadButton.START),
                    pointingRight = true,
                    pressed = state.isPressed(GamepadButton.START),
                    alpha = effectiveAlpha(ControlId.START),
                    strokeWidth = layout.strokeWidth,
                )
            }

            // Mid-left: 4 separate circular D-Pad buttons (^, v, <, >)
            if (shouldDraw(ControlId.DPAD)) {
                val a = effectiveAlpha(ControlId.DPAD)
                for ((direction, target) in layout.dpadButtons) {
                    drawDpadCircle(
                        target = target,
                        direction = direction,
                        pressed = state.isDpadPressed(direction),
                        alpha = a,
                        strokeWidth = layout.strokeWidth,
                    )
                }
            }

            // Mid-right: Diamond layout Xbox face buttons (Y top, X left, B right, A bottom)
            if (shouldDraw(ControlId.FACE)) {
                val a = effectiveAlpha(ControlId.FACE)
                for ((button, target) in layout.faceButtons) {
                    drawLabeledCircle(
                        target = target,
                        label = button.label,
                        pressed = state.isPressed(button),
                        locked = false,
                        alpha = a,
                        strokeWidth = layout.strokeWidth,
                        textMeasurer = textMeasurer,
                        textStyle = faceStyle,
                    )
                }
            }

            // Optional floating Macro buttons (M1, M2) — hidden by default
            for (macroId in listOf(ControlId.MACRO_1, ControlId.MACRO_2)) {
                if (!shouldDraw(macroId)) continue
                val target = layout.macroButtons.getValue(macroId)
                drawLabeledCircle(
                    target = target,
                    label = macroId.label,
                    pressed = false,
                    locked = false,
                    alpha = effectiveAlpha(macroId),
                    strokeWidth = layout.strokeWidth,
                    textMeasurer = textMeasurer,
                    textStyle = thumbStyle,
                )
            }

            // Analog Sticks (fixed or floating under thumb)
            if (shouldDraw(ControlId.LEFT_STICK)) {
                val activeLeftCenter = floatingLeftOrigin ?: layout.leftStick.center
                val lTarget = if (floatingLeftOrigin != null) {
                    layout.leftStick.copy(center = activeLeftCenter)
                } else {
                    layout.leftStick
                }
                drawAnalogStick(
                    target = lTarget,
                    nx = state.leftX,
                    ny = state.leftY,
                    alpha = effectiveAlpha(ControlId.LEFT_STICK),
                    strokeWidth = layout.strokeWidth,
                    gripDots = gripDots,
                )
            }
            if (shouldDraw(ControlId.RIGHT_STICK)) {
                val activeRightCenter = floatingRightOrigin ?: layout.rightStick.center
                val rTarget = if (floatingRightOrigin != null) {
                    layout.rightStick.copy(center = activeRightCenter)
                } else {
                    layout.rightStick
                }
                drawAnalogStick(
                    target = rTarget,
                    nx = state.rightX,
                    ny = state.rightY,
                    alpha = effectiveAlpha(ControlId.RIGHT_STICK),
                    strokeWidth = layout.strokeWidth,
                    gripDots = gripDots,
                )
            }

            // Edit Layout Mode dashed selection rings & edge guard boundary preview
            if (editing) {
                val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                if (curEdgeGuardPx > 0f) {
                    val m = curEdgeGuardPx.coerceAtMost(minOf(layout.width, layout.height) * 0.25f)
                    drawRect(
                        color = OledColors.StatusWaiting.copy(alpha = 0.45f),
                        topLeft = Offset(m, m),
                        size = Size((layout.width - 2f * m).coerceAtLeast(0f), (layout.height - 2f * m).coerceAtLeast(0f)),
                        style = Stroke(width = 1.5f, pathEffect = dash),
                    )
                }
                for ((id, bounds) in layout.editBounds) {
                    val isSelected = id == selectedControl
                    drawCircle(
                        color = if (isSelected) OledColors.StatusConnected else OledColors.Outline.copy(alpha = 0.45f),
                        radius = bounds.radius + 6f,
                        center = bounds.center,
                        style = Stroke(
                            width = if (isSelected) layout.strokeWidth * 1.6f else layout.strokeWidth * 0.9f,
                            pathEffect = if (isSelected) null else dash,
                        ),
                    )
                }
            }

            // Optional minimalist bottom-center raw HID report hex monitor
            if (showLiveDebug && !editing) {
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

private fun hitTestEditControl(layout: GamepadLayout, pos: Offset): ControlId? {
    var bestId: ControlId? = null
    var bestDist = Float.MAX_VALUE
    for ((id, bounds) in layout.editBounds) {
        val d = bounds.distanceTo(pos)
        if (d <= bounds.radius * 1.15f && d < bestDist) {
            bestDist = d
            bestId = id
        }
    }
    return bestId
}

private fun hitTestInitialPointer(
    layout: GamepadLayout,
    pos: Offset,
    floatingSticks: Boolean,
    hasLeftStickActive: Boolean,
    hasRightStickActive: Boolean,
): PointerAssignment? {
    // 1. Macro buttons (when visible)
    for ((macroId, target) in layout.macroButtons) {
        if (layout.isVisible(macroId) && target.contains(pos, hitScale = 1.25f)) {
            return PointerAssignment.MacroButton(if (macroId == ControlId.MACRO_1) 1 else 2)
        }
    }

    // 2. Fixed analog stick rings take priority when visible & inside ring.
    val leftVisible = layout.isVisible(ControlId.LEFT_STICK)
    val rightVisible = layout.isVisible(ControlId.RIGHT_STICK)
    val inLeftStick = leftVisible && !hasLeftStickActive && layout.leftStick.contains(pos, hitScale = 1.08f)
    val inRightStick = rightVisible && !hasRightStickActive && layout.rightStick.contains(pos, hitScale = 1.08f)
    if (inLeftStick || inRightStick) {
        val leftDist = hypot(pos.x - layout.leftStick.center.x, pos.y - layout.leftStick.center.y)
        val rightDist = hypot(pos.x - layout.rightStick.center.x, pos.y - layout.rightStick.center.y)
        return if (inLeftStick && (!inRightStick || leftDist <= rightDist)) {
            val origin = if (floatingSticks) pos else layout.leftStick.center
            val (nx, ny) = computeStickVector(origin, layout.leftStick.maxTravel, pos)
            PointerAssignment.Stick(StickSide.LEFT, origin, nx, ny)
        } else {
            val origin = if (floatingSticks) pos else layout.rightStick.center
            val (nx, ny) = computeStickVector(origin, layout.rightStick.maxTravel, pos)
            PointerAssignment.Stick(StickSide.RIGHT, origin, nx, ny)
        }
    }

    // 3. D-Pad cluster
    if (layout.isVisible(ControlId.DPAD) &&
        hypot(pos.x - layout.dpadClusterCenter.x, pos.y - layout.dpadClusterCenter.y) <= layout.dpadClusterRadius
    ) {
        val dirs = hitTestDpad(layout, pos)
        if (dirs.isNotEmpty()) {
            return PointerAssignment.DpadCluster(dirs)
        }
    }

    // 4. Face button diamond cluster
    if (layout.isVisible(ControlId.FACE) &&
        hypot(pos.x - layout.faceClusterCenter.x, pos.y - layout.faceClusterCenter.y) <= layout.faceClusterRadius
    ) {
        val btns = hitTestFaceCluster(layout, pos)
        if (btns.isNotEmpty()) {
            return PointerAssignment.FaceCluster(btns)
        }
    }

    // 5. Pill buttons (Back / Start)
    for ((button, pill) in layout.pillButtons) {
        val cid = GamepadLayout.controlIdFor(button) ?: continue
        if (layout.isVisible(cid) && pill.contains(pos)) {
            return PointerAssignment.SingleButton(button)
        }
    }

    // 6. Individual circular buttons (LT, LB, RB, RT, Home, L3, R3)
    var bestButton: GamepadButton? = null
    var bestDist = Float.MAX_VALUE
    for ((button, target) in layout.singleButtons) {
        val cid = GamepadLayout.controlIdFor(button) ?: continue
        if (!layout.isVisible(cid)) continue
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

    // 7. Floating Analog Sticks spawn anywhere inside open lower-left / lower-right touch zones.
    if (floatingSticks && pos.y >= layout.height * 0.44f) {
        if (leftVisible && !hasLeftStickActive && pos.x < layout.width * 0.48f) {
            return PointerAssignment.Stick(StickSide.LEFT, pos, 0f, 0f)
        }
        if (rightVisible && !hasRightStickActive && pos.x >= layout.width * 0.52f) {
            return PointerAssignment.Stick(StickSide.RIGHT, pos, 0f, 0f)
        }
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
    if (result.isEmpty()) {
        val dx = pos.x - layout.dpadClusterCenter.x
        val dy = pos.y - layout.dpadClusterCenter.y
        val dist = hypot(dx, dy)
        if (dist <= layout.dpadClusterRadius && dist > layout.unit * 0.02f) {
            if (abs(dy) >= abs(dx) * 0.55f) {
                result.add(if (dy < 0f) DpadDirection.UP else DpadDirection.DOWN)
            }
            if (abs(dx) >= abs(dy) * 0.55f) {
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

private fun computeStickVector(origin: Offset, maxTravel: Float, pos: Offset): Pair<Float, Float> {
    val dx = pos.x - origin.x
    val dy = pos.y - origin.y
    val dist = hypot(dx, dy)
    if (dist <= 0.001f || maxTravel <= 0.001f) return 0f to 0f
    val clamped = dist.coerceAtMost(maxTravel)
    val scale = clamped / dist
    val nx = ((dx * scale) / maxTravel).coerceIn(-1f, 1f)
    val ny = ((dy * scale) / maxTravel).coerceIn(-1f, 1f)
    return nx to ny
}

private fun DrawScope.drawLabeledCircle(
    target: CircleTarget,
    label: String,
    pressed: Boolean,
    locked: Boolean,
    alpha: Float,
    strokeWidth: Float,
    textMeasurer: TextMeasurer,
    textStyle: TextStyle,
) {
    if (locked) {
        drawCircle(
            color = OledColors.StatusConnected.copy(alpha = 0.85f * alpha),
            radius = target.radius * 1.18f,
            center = target.center,
            style = Stroke(width = strokeWidth * 1.6f),
        )
    } else if (pressed) {
        drawCircle(
            color = OledColors.White.copy(alpha = 0.08f * alpha),
            radius = target.radius * 1.14f,
            center = target.center,
        )
    }
    drawCircle(
        color = (if (pressed) OledColors.FillPressed else OledColors.Black).copy(alpha = alpha),
        radius = target.radius,
        center = target.center,
    )
    val outlineColor = when {
        locked -> OledColors.StatusConnected
        pressed -> OledColors.OutlinePressed
        else -> OledColors.Outline
    }
    drawCircle(
        color = outlineColor.copy(alpha = alpha),
        radius = target.radius,
        center = target.center,
        style = Stroke(width = if (pressed || locked) strokeWidth * 1.35f else strokeWidth),
    )

    val measured = textMeasurer.measure(label, textStyle.copy(color = OledColors.White.copy(alpha = alpha)))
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
    alpha: Float,
    strokeWidth: Float,
) {
    if (pressed) {
        drawCircle(
            color = OledColors.White.copy(alpha = 0.08f * alpha),
            radius = target.radius * 1.14f,
            center = target.center,
        )
    }
    drawCircle(
        color = (if (pressed) OledColors.FillPressed else OledColors.Black).copy(alpha = alpha),
        radius = target.radius,
        center = target.center,
    )
    drawCircle(
        color = (if (pressed) OledColors.OutlinePressed else OledColors.Outline).copy(alpha = alpha),
        radius = target.radius,
        center = target.center,
        style = Stroke(width = if (pressed) strokeWidth * 1.35f else strokeWidth),
    )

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
        color = OledColors.White.copy(alpha = alpha),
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
    alpha: Float,
    strokeWidth: Float,
) {
    val corner = CornerRadius(target.height / 2f, target.height / 2f)
    if (pressed) {
        drawRoundRect(
            color = OledColors.White.copy(alpha = 0.08f * alpha),
            topLeft = Offset(target.rect.left - 4f, target.rect.top - 4f),
            size = Size(target.width + 8f, target.height + 8f),
            cornerRadius = CornerRadius(corner.x + 4f, corner.y + 4f),
        )
    }
    drawRoundRect(
        color = (if (pressed) OledColors.FillPressed else OledColors.Black).copy(alpha = alpha),
        topLeft = target.rect.topLeft,
        size = target.rect.size,
        cornerRadius = corner,
    )
    drawRoundRect(
        color = (if (pressed) OledColors.OutlinePressed else OledColors.Outline).copy(alpha = alpha),
        topLeft = target.rect.topLeft,
        size = target.rect.size,
        cornerRadius = corner,
        style = Stroke(width = if (pressed) strokeWidth * 1.35f else strokeWidth),
    )

    val halfShaft = target.height * 0.30f
    val head = target.height * 0.19f
    val cx = target.center.x
    val cy = target.center.y
    val dir = if (pointingRight) 1f else -1f

    drawLine(
        color = OledColors.White.copy(alpha = alpha),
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
        color = OledColors.White.copy(alpha = alpha),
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
    alpha: Float,
    strokeWidth: Float,
) {
    if (pressed) {
        drawCircle(
            color = OledColors.White.copy(alpha = 0.08f * alpha),
            radius = target.radius * 1.14f,
            center = target.center,
        )
    }
    drawCircle(
        color = (if (pressed) OledColors.FillPressed else OledColors.Black).copy(alpha = alpha),
        radius = target.radius,
        center = target.center,
    )
    drawCircle(
        color = (if (pressed) OledColors.OutlinePressed else OledColors.Outline).copy(alpha = alpha),
        radius = target.radius,
        center = target.center,
        style = Stroke(width = if (pressed) strokeWidth * 1.35f else strokeWidth),
    )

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
        color = OledColors.White.copy(alpha = alpha),
        style = Stroke(
            width = strokeWidth * 1.05f,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        ),
    )
    val dx = cx - s * 0.42f
    val dy = cy - s * 0.02f
    val arm = s * 0.16f
    drawLine(OledColors.White.copy(alpha = alpha), Offset(dx - arm, dy), Offset(dx + arm, dy), strokeWidth = strokeWidth * 0.9f, cap = StrokeCap.Round)
    drawLine(OledColors.White.copy(alpha = alpha), Offset(dx, dy - arm), Offset(dx, dy + arm), strokeWidth = strokeWidth * 0.9f, cap = StrokeCap.Round)
    val fx = cx + s * 0.42f
    val fy = cy - s * 0.02f
    val dotR = (strokeWidth * 0.62f).coerceAtLeast(1.8f)
    val wc = OledColors.White.copy(alpha = alpha)
    drawCircle(wc, dotR, Offset(fx, fy - arm * 0.75f))
    drawCircle(wc, dotR, Offset(fx, fy + arm * 0.75f))
    drawCircle(wc, dotR, Offset(fx - arm * 0.75f, fy))
    drawCircle(wc, dotR, Offset(fx + arm * 0.75f, fy))
}

private fun DrawScope.drawAnalogStick(
    target: StickTarget,
    nx: Float,
    ny: Float,
    alpha: Float,
    strokeWidth: Float,
    gripDots: List<Offset>,
) {
    val active = nx != 0f || ny != 0f

    drawCircle(
        color = OledColors.StickBaseFill.copy(alpha = alpha),
        radius = target.outerRadius,
        center = target.center,
    )
    drawCircle(
        color = (if (active) Color(0xFF777777) else OledColors.Outline).copy(alpha = alpha),
        radius = target.outerRadius,
        center = target.center,
        style = Stroke(width = strokeWidth),
    )

    val tickInner = target.outerRadius * 0.87f
    val tickOuter = target.outerRadius * 0.95f
    for (angleDeg in intArrayOf(0, 90, 180, 270)) {
        val rad = angleDeg * (PI / 180.0)
        val c = cos(rad).toFloat()
        val s = sin(rad).toFloat()
        drawLine(
            color = OledColors.OutlineSubtle.copy(alpha = alpha),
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

    if (active) {
        drawLine(
            color = OledColors.OutlineSubtle.copy(alpha = alpha),
            start = target.center,
            end = capCenter,
            strokeWidth = strokeWidth * 1.4f,
            cap = StrokeCap.Round,
        )
    }

    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(OledColors.StickCapInner.copy(alpha = alpha), OledColors.StickCapOuter.copy(alpha = alpha)),
            center = Offset(capCenter.x - target.capRadius * 0.18f, capCenter.y - target.capRadius * 0.18f),
            radius = target.capRadius * 1.25f,
        ),
        radius = target.capRadius,
        center = capCenter,
    )

    drawCircle(
        color = OledColors.StickTexture.copy(alpha = alpha),
        radius = target.capRadius * 0.78f,
        center = capCenter,
        style = Stroke(width = strokeWidth * 0.9f),
    )
    drawCircle(
        color = OledColors.StickTexture.copy(alpha = 0.65f * alpha),
        radius = target.capRadius * 0.56f,
        center = capCenter,
        style = Stroke(width = strokeWidth * 0.7f),
    )

    val dotRadius = (target.capRadius * 0.036f).coerceAtLeast(1.4f)
    for (pt in gripDots) {
        drawCircle(
            color = OledColors.StickTexture.copy(alpha = 0.9f * alpha),
            radius = dotRadius,
            center = Offset(
                capCenter.x + pt.x * target.capRadius,
                capCenter.y + pt.y * target.capRadius,
            ),
        )
    }

    drawCircle(
        color = (if (active) OledColors.White else Color(0xFF707070)).copy(alpha = alpha),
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

private const val DOUBLE_TAP_LOCK_MS = 320L
