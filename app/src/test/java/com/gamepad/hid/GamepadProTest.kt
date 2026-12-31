package com.gamepad.hid

import com.gamepad.hid.hid.ControlId
import com.gamepad.hid.hid.ControlPlacement
import com.gamepad.hid.hid.DpadDirection
import com.gamepad.hid.hid.GamepadButton
import com.gamepad.hid.hid.GamepadLayoutProfile
import com.gamepad.hid.hid.GamepadMacro
import com.gamepad.hid.hid.GamepadPresets
import com.gamepad.hid.hid.GamepadState
import com.gamepad.hid.hid.MacroStep
import com.gamepad.hid.hid.RumbleProtocol
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GamepadProTest {

    @Test
    fun deadzoneAndSensitivityCurve_handlesUpTo35PercentAndExponents() {
        // Inside 35% deadzone returns exact zero
        val inside = GamepadState.applyRadialDeadzone(0.34f, 0f, deadzone = 0.35f, sensitivityCurve = 1.0f)
        assertEquals(0f, inside.first, 0.0001f)
        assertEquals(0f, inside.second, 0.0001f)

        // Midpoint past 20% deadzone -> linear 0.5 -> fast (0.5) = 0.707, precise (2.0) = 0.25
        val linear = GamepadState.applyRadialDeadzone(0.6f, 0f, deadzone = 0.20f, sensitivityCurve = 1.0f)
        val fast = GamepadState.applyRadialDeadzone(0.6f, 0f, deadzone = 0.20f, sensitivityCurve = 0.5f)
        val precise = GamepadState.applyRadialDeadzone(0.6f, 0f, deadzone = 0.20f, sensitivityCurve = 2.0f)

        assertEquals(0.5f, linear.first, 0.001f)
        assertEquals(0.7071f, fast.first, 0.001f)
        assertEquals(0.25f, precise.first, 0.001f)
        assertTrue(fast.first > linear.first && linear.first > precise.first)

        // Full deflection stays clamped at 1.0 regardless of curve
        val edge = GamepadState.applyRadialDeadzone(1f, 0f, deadzone = 0.35f, sensitivityCurve = 2.5f)
        assertEquals(1f, edge.first, 0.0001f)
    }

    @Test
    fun layoutProfile_serializeRoundTripAndMirrorSymmetry() {
        val custom = GamepadPresets.RACING
            .withPlacement(ControlId.RT, ControlPlacement(0.86f, 0.72f, scale = 1.4f, alpha = 0.75f, visible = true))
            .withPlacement(ControlId.MACRO_1, ControlPlacement(0.45f, 0.85f, scale = 0.9f, alpha = 0.8f, visible = true))
            .copy(name = "My Drift")

        val serialized = custom.serialize()
        val restored = GamepadLayoutProfile.deserialize(serialized)
        assertNotNull(restored)
        assertEquals("My Drift", restored!!.name)
        assertEquals(0.86f, restored.placementFor(ControlId.RT).xFrac, 0.001f)
        assertEquals(1.4f, restored.placementFor(ControlId.RT).scale, 0.001f)
        assertEquals(0.75f, restored.placementFor(ControlId.RT).alpha, 0.001f)
        assertTrue(restored.placementFor(ControlId.MACRO_1).visible)

        // Mirror flips X coordinates symmetrically around 0.5
        val mirrored = GamepadPresets.DEFAULT.mirrored()
        val ltX = GamepadPresets.DEFAULT.placementFor(ControlId.LT).xFrac
        val mirroredLtX = mirrored.placementFor(ControlId.LT).xFrac
        assertEquals(1f - ltX, mirroredLtX, 0.0001f)
    }

    @Test
    fun builtInPresets_retroHidesSticksAndMacroButtonsHiddenByDefault() {
        assertFalse(GamepadPresets.DEFAULT.placementFor(ControlId.MACRO_1).visible)
        assertFalse(GamepadPresets.DEFAULT.placementFor(ControlId.MACRO_2).visible)

        assertTrue(GamepadPresets.RETRO.placementFor(ControlId.DPAD).visible)
        assertTrue(GamepadPresets.RETRO.placementFor(ControlId.FACE).visible)
        assertFalse(GamepadPresets.RETRO.placementFor(ControlId.LEFT_STICK).visible)
        assertFalse(GamepadPresets.RETRO.placementFor(ControlId.RIGHT_STICK).visible)
        assertFalse(GamepadPresets.RETRO.placementFor(ControlId.LT).visible)
        assertFalse(GamepadPresets.RETRO.placementFor(ControlId.RT).visible)
        assertEquals(4, GamepadPresets.ALL.size)
    }

    @Test
    fun macro_serializeRoundTripAndTotalDuration() {
        val macro = GamepadMacro(
            slot = 1,
            name = "Combo",
            steps = listOf(
                MacroStep(GamepadButton.A.stateBit, 0, 0L),
                MacroStep(GamepadButton.B.stateBit, DpadDirection.RIGHT.bit, 120L),
                MacroStep(0, 0, 80L),
            ),
        )
        assertEquals(200L, macro.totalDurationMs())

        val restored = GamepadMacro.deserialize(macro.serialize(), fallbackSlot = 1)
        assertNotNull(restored)
        assertEquals(1, restored!!.slot)
        assertEquals("Combo", restored.name)
        assertEquals(macro.steps, restored.steps)
        assertEquals(200L, restored.totalDurationMs())
    }

    @Test
    fun rumbleProtocol_encodesAndDecodesAndRejectsMalformed() {
        val encoded = RumbleProtocol.encode(largeMotor = 220, smallMotor = 95)
        assertArrayEquals(
            byteArrayOf('R'.code.toByte(), 'B'.code.toByte(), 1, 220.toByte(), 95),
            encoded,
        )
        val decoded = RumbleProtocol.decode(encoded)
        assertNotNull(decoded)
        assertEquals(220, decoded!!.largeMotor)
        assertEquals(95, decoded.smallMotor)

        assertNull(RumbleProtocol.decode(byteArrayOf('G'.code.toByte(), 'P'.code.toByte(), 1, 0, 0)))
        assertNull(RumbleProtocol.decode(byteArrayOf('R'.code.toByte(), 'B'.code.toByte(), 2, 0, 0)))
        assertNull(RumbleProtocol.decode(byteArrayOf('R'.code.toByte(), 'B'.code.toByte(), 1, 0)))
    }
}
