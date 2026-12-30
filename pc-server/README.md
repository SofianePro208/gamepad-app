# PC Companion Server (Optional Wi-Fi XInput Mode)

Turns your Windows PC into a receiver that emulates a real **Xbox 360 (XInput)** controller over your local Wi-Fi network using [`vgamepad`](https://github.com/yannbouteiller/vgamepad) and the **ViGEmBus** driver.

## Windows Setup

1. Install the **ViGEmBus** virtual bus driver (required by `vgamepad`).
2. Install Python 3.9+ and install dependencies:
   ```powershell
   cd pc-server
   pip install -r requirements.txt
   ```
3. Allow inbound UDP port `5050` in Windows Defender Firewall (one-time, Admin PowerShell):
   ```powershell
   New-NetFirewallRule -DisplayName "HID Gamepad UDP" -Direction Inbound -Protocol UDP -LocalPort 5050 -Action Allow
   ```
4. Start the server:
   ```powershell
   python gamepad_server.py --port 5050
   ```
5. On the Android app, tap the top-right settings gear icon, choose **Wi-Fi XInput** (or **Both**), enter the PC LAN IP printed by the script, port `5050`, and tap **Connect PC (XInput)**.

## Dry-Run / Testing (Windows, Linux, macOS)

To verify UDP packets without installing ViGEmBus:

```bash
python3 gamepad_server.py --dry-run --port 5050
```

## Protocol Specification (14 bytes, little-endian `<2sBHHBbbbbBB`)

| Offset | Type | Field | Range |
| --- | --- | --- | --- |
| `0..1` | `2s` | Magic | `b"GP"` |
| `2` | `uint8` | Version | `1` |
| `3..4` | `uint16` | Sequence number | `0..65535` (wraps) |
| `5..6` | `uint16` | Buttons bitmask | Standard `BTN_GAMEPAD` bit layout |
| `7` | `uint8` | Hat switch (D-Pad) | `0..7` (N..NW clockwise), `8` = neutral |
| `8..11` | `int8[4]` | `LX, LY, RX, RY` | `-127..127` (Y inverted for XInput) |
| `12..13` | `uint8[2]` | `LT, RT` | `0..255` |

Sending `b"PING"` returns `b"PONG"`. If no packets arrive for `--timeout` seconds (default `2.0`), all buttons and sticks are automatically reset to neutral.
