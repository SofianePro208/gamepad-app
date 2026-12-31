# Android 4-in-1 Bluetooth Composite HID Controller

A native Kotlin + Jetpack Compose Android app that turns your phone into a **4-in-1 Bluetooth Composite HID Device** (**Gamepad**, **TV Box Remote**, **Mouse / Trackpad**, and **Keyboard**) over a **single Bluetooth connection** with instant 1-tap mode switching, compatible with **Android TV Boxes, Windows, Linux, and macOS**, plus an optional **Wi-Fi UDP → XInput (Xbox 360)** companion server for Windows.

## Modes & Features

- **Minimalist OLED Pure-Black UI (`#000000`, `#555555` outlines, `#FFFFFF` icons/labels)** with subtle haptic ticks, `FLAG_KEEP_SCREEN_ON`, and hidden system bars.
- **Instant Mode Switcher & Smart Orientation**:
  - Compact top-right expandable switcher in **Gamepad** mode (never interferes with multi-touch gameplay) and full 1-tap `[Gamepad] [Remote] [Mouse] [Keyboard]` bar in Portrait modes.
  - Auto-switches to **Landscape** in Gamepad mode and **Portrait** in Remote, Mouse, and Keyboard modes (overridable to `Landscape` / `Portrait` in Settings).
  - Resets all active HID reports to neutral on every mode switch so no key or button stays stuck.
- **Gamepad Mode (Landscape, Report ID `1`)**:
  - Exact minimalist Xbox-style layout (`LT`/`LB`, `RB`/`RT`, `Back`/`Home`/`Start`, 4-button D-Pad, diamond `Y/X/B/A`, `L3` + Left Stick, Right Stick + `R3`), unified `awaitPointerEventScope` multi-touch, and optional radial deadzone / analog triggers.
- **TV Box Remote Mode (Portrait, Report IDs `3` & `4`)**:
  - Power/Sleep (`0x0030`), Mute (`0x00E2`), large circular D-Pad (Keyboard Arrow keys) + central `OK` (`Enter`), `Back` (`AC Back 0x0224` or toggleable `Escape`), `Home` (`AC Home 0x0223`), `Menu`, Volume Up/Down pill rocker (`0x00E9`/`0x00EA`), Media controls (`Prev`/`Play-Pause`/`Next`), and quick Keyboard shortcut button.
- **Mouse / Trackpad Mode (Portrait, Report ID `2`)**:
  - Multi-touch pure-black trackpad: 1-finger move/tap (Left Click), 2-finger tap (Right Click), 2-finger vertical drag (Scroll Wheel), double-tap & hold (Drag & Drop), dedicated `LEFT`/`MID`/`RIGHT` buttons, sensitivity slider, and optional **Air Mouse** gyroscope toggle (`Sensor.TYPE_GYROSCOPE`).
- **Keyboard Mode (Portrait, Report ID `3`)**:
  - Auto-opens Android's native soft keyboard and streams typed US-QWERTY ASCII characters + Backspace/Enter/Tab/Space live over HID, plus a scrollable quick-shortcut bar (`Esc`, `Tab`, `Win`, `Alt+Tab`, `Alt+Shift`, `Win+Space`, `Ctrl+C`, `Ctrl+V`, `Ctrl+Z`, `Del`, `Alt+F4`, Arrow keys).
- **Optional PC Companion Script (`/pc-server`)**:
  - Python UDP bridge using `vgamepad` (ViGEmBus) to emulate an Xbox 360 controller over local Wi-Fi.

## Composite HID Report Descriptor (Single Connection)

| Report ID | Mode | Size | Payload Layout |
| --- | --- | --- | --- |
| `1` | Gamepad | 9 B | 16 buttons (`2B`), 4-bit Hat Switch + 4-bit pad (`1B`), `LX/LY/RX/RY` int8 (`4B`), `Brake/Accelerator` uint8 (`2B`) |
| `2` | Mouse | 4 B | 3 buttons + 5-bit pad (`1B`), relative `X/Y/Wheel` int8 (`3B`) |
| `3` | Keyboard (Boot) | 8 B | Modifiers (`1B`), reserved (`1B`), 6 simultaneous keycode bytes (`6B`) |
| `4` | Consumer Control | 2 B | 16-bit LE usage (`0x0000..0x03FF`: Volume, Mute, Media, AC Back/Home, Power) |

> **Upgrading from v1?** Unpair and re-pair your phone once on your TV Box or PC so the host refreshes its cached SDP HID Report Descriptor with all 4 Report IDs.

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
