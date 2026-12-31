package com.gamepad.hid.hid

/**
 * Pure-Kotlin configuration enums and geometry helpers for Phase 3 features:
 * OLED burn-in timeout, bilingual app language selection, and edge mistouch guard.
 */
enum class OledTimeout(val seconds: Int) {
    OFF(0),
    SEC_30(30),
    SEC_60(60),
    ;

    val millis: Long get() = seconds * 1000L

    companion object {
        fun fromName(name: String?): OledTimeout =
            entries.find { it.name == name } ?: OFF
    }
}

enum class AppLanguage(val tag: String) {
    SYSTEM(""),
    ARABIC("ar"),
    ENGLISH("en"),
    ;

    companion object {
        fun fromName(name: String?): AppLanguage =
            entries.find { it.name == name } ?: SYSTEM
    }
}

enum class HidProfileMode(val shortLabel: String, val gamepadReportId: Int) {
    COMPOSITE_4IN1("4in1", HidReportDescriptor.REPORT_ID_GAMEPAD),
    GAMEPAD_ONLY("Gamepad", HidReportDescriptor.REPORT_ID_NONE),
    ;

    companion object {
        fun fromName(name: String?): HidProfileMode =
            entries.find { it.name == name } ?: COMPOSITE_4IN1
    }
}

object EdgeMistouchGuard {
    const val MIN_MARGIN_DP = 0
    const val MAX_MARGIN_DP = 36

    /**
     * Returns true when a fresh pointer touchdown at `(x, y)` lies inside the protected edge margin
     * on any border of the screen, ignoring accidental palm touches on curved/thin bezels.
     */
    fun isInsideMargin(
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        marginPx: Float,
    ): Boolean {
        if (marginPx <= 0f || width <= 0f || height <= 0f) return false
        val safeMargin = marginPx.coerceAtMost(minOf(width, height) * 0.25f)
        return x < safeMargin ||
            x > width - safeMargin ||
            y < safeMargin ||
            y > height - safeMargin
    }
}
