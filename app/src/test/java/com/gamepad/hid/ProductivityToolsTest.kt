package com.gamepad.hid

import com.gamepad.hid.hid.ConsumerUsage
import com.gamepad.hid.hid.CustomShortcut
import com.gamepad.hid.hid.HidKeycodes
import com.gamepad.hid.hid.HidModifiers
import com.gamepad.hid.hid.PresenterKeys
import com.gamepad.hid.hid.ProductivityShortcuts
import com.gamepad.hid.hid.UsQwertyMap
import com.gamepad.hid.ui.formatPresenterSeconds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProductivityToolsTest {

    @Test
    fun clipboardHidSequence_normalizesCrlfAndFiltersNonAscii() {
        val input = "Hi!\r\nOK\rGo\uD83D\uDE00"
        val seq = UsQwertyMap.toHidSequence(input)

        // Expected: 'H', 'i', '!', '\n', 'O', 'K', '\n', 'G', 'o' (emoji skipped, CRLF collapsed to 1 Enter)
        assertEquals(9, seq.size)
        assertEquals(HidModifiers.LEFT_SHIFT, seq[0].modifiers)
        assertEquals(HidKeycodes.H, seq[0].keycode)
        assertEquals(HidModifiers.NONE, seq[1].modifiers)
        assertEquals(HidKeycodes.I, seq[1].keycode)
        assertEquals(HidModifiers.LEFT_SHIFT, seq[2].modifiers) // '!'
        assertEquals(HidKeycodes.ENTER, seq[3].keycode)
        assertEquals(HidKeycodes.O, seq[4].keycode)
        assertEquals(HidKeycodes.K, seq[5].keycode)
        assertEquals(HidKeycodes.ENTER, seq[6].keycode)
        assertEquals(HidKeycodes.G, seq[7].keycode)
        assertEquals(HidKeycodes.O, seq[8].keycode)
    }

    @Test
    fun clipboardHidSequence_respectsMaxCharsCap() {
        val longText = "a".repeat(1000)
        val seq = UsQwertyMap.toHidSequence(longText, maxChars = 128)
        assertEquals(128, seq.size)
    }

    @Test
    fun presenterKeys_matchStandardSlideshowControls() {
        assertEquals(HidKeycodes.RIGHT_ARROW, PresenterKeys.NEXT_SLIDE)
        assertEquals(HidKeycodes.LEFT_ARROW, PresenterKeys.PREV_SLIDE)
        assertEquals(HidKeycodes.F5, PresenterKeys.START_PRESENTATION)
        assertEquals(HidKeycodes.ESCAPE, PresenterKeys.EXIT_PRESENTATION)
        assertEquals(HidKeycodes.B, PresenterKeys.BLACK_SCREEN)
        assertEquals("00:00", formatPresenterSeconds(0))
        assertEquals("00:00", formatPresenterSeconds(-5))
        assertEquals("10:05", formatPresenterSeconds(605))
    }

    @Test
    fun builtInProductivityShortcuts_encodeCorrectChords() {
        assertEquals(HidModifiers.LEFT_GUI, ProductivityShortcuts.LOCK_PC.modifiers)
        assertEquals(HidKeycodes.L, ProductivityShortcuts.LOCK_PC.keycode)

        assertEquals(
            HidModifiers.LEFT_GUI or HidModifiers.LEFT_SHIFT,
            ProductivityShortcuts.SCREENSHOT_SNIP.modifiers,
        )
        assertEquals(HidKeycodes.S, ProductivityShortcuts.SCREENSHOT_SNIP.keycode)

        assertEquals(HidKeycodes.PRINT_SCREEN, ProductivityShortcuts.PRINT_SCREEN.keycode)

        assertEquals(HidModifiers.LEFT_ALT, ProductivityShortcuts.SWITCH_WINDOW.modifiers)
        assertEquals(HidKeycodes.TAB, ProductivityShortcuts.SWITCH_WINDOW.keycode)

        assertEquals(
            HidModifiers.LEFT_CTRL or HidModifiers.LEFT_SHIFT,
            ProductivityShortcuts.MUTE_MIC.modifiers,
        )
        assertEquals(HidKeycodes.M, ProductivityShortcuts.MUTE_MIC.keycode)
        assertEquals(ConsumerUsage.MUTE, ProductivityShortcuts.SYSTEM_MUTE_CONSUMER)
    }

    @Test
    fun customShortcut_serializeDeserializeRoundTripAndDefaults() {
        val defaults = CustomShortcut.defaults()
        assertEquals(3, defaults.size)
        assertTrue(defaults[0].isConfigured)
        assertTrue(defaults[1].isConfigured)
        assertFalse(defaults[2].isConfigured)

        val custom = CustomShortcut(
            slot = 3,
            label = "Copy Path",
            modifiers = HidModifiers.LEFT_CTRL or HidModifiers.LEFT_SHIFT,
            keycode = HidKeycodes.C,
        )
        val restored = CustomShortcut.deserialize(custom.serialize(), fallbackSlot = 3)
        assertNotNull(restored)
        assertEquals(custom, restored)
        assertTrue(restored!!.isConfigured)

        assertNull(CustomShortcut.deserialize("invalid", fallbackSlot = 1))
        assertNull(CustomShortcut.deserialize("1|bad|nan|4", fallbackSlot = 1))
    }
}
