package com.gamepad.hid

import com.gamepad.hid.bluetooth.BluetoothUiState
import com.gamepad.hid.hid.ButtonMappingProfile
import com.gamepad.hid.hid.ConsumerUsage
import com.gamepad.hid.hid.DpadDirection
import com.gamepad.hid.hid.GamepadButton
import com.gamepad.hid.hid.GamepadState
import com.gamepad.hid.hid.HidKeycodes
import com.gamepad.hid.hid.HidModifiers
import com.gamepad.hid.hid.HidProfileMode
import com.gamepad.hid.hid.HidReportDescriptor
import com.gamepad.hid.hid.MouseButtons
import com.gamepad.hid.hid.UsQwertyMap
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class HidReportDescriptorTest {

    /**
     * Parses the entire composite HID Report Descriptor byte-by-byte and confirms:
     * - balanced COLLECTION / END_COLLECTION nesting
     * - exact bit totals per Report ID matching encoder payload lengths
     * - zero leaked Global Physical/Unit state across collections or into analog axes
     * - all 4 expected Report IDs exist (1=Gamepad, 2=Mouse, 3=Keyboard, 4=Consumer)
     */
    @Test
    fun compositeDescriptor_allFourReportIdsMatchBitSizesAndResetGlobals() {
        val desc = HidReportDescriptor.DESCRIPTOR
        var i = 0
        var depth = 0
        var currentReportId = -1
        var reportSize = 0
        var reportCount = 0
        var physicalMax = 0
        var unit = 0
        val bitsByReportId = mutableMapOf<Int, Int>()

        while (i < desc.size) {
            val prefix = desc[i].toInt() and 0xFF
            val sizeCode = prefix and 0x03
            val dataLen = if (sizeCode == 3) 4 else sizeCode
            val tag = prefix and 0xFC
            assertTrue("Descriptor truncated at index $i", i + 1 + dataLen <= desc.size)

            var value = 0
            for (b in 0 until dataLen) {
                value = value or ((desc[i + 1 + b].toInt() and 0xFF) shl (8 * b))
            }

            when (tag) {
                0xA0 -> depth++ // COLLECTION
                0xC0 -> depth-- // END_COLLECTION
                0x84 -> { // REPORT_ID
                    currentReportId = value
                    bitsByReportId.putIfAbsent(currentReportId, 0)
                }
                0x74 -> reportSize = value // REPORT_SIZE
                0x94 -> reportCount = value // REPORT_COUNT
                0x44 -> physicalMax = value // PHYSICAL_MAXIMUM
                0x64 -> unit = value // UNIT
                0x80 -> { // INPUT
                    assertTrue("INPUT outside report ID", currentReportId > 0)
                    val bits = reportSize * reportCount
                    bitsByReportId[currentReportId] = (bitsByReportId[currentReportId] ?: 0) + bits
                    if (currentReportId == HidReportDescriptor.REPORT_ID_GAMEPAD && bits == 32) {
                        assertEquals("Unit must be reset before analog axes", 0, unit)
                        assertEquals("Physical max must be reset before analog axes", 0, physicalMax)
                    }
                    if (currentReportId != HidReportDescriptor.REPORT_ID_GAMEPAD) {
                        assertEquals("Unit leaked into Report ID $currentReportId", 0, unit)
                        assertEquals("Physical max leaked into Report ID $currentReportId", 0, physicalMax)
                    }
                }
            }
            i += 1 + dataLen
        }

        assertEquals("Unbalanced HID collections", 0, depth)
        assertEquals(
            mapOf(
                HidReportDescriptor.REPORT_ID_GAMEPAD to HidReportDescriptor.GAMEPAD_REPORT_SIZE * 8,
                HidReportDescriptor.REPORT_ID_MOUSE to HidReportDescriptor.MOUSE_REPORT_SIZE * 8,
                HidReportDescriptor.REPORT_ID_KEYBOARD to HidReportDescriptor.KEYBOARD_REPORT_SIZE * 8,
                HidReportDescriptor.REPORT_ID_CONSUMER to HidReportDescriptor.CONSUMER_REPORT_SIZE * 8,
            ),
            bitsByReportId,
        )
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
        val expectedMask = 0b0111_1111_1101_1011
        assertEquals(expectedMask, wireButtons)
        assertEquals(DpadDirection.HAT_NEUTRAL, report[2])
        assertEquals(255, report[7].toInt() and 0xFF)
        assertEquals(255, report[8].toInt() and 0xFF)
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
    fun encodeMouseReport_packsButtonsAndClampsRelativeDeltas() {
        val report = HidReportDescriptor.encodeMouseReport(
            buttonsMask = MouseButtons.LEFT or MouseButtons.RIGHT or 0xF8,
            dx = 200,
            dy = -180,
            wheel = -5,
        )
        assertEquals(4, report.size)
        assertEquals(0x03.toByte(), report[0])
        assertEquals(127.toByte(), report[1])
        assertEquals((-127).toByte(), report[2])
        assertEquals((-5).toByte(), report[3])
    }

    @Test
    fun encodeKeyboardReport_bootFormatSupportsModifiersAndSixKeys() {
        val keys = byteArrayOf(0x04, 0x05, 0x06, 0x07, 0x08, 0x09, 0x0A)
        val report = HidReportDescriptor.encodeKeyboardReport(
            modifiers = HidModifiers.LEFT_CTRL or HidModifiers.LEFT_SHIFT,
            keycodes = keys,
        )
        assertEquals(8, report.size)
        assertArrayEquals(
            byteArrayOf(0x03, 0x00, 0x04, 0x05, 0x06, 0x07, 0x08, 0x09),
            report,
        )
    }

    @Test
    fun usQwertyMap_coversPrintableAsciiAndSpecialKeys() {
        val printable = buildString {
            for (ch in ' '..'~') append(ch)
        } + "\n\t\b"
        for (ch in printable) {
            assertNotNull("Missing HID mapping for '$ch' (${ch.code})", UsQwertyMap.mapChar(ch))
        }
        assertEquals(HidModifiers.LEFT_SHIFT, UsQwertyMap.mapChar('A')?.modifiers)
        assertEquals(0x04.toByte(), UsQwertyMap.mapChar('A')?.keycode)
        assertEquals(HidModifiers.LEFT_SHIFT, UsQwertyMap.mapChar('@')?.modifiers)
        assertEquals(HidKeycodes.ENTER, UsQwertyMap.mapChar('\n')?.keycode)
        assertEquals(HidKeycodes.SPACE, UsQwertyMap.mapChar(' ')?.keycode)
        assertEquals(HidKeycodes.BACKSPACE, UsQwertyMap.mapChar('\b')?.keycode)
    }

    @Test
    fun encodeConsumerReport_encodesAllTvRemoteUsagesLittleEndian() {
        val cases = listOf(
            ConsumerUsage.VOLUME_UP to byteArrayOf(0xE9.toByte(), 0x00),
            ConsumerUsage.VOLUME_DOWN to byteArrayOf(0xEA.toByte(), 0x00),
            ConsumerUsage.MUTE to byteArrayOf(0xE2.toByte(), 0x00),
            ConsumerUsage.PLAY_PAUSE to byteArrayOf(0xCD.toByte(), 0x00),
            ConsumerUsage.NEXT_TRACK to byteArrayOf(0xB5.toByte(), 0x00),
            ConsumerUsage.PREV_TRACK to byteArrayOf(0xB6.toByte(), 0x00),
            ConsumerUsage.AC_BACK to byteArrayOf(0x24.toByte(), 0x02),
            ConsumerUsage.AC_HOME to byteArrayOf(0x23.toByte(), 0x02),
            ConsumerUsage.POWER to byteArrayOf(0x30.toByte(), 0x00),
            ConsumerUsage.NONE to byteArrayOf(0x00, 0x00),
        )
        for ((usage, expected) in cases) {
            assertArrayEquals(
                "Mismatch for usage 0x${usage.toString(16)}",
                expected,
                HidReportDescriptor.encodeConsumerReport(usage),
            )
        }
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
        assertEquals(((1 shl 0) or (1 shl 11)).toShort(), buf.short)
        assertEquals(1.toByte(), buf.get()) // NE
        assertEquals((-90).toByte(), buf.get())
        assertEquals(90.toByte(), buf.get())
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

    @Test
    fun gamepadOnlyDescriptor_hasNoReportIdBalancedCollectionsAndNineBytePayload() {
        val desc = HidReportDescriptor.GAMEPAD_ONLY_DESCRIPTOR
        var i = 0
        var depth = 0
        var reportSize = 0
        var reportCount = 0
        var totalBits = 0
        var reportIdItems = 0
        var physicalMax = 0
        var unit = 0

        while (i < desc.size) {
            val prefix = desc[i].toInt() and 0xFF
            val sizeCode = prefix and 0x03
            val dataLen = if (sizeCode == 3) 4 else sizeCode
            val tag = prefix and 0xFC
            assertTrue("Descriptor truncated at index $i", i + 1 + dataLen <= desc.size)

            var value = 0
            for (b in 0 until dataLen) {
                value = value or ((desc[i + 1 + b].toInt() and 0xFF) shl (8 * b))
            }

            when (tag) {
                0xA0 -> depth++
                0xC0 -> depth--
                0x84 -> reportIdItems++
                0x74 -> reportSize = value
                0x94 -> reportCount = value
                0x44 -> physicalMax = value
                0x64 -> unit = value
                0x80 -> {
                    val bits = reportSize * reportCount
                    totalBits += bits
                    if (bits == 32) {
                        assertEquals("Unit must be reset before analog axes", 0, unit)
                        assertEquals("Physical max must be reset before analog axes", 0, physicalMax)
                    }
                }
            }
            i += 1 + dataLen
        }

        assertEquals("Unbalanced HID collections", 0, depth)
        assertEquals("GAMEPAD_ONLY_DESCRIPTOR must NOT contain any REPORT_ID item", 0, reportIdItems)
        assertEquals(HidReportDescriptor.GAMEPAD_REPORT_SIZE * 8, totalBits)
    }

    @Test
    fun expectedPayloadSize_andEncodersExcludeReportIdByteInBothModes() {
        // Composite (4-in-1): Report IDs 1..4
        assertEquals(9, HidReportDescriptor.expectedPayloadSize(HidProfileMode.COMPOSITE_4IN1, HidReportDescriptor.REPORT_ID_GAMEPAD))
        assertEquals(4, HidReportDescriptor.expectedPayloadSize(HidProfileMode.COMPOSITE_4IN1, HidReportDescriptor.REPORT_ID_MOUSE))
        assertEquals(8, HidReportDescriptor.expectedPayloadSize(HidProfileMode.COMPOSITE_4IN1, HidReportDescriptor.REPORT_ID_KEYBOARD))
        assertEquals(2, HidReportDescriptor.expectedPayloadSize(HidProfileMode.COMPOSITE_4IN1, HidReportDescriptor.REPORT_ID_CONSUMER))
        assertNull(HidReportDescriptor.expectedPayloadSize(HidProfileMode.COMPOSITE_4IN1, HidReportDescriptor.REPORT_ID_NONE))
        assertNull(HidReportDescriptor.expectedPayloadSize(HidProfileMode.COMPOSITE_4IN1, 9))

        // Gamepad Only (Google TV Safe): strictly Report ID 0, 9-byte payload
        assertEquals(9, HidReportDescriptor.expectedPayloadSize(HidProfileMode.GAMEPAD_ONLY, HidReportDescriptor.REPORT_ID_NONE))
        assertNull(HidReportDescriptor.expectedPayloadSize(HidProfileMode.GAMEPAD_ONLY, HidReportDescriptor.REPORT_ID_GAMEPAD))
        assertNull(HidReportDescriptor.expectedPayloadSize(HidProfileMode.GAMEPAD_ONLY, HidReportDescriptor.REPORT_ID_MOUSE))
        assertNull(HidReportDescriptor.expectedPayloadSize(HidProfileMode.GAMEPAD_ONLY, HidReportDescriptor.REPORT_ID_KEYBOARD))
        assertNull(HidReportDescriptor.expectedPayloadSize(HidProfileMode.GAMEPAD_ONLY, HidReportDescriptor.REPORT_ID_CONSUMER))

        // Verify neutral encoded payloads are exact byte lengths and NEVER prepend Report ID bytes.
        val gp = HidReportDescriptor.encodeInputReport(GamepadState.NEUTRAL)
        assertEquals(9, gp.size)
        assertArrayEquals(byteArrayOf(0, 0, 8, 0, 0, 0, 0, 0, 0), gp)

        val mouse = HidReportDescriptor.encodeMouseReport(0, 0, 0, 0)
        assertEquals(4, mouse.size)
        assertArrayEquals(byteArrayOf(0, 0, 0, 0), mouse)

        val kb = HidReportDescriptor.encodeKeyboardReport(0, ByteArray(0))
        assertEquals(8, kb.size)
        assertArrayEquals(ByteArray(8), kb)

        val consumer = HidReportDescriptor.encodeConsumerReport(ConsumerUsage.NONE)
        assertEquals(2, consumer.size)
        assertArrayEquals(byteArrayOf(0, 0), consumer)
    }

    @Test
    fun diagnosticLine_formatsAllRequiredFields() {
        val initial = BluetoothUiState()
        assertEquals(
            "Reg: WAIT | Mode: 4in1 | connect(): — | LastState: INIT",
            initial.diagnosticLine(),
        )
        val connected = BluetoothUiState(
            hidProfileMode = HidProfileMode.GAMEPAD_ONLY,
            registrationStatus = "OK",
            lastConnectResult = true,
            lastStateEvent = "CONNECTED",
        )
        assertEquals(
            "Reg: OK | Mode: Gamepad | connect(): true | LastState: CONNECTED",
            connected.diagnosticLine(),
        )
    }
}
