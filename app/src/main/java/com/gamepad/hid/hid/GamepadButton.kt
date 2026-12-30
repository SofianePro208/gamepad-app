package com.gamepad.hid.hid

/**
 * Physical controls exposed by the controller UI.
 *
 * [ordinal] is used solely as an internal canonical bit index inside [GamepadState.buttonsMask].
 * Mapping to wire-level HID button bits is performed by [ButtonMappingProfile].
 */
enum class GamepadButton(val label: String) {
    A("A"),
    B("B"),
    X("X"),
    Y("Y"),
    LB("LB"),
    RB("RB"),
    LT("LT"),
    RT("RT"),
    BACK("Back"),
    START("Start"),
    HOME("Home"),
    L3("L3"),
    R3("R3");

    val stateBit: Int get() = 1 shl ordinal
}

/**
 * Wire-level HID Button usage assignment (1-based HID Usage 0x09:0x01..0x10 mapped to bits 0..15).
 */
enum class ButtonMappingProfile(
    val displayName: String,
    val description: String,
    private val bitByButton: IntArray,
) {
    /**
     * Aligns with Linux kernel `drivers/hid/hid-input.c` (BTN_GAMEPAD = 0x130) and Android's
     * default `Generic.kl` key layout so Android TV Boxes and Linux map every button out of the box
     * without custom `.kl` files:
     *   bit 0  (btn 1)  -> BTN_A / BUTTON_A
     *   bit 1  (btn 2)  -> BTN_B / BUTTON_B
     *   bit 2  (btn 3)  -> BTN_C (unused)
     *   bit 3  (btn 4)  -> BTN_X / BUTTON_X
     *   bit 4  (btn 5)  -> BTN_Y / BUTTON_Y
     *   bit 5  (btn 6)  -> BTN_Z (unused)
     *   bit 6  (btn 7)  -> BTN_TL / BUTTON_L1 (LB)
     *   bit 7  (btn 8)  -> BTN_TR / BUTTON_R1 (RB)
     *   bit 8  (btn 9)  -> BTN_TL2 / BUTTON_L2 (LT)
     *   bit 9  (btn 10) -> BTN_TR2 / BUTTON_R2 (RT)
     *   bit 10 (btn 11) -> BTN_SELECT / BUTTON_SELECT (Back)
     *   bit 11 (btn 12) -> BTN_START / BUTTON_START (Start)
     *   bit 12 (btn 13) -> BTN_MODE / BUTTON_MODE (Home)
     *   bit 13 (btn 14) -> BTN_THUMBL / BUTTON_THUMBL (L3)
     *   bit 14 (btn 15) -> BTN_THUMBR / BUTTON_THUMBR (R3)
     *   bit 15 (btn 16) -> spare (0)
     */
    ANDROID_LINUX_STANDARD(
        displayName = "Standard (Android TV / Linux / PC)",
        description = "Matches Generic.kl / BTN_GAMEPAD (skips C & Z)",
        bitByButton = intArrayOf(
            0,  // A
            1,  // B
            3,  // X
            4,  // Y
            6,  // LB
            7,  // RB
            8,  // LT
            9,  // RT
            10, // BACK
            11, // START
            12, // HOME
            13, // L3
            14, // R3
        ),
    ),

    /**
     * Sequential packing for legacy DirectInput tools expecting buttons 1..13 without gaps.
     */
    COMPACT_SEQUENTIAL(
        displayName = "Compact 1–13 (Legacy DirectInput)",
        description = "Packs buttons sequentially into bits 0..12",
        bitByButton = intArrayOf(
            0,  // A
            1,  // B
            2,  // X
            3,  // Y
            4,  // LB
            5,  // RB
            11, // LT
            12, // RT
            6,  // BACK
            7,  // START
            8,  // HOME
            9,  // L3
            10, // R3
        ),
    );

    fun encodeButtonsMask(internalMask: Int): Int {
        var wire = 0
        for (button in GamepadButton.entries) {
            if ((internalMask and button.stateBit) != 0) {
                wire = wire or (1 shl bitByButton[button.ordinal])
            }
        }
        return wire and 0xFFFF
    }
}

/**
 * 4-way D-Pad buttons mapped to an 8-direction HID Hat Switch (0..7 clockwise from North, 8 = neutral).
 */
enum class DpadDirection(val bit: Int, val glyph: String) {
    UP(1 shl 0, "^"),
    DOWN(1 shl 1, "v"),
    LEFT(1 shl 2, "<"),
    RIGHT(1 shl 3, ">");

    companion object {
        const val HAT_NEUTRAL: Byte = 0x08

        fun toHatSwitch(dpadMask: Int): Byte {
            var up = (dpadMask and UP.bit) != 0
            var down = (dpadMask and DOWN.bit) != 0
            var left = (dpadMask and LEFT.bit) != 0
            var right = (dpadMask and RIGHT.bit) != 0

            // Opposing cardinal inputs cancel cleanly.
            if (up && down) {
                up = false
                down = false
            }
            if (left && right) {
                left = false
                right = false
            }

            return when {
                up && right -> 1
                right && down -> 3
                down && left -> 5
                left && up -> 7
                up -> 0
                right -> 2
                down -> 4
                left -> 6
                else -> HAT_NEUTRAL
            }
        }
    }
}
