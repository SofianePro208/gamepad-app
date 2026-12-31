# Keep Bluetooth HID descriptor and state models intact under R8.
-keep class com.gamepad.hid.hid.** { *; }
-keepclassmembers class com.gamepad.hid.bluetooth.BluetoothHidEngine { *; }
-keep class * extends android.bluetooth.BluetoothHidDevice$Callback { *; }
-keep class com.gamepad.hid.sensor.GyroMouseController { *; }

# Keep enum names used by SharedPreferences persistence.
-keepclassmembers enum com.gamepad.hid.ControllerMode { *; }
-keepclassmembers enum com.gamepad.hid.OrientationMode { *; }
-keepclassmembers enum com.gamepad.hid.ConnectionMode { *; }
-keepclassmembers enum com.gamepad.hid.hid.ButtonMappingProfile { *; }
-keepclassmembers enum com.gamepad.hid.hid.GamepadButton { *; }
-keepclassmembers enum com.gamepad.hid.hid.DpadDirection { *; }

# Keep AndroidViewModel(Application) constructor for ViewModelProvider instantiation.
-keepclassmembers class * extends androidx.lifecycle.AndroidViewModel {
    public <init>(android.app.Application);
}

# Preserve Kotlin metadata & Compose compatibility cleanly without fatal warnings on optional refs.
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod
-dontwarn kotlin.reflect.**
-dontwarn kotlinx.coroutines.**
