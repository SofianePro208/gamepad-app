# Keep Bluetooth HID and Compose classes clean under R8 if release minify is enabled.
-keepclassmembers class com.gamepad.hid.hid.** { *; }
