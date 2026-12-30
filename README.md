# Android Bluetooth HID Gamepad Controller

A native Kotlin + Jetpack Compose Android app that turns your phone into a **true Bluetooth HID Gamepad** compatible with **Android TV Boxes, Windows, Linux, and macOS**, plus an optional **Wi-Fi UDP → XInput (Xbox 360)** companion server for Windows.

## Features

- **Minimalist OLED Interface (Strict Landscape, Immersive Fullscreen)**
  - Pure `#000000` black background, thin `#555555` circular outlines, crisp `#FFFFFF` labels, `FLAG_KEEP_SCREEN_ON`, and hidden system bars.
  - Exact layout:
    - **Top-center**: Select/Back (`←` pill), Home/Guide (gamepad circle), Start (`→` pill).
    - **Top-left / Top-right**: `LT`, `LB` and `RB`, `RT`.
    - **Mid-left**: 4 separate circular D-Pad buttons (`^`, `v`, `<`, `>`).
    - **Mid-right**: Xbox diamond face buttons (`Y`, `X`, `B`, `A`).
    - **Bottom-left / Bottom-right**: `L3` + large Left Analog Stick, `R3` + large Right Analog Stick with knurled grey textured caps that snap back to center.
  - **True Multi-Touch** via a unified `awaitPointerEventScope` engine with per-`PointerId` locking (zero cross-talk between sticks, triggers, D-Pad diagonals, and face button chords) and subtle haptic ticks on press.
  - **Collapsible Settings / Connection Drawer** tucked into the top-right corner during gameplay.
- **Bluetooth HID Engine (`BluetoothHidDevice`, API 28–35)**
  - Standard USB/Bluetooth HID Gamepad Report Descriptor (Report ID `1`, 9-byte payload):
    - 16 digital buttons (`Generic.kl` / Linux `BTN_GAMEPAD` aligned by default, plus optional `Compact 1–13` legacy DirectInput mode).
    - 8-direction Hat Switch (D-Pad) with null state (`8` = neutral).
    - 4 signed 8-bit Analog Axes (`X`, `Y`, `Z`, `Rz`, `-127..127`).
    - 2 unsigned 8-bit Simulation Trigger Axes (`Brake` / `Accelerator`, `0..255`), toggleable to Digital Only.
  - Dedicated background sender thread: **immediate zero-lag transmit** on button/D-Pad edges and stick releases, plus up to **125 Hz** analog streaming.
  - Full Android 12+ runtime permission flow (`BLUETOOTH_CONNECT`, `BLUETOOTH_ADVERTISE`, `BLUETOOTH_SCAN`).
- **Optional PC Companion Script (`/pc-server`)**
  - Python UDP bridge using `vgamepad` (ViGEmBus) to emulate an Xbox 360 controller over local Wi-Fi.

## Project Structure

```text
gamepad-controller/
├── settings.gradle.kts
├── build.gradle.kts
├── gradle.properties
├── gradle/
│   ├── libs.versions.toml
│   └── wrapper/
├── app/
│   ├── build.gradle.kts
│   ├── proguard-rules.pro
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml
│       │   ├── res/
│       │   │   ├── drawable/ic_launcher_{background,foreground}.xml
│       │   │   ├── mipmap-anydpi-v26/ic_launcher.xml
│       │   │   └── values/{strings,themes}.xml
│       │   └── java/com/gamepad/hid/
│       │       ├── MainActivity.kt
│       │       ├── GamepadViewModel.kt
│       │       ├── hid/
│       │       │   ├── GamepadButton.kt
│       │       │   ├── GamepadState.kt
│       │       │   └── HidReportDescriptor.kt
│       │       ├── bluetooth/
│       │       │   ├── BluetoothPermissions.kt
│       │       │   └── BluetoothHidEngine.kt
│       │       ├── network/
│       │       │   └── UdpGamepadClient.kt
│       │       └── ui/
│       │           ├── GamepadLayout.kt
│       │           ├── GamepadSurface.kt
│       │           ├── ConnectionDrawer.kt
│       │           └── theme/Theme.kt
│       └── test/java/com/gamepad/hid/
│           └── HidReportDescriptorTest.kt
└── pc-server/
    ├── gamepad_server.py
    ├── requirements.txt
    └── README.md
```

## HID Input Report Layout (Report ID `1`, 9 bytes)

| Byte | Bits | Field | Range | Android TV / Linux Mapping |
| --- | --- | --- | --- | --- |
| `0..1` | `16` | Buttons 1–16 | bitmask | `A(0), B(1), [C(2)], X(3), Y(4), [Z(5)], LB(6), RB(7), LT(8), RT(9), Back(10), Start(11), Home(12), L3(13), R3(14)` |
| `2` | `0..3` | Hat Switch | `0..7` (`8` = neutral) | `ABS_HAT0X` / `ABS_HAT0Y` |
| `2` | `4..7` | Padding | `0` | constant |
| `3` | `8` | Left Stick X | `-127..127` | `AXIS_X` |
| `4` | `8` | Left Stick Y | `-127..127` | `AXIS_Y` |
| `5` | `8` | Right Stick X (`Z`) | `-127..127` | `AXIS_Z` |
| `6` | `8` | Right Stick Y (`Rz`) | `-127..127` | `AXIS_RZ` |
| `7` | `8` | Left Trigger (`Brake`) | `0..255` | `AXIS_BRAKE` |
| `8` | `8` | Right Trigger (`Accelerator`) | `0..255` | `AXIS_GAS` |

## Build Instructions (APK)

### Prerequisites
- JDK 17+ (JDK 17 or 21)
- Android SDK with **Platform 35** (`compileSdk = 35`, `targetSdk = 35`, `minSdk = 28`)
- `ANDROID_HOME` pointing to your Android SDK (or Android Studio)

### Build from CLI

```bash
# Run unit tests
./gradlew testDebugUnitTest

# Compile Debug APK
./gradlew assembleDebug
```

The compiled APK is output at:
```text
app/build/outputs/apk/debug/app-debug.apk
```

### Install via ADB

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### Pairing (Bluetooth HID)

1. Launch **HID Gamepad** on your phone.
2. Tap the small gear icon in the top-right corner and select **Grant Bluetooth Permissions**.
3. Tap **Discoverable (5m)** (or **Scan Nearby** to initiate pairing from the phone).
4. On your **Android TV Box / Windows / Linux / macOS** host, open Bluetooth settings and pair with **Wireless HID Gamepad**.
5. Once paired, you can reconnect anytime with one tap from the **PAIRED HOSTS** list inside the drawer.

> **Compatibility note:** Some older Android TV boxes ignore `Brake`/`Gas` axes or require digital triggers only. Toggle **Analog Trigger Axes** off inside the settings drawer if needed. For legacy Windows DirectInput apps expecting buttons `1..13` sequentially without gaps, switch **Button Profile** to **Compact 1–13**.

## Optional Wi-Fi XInput Mode (Windows PC)

See [`pc-server/README.md`](pc-server/README.md) for ViGEmBus driver setup and firewall rules.
