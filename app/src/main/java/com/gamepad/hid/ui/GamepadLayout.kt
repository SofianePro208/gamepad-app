package com.gamepad.hid.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import com.gamepad.hid.hid.ControlId
import com.gamepad.hid.hid.DpadDirection
import com.gamepad.hid.hid.GamepadButton
import com.gamepad.hid.hid.GamepadLayoutProfile
import com.gamepad.hid.hid.GamepadPresets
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

data class ControlVisualStyle(
    val alpha: Float = 1f,
    val visible: Boolean = true,
    val scale: Float = 1f,
)

/**
 * Responsive landscape controller geometry computed from a [GamepadLayoutProfile] so presets,
 * custom drag/pinch edits, opacity, visibility, and left-handed mirroring all work identically
 * across 16:9 to 21:9 screens.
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
    val macroButtons: Map<ControlId, CircleTarget>,
    val dpadClusterCenter: Offset,
    val dpadClusterRadius: Float,
    val faceClusterCenter: Offset,
    val faceClusterRadius: Float,
    val leftStick: StickTarget,
    val rightStick: StickTarget,
    val styles: Map<ControlId, ControlVisualStyle>,
    val editBounds: Map<ControlId, CircleTarget>,
) {
    fun isVisible(id: ControlId): Boolean = styles[id]?.visible ?: true
    fun alphaOf(id: ControlId): Float = styles[id]?.alpha ?: 1f

    companion object {
        fun controlIdFor(button: GamepadButton): ControlId? = when (button) {
            GamepadButton.LT -> ControlId.LT
            GamepadButton.LB -> ControlId.LB
            GamepadButton.RB -> ControlId.RB
            GamepadButton.RT -> ControlId.RT
            GamepadButton.BACK -> ControlId.BACK
            GamepadButton.HOME -> ControlId.HOME
            GamepadButton.START -> ControlId.START
            GamepadButton.L3 -> ControlId.L3
            GamepadButton.R3 -> ControlId.R3
            GamepadButton.A, GamepadButton.B, GamepadButton.X, GamepadButton.Y -> ControlId.FACE
        }

        fun compute(
            width: Float,
            height: Float,
            profile: GamepadLayoutProfile = GamepadPresets.DEFAULT,
            mirror: Boolean = false,
        ): GamepadLayout {
            val active = if (mirror) profile.mirrored() else profile
            val u = min(height, width * 0.52f)
            val stroke = (u * 0.0046f).coerceIn(1.5f, 4.5f)

            val styles = ControlId.entries.associateWith { id ->
                val p = active.placementFor(id)
                ControlVisualStyle(alpha = p.alpha, visible = p.visible, scale = p.scale)
            }

            fun centerOf(id: ControlId): Offset {
                val p = active.placementFor(id)
                return Offset(p.xFrac * width, p.yFrac * height)
            }

            fun scaleOf(id: ControlId): Float = active.placementFor(id).scale

            val ltTarget = CircleTarget(centerOf(ControlId.LT), u * 0.075f * scaleOf(ControlId.LT))
            val lbTarget = CircleTarget(centerOf(ControlId.LB), u * 0.075f * scaleOf(ControlId.LB))
            val rbTarget = CircleTarget(centerOf(ControlId.RB), u * 0.075f * scaleOf(ControlId.RB))
            val rtTarget = CircleTarget(centerOf(ControlId.RT), u * 0.075f * scaleOf(ControlId.RT))

            val homeTarget = CircleTarget(centerOf(ControlId.HOME), u * 0.062f * scaleOf(ControlId.HOME))
            val backScale = scaleOf(ControlId.BACK)
            val backTarget = PillTarget(
                center = centerOf(ControlId.BACK),
                width = u * 0.150f * backScale,
                height = u * 0.086f * backScale,
            )
            val startScale = scaleOf(ControlId.START)
            val startTarget = PillTarget(
                center = centerOf(ControlId.START),
                width = u * 0.150f * startScale,
                height = u * 0.086f * startScale,
            )

            val dpadCenter = centerOf(ControlId.DPAD)
            val rDpad = u * 0.068f * scaleOf(ControlId.DPAD)
            val dpadSpread = rDpad * 2.15f
            val dpadMap = mapOf(
                DpadDirection.UP to CircleTarget(Offset(dpadCenter.x, dpadCenter.y - dpadSpread), rDpad),
                DpadDirection.DOWN to CircleTarget(Offset(dpadCenter.x, dpadCenter.y + dpadSpread), rDpad),
                DpadDirection.LEFT to CircleTarget(Offset(dpadCenter.x - dpadSpread, dpadCenter.y), rDpad),
                DpadDirection.RIGHT to CircleTarget(Offset(dpadCenter.x + dpadSpread, dpadCenter.y), rDpad),
            )

            val faceCenter = centerOf(ControlId.FACE)
            val rFace = u * 0.070f * scaleOf(ControlId.FACE)
            val faceSpread = rFace * 2.12f
            val faceMap = mapOf(
                GamepadButton.Y to CircleTarget(Offset(faceCenter.x, faceCenter.y - faceSpread), rFace),
                GamepadButton.X to CircleTarget(Offset(faceCenter.x - faceSpread, faceCenter.y), rFace),
                GamepadButton.B to CircleTarget(Offset(faceCenter.x + faceSpread, faceCenter.y), rFace),
                GamepadButton.A to CircleTarget(Offset(faceCenter.x, faceCenter.y + faceSpread), rFace),
            )

            val l3Target = CircleTarget(centerOf(ControlId.L3), u * 0.065f * scaleOf(ControlId.L3))
            val r3Target = CircleTarget(centerOf(ControlId.R3), u * 0.065f * scaleOf(ControlId.R3))

            val lStickR = u * 0.178f * scaleOf(ControlId.LEFT_STICK)
            val leftStick = StickTarget(
                center = centerOf(ControlId.LEFT_STICK),
                outerRadius = lStickR,
                capRadius = lStickR * 0.56f,
                maxTravel = lStickR * 0.52f,
            )

            val rStickR = u * 0.178f * scaleOf(ControlId.RIGHT_STICK)
            val rightStick = StickTarget(
                center = centerOf(ControlId.RIGHT_STICK),
                outerRadius = rStickR,
                capRadius = rStickR * 0.56f,
                maxTravel = rStickR * 0.52f,
            )

            val m1Target = CircleTarget(centerOf(ControlId.MACRO_1), u * 0.064f * scaleOf(ControlId.MACRO_1))
            val m2Target = CircleTarget(centerOf(ControlId.MACRO_2), u * 0.064f * scaleOf(ControlId.MACRO_2))

            val dpadRadius = dpadSpread + rDpad * 1.25f
            val faceRadius = faceSpread + rFace * 1.25f

            val editBounds = mapOf(
                ControlId.LT to ltTarget,
                ControlId.LB to lbTarget,
                ControlId.RB to rbTarget,
                ControlId.RT to rtTarget,
                ControlId.BACK to CircleTarget(backTarget.center, backTarget.width * 0.56f),
                ControlId.HOME to homeTarget,
                ControlId.START to CircleTarget(startTarget.center, startTarget.width * 0.56f),
                ControlId.DPAD to CircleTarget(dpadCenter, dpadRadius * 0.92f),
                ControlId.FACE to CircleTarget(faceCenter, faceRadius * 0.92f),
                ControlId.L3 to l3Target,
                ControlId.R3 to r3Target,
                ControlId.LEFT_STICK to CircleTarget(leftStick.center, leftStick.outerRadius),
                ControlId.RIGHT_STICK to CircleTarget(rightStick.center, rightStick.outerRadius),
                ControlId.MACRO_1 to m1Target,
                ControlId.MACRO_2 to m2Target,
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
                macroButtons = mapOf(
                    ControlId.MACRO_1 to m1Target,
                    ControlId.MACRO_2 to m2Target,
                ),
                dpadClusterCenter = dpadCenter,
                dpadClusterRadius = dpadRadius,
                faceClusterCenter = faceCenter,
                faceClusterRadius = faceRadius,
                leftStick = leftStick,
                rightStick = rightStick,
                styles = styles,
                editBounds = editBounds,
            )
        }
    }
}
