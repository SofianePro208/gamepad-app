# Keep Application, MainActivity, ViewModels, and CrashReporter intact under R8.
-keep class com.gamepad.hid.GamepadApplication { public <init>(); }
-keep class com.gamepad.hid.MainActivity { *; }
-keep class com.gamepad.hid.CrashReporter { *; }
-keep class com.gamepad.hid.GamepadSettings { *; }
-keep class com.gamepad.hid.GamepadViewModel { *; }
-keepclassmembers class * extends androidx.lifecycle.AndroidViewModel {
    public <init>(android.app.Application);
}

# Keep all Bluetooth HID descriptors, Pro models, network/WoL models, sensors, and callbacks.
-keep class com.gamepad.hid.hid.** { *; }
-keep class com.gamepad.hid.bluetooth.** { *; }
-keep class com.gamepad.hid.network.** { *; }
-keep class com.gamepad.hid.sensor.** { *; }
-keep class com.gamepad.hid.service.** { *; }
-keep class * extends android.bluetooth.BluetoothHidDevice$Callback { *; }
-keep class * implements android.bluetooth.BluetoothProfile$ServiceListener { *; }

# Keep all enum names & values used by SharedPreferences persistence.
-keepclassmembers enum com.gamepad.hid.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
    *;
}
-keepclassmembers enum com.gamepad.hid.hid.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
    *;
}
-keepclassmembers enum com.gamepad.hid.bluetooth.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
    *;
}

# Preserve Kotlin metadata & Compose compatibility cleanly without fatal warnings on optional refs.
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod, SourceFile, LineNumberTable
-dontwarn kotlin.reflect.**
-dontwarn kotlinx.coroutines.**
