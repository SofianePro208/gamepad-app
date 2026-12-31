package com.gamepad.hid.hid

/**
 * USB HID Keyboard/Keypad Usage Page (0x07) constants, modifier bits, Consumer Control
 * Usage Page (0x0C) codes, ASCII US-QWERTY mapping, and productivity shortcut models.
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
    const val A: Byte = 0x04
    const val B: Byte = 0x05
    const val C: Byte = 0x06
    const val D: Byte = 0x07
    const val E: Byte = 0x08
    const val F: Byte = 0x09
    const val G: Byte = 0x0A
    const val H: Byte = 0x0B
    const val I: Byte = 0x0C
    const val J: Byte = 0x0D
    const val K: Byte = 0x0E
    const val L: Byte = 0x0F
    const val M: Byte = 0x10
    const val N: Byte = 0x11
    const val O: Byte = 0x12
    const val P: Byte = 0x13
    const val Q: Byte = 0x14
    const val R: Byte = 0x15
    const val S: Byte = 0x16
    const val T: Byte = 0x17
    const val U: Byte = 0x18
    const val V: Byte = 0x19
    const val W: Byte = 0x1A
    const val X: Byte = 0x1B
    const val Y: Byte = 0x1C
    const val Z: Byte = 0x1D
    const val ENTER: Byte = 0x28
    const val ESCAPE: Byte = 0x29
    const val BACKSPACE: Byte = 0x2A
    const val TAB: Byte = 0x2B
    const val SPACE: Byte = 0x2C
    const val F1: Byte = 0x3A
    const val F2: Byte = 0x3B
    const val F3: Byte = 0x3C
    const val F4: Byte = 0x3D
    const val F5: Byte = 0x3E
    const val F6: Byte = 0x3F
    const val F7: Byte = 0x40
    const val F8: Byte = 0x41
    const val F9: Byte = 0x42
    const val F10: Byte = 0x43
    const val F11: Byte = 0x44
    const val F12: Byte = 0x45
    const val PRINT_SCREEN: Byte = 0x46
    const val DELETE: Byte = 0x4C
    const val RIGHT_ARROW: Byte = 0x4F
    const val LEFT_ARROW: Byte = 0x50
    const val DOWN_ARROW: Byte = 0x51
    const val UP_ARROW: Byte = 0x52
    const val APPLICATION_MENU: Byte = 0x65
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

/**
 * Standard Presenter Mode HID key mappings (PowerPoint, Google Slides, Keynote, LibreOffice Impress).
 */
object PresenterKeys {
    const val NEXT_SLIDE: Byte = HidKeycodes.RIGHT_ARROW
    const val PREV_SLIDE: Byte = HidKeycodes.LEFT_ARROW
    const val START_PRESENTATION: Byte = HidKeycodes.F5
    const val EXIT_PRESENTATION: Byte = HidKeycodes.ESCAPE
    const val BLACK_SCREEN: Byte = HidKeycodes.B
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

    /**
     * Converts clipboard or speech text to an ordered list of US-QWERTY HID key chords.
     * Normalizes Windows CRLF line endings so Enter is emitted only once per line break,
     * and skips characters without a US-QWERTY HID mapping.
     */
    fun toHidSequence(text: String, maxChars: Int = 512): List<KeyChord> {
        val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
        val out = ArrayList<KeyChord>(minOf(normalized.length, maxChars))
        for (ch in normalized) {
            if (out.size >= maxChars) break
            val chord = lookup[ch] ?: continue
            out.add(chord)
        }
        return out
    }
}

data class ShortcutKeyOption(val label: String, val keycode: Byte)

data class CustomShortcut(
    val slot: Int,
    val label: String,
    val modifiers: Int = HidModifiers.NONE,
    val keycode: Byte = HidKeycodes.NONE,
) {
    val isConfigured: Boolean get() = modifiers != HidModifiers.NONE || keycode != HidKeycodes.NONE

    fun serialize(): String {
        val safeLabel = label.replace("|", " ").trim().ifBlank { "Custom $slot" }
        return "$slot|$safeLabel|$modifiers|${keycode.toInt() and 0xFF}"
    }

    companion object {
        val KEY_OPTIONS: List<ShortcutKeyOption> = listOf(
            ShortcutKeyOption("None", HidKeycodes.NONE),
            ShortcutKeyOption("Enter", HidKeycodes.ENTER),
            ShortcutKeyOption("Esc", HidKeycodes.ESCAPE),
            ShortcutKeyOption("Tab", HidKeycodes.TAB),
            ShortcutKeyOption("Space", HidKeycodes.SPACE),
            ShortcutKeyOption("Del", HidKeycodes.DELETE),
            ShortcutKeyOption("PrtSc", HidKeycodes.PRINT_SCREEN),
            ShortcutKeyOption("←", HidKeycodes.LEFT_ARROW),
            ShortcutKeyOption("↑", HidKeycodes.UP_ARROW),
            ShortcutKeyOption("↓", HidKeycodes.DOWN_ARROW),
            ShortcutKeyOption("→", HidKeycodes.RIGHT_ARROW),
            ShortcutKeyOption("F1", HidKeycodes.F1),
            ShortcutKeyOption("F2", HidKeycodes.F2),
            ShortcutKeyOption("F3", HidKeycodes.F3),
            ShortcutKeyOption("F4", HidKeycodes.F4),
            ShortcutKeyOption("F5", HidKeycodes.F5),
            ShortcutKeyOption("F6", HidKeycodes.F6),
            ShortcutKeyOption("F11", HidKeycodes.F11),
            ShortcutKeyOption("F12", HidKeycodes.F12),
        ) + ('A'..'Z').map { ch ->
            ShortcutKeyOption(ch.toString(), (0x04 + (ch - 'A')).toByte())
        }

        fun defaults(): List<CustomShortcut> = listOf(
            CustomShortcut(1, "Task Mgr", HidModifiers.LEFT_CTRL or HidModifiers.LEFT_SHIFT, HidKeycodes.ESCAPE),
            CustomShortcut(2, "Desktop", HidModifiers.LEFT_GUI, HidKeycodes.D),
            CustomShortcut(3, "Custom 3", HidModifiers.NONE, HidKeycodes.NONE),
        )

        fun deserialize(raw: String?, fallbackSlot: Int): CustomShortcut? {
            if (raw.isNullOrBlank()) return null
            val parts = raw.split("|", limit = 4)
            if (parts.size != 4) return null
            val slot = parts[0].toIntOrNull() ?: fallbackSlot
            val label = parts[1].ifBlank { "Custom $slot" }
            val modifiers = parts[2].toIntOrNull()?.and(0xFF) ?: return null
            val keycode = parts[3].toIntOrNull()?.and(0xFF)?.toByte() ?: return null
            return CustomShortcut(slot, label, modifiers, keycode)
        }
    }
}

object ProductivityShortcuts {
    val LOCK_PC = KeyChord(HidModifiers.LEFT_GUI, HidKeycodes.L)
    val SCREENSHOT_SNIP = KeyChord(HidModifiers.LEFT_GUI or HidModifiers.LEFT_SHIFT, HidKeycodes.S)
    val PRINT_SCREEN = KeyChord(HidModifiers.NONE, HidKeycodes.PRINT_SCREEN)
    val SWITCH_WINDOW = KeyChord(HidModifiers.LEFT_ALT, HidKeycodes.TAB)
    val MUTE_MIC = KeyChord(HidModifiers.LEFT_CTRL or HidModifiers.LEFT_SHIFT, HidKeycodes.M)
    const val SYSTEM_MUTE_CONSUMER = ConsumerUsage.MUTE
}

object MouseButtons {
    const val NONE: Int = 0x00
    const val LEFT: Int = 0x01
    const val RIGHT: Int = 0x02
    const val MIDDLE: Int = 0x04
}
