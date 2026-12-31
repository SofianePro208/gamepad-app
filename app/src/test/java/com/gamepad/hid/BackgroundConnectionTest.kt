package com.gamepad.hid

import com.gamepad.hid.hid.GamepadState
import com.gamepad.hid.hid.HidReportDescriptor
import com.gamepad.hid.service.ControllerConnectionPolicy
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackgroundConnectionTest {

    @Test
    fun keepConnectedSetting_defaultsOnAndPersistsExplicitValues() {
        assertTrue(ControllerConnectionPolicy.DEFAULT_KEEP_CONNECTED_BG)
        assertTrue(ControllerConnectionPolicy.resolveKeepConnectedSetting(null))
        assertTrue(ControllerConnectionPolicy.resolveKeepConnectedSetting(true))
        assertFalse(ControllerConnectionPolicy.resolveKeepConnectedSetting(false))
        assertEquals("keep_connected_bg", ControllerConnectionPolicy.KEY_KEEP_CONNECTED_BG)
        assertEquals("gamepad_settings", ControllerConnectionPolicy.PREFS_NAME)
    }

    @Test
    fun foregroundServicePolicy_startsWhenActiveAndToggleOn() {
        assertTrue(
            ControllerConnectionPolicy.shouldRunForegroundService(
                keepConnectedInBackground = true,
                isBtRegistered = true,
                isBtConnected = false,
                isUdpStreaming = false,
            ),
        )
        assertTrue(
            ControllerConnectionPolicy.shouldRunForegroundService(
                keepConnectedInBackground = true,
                isBtRegistered = false,
                isBtConnected = true,
                isUdpStreaming = false,
            ),
        )
        assertTrue(
            ControllerConnectionPolicy.shouldRunForegroundService(
                keepConnectedInBackground = true,
                isBtRegistered = false,
                isBtConnected = false,
                isUdpStreaming = true,
            ),
        )
        assertFalse(
            ControllerConnectionPolicy.shouldRunForegroundService(
                keepConnectedInBackground = true,
                isBtRegistered = false,
                isBtConnected = false,
                isUdpStreaming = false,
            ),
        )
        assertFalse(
            ControllerConnectionPolicy.shouldRunForegroundService(
                keepConnectedInBackground = false,
                isBtRegistered = true,
                isBtConnected = true,
                isUdpStreaming = true,
            ),
        )
    }

    @Test
    fun viewModelClearedAndTaskRemoved_keepConnectionAliveWhenEnabled() {
        assertFalse(ControllerConnectionPolicy.shouldReleaseOnViewModelCleared(keepConnectedInBackground = true))
        assertTrue(ControllerConnectionPolicy.shouldReleaseOnViewModelCleared(keepConnectedInBackground = false))

        assertTrue(
            ControllerConnectionPolicy.shouldKeepAliveOnTaskRemoved(
                keepConnectedInBackground = true,
                isBtConnected = true,
                isUdpStreaming = false,
            ),
        )
        assertTrue(
            ControllerConnectionPolicy.shouldKeepAliveOnTaskRemoved(
                keepConnectedInBackground = true,
                isBtConnected = false,
                isUdpStreaming = true,
            ),
        )
        assertFalse(
            ControllerConnectionPolicy.shouldKeepAliveOnTaskRemoved(
                keepConnectedInBackground = true,
                isBtConnected = false,
                isUdpStreaming = false,
            ),
        )
        assertFalse(
            ControllerConnectionPolicy.shouldKeepAliveOnTaskRemoved(
                keepConnectedInBackground = false,
                isBtConnected = true,
                isUdpStreaming = true,
            ),
        )
    }

    @Test
    fun backgroundTransition_sendsSingleNeutralReportWithoutDisconnecting() {
        var neutralCalls = 0
        var disconnectCalls = 0
        var lastReport = ByteArray(0)

        val afterPause = ControllerConnectionPolicy.handleBackgroundTransition(
            alreadySentNeutralForPause = false,
            sendNeutralReport = {
                neutralCalls++
                lastReport = HidReportDescriptor.encodeInputReport(GamepadState.NEUTRAL)
            },
        )
        val afterStop = ControllerConnectionPolicy.handleBackgroundTransition(
            alreadySentNeutralForPause = afterPause,
            sendNeutralReport = {
                neutralCalls++
                disconnectCalls++ // Would only trigger if duplicated
            },
        )

        assertTrue(afterPause)
        assertTrue(afterStop)
        assertEquals("Backgrounding (onPause -> onStop) must emit neutral report once", 1, neutralCalls)
        assertEquals("Backgrounding must never disconnect", 0, disconnectCalls)
        assertArrayEquals(byteArrayOf(0, 0, 8, 0, 0, 0, 0, 0, 0), lastReport)
    }

    @Test
    fun notificationTitleState_prioritizesBtDeviceThenUdpThenReady() {
        assertEquals(
            ControllerConnectionPolicy.NotificationTitleState.BT_CONNECTED,
            ControllerConnectionPolicy.resolveNotificationTitleState("GoogleTV7053", isUdpStreaming = true),
        )
        assertEquals(
            ControllerConnectionPolicy.NotificationTitleState.UDP_ACTIVE,
            ControllerConnectionPolicy.resolveNotificationTitleState(null, isUdpStreaming = true),
        )
        assertEquals(
            ControllerConnectionPolicy.NotificationTitleState.READY_BACKGROUND,
            ControllerConnectionPolicy.resolveNotificationTitleState("  ", isUdpStreaming = false),
        )
    }
}
