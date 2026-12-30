package com.gamepad.hid.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import com.gamepad.hid.hid.DpadDirection
import com.gamepad.hid.hid.GamepadButton
import kotlin.math.hypot
import kotlin.math.min

data class CircleTarget(
    val center: Offset,
    val radius: Float,
) {
    fun distanceTo(point: Offset): Float = hypot(point.x - center.x, point.y - center.y)

    fun contains(point: Offset, hitScale: Float = 1.15f): Boolean =
        distanceTo(point) <= radius * hitScale
}

data class PillTarget(
    val center: Offset,
    val width: Float,
    val height: Float,
) {
    val rect: Rect = Rect(
        left = center.x - width / 2f,
        top = center.y - height / 2f,
        right = center.x + width / 2f,
        bottom = center.y + height / 2f,
    )

    val roundRect: RoundRect = RoundRect(
        rect = rect,
        cornerRadius = CornerRadius(height / 2f, height / 2f),
    )

    fun contains(point: Offset, padding: Float = 12f): Boolean =
        point.x >= rect.left - padding &&
            point.x <= rect.right + padding &&
            point.y >= rect.top - padding &&
            point.y <= rect.bottom + padding
}

data class StickTarget(
    val center: Offset,
    val outerRadius: Float,
    val capRadius: Float,
    val maxTravel: Float,
) {
    fun contains(point: Offset, hitScale: Float = 1.18f): Boolean =
        hypot(point.x - center.x, point.y - center.y) <= outerRadius * hitScale
}

/**
 * Responsive landscape controller geometry computed strictly from available viewport bounds
 * so controls maintain crisp symmetry and generous touch clearance across 16:9 to 21:9 screens.
 */
data class GamepadLayout(
    val width: Float,
    val height: Float,
    val unit: Float,
    val strokeWidth: Float,
    val singleButtons: Map<GamepadButton, CircleTarget>,
    val pillButtons: Map<GamepadButton, PillTarget>,
    val dpadButtons: Map<DpadDirection, CircleTarget>,
    val faceButtons: Map<GamepadButton, CircleTarget>,
    val dpadClusterCenter: Offset,
    val dpadClusterRadius: Float,
    val faceClusterCenter: Offset,
    val faceClusterRadius: Float,
    val leftStick: StickTarget,
    val rightStick: StickTarget,
) {
    companion object {
        fun compute(width: Float, height: Float): GamepadLayout {
            val u = min(height, width * 0.52f)
            val stroke = (u * 0.0046f).coerceIn(1.5f, 4.5f)

            // Top-left & top-right shoulder/trigger circles (LT, LB ... RB, RT)
            val rShoulder = u * 0.075f
            val yShoulder = height * 0.165f
            val shoulderEdgeX = width * 0.105f
            val shoulderSpacing = rShoulder * 2.48f
            val ltTarget = CircleTarget(Offset(shoulderEdgeX, yShoulder), rShoulder)
            val lbTarget = CircleTarget(Offset(shoulderEdgeX + shoulderSpacing, yShoulder), rShoulder)
            val rtTarget = CircleTarget(Offset(width - shoulderEdgeX, yShoulder), rShoulder)
            val rbTarget = CircleTarget(Offset(width - shoulderEdgeX - shoulderSpacing, yShoulder), rShoulder)

            // Top-center row: Select/Back pill, Home/Guide circle, Start pill
            val yCenterRow = height * 0.140f
            val rHome = u * 0.062f
            val pillW = u * 0.150f
            val pillH = u * 0.086f
            val centerGap = u * 0.045f
            val homeCenter = Offset(width * 0.5f, yCenterRow)
            val backCenter = Offset(homeCenter.x - rHome - centerGap - pillW / 2f, yCenterRow)
            val startCenter = Offset(homeCenter.x + rHome + centerGap + pillW / 2f, yCenterRow)

            val homeTarget = CircleTarget(homeCenter, rHome)
            val backTarget = PillTarget(backCenter, pillW, pillH)
            val startTarget = PillTarget(startCenter, pillW, pillH)

            // Mid-left 4-way D-Pad (4 separate circular buttons: ^, v, <, >)
            val dpadCenter = Offset(width * 0.155f, height * 0.490f)
            val rDpad = u * 0.068f
            val dpadSpread = rDpad * 2.15f
            val dpadMap = mapOf(
                DpadDirection.UP to CircleTarget(Offset(dpadCenter.x, dpadCenter.y - dpadSpread), rDpad),
                DpadDirection.DOWN to CircleTarget(Offset(dpadCenter.x, dpadCenter.y + dpadSpread), rDpad),
                DpadDirection.LEFT to CircleTarget(Offset(dpadCenter.x - dpadSpread, dpadCenter.y), rDpad),
                DpadDirection.RIGHT to CircleTarget(Offset(dpadCenter.x + dpadSpread, dpadCenter.y), rDpad),
            )

            // Mid-right Xbox diamond face buttons (Y top, X left, B right, A bottom)
            val faceCenter = Offset(width * 0.845f, height * 0.490f)
            val rFace = u * 0.070f
            val faceSpread = rFace * 2.12f
            val faceMap = mapOf(
                GamepadButton.Y to CircleTarget(Offset(faceCenter.x, faceCenter.y - faceSpread), rFace),
                GamepadButton.X to CircleTarget(Offset(faceCenter.x - faceSpread, faceCenter.y), rFace),
                GamepadButton.B to CircleTarget(Offset(faceCenter.x + faceSpread, faceCenter.y), rFace),
                GamepadButton.A to CircleTarget(Offset(faceCenter.x, faceCenter.y + faceSpread), rFace),
            )

            // Bottom-left: L3 far left + large Left Analog Stick
            // Bottom-right: large Right Analog Stick + R3 far right
            val rThumbBtn = u * 0.065f
            val yThumbBtn = height * 0.825f
            val thumbBtnEdgeX = width * 0.088f
            val l3Target = CircleTarget(Offset(thumbBtnEdgeX, yThumbBtn), rThumbBtn)
            val r3Target = CircleTarget(Offset(width - thumbBtnEdgeX, yThumbBtn), rThumbBtn)

            val stickOuterR = u * 0.178f
            val stickCapR = stickOuterR * 0.56f
            val stickMaxTravel = stickOuterR * 0.52f
            val stickOffsetX = width * 0.308f
            val stickY = height * 0.750f

            val leftStick = StickTarget(
                center = Offset(stickOffsetX, stickY),
                outerRadius = stickOuterR,
                capRadius = stickCapR,
                maxTravel = stickMaxTravel,
            )
            val rightStick = StickTarget(
                center = Offset(width - stickOffsetX, stickY),
                outerRadius = stickOuterR,
                capRadius = stickCapR,
                maxTravel = stickMaxTravel,
            )

            return GamepadLayout(
                width = width,
                height = height,
                unit = u,
                strokeWidth = stroke,
                singleButtons = mapOf(
                    GamepadButton.LT to ltTarget,
                    GamepadButton.LB to lbTarget,
                    GamepadButton.RB to rbTarget,
                    GamepadButton.RT to rtTarget,
                    GamepadButton.HOME to homeTarget,
                    GamepadButton.L3 to l3Target,
                    GamepadButton.R3 to r3Target,
                ),
                pillButtons = mapOf(
                    GamepadButton.BACK to backTarget,
                    GamepadButton.START to startTarget,
                ),
                dpadButtons = dpadMap,
                faceButtons = faceMap,
                dpadClusterCenter = dpadCenter,
                dpadClusterRadius = dpadSpread + rDpad * 1.25f,
                faceClusterCenter = faceCenter,
                faceClusterRadius = faceSpread + rFace * 1.25f,
                leftStick = leftStick,
                rightStick = rightStick,
            )
        }
    }
}
