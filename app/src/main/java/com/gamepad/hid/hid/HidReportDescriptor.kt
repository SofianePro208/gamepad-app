package com.gamepad.hid.hid

/**
 * Standard USB/Bluetooth HID Report Descriptor and zero-allocation packet encoders.
 *
 * Input Report ID [REPORT_ID] payload layout (9 bytes, excluding Report ID header byte):
 *   Bytes 0–1 : 16 digital buttons (little-endian bitmask, 1 bit each)
 *   Byte  2   : Hat switch (bits 0–3: 0..7 = N, NE, E, SE, S, SW, W, NW; 8 = neutral)
 *               + 4 constant padding bits (bits 4–7 = 0)
 *   Byte  3   : Left Stick X  (signed int8, -127..127)
 *   Byte  4   : Left Stick Y  (signed int8, -127..127; -127 = up, +127 = down)
 *   Byte  5   : Right Stick X (signed int8, -127..127, HID Usage Z)
 *   Byte  6   : Right Stick Y (signed int8, -127..127, HID Usage Rz)
 *   Byte  7   : Left Trigger  (unsigned uint8, 0..255, Simulation Controls Brake -> AXIS_BRAKE)
 *   Byte  8   : Right Trigger (unsigned uint8, 0..255, Simulation Controls Accelerator -> AXIS_GAS)
 *
 * Note: Android's `BluetoothHidDevice.sendReport(host, REPORT_ID, data)` prepends the report ID
 * automatically, so `data` must contain strictly the 9 payload bytes.
 */
object HidReportDescriptor {
    const val REPORT_ID: Int = 1
    const val REPORT_SIZE_BYTES: Int = 9

    const val UDP_MAGIC_0: Byte = 'G'.code.toByte()
    const val UDP_MAGIC_1: Byte = 'P'.code.toByte()
    const val UDP_VERSION: Byte = 1
    const val UDP_PACKET_SIZE_BYTES: Int = 14

    val DESCRIPTOR: ByteArray = byteArrayOf(
        // Collection: Generic Desktop -> Game Pad
        0x05.toByte(), 0x01.toByte(), // USAGE_PAGE (Generic Desktop)
        0x09.toByte(), 0x05.toByte(), // USAGE (Game Pad)
        0xA1.toByte(), 0x01.toByte(), // COLLECTION (Application)
        0x85.toByte(), REPORT_ID.toByte(), // REPORT_ID (1)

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

        // Reset Physical Min/Max and Unit globals so they do not leak into analog axes.
        0x35.toByte(), 0x00.toByte(), //   PHYSICAL_MINIMUM (0)
        0x45.toByte(), 0x00.toByte(), //   PHYSICAL_MAXIMUM (0)
        0x65.toByte(), 0x00.toByte(), //   UNIT (None)

        // 4 constant padding bits to byte-align after the Hat Switch nibble
        0x75.toByte(), 0x04.toByte(), //   REPORT_SIZE (4)
        0x95.toByte(), 0x01.toByte(), //   REPORT_COUNT (1)
        0x81.toByte(), 0x01.toByte(), //   INPUT (Cnst,Var,Abs)

        // 4 Analog Axes: Left X, Left Y, Right X (Z), Right Y (Rz) in [-127, 127] (4 bytes)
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

    /**
     * Encodes [state] into the 9-byte Bluetooth HID Input Report payload [out].
     */
    fun encodeInputReport(
        state: GamepadState,
        mappingProfile: ButtonMappingProfile = ButtonMappingProfile.ANDROID_LINUX_STANDARD,
        analogTriggersEnabled: Boolean = true,
        deadzone: Float = 0.08f,
        out: ByteArray = ByteArray(REPORT_SIZE_BYTES),
    ): ByteArray {
        require(out.size >= REPORT_SIZE_BYTES) {
            "HID report buffer must be at least $REPORT_SIZE_BYTES bytes"
        }

        val wireButtons = mappingProfile.encodeButtonsMask(state.buttonsMask)
        val (lx, ly) = GamepadState.applyRadialDeadzone(state.leftX, state.leftY, deadzone)
        val (rx, ry) = GamepadState.applyRadialDeadzone(state.rightX, state.rightY, deadzone)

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
     * Encodes [state] into the 14-byte Wi-Fi UDP packet shared with `/pc-server/gamepad_server.py`.
     * Format (`<2sBHHBbbbbBB`):
     *   0..1  : magic "GP"
     *   2     : protocol version (1)
     *   3..4  : uint16 little-endian sequence number
     *   5..6  : uint16 little-endian buttons bitmask (canonical ANDROID_LINUX_STANDARD layout)
     *   7     : uint8 hat switch (0..7 or 8 = neutral)
     *   8..11 : int8 lx, ly, rx, ry (-127..127)
     *   12..13: uint8 lt, rt (0..255)
     */
    fun encodeUdpPacket(
        state: GamepadState,
        sequence: Int,
        deadzone: Float = 0.08f,
        out: ByteArray = ByteArray(UDP_PACKET_SIZE_BYTES),
    ): ByteArray {
        require(out.size >= UDP_PACKET_SIZE_BYTES) {
            "UDP packet buffer must be at least $UDP_PACKET_SIZE_BYTES bytes"
        }

        val wireButtons = ButtonMappingProfile.ANDROID_LINUX_STANDARD.encodeButtonsMask(state.buttonsMask)
        val (lx, ly) = GamepadState.applyRadialDeadzone(state.leftX, state.leftY, deadzone)
        val (rx, ry) = GamepadState.applyRadialDeadzone(state.rightX, state.rightY, deadzone)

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
