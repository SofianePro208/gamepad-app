package com.gamepad.hid

import android.app.Application

/**
 * Custom Application entry point installing [CrashReporter] before any Activity or ViewModel
 * initializes so early startup crashes are captured reliably.
 */
class GamepadApplication : Application() {
    override fun onCreate() {
        CrashReporter.install(this)
        super.onCreate()
    }
}
