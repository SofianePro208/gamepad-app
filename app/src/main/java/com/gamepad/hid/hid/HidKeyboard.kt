package com.gamepad.hid.hid

/**
 * USB HID Keyboard/Keypad Usage Page (0x07) constants, modifier bits, Consumer Control
 * Usage Page (0x0C) codes, and ASCII US-QWERTY mapping for Report IDs 3 and 4.
 */
object HidModifiers {
    const val NONE: Int = 0x00
    const val LEFT_CTRL: Int = 0x01
    const val LEFT_SHIFT: Int = 0x02
    const val LEFT_ALT: Int = 0x04
    const val LEFT_GUI: Int = 0x08
    const val RIGHT_CTRL: Int = 0x10
    const val RIGHT_SHIFT: Int = 0x20
    const val RIGHT_ALT: Int = 0x40
    const val RIGHT_GUI: Int = 0x80
}

object HidKeycodes {
    const val NONE: Byte = 0x00
    const val ENTER: Byte = 0x28
    const val ESCAPE: Byte = 0x29
    const val BACKSPACE: Byte = 0x2A
    const val TAB: Byte = 0x2B
    const val SPACE: Byte = 0x2C
    const val DELETE: Byte = 0x4C
    const val RIGHT_ARROW: Byte = 0x4F
    const val LEFT_ARROW: Byte = 0x50
    const val DOWN_ARROW: Byte = 0x51
    const val UP_ARROW: Byte = 0x52
    const val F4: Byte = 0x3D
    const val APPLICATION_MENU: Byte = 0x65
    const val C: Byte = 0x06
    const val V: Byte = 0x19
    const val Z: Byte = 0x1D
}

object ConsumerUsage {
    const val NONE: Int = 0x0000
    const val POWER: Int = 0x0030
    const val NEXT_TRACK: Int = 0x00B5
    const val PREV_TRACK: Int = 0x00B6
    const val PLAY_PAUSE: Int = 0x00CD
    const val MUTE: Int = 0x00E2
    const val VOLUME_UP: Int = 0x00E9
    const val VOLUME_DOWN: Int = 0x00EA
    const val AC_HOME: Int = 0x0223
    const val AC_BACK: Int = 0x0224
}

data class KeyChord(
    val modifiers: Int = HidModifiers.NONE,
    val keycode: Byte = HidKeycodes.NONE,
)

/**
 * Full printable ASCII US-QWERTY keystroke lookup plus newline/tab/backspace.
 */
object UsQwertyMap {
    private val lookup: Map<Char, KeyChord> = buildMap {
        // Letters a–z / A–Z (HID usages 0x04..0x1D)
        for (i in 0 until 26) {
            val code = (0x04 + i).toByte()
            put('a' + i, KeyChord(HidModifiers.NONE, code))
            put('A' + i, KeyChord(HidModifiers.LEFT_SHIFT, code))
        }
        // Digits 1–9, 0 (HID usages 0x1E..0x27)
        val digits = "1234567890"
        val shiftedDigits = "!@#$%^&*()"
        for (i in digits.indices) {
            val code = (0x1E + i).toByte()
            put(digits[i], KeyChord(HidModifiers.NONE, code))
            put(shiftedDigits[i], KeyChord(HidModifiers.LEFT_SHIFT, code))
        }
        // Whitespace & control characters
        put('\n', KeyChord(HidModifiers.NONE, HidKeycodes.ENTER))
        put('\r', KeyChord(HidModifiers.NONE, HidKeycodes.ENTER))
        put('\t', KeyChord(HidModifiers.NONE, HidKeycodes.TAB))
        put('\b', KeyChord(HidModifiers.NONE, HidKeycodes.BACKSPACE))
        put(' ', KeyChord(HidModifiers.NONE, HidKeycodes.SPACE))

        // Punctuation (US-QWERTY layout)
        put('-', KeyChord(HidModifiers.NONE, 0x2D))
        put('_', KeyChord(HidModifiers.LEFT_SHIFT, 0x2D))
        put('=', KeyChord(HidModifiers.NONE, 0x2E))
        put('+', KeyChord(HidModifiers.LEFT_SHIFT, 0x2E))
        put('[', KeyChord(HidModifiers.NONE, 0x2F))
        put('{', KeyChord(HidModifiers.LEFT_SHIFT, 0x2F))
        put(']', KeyChord(HidModifiers.NONE, 0x30))
        put('}', KeyChord(HidModifiers.LEFT_SHIFT, 0x30))
        put('\\', KeyChord(HidModifiers.NONE, 0x31))
        put('|', KeyChord(HidModifiers.LEFT_SHIFT, 0x31))
        put(';', KeyChord(HidModifiers.NONE, 0x33))
        put(':', KeyChord(HidModifiers.LEFT_SHIFT, 0x33))
        put('\'', KeyChord(HidModifiers.NONE, 0x34))
        put('"', KeyChord(HidModifiers.LEFT_SHIFT, 0x34))
        put('`', KeyChord(HidModifiers.NONE, 0x35))
        put('~', KeyChord(HidModifiers.LEFT_SHIFT, 0x35))
        put(',', KeyChord(HidModifiers.NONE, 0x36))
        put('<', KeyChord(HidModifiers.LEFT_SHIFT, 0x36))
        put('.', KeyChord(HidModifiers.NONE, 0x37))
        put('>', KeyChord(HidModifiers.LEFT_SHIFT, 0x37))
        put('/', KeyChord(HidModifiers.NONE, 0x38))
        put('?', KeyChord(HidModifiers.LEFT_SHIFT, 0x38))
    }

    fun mapChar(ch: Char): KeyChord? = lookup[ch]
}

object MouseButtons {
    const val NONE: Int = 0x00
    const val LEFT: Int = 0x01
    const val RIGHT: Int = 0x02
    const val MIDDLE: Int = 0x04
}
