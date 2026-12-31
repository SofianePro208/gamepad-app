package com.gamepad.hid.hid

/**
 * Composite USB/Bluetooth HID Report Descriptor combining 4 Report IDs over a single connection,
 * plus zero-allocation packet encoders for every report type.
 *
 * Report ID 1 — Gamepad (9-byte payload, excluding Report ID):
 *   Bytes 0–1 : 16 digital buttons (little-endian bitmask)
 *   Byte  2   : 4-bit Hat Switch (0..7 clockwise from N, 8 = neutral) + 4-bit padding
 *   Bytes 3–6 : 4 signed int8 axes: Left X, Left Y, Right X (Z), Right Y (Rz) in [-127, 127]
 *   Bytes 7–8 : 2 unsigned uint8 trigger axes: Brake (LT), Accelerator (RT) in [0, 255]
 *
 * Report ID 2 — Mouse (4-byte payload):
 *   Byte  0   : 3 buttons (bit 0=Left, bit 1=Right, bit 2=Middle) + 5-bit constant padding
 *   Byte  1   : Relative X (-127..127)
 *   Byte  2   : Relative Y (-127..127)
 *   Byte  3   : Relative vertical Wheel (-127..127)
 *
 * Report ID 3 — Standard Boot-Compatible Keyboard (8-byte payload):
 *   Byte  0   : Modifiers (LCtrl..RGui, Usage 0xE0..0xE7)
 *   Byte  1   : Reserved constant byte (0x00)
 *   Bytes 2–7 : 6 simultaneous keycode array bytes
 *
 * Report ID 4 — Consumer Control / TV Remote & Media (2-byte payload):
 *   Bytes 0–1 : 16-bit little-endian Consumer usage code (0x0000..0x03FF, 0x0000 = released)
 *
 * Note: Android's `BluetoothHidDevice.sendReport(host, reportId, payload)` prepends the Report ID
 * automatically, so payload arrays contain strictly the bytes listed above.
 */
object HidReportDescriptor {
    const val REPORT_ID_NONE: Int = 0
    const val REPORT_ID_GAMEPAD: Int = 1
    const val REPORT_ID_MOUSE: Int = 2
    const val REPORT_ID_KEYBOARD: Int = 3
    const val REPORT_ID_CONSUMER: Int = 4

    // Backwards-compatible alias kept for existing callers/tests.
    const val REPORT_ID: Int = REPORT_ID_GAMEPAD

    const val GAMEPAD_REPORT_SIZE: Int = 9
    const val REPORT_SIZE_BYTES: Int = GAMEPAD_REPORT_SIZE
    const val MOUSE_REPORT_SIZE: Int = 4
    const val KEYBOARD_REPORT_SIZE: Int = 8
    const val CONSUMER_REPORT_SIZE: Int = 2

    /**
     * Returns the exact wire payload byte count (EXCLUDING Report ID) for a given profile mode
     * and Report ID, or null if the combination is invalid for that descriptor.
     */
    fun expectedPayloadSize(mode: HidProfileMode, reportId: Int): Int? = when (mode) {
        HidProfileMode.GAMEPAD_ONLY -> when (reportId) {
            REPORT_ID_NONE -> GAMEPAD_REPORT_SIZE
            else -> null
        }

        HidProfileMode.COMPOSITE_4IN1 -> when (reportId) {
            REPORT_ID_GAMEPAD -> GAMEPAD_REPORT_SIZE
            REPORT_ID_MOUSE -> MOUSE_REPORT_SIZE
            REPORT_ID_KEYBOARD -> KEYBOARD_REPORT_SIZE
            REPORT_ID_CONSUMER -> CONSUMER_REPORT_SIZE
            else -> null
        }
    }

    const val UDP_MAGIC_0: Byte = 'G'.code.toByte()
    const val UDP_MAGIC_1: Byte = 'P'.code.toByte()
    const val UDP_VERSION: Byte = 1
    const val UDP_PACKET_SIZE_BYTES: Int = 14

    /**
     * Standalone single-report Gamepad descriptor with NO Report ID (`reportId = 0`, `SUBCLASS2_GAMEPAD`).
     * Maximum compatibility for Google TV / Android TV boxes that reject composite HID descriptors.
     * Payload is strictly 9 bytes (no Report ID byte at index 0).
     */
    val GAMEPAD_ONLY_DESCRIPTOR: ByteArray = byteArrayOf(
        0x05.toByte(), 0x01.toByte(), // USAGE_PAGE (Generic Desktop)
        0x09.toByte(), 0x05.toByte(), // USAGE (Game Pad)
        0xA1.toByte(), 0x01.toByte(), // COLLECTION (Application)

        // 16 Buttons (2 bytes)
        0x05.toByte(), 0x09.toByte(), //   USAGE_PAGE (Button)
        0x19.toByte(), 0x01.toByte(), //   USAGE_MINIMUM (Button 1)
        0x29.toByte(), 0x10.toByte(), //   USAGE_MAXIMUM (Button 16)
        0x15.toByte(), 0x00.toByte(), //   LOGICAL_MINIMUM (0)
        0x25.toByte(), 0x01.toByte(), //   LOGICAL_MAXIMUM (1)
        0x75.toByte(), 0x01.toByte(), //   REPORT_SIZE (1)
        0x95.toByte(), 0x10.toByte(), //   REPORT_COUNT (16)
        0x81.toByte(), 0x02.toByte(), //   INPUT (Data,Var,Abs)

        // Hat Switch (D-Pad, 8 directions + Null State = neutral) + 4-bit padding (1 byte)
        0x05.toByte(), 0x01.toByte(), //   USAGE_PAGE (Generic Desktop)
        0x09.toByte(), 0x39.toByte(), //   USAGE (Hat switch)
        0x15.toByte(), 0x00.toByte(), //   LOGICAL_MINIMUM (0)
        0x25.toByte(), 0x07.toByte(), //   LOGICAL_MAXIMUM (7)
        0x35.toByte(), 0x00.toByte(), //   PHYSICAL_MINIMUM (0)
        0x46.toByte(), 0x3B.toByte(), 0x01.toByte(), // PHYSICAL_MAXIMUM (315)
        0x65.toByte(), 0x14.toByte(), //   UNIT (Eng Rot: Angular Pos)
        0x75.toByte(), 0x04.toByte(), //   REPORT_SIZE (4)
        0x95.toByte(), 0x01.toByte(), //   REPORT_COUNT (1)
        0x81.toByte(), 0x42.toByte(), //   INPUT (Data,Var,Abs,Null State)

        // Reset Physical Min/Max and Unit globals
        0x35.toByte(), 0x00.toByte(), //   PHYSICAL_MINIMUM (0)
        0x45.toByte(), 0x00.toByte(), //   PHYSICAL_MAXIMUM (0)
        0x65.toByte(), 0x00.toByte(), //   UNIT (None)

        // 4 constant padding bits
        0x75.toByte(), 0x04.toByte(), //   REPORT_SIZE (4)
        0x95.toByte(), 0x01.toByte(), //   REPORT_COUNT (1)
        0x81.toByte(), 0x01.toByte(), //   INPUT (Cnst,Var,Abs)

        // 4 Analog Axes: Left X, Left Y, Right X (Z), Right Y (Rz) in [-127, 127] (4 bytes)
        0x05.toByte(), 0x01.toByte(), //   USAGE_PAGE (Generic Desktop)
        0x09.toByte(), 0x30.toByte(), //   USAGE (X)
        0x09.toByte(), 0x31.toByte(), //   USAGE (Y)
        0x09.toByte(), 0x32.toByte(), //   USAGE (Z)
        0x09.toByte(), 0x35.toByte(), //   USAGE (Rz)
        0x15.toByte(), 0x81.toByte(), //   LOGICAL_MINIMUM (-127)
        0x25.toByte(), 0x7F.toByte(), //   LOGICAL_MAXIMUM (127)
        0x75.toByte(), 0x08.toByte(), //   REPORT_SIZE (8)
        0x95.toByte(), 0x04.toByte(), //   REPORT_COUNT (4)
        0x81.toByte(), 0x02.toByte(), //   INPUT (Data,Var,Abs)

        // 2 Analog Trigger Axes: LT (Brake), RT (Accelerator) in [0, 255] (2 bytes)
        0x05.toByte(), 0x02.toByte(), //   USAGE_PAGE (Simulation Controls)
        0x09.toByte(), 0xC5.toByte(), //   USAGE (Brake)
        0x09.toByte(), 0xC4.toByte(), //   USAGE (Accelerator)
        0x15.toByte(), 0x00.toByte(), //   LOGICAL_MINIMUM (0)
        0x26.toByte(), 0xFF.toByte(), 0x00.toByte(), // LOGICAL_MAXIMUM (255)
        0x75.toByte(), 0x08.toByte(), //   REPORT_SIZE (8)
        0x95.toByte(), 0x02.toByte(), //   REPORT_COUNT (2)
        0x81.toByte(), 0x02.toByte(), //   INPUT (Data,Var,Abs)
        0xC0.toByte(),                // END_COLLECTION
    )

    val DESCRIPTOR: ByteArray = byteArrayOf(
        // =========================================================================
        // Report ID 1: Gamepad (9 bytes)
        // =========================================================================
        0x05.toByte(), 0x01.toByte(), // USAGE_PAGE (Generic Desktop)
        0x09.toByte(), 0x05.toByte(), // USAGE (Game Pad)
        0xA1.toByte(), 0x01.toByte(), // COLLECTION (Application)
        0x85.toByte(), REPORT_ID_GAMEPAD.toByte(), // REPORT_ID (1)

        // 16 Buttons (2 bytes)
        0x05.toByte(), 0x09.toByte(), //   USAGE_PAGE (Button)
        0x19.toByte(), 0x01.toByte(), //   USAGE_MINIMUM (Button 1)
        0x29.toByte(), 0x10.toByte(), //   USAGE_MAXIMUM (Button 16)
        0x15.toByte(), 0x00.toByte(), //   LOGICAL_MINIMUM (0)
        0x25.toByte(), 0x01.toByte(), //   LOGICAL_MAXIMUM (1)
        0x75.toByte(), 0x01.toByte(), //   REPORT_SIZE (1)
        0x95.toByte(), 0x10.toByte(), //   REPORT_COUNT (16)
        0x81.toByte(), 0x02.toByte(), //   INPUT (Data,Var,Abs)

        // Hat Switch (D-Pad, 8 directions + Null State = neutral) + 4-bit padding (1 byte)
        0x05.toByte(), 0x01.toByte(), //   USAGE_PAGE (Generic Desktop)
        0x09.toByte(), 0x39.toByte(), //   USAGE (Hat switch)
        0x15.toByte(), 0x00.toByte(), //   LOGICAL_MINIMUM (0)
        0x25.toByte(), 0x07.toByte(), //   LOGICAL_MAXIMUM (7)
        0x35.toByte(), 0x00.toByte(), //   PHYSICAL_MINIMUM (0)
        0x46.toByte(), 0x3B.toByte(), 0x01.toByte(), // PHYSICAL_MAXIMUM (315)
        0x65.toByte(), 0x14.toByte(), //   UNIT (Eng Rot: Angular Pos)
        0x75.toByte(), 0x04.toByte(), //   REPORT_SIZE (4)
        0x95.toByte(), 0x01.toByte(), //   REPORT_COUNT (1)
        0x81.toByte(), 0x42.toByte(), //   INPUT (Data,Var,Abs,Null State)

        // Reset Physical Min/Max and Unit globals so they do not leak into subsequent reports.
        0x35.toByte(), 0x00.toByte(), //   PHYSICAL_MINIMUM (0)
        0x45.toByte(), 0x00.toByte(), //   PHYSICAL_MAXIMUM (0)
        0x65.toByte(), 0x00.toByte(), //   UNIT (None)

        // 4 constant padding bits
        0x75.toByte(), 0x04.toByte(), //   REPORT_SIZE (4)
        0x95.toByte(), 0x01.toByte(), //   REPORT_COUNT (1)
        0x81.toByte(), 0x01.toByte(), //   INPUT (Cnst,Var,Abs)

        // 4 Analog Axes: Left X, Left Y, Right X (Z), Right Y (Rz) in [-127, 127] (4 bytes)
        0x05.toByte(), 0x01.toByte(), //   USAGE_PAGE (Generic Desktop)
        0x09.toByte(), 0x30.toByte(), //   USAGE (X)
        0x09.toByte(), 0x31.toByte(), //   USAGE (Y)
        0x09.toByte(), 0x32.toByte(), //   USAGE (Z)
        0x09.toByte(), 0x35.toByte(), //   USAGE (Rz)
        0x15.toByte(), 0x81.toByte(), //   LOGICAL_MINIMUM (-127)
        0x25.toByte(), 0x7F.toByte(), //   LOGICAL_MAXIMUM (127)
        0x75.toByte(), 0x08.toByte(), //   REPORT_SIZE (8)
        0x95.toByte(), 0x04.toByte(), //   REPORT_COUNT (4)
        0x81.toByte(), 0x02.toByte(), //   INPUT (Data,Var,Abs)

        // 2 Analog Trigger Axes: LT (Brake), RT (Accelerator) in [0, 255] (2 bytes)
        0x05.toByte(), 0x02.toByte(), //   USAGE_PAGE (Simulation Controls)
        0x09.toByte(), 0xC5.toByte(), //   USAGE (Brake)
        0x09.toByte(), 0xC4.toByte(), //   USAGE (Accelerator)
        0x15.toByte(), 0x00.toByte(), //   LOGICAL_MINIMUM (0)
        0x26.toByte(), 0xFF.toByte(), 0x00.toByte(), // LOGICAL_MAXIMUM (255)
        0x75.toByte(), 0x08.toByte(), //   REPORT_SIZE (8)
        0x95.toByte(), 0x02.toByte(), //   REPORT_COUNT (2)
        0x81.toByte(), 0x02.toByte(), //   INPUT (Data,Var,Abs)
        0xC0.toByte(),                // END_COLLECTION

        // =========================================================================
        // Report ID 2: Mouse (4 bytes)
        // =========================================================================
        0x05.toByte(), 0x01.toByte(), // USAGE_PAGE (Generic Desktop)
        0x09.toByte(), 0x02.toByte(), // USAGE (Mouse)
        0xA1.toByte(), 0x01.toByte(), // COLLECTION (Application)
        0x85.toByte(), REPORT_ID_MOUSE.toByte(), // REPORT_ID (2)
        0x09.toByte(), 0x01.toByte(), //   USAGE (Pointer)
        0xA1.toByte(), 0x00.toByte(), //   COLLECTION (Physical)

        // 3 Mouse Buttons + 5-bit padding (1 byte)
        0x05.toByte(), 0x09.toByte(), //     USAGE_PAGE (Button)
        0x19.toByte(), 0x01.toByte(), //     USAGE_MINIMUM (Button 1)
        0x29.toByte(), 0x03.toByte(), //     USAGE_MAXIMUM (Button 3)
        0x15.toByte(), 0x00.toByte(), //     LOGICAL_MINIMUM (0)
        0x25.toByte(), 0x01.toByte(), //     LOGICAL_MAXIMUM (1)
        0x95.toByte(), 0x03.toByte(), //     REPORT_COUNT (3)
        0x75.toByte(), 0x01.toByte(), //     REPORT_SIZE (1)
        0x81.toByte(), 0x02.toByte(), //     INPUT (Data,Var,Abs)
        0x95.toByte(), 0x01.toByte(), //     REPORT_COUNT (1)
        0x75.toByte(), 0x05.toByte(), //     REPORT_SIZE (5)
        0x81.toByte(), 0x01.toByte(), //     INPUT (Cnst,Var,Abs)

        // Relative X, Y, vertical Wheel in [-127, 127] (3 bytes)
        0x05.toByte(), 0x01.toByte(), //     USAGE_PAGE (Generic Desktop)
        0x09.toByte(), 0x30.toByte(), //     USAGE (X)
        0x09.toByte(), 0x31.toByte(), //     USAGE (Y)
        0x09.toByte(), 0x38.toByte(), //     USAGE (Wheel)
        0x15.toByte(), 0x81.toByte(), //     LOGICAL_MINIMUM (-127)
        0x25.toByte(), 0x7F.toByte(), //     LOGICAL_MAXIMUM (127)
        0x75.toByte(), 0x08.toByte(), //     REPORT_SIZE (8)
        0x95.toByte(), 0x03.toByte(), //     REPORT_COUNT (3)
        0x81.toByte(), 0x06.toByte(), //     INPUT (Data,Var,Rel)
        0xC0.toByte(),                //   END_COLLECTION
        0xC0.toByte(),                // END_COLLECTION

        // =========================================================================
        // Report ID 3: Standard Boot-Compatible Keyboard (8 bytes)
        // =========================================================================
        0x05.toByte(), 0x01.toByte(), // USAGE_PAGE (Generic Desktop)
        0x09.toByte(), 0x06.toByte(), // USAGE (Keyboard)
        0xA1.toByte(), 0x01.toByte(), // COLLECTION (Application)
        0x85.toByte(), REPORT_ID_KEYBOARD.toByte(), // REPORT_ID (3)

        // Modifier byte (LCtrl..RGui)
        0x05.toByte(), 0x07.toByte(), //   USAGE_PAGE (Keyboard/Keypad)
        0x19.toByte(), 0xE0.toByte(), //   USAGE_MINIMUM (Left Control)
        0x29.toByte(), 0xE7.toByte(), //   USAGE_MAXIMUM (Right GUI)
        0x15.toByte(), 0x00.toByte(), //   LOGICAL_MINIMUM (0)
        0x25.toByte(), 0x01.toByte(), //   LOGICAL_MAXIMUM (1)
        0x75.toByte(), 0x01.toByte(), //   REPORT_SIZE (1)
        0x95.toByte(), 0x08.toByte(), //   REPORT_COUNT (8)
        0x81.toByte(), 0x02.toByte(), //   INPUT (Data,Var,Abs)

        // Reserved byte
        0x95.toByte(), 0x01.toByte(), //   REPORT_COUNT (1)
        0x75.toByte(), 0x08.toByte(), //   REPORT_SIZE (8)
        0x81.toByte(), 0x01.toByte(), //   INPUT (Cnst,Var,Abs)

        // 6 simultaneous keycode array bytes (0x00..0xFF)
        0x95.toByte(), 0x06.toByte(), //   REPORT_COUNT (6)
        0x75.toByte(), 0x08.toByte(), //   REPORT_SIZE (8)
        0x15.toByte(), 0x00.toByte(), //   LOGICAL_MINIMUM (0)
        0x26.toByte(), 0xFF.toByte(), 0x00.toByte(), // LOGICAL_MAXIMUM (255)
        0x05.toByte(), 0x07.toByte(), //   USAGE_PAGE (Keyboard/Keypad)
        0x19.toByte(), 0x00.toByte(), //   USAGE_MINIMUM (0)
        0x2A.toByte(), 0xFF.toByte(), 0x00.toByte(), // USAGE_MAXIMUM (255)
        0x81.toByte(), 0x00.toByte(), //   INPUT (Data,Array,Abs)
        0xC0.toByte(),                // END_COLLECTION

        // =========================================================================
        // Report ID 4: Consumer Control / TV Remote & Media (2 bytes)
        // =========================================================================
        0x05.toByte(), 0x0C.toByte(), // USAGE_PAGE (Consumer)
        0x09.toByte(), 0x01.toByte(), // USAGE (Consumer Control)
        0xA1.toByte(), 0x01.toByte(), // COLLECTION (Application)
        0x85.toByte(), REPORT_ID_CONSUMER.toByte(), // REPORT_ID (4)
        0x15.toByte(), 0x00.toByte(), //   LOGICAL_MINIMUM (0)
        0x26.toByte(), 0xFF.toByte(), 0x03.toByte(), // LOGICAL_MAXIMUM (0x03FF)
        0x19.toByte(), 0x00.toByte(), //   USAGE_MINIMUM (0)
        0x2A.toByte(), 0xFF.toByte(), 0x03.toByte(), // USAGE_MAXIMUM (0x03FF)
        0x75.toByte(), 0x10.toByte(), //   REPORT_SIZE (16)
        0x95.toByte(), 0x01.toByte(), //   REPORT_COUNT (1)
        0x81.toByte(), 0x00.toByte(), //   INPUT (Data,Array,Abs)
        0xC0.toByte(),                // END_COLLECTION
    )

    /**
     * Encodes [state] into the 9-byte Gamepad Input Report payload (Report ID 1).
     */
    fun encodeInputReport(
        state: GamepadState,
        mappingProfile: ButtonMappingProfile = ButtonMappingProfile.ANDROID_LINUX_STANDARD,
        analogTriggersEnabled: Boolean = true,
        deadzone: Float = 0.08f,
        sensitivityCurve: Float = 1.0f,
        out: ByteArray = ByteArray(GAMEPAD_REPORT_SIZE),
    ): ByteArray {
        require(out.size >= GAMEPAD_REPORT_SIZE) {
            "Gamepad report buffer must be at least $GAMEPAD_REPORT_SIZE bytes"
        }

        val wireButtons = mappingProfile.encodeButtonsMask(state.buttonsMask)
        val (lx, ly) = GamepadState.applyRadialDeadzone(state.leftX, state.leftY, deadzone, sensitivityCurve)
        val (rx, ry) = GamepadState.applyRadialDeadzone(state.rightX, state.rightY, deadzone, sensitivityCurve)

        val ltValue = if (analogTriggersEnabled) {
            if (state.isPressed(GamepadButton.LT)) maxOf(state.leftTrigger, 1f) else state.leftTrigger
        } else {
            0f
        }
        val rtValue = if (analogTriggersEnabled) {
            if (state.isPressed(GamepadButton.RT)) maxOf(state.rightTrigger, 1f) else state.rightTrigger
        } else {
            0f
        }

        out[0] = (wireButtons and 0xFF).toByte()
        out[1] = ((wireButtons ushr 8) and 0xFF).toByte()
        out[2] = (DpadDirection.toHatSwitch(state.dpadMask).toInt() and 0x0F).toByte()
        out[3] = GamepadState.axisToSignedByte(lx)
        out[4] = GamepadState.axisToSignedByte(ly)
        out[5] = GamepadState.axisToSignedByte(rx)
        out[6] = GamepadState.axisToSignedByte(ry)
        out[7] = GamepadState.triggerToUnsignedByte(ltValue)
        out[8] = GamepadState.triggerToUnsignedByte(rtValue)
        return out
    }

    /**
     * Encodes Mouse Input Report payload (Report ID 2, 4 bytes).
     */
    fun encodeMouseReport(
        buttonsMask: Int,
        dx: Int,
        dy: Int,
        wheel: Int = 0,
        out: ByteArray = ByteArray(MOUSE_REPORT_SIZE),
    ): ByteArray {
        require(out.size >= MOUSE_REPORT_SIZE) {
            "Mouse report buffer must be at least $MOUSE_REPORT_SIZE bytes"
        }
        out[0] = (buttonsMask and 0x07).toByte()
        out[1] = dx.coerceIn(-127, 127).toByte()
        out[2] = dy.coerceIn(-127, 127).toByte()
        out[3] = wheel.coerceIn(-127, 127).toByte()
        return out
    }

    /**
     * Encodes standard 8-byte Boot-Compatible Keyboard Input Report payload (Report ID 3).
     */
    fun encodeKeyboardReport(
        modifiers: Int = HidModifiers.NONE,
        keycodes: ByteArray = ByteArray(0),
        out: ByteArray = ByteArray(KEYBOARD_REPORT_SIZE),
    ): ByteArray {
        require(out.size >= KEYBOARD_REPORT_SIZE) {
            "Keyboard report buffer must be at least $KEYBOARD_REPORT_SIZE bytes"
        }
        out[0] = (modifiers and 0xFF).toByte()
        out[1] = 0x00 // reserved byte
        val count = minOf(keycodes.size, 6)
        for (i in 0 until 6) {
            out[2 + i] = if (i < count) keycodes[i] else 0x00
        }
        return out
    }

    /**
     * Encodes 2-byte Consumer Control Input Report payload (Report ID 4, little-endian uint16).
     */
    fun encodeConsumerReport(
        usage: Int,
        out: ByteArray = ByteArray(CONSUMER_REPORT_SIZE),
    ): ByteArray {
        require(out.size >= CONSUMER_REPORT_SIZE) {
            "Consumer report buffer must be at least $CONSUMER_REPORT_SIZE bytes"
        }
        val clamped = usage.coerceIn(0, 0x03FF)
        out[0] = (clamped and 0xFF).toByte()
        out[1] = ((clamped ushr 8) and 0xFF).toByte()
        return out
    }

    /**
     * Encodes [state] into the 14-byte Wi-Fi UDP packet shared with `/pc-server/gamepad_server.py`.
     */
    fun encodeUdpPacket(
        state: GamepadState,
        sequence: Int,
        deadzone: Float = 0.08f,
        sensitivityCurve: Float = 1.0f,
        out: ByteArray = ByteArray(UDP_PACKET_SIZE_BYTES),
    ): ByteArray {
        require(out.size >= UDP_PACKET_SIZE_BYTES) {
            "UDP packet buffer must be at least $UDP_PACKET_SIZE_BYTES bytes"
        }

        val wireButtons = ButtonMappingProfile.ANDROID_LINUX_STANDARD.encodeButtonsMask(state.buttonsMask)
        val (lx, ly) = GamepadState.applyRadialDeadzone(state.leftX, state.leftY, deadzone, sensitivityCurve)
        val (rx, ry) = GamepadState.applyRadialDeadzone(state.rightX, state.rightY, deadzone, sensitivityCurve)

        val ltValue = if (state.isPressed(GamepadButton.LT)) maxOf(state.leftTrigger, 1f) else state.leftTrigger
        val rtValue = if (state.isPressed(GamepadButton.RT)) maxOf(state.rightTrigger, 1f) else state.rightTrigger

        val seq16 = sequence and 0xFFFF
        out[0] = UDP_MAGIC_0
        out[1] = UDP_MAGIC_1
        out[2] = UDP_VERSION
        out[3] = (seq16 and 0xFF).toByte()
        out[4] = ((seq16 ushr 8) and 0xFF).toByte()
        out[5] = (wireButtons and 0xFF).toByte()
        out[6] = ((wireButtons ushr 8) and 0xFF).toByte()
        out[7] = (DpadDirection.toHatSwitch(state.dpadMask).toInt() and 0x0F).toByte()
        out[8] = GamepadState.axisToSignedByte(lx)
        out[9] = GamepadState.axisToSignedByte(ly)
        out[10] = GamepadState.axisToSignedByte(rx)
        out[11] = GamepadState.axisToSignedByte(ry)
        out[12] = GamepadState.triggerToUnsignedByte(ltValue)
        out[13] = GamepadState.triggerToUnsignedByte(rtValue)
        return out
    }

    fun formatHex(bytes: ByteArray): String =
        bytes.joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }
}
