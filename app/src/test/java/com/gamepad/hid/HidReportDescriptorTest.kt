package com.gamepad.hid

import com.gamepad.hid.hid.ButtonMappingProfile
import com.gamepad.hid.hid.DpadDirection
import com.gamepad.hid.hid.GamepadButton
import com.gamepad.hid.hid.GamepadState
import com.gamepad.hid.hid.HidReportDescriptor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class HidReportDescriptorTest {

    @Test
    fun descriptor_totalInputBitsMatchReportSizeAndResetGlobals() {
        val desc = HidReportDescriptor.DESCRIPTOR
        var i = 0
        var totalInputBits = 0
        var reportSize = 0
        var reportCount = 0
        var physicalMax = 0
        var unit = 0
        var reportId = -1
        val sawAxisMinMax = mutableListOf<Pair<Int, Int>>()

        while (i < desc.size) {
            val prefix = desc[i].toInt() and 0xFF
            val sizeCode = prefix and 0x03
            val dataLen = if (sizeCode == 3) 4 else sizeCode
            val tag = prefix and 0xFC
            var value = 0
            for (b in 0 until dataLen) {
                value = value or ((desc[i + 1 + b].toInt() and 0xFF) shl (8 * b))
            }
            val signedValue = when (dataLen) {
                1 -> value.toByte().toInt()
                2 -> value.toShort().toInt()
                else -> value
            }

            when (tag) {
                0x84 -> reportId = value // REPORT_ID
                0x74 -> reportSize = value // REPORT_SIZE
                0x94 -> reportCount = value // REPORT_COUNT
                0x44 -> physicalMax = value // PHYSICAL_MAXIMUM
                0x64 -> unit = value // UNIT
                0x80 -> { // INPUT
                    val bits = reportSize * reportCount
                    totalInputBits += bits
                    if (bits == 32) {
                        // Analog sticks must not inherit Hat Switch unit or physical max!
                        assertEquals("Unit must be reset before analog axes", 0, unit)
                        assertEquals("Physical max must be reset before analog axes", 0, physicalMax)
                        sawAxisMinMax.add(reportSize to reportCount)
                    }
                    if (bits == 16 && reportSize == 8) {
                        // Trigger axes (2 x 8-bit) must also have reset unit & physical max
                        assertEquals(0, unit)
                        assertEquals(0, physicalMax)
                    }
                }
            }
            assertTrue("Descriptor truncated at index $i", i + 1 + dataLen <= desc.size)
            i += 1 + dataLen
            // Validate signed parsing path isn't unused
            if (tag == 0x14 && signedValue == -127) {
                assertEquals(-127, signedValue)
            }
        }

        assertEquals(HidReportDescriptor.REPORT_ID, reportId)
        assertEquals(HidReportDescriptor.REPORT_SIZE_BYTES * 8, totalInputBits)
        assertEquals(listOf(8 to 4), sawAxisMinMax)
        assertEquals(0xC0.toByte(), desc.last())
    }

    @Test
    fun encodeInputReport_standardAndroidLinuxButtonBitsMatchGenericKl() {
        val allPressed = GamepadButton.entries.fold(0) { acc, btn -> acc or btn.stateBit }
        val state = GamepadState(buttonsMask = allPressed)
        val report = HidReportDescriptor.encodeInputReport(
            state = state,
            mappingProfile = ButtonMappingProfile.ANDROID_LINUX_STANDARD,
            analogTriggersEnabled = true,
            deadzone = 0f,
        )

        val wireButtons = (report[0].toInt() and 0xFF) or ((report[1].toInt() and 0xFF) shl 8)
        // Expected: bits 0,1,3,4,6,7,8,9,10,11,12,13,14 set; bits 2 (BTN_C), 5 (BTN_Z), 15 (spare) = 0
        val expectedMask = 0b0111_1111_1101_1011
        assertEquals(expectedMask, wireButtons)
        assertEquals(DpadDirection.HAT_NEUTRAL, report[2])
        assertEquals(255, report[7].toInt() and 0xFF) // LT Brake
        assertEquals(255, report[8].toInt() and 0xFF) // RT Accelerator
    }

    @Test
    fun encodeInputReport_digitalOnlyTriggerModeZeroesTriggerAxes() {
        val state = GamepadState(
            buttonsMask = GamepadButton.LT.stateBit or GamepadButton.RT.stateBit,
            leftTrigger = 1f,
            rightTrigger = 1f,
        )
        val report = HidReportDescriptor.encodeInputReport(
            state = state,
            analogTriggersEnabled = false,
            deadzone = 0f,
        )
        val wireButtons = (report[0].toInt() and 0xFF) or ((report[1].toInt() and 0xFF) shl 8)
        assertTrue((wireButtons and (1 shl 8)) != 0)
        assertTrue((wireButtons and (1 shl 9)) != 0)
        assertEquals(0, report[7].toInt() and 0xFF)
        assertEquals(0, report[8].toInt() and 0xFF)
    }

    @Test
    fun dpadHatSwitch_supportsAllEightDirectionsAndCancelsOpposites() {
        assertEquals(8.toByte(), DpadDirection.toHatSwitch(0))
        assertEquals(0.toByte(), DpadDirection.toHatSwitch(DpadDirection.UP.bit))
        assertEquals(1.toByte(), DpadDirection.toHatSwitch(DpadDirection.UP.bit or DpadDirection.RIGHT.bit))
        assertEquals(2.toByte(), DpadDirection.toHatSwitch(DpadDirection.RIGHT.bit))
        assertEquals(3.toByte(), DpadDirection.toHatSwitch(DpadDirection.DOWN.bit or DpadDirection.RIGHT.bit))
        assertEquals(4.toByte(), DpadDirection.toHatSwitch(DpadDirection.DOWN.bit))
        assertEquals(5.toByte(), DpadDirection.toHatSwitch(DpadDirection.DOWN.bit or DpadDirection.LEFT.bit))
        assertEquals(6.toByte(), DpadDirection.toHatSwitch(DpadDirection.LEFT.bit))
        assertEquals(7.toByte(), DpadDirection.toHatSwitch(DpadDirection.UP.bit or DpadDirection.LEFT.bit))
        assertEquals(8.toByte(), DpadDirection.toHatSwitch(DpadDirection.UP.bit or DpadDirection.DOWN.bit))
        assertEquals(2.toByte(), DpadDirection.toHatSwitch(DpadDirection.UP.bit or DpadDirection.DOWN.bit or DpadDirection.RIGHT.bit))
    }

    @Test
    fun radialDeadzone_scalesSmoothlyAndClamps() {
        val inside = GamepadState.applyRadialDeadzone(0.05f, 0.05f, deadzone = 0.1f)
        assertEquals(0f, inside.first, 0.0001f)
        assertEquals(0f, inside.second, 0.0001f)

        val mid = GamepadState.applyRadialDeadzone(0.55f, 0f, deadzone = 0.1f)
        assertEquals(0.5f, mid.first, 0.001f)
        assertEquals(0f, mid.second, 0.001f)

        val edge = GamepadState.applyRadialDeadzone(1f, 0f, deadzone = 0.1f)
        assertEquals(1f, edge.first, 0.0001f)
    }

    @Test
    fun encodeUdpPacket_matchesPythonStructFormat() {
        val state = GamepadState(
            buttonsMask = GamepadButton.A.stateBit or GamepadButton.START.stateBit,
            dpadMask = DpadDirection.UP.bit or DpadDirection.RIGHT.bit,
            leftX = -1f,
            leftY = 1f,
            rightX = 0.5f,
            rightY = -0.5f,
            leftTrigger = 1f,
            rightTrigger = 0.5f,
        )
        val packet = HidReportDescriptor.encodeUdpPacket(state, sequence = 0x1234, deadzone = 0f)
        assertEquals(14, packet.size)

        val buf = ByteBuffer.wrap(packet).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals('G'.code.toByte(), buf.get())
        assertEquals('P'.code.toByte(), buf.get())
        assertEquals(1.toByte(), buf.get())
        assertEquals(0x1234.toShort(), buf.short)
        // A = bit 0, START = bit 11
        assertEquals(((1 shl 0) or (1 shl 11)).toShort(), buf.short)
        assertEquals(1.toByte(), buf.get()) // NE
        // Radial clamping projects square corner (-1, 1) onto the unit circle: -127 / sqrt(2) ~= 90
        assertEquals((-90).toByte(), buf.get())
        assertEquals(90.toByte(), buf.get())
        // Float32 division/multiplication in radial scaling yields +/-63.499996 -> symmetric +/-63
        assertEquals(63.toByte(), buf.get())
        assertEquals((-63).toByte(), buf.get())
        assertEquals(255.toByte(), buf.get())
        assertEquals(128.toByte(), buf.get())

        val cardinal = HidReportDescriptor.encodeUdpPacket(
            GamepadState(leftX = -1f, rightY = 1f),
            sequence = 9,
            deadzone = 0f,
        )
        assertEquals((-127).toByte(), cardinal[8])
        assertEquals(127.toByte(), cardinal[11])
    }

    @Test
    fun hasImmediateEdgeFrom_detectsButtonAndReleaseToCenter() {
        val neutral = GamepadState.NEUTRAL
        val btnPressed = GamepadState(buttonsMask = GamepadButton.A.stateBit)
        val stickMoved = GamepadState(leftX = 0.25f)
        val stickMovedMore = GamepadState(leftX = 0.50f)

        assertTrue(btnPressed.hasImmediateEdgeFrom(neutral))
        assertTrue(neutral.hasImmediateEdgeFrom(btnPressed))
        assertFalse(stickMovedMore.hasImmediateEdgeFrom(stickMoved))
        assertTrue(neutral.hasImmediateEdgeFrom(stickMoved))
    }
}
