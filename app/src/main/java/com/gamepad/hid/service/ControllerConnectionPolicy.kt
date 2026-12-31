package com.gamepad.hid.service

/**
 * Pure-Kotlin lifecycle and notification decision policy for "Keep Connected in Background".
 * Extracted from Android framework classes so every transition can be unit-tested directly on JVM.
 */
object ControllerConnectionPolicy {
    const val PREFS_NAME = "gamepad_settings"
    const val KEY_KEEP_CONNECTED_BG = "keep_connected_bg"
    const val DEFAULT_KEEP_CONNECTED_BG = true

    fun resolveKeepConnectedSetting(storedValue: Boolean?): Boolean =
        storedValue ?: DEFAULT_KEEP_CONNECTED_BG

    /**
     * Returns true when [ControllerConnectionService] should be started or kept active.
     */
    fun shouldRunForegroundService(
        keepConnectedInBackground: Boolean,
        isBtRegistered: Boolean,
        isBtConnected: Boolean,
        isUdpStreaming: Boolean,
    ): Boolean = keepConnectedInBackground && (isBtRegistered || isBtConnected || isUdpStreaming)

    /**
     * Returns true when `ViewModel.onCleared()` is allowed to disconnect BT HID / stop UDP.
     * When background retention is enabled, Activity/ViewModel teardown MUST leave the session alive.
     */
    fun shouldReleaseOnViewModelCleared(keepConnectedInBackground: Boolean): Boolean =
        !keepConnectedInBackground

    /**
     * Returns true when `Service.onTaskRemoved()` (swipe from Recents) should keep the service alive.
     */
    fun shouldKeepAliveOnTaskRemoved(
        keepConnectedInBackground: Boolean,
        isBtConnected: Boolean,
        isUdpStreaming: Boolean,
    ): Boolean = keepConnectedInBackground && (isBtConnected || isUdpStreaming)

    /**
     * Records a neutral-report reset triggered when moving to the background while explicitly
     * forbidding any disconnect or unregister side effect.
     */
    fun handleBackgroundTransition(
        alreadySentNeutralForPause: Boolean,
        sendNeutralReport: () -> Unit,
    ): Boolean {
        if (!alreadySentNeutralForPause) {
            sendNeutralReport()
        }
        return true
    }

    /**
     * Determines notification title mode based on current BT / Wi-Fi connection states.
     */
    enum class NotificationTitleState {
        BT_CONNECTED,
        UDP_ACTIVE,
        READY_BACKGROUND,
    }

    fun resolveNotificationTitleState(
        connectedBtDeviceName: String?,
        isUdpStreaming: Boolean,
    ): NotificationTitleState = when {
        !connectedBtDeviceName.isNullOrBlank() -> NotificationTitleState.BT_CONNECTED
        isUdpStreaming -> NotificationTitleState.UDP_ACTIVE
        else -> NotificationTitleState.READY_BACKGROUND
    }
}
