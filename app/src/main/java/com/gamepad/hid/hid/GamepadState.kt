package com.gamepad.hid.hid

import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Immutable snapshot of the complete gamepad state.
 * Axis coordinates follow standard HID polarity:
 *   X: -1.0 (left) .. +1.0 (right)
 *   Y: -1.0 (up)   .. +1.0 (down)
 */
data class GamepadState(
    val buttonsMask: Int = 0,
    val dpadMask: Int = 0,
    val leftX: Float = 0f,
    val leftY: Float = 0f,
    val rightX: Float = 0f,
    val rightY: Float = 0f,
    val leftTrigger: Float = 0f,
    val rightTrigger: Float = 0f,
) {
    fun isPressed(button: GamepadButton): Boolean = (buttonsMask and button.stateBit) != 0

    fun isDpadPressed(direction: DpadDirection): Boolean = (dpadMask and direction.bit) != 0

    /**
     * Returns true when a discrete event occurred (button press/release, D-pad change,
     * or analog stick/trigger returning exactly to neutral) that should be transmitted
     * immediately without analog throttling.
     */
    fun hasImmediateEdgeFrom(previous: GamepadState): Boolean {
        if (buttonsMask != previous.buttonsMask) return true
        if (dpadMask != previous.dpadMask) return true
        if ((leftX == 0f && leftY == 0f) && (previous.leftX != 0f || previous.leftY != 0f)) return true
        if ((rightX == 0f && rightY == 0f) && (previous.rightX != 0f || previous.rightY != 0f)) return true
        if (leftTrigger == 0f && previous.leftTrigger != 0f) return true
        if (rightTrigger == 0f && previous.rightTrigger != 0f) return true
        return false
    }

    companion object {
        val NEUTRAL = GamepadState()

        /**
         * Applies a scaled radial deadzone (0..35%) and optional exponential sensitivity curve.
         * - `sensitivityCurve == 1.0f`: linear response
         * - `sensitivityCurve < 1.0f`: faster initial response (racing / arcade)
         * - `sensitivityCurve > 1.0f`: finer micro-control near center (aiming / precision)
         */
        fun applyRadialDeadzone(
            rawX: Float,
            rawY: Float,
            deadzone: Float,
            sensitivityCurve: Float = 1.0f,
        ): Pair<Float, Float> {
            val dz = deadzone.coerceIn(0f, 0.35f)
            val curve = sensitivityCurve.coerceIn(0.5f, 2.5f)
            val mag = hypot(rawX, rawY)
            if (mag <= dz || mag == 0f) return 0f to 0f
            val clampedMag = mag.coerceAtMost(1f)
            val linearMag = ((clampedMag - dz) / (1f - dz)).coerceIn(0f, 1f)
            val curvedMag = linearMag.pow(curve).coerceIn(0f, 1f)
            val nx = rawX / mag
            val ny = rawY / mag
            return (nx * curvedMag) to (ny * curvedMag)
        }

        fun axisToSignedByte(value: Float): Byte =
            (value.coerceIn(-1f, 1f) * 127f).roundToInt().coerceIn(-127, 127).toByte()

        fun triggerToUnsignedByte(value: Float): Byte =
            (value.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255).toByte()
    }
}
