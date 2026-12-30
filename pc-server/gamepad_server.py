#!/usr/bin/env python3
"""
Lightweight Wi-Fi UDP server that receives 14-byte gamepad state packets from the
Android HID Gamepad app and emulates an Xbox 360 (XInput) controller on Windows
via `vgamepad` (ViGEmBus).

Packet layout (`<2sBHHBbbbbBB`, 14 bytes total):
  0..1   : magic bytes b"GP"
  2      : protocol version (1)
  3..4   : uint16 little-endian sequence number
  5..6   : uint16 little-endian buttons bitmask (canonical Android/Linux layout)
  7      : uint8 hat switch (0..7 = N, NE, E, SE, S, SW, W, NW; 8 = neutral)
  8..11  : int8 Left X, Left Y, Right X, Right Y (-127..127; HID Y: -127 = up)
  12..13 : uint8 Left Trigger, Right Trigger (0..255)

Probe handshake:
  Client sends b"PING" -> Server replies b"PONG".

Usage:
  python gamepad_server.py --host 0.0.0.0 --port 5050
  python gamepad_server.py --dry-run   # Inspect packets without ViGEmBus (Linux/macOS/Windows)
"""

from __future__ import annotations

import argparse
import signal
import socket
import struct
import sys
import time
from dataclasses import dataclass
from typing import Optional

PACKET_FORMAT = "<2sBHHBbbbbBB"
PACKET_SIZE = struct.calcsize(PACKET_FORMAT)  # 14 bytes
MAGIC = b"GP"
PROTOCOL_VERSION = 1

# Canonical button bit indices (matches ButtonMappingProfile.ANDROID_LINUX_STANDARD)
BIT_A = 0
BIT_B = 1
BIT_X = 3
BIT_Y = 4
BIT_LB = 6
BIT_RB = 7
BIT_LT = 8
BIT_RT = 9
BIT_BACK = 10
BIT_START = 11
BIT_HOME = 12
BIT_L3 = 13
BIT_R3 = 14

BUTTON_NAMES = [
    (BIT_A, "A"),
    (BIT_B, "B"),
    (BIT_X, "X"),
    (BIT_Y, "Y"),
    (BIT_LB, "LB"),
    (BIT_RB, "RB"),
    (BIT_LT, "LT"),
    (BIT_RT, "RT"),
    (BIT_BACK, "BACK"),
    (BIT_START, "START"),
    (BIT_HOME, "GUIDE"),
    (BIT_L3, "L3"),
    (BIT_R3, "R3"),
]

# Hat switch -> (up, down, left, right)
HAT_TO_DPAD = {
    0: (True, False, False, False),   # N
    1: (True, False, False, True),    # NE
    2: (False, False, False, True),   # E
    3: (False, True, False, True),    # SE
    4: (False, True, False, False),   # S
    5: (False, True, True, False),    # SW
    6: (False, False, True, False),   # W
    7: (True, False, True, False),    # NW
}


@dataclass(frozen=True)
class GamepadFrame:
    sequence: int
    buttons: int
    hat: int
    lx: int
    ly: int
    rx: int
    ry: int
    lt: int
    rt: int

    def format_summary(self) -> str:
        pressed = [name for bit, name in BUTTON_NAMES if self.buttons & (1 << bit)]
        dpad_names = []
        up, down, left, right = HAT_TO_DPAD.get(self.hat, (False, False, False, False))
        if up:
            dpad_names.append("U")
        if down:
            dpad_names.append("D")
        if left:
            dpad_names.append("L")
        if right:
            dpad_names.append("R")
        btn_str = ",".join(pressed) if pressed else "-"
        dpad_str = "+".join(dpad_names) if dpad_names else "-"
        return (
            f"seq={self.sequence:5d} "
            f"btn=[{btn_str}] dpad=[{dpad_str}] "
            f"L=({self.lx:4d},{self.ly:4d}) R=({self.rx:4d},{self.ry:4d}) "
            f"T=({self.lt:3d},{self.rt:3d})"
        )


def parse_packet(data: bytes) -> Optional[GamepadFrame]:
    """Decode a 14-byte gamepad packet, returning None if malformed."""
    if len(data) != PACKET_SIZE:
        return None
    magic, version, seq, buttons, hat, lx, ly, rx, ry, lt, rt = struct.unpack(
        PACKET_FORMAT, data
    )
    if magic != MAGIC or version != PROTOCOL_VERSION:
        return None
    return GamepadFrame(
        sequence=seq,
        buttons=buttons,
        hat=hat,
        lx=lx,
        ly=ly,
        rx=rx,
        ry=ry,
        lt=lt,
        rt=rt,
    )


def is_newer_sequence(seq: int, last_seq: Optional[int]) -> bool:
    """Wrap-safe uint16 sequence comparison."""
    if last_seq is None:
        return True
    diff = (seq - last_seq) & 0xFFFF
    return 0 < diff < 0x8000


def scale_axis_to_xinput(val: int, invert: bool = False) -> int:
    """Scale signed int8 (-127..127) to XInput int16 (-32768..32767)."""
    clamped = max(-127, min(127, val))
    if invert:
        clamped = -clamped
    if clamped >= 0:
        return int(round((clamped / 127.0) * 32767))
    return int(round((clamped / 127.0) * 32768))


class VirtualXboxController:
    """Thin adapter around `vgamepad.VX360Gamepad` (or dry-run logger)."""

    def __init__(self, dry_run: bool = False) -> None:
        self.dry_run = dry_run
        self._gamepad = None
        self._btn_map = {}

        if not dry_run:
            try:
                import vgamepad as vg  # type: ignore[import-not-found]
            except ImportError as exc:
                raise SystemExit(
                    "ERROR: `vgamepad` is not installed.\n"
                    "Install ViGEmBus driver on Windows, then run:\n"
                    "  pip install -r requirements.txt\n"
                    "Or test packet reception without ViGEmBus using:\n"
                    "  python gamepad_server.py --dry-run"
                ) from exc

            self._vg = vg
            self._gamepad = vg.VX360Gamepad()
            self._btn_map = {
                BIT_A: vg.XUSB_BUTTON.XUSB_GAMEPAD_A,
                BIT_B: vg.XUSB_BUTTON.XUSB_GAMEPAD_B,
                BIT_X: vg.XUSB_BUTTON.XUSB_GAMEPAD_X,
                BIT_Y: vg.XUSB_BUTTON.XUSB_GAMEPAD_Y,
                BIT_LB: vg.XUSB_BUTTON.XUSB_GAMEPAD_LEFT_SHOULDER,
                BIT_RB: vg.XUSB_BUTTON.XUSB_GAMEPAD_RIGHT_SHOULDER,
                BIT_BACK: vg.XUSB_BUTTON.XUSB_GAMEPAD_BACK,
                BIT_START: vg.XUSB_BUTTON.XUSB_GAMEPAD_START,
                BIT_HOME: vg.XUSB_BUTTON.XUSB_GAMEPAD_GUIDE,
                BIT_L3: vg.XUSB_BUTTON.XUSB_GAMEPAD_LEFT_THUMB,
                BIT_R3: vg.XUSB_BUTTON.XUSB_GAMEPAD_RIGHT_THUMB,
            }
            self._dpad_buttons = (
                vg.XUSB_BUTTON.XUSB_GAMEPAD_DPAD_UP,
                vg.XUSB_BUTTON.XUSB_GAMEPAD_DPAD_DOWN,
                vg.XUSB_BUTTON.XUSB_GAMEPAD_DPAD_LEFT,
                vg.XUSB_BUTTON.XUSB_GAMEPAD_DPAD_RIGHT,
            )

    def apply(self, frame: GamepadFrame) -> None:
        if self.dry_run:
            print(f"[DRY-RUN] {frame.format_summary()}", flush=True)
            return

        gp = self._gamepad
        assert gp is not None

        for bit, xusb_btn in self._btn_map.items():
            if frame.buttons & (1 << bit):
                gp.press_button(button=xusb_btn)
            else:
                gp.release_button(button=xusb_btn)

        dpad_state = HAT_TO_DPAD.get(frame.hat, (False, False, False, False))
        for pressed, xusb_dpad in zip(dpad_state, self._dpad_buttons):
            if pressed:
                gp.press_button(button=xusb_dpad)
            else:
                gp.release_button(button=xusb_dpad)

        # HID Y polarity is inverted relative to XInput (+32767 = up, -32768 = down).
        gp.left_joystick(
            x_value=scale_axis_to_xinput(frame.lx, invert=False),
            y_value=scale_axis_to_xinput(frame.ly, invert=True),
        )
        gp.right_joystick(
            x_value=scale_axis_to_xinput(frame.rx, invert=False),
            y_value=scale_axis_to_xinput(frame.ry, invert=True),
        )

        # Combine digital LT/RT bits with analog trigger bytes for full compatibility.
        lt = 255 if (frame.buttons & (1 << BIT_LT)) else max(0, min(255, frame.lt))
        rt = 255 if (frame.buttons & (1 << BIT_RT)) else max(0, min(255, frame.rt))
        gp.left_trigger(value=lt)
        gp.right_trigger(value=rt)
        gp.update()

    def reset(self) -> None:
        if self.dry_run:
            print("[DRY-RUN] RESET -> neutral", flush=True)
            return
        if self._gamepad is not None:
            self._gamepad.reset()
            self._gamepad.update()


def detect_lan_ip() -> str:
    try:
        with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as s:
            s.connect(("8.8.8.8", 80))
            return s.getsockname()[0]
    except OSError:
        return "127.0.0.1"


def main() -> int:
    parser = argparse.ArgumentParser(
        description="Wi-Fi UDP to Xbox 360 (XInput) virtual controller bridge."
    )
    parser.add_argument("--host", default="0.0.0.0", help="Bind address (default: 0.0.0.0)")
    parser.add_argument("--port", type=int, default=5050, help="UDP listen port (default: 5050)")
    parser.add_argument(
        "--timeout",
        type=float,
        default=2.0,
        help="Seconds without packets before resetting controller to neutral (default: 2.0)",
    )
    parser.add_argument(
        "--dry-run",
        action="store_true",
        help="Log decoded packets without creating a virtual Xbox 360 device",
    )
    parser.add_argument(
        "--max-packets",
        type=int,
        default=0,
        help="Exit cleanly after N valid gamepad packets (0 = run forever)",
    )
    args = parser.parse_args()

    controller = VirtualXboxController(dry_run=args.dry_run)

    sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    sock.bind((args.host, args.port))
    sock.settimeout(0.5)

    running = True

    def handle_signal(_signum: int, _frame: object) -> None:
        nonlocal running
        running = False

    signal.signal(signal.SIGINT, handle_signal)
    signal.signal(signal.SIGTERM, handle_signal)

    lan_ip = detect_lan_ip()
    mode_label = "DRY-RUN" if args.dry_run else "XInput (ViGEmBus)"
    print(f"Gamepad UDP Server listening on {args.host}:{args.port} [{mode_label}]", flush=True)
    print(f"Enter this IP in the Android app drawer: {lan_ip} (port {args.port})", flush=True)

    last_seq: Optional[int] = None
    last_addr = None
    last_packet_time = 0.0
    is_active = False
    valid_count = 0

    try:
        while running:
            try:
                data, addr = sock.recvfrom(64)
            except socket.timeout:
                if is_active and (time.monotonic() - last_packet_time) >= args.timeout:
                    print(f"Client {last_addr} timed out — resetting controller.", flush=True)
                    controller.reset()
                    is_active = False
                    last_seq = None
                continue

            if data == b"PING":
                sock.sendto(b"PONG", addr)
                print(f"PING from {addr[0]}:{addr[1]} -> PONG", flush=True)
                continue

            frame = parse_packet(data)
            if frame is None:
                continue

            if addr != last_addr:
                last_addr = addr
                last_seq = None
                print(f"Client connected from {addr[0]}:{addr[1]}", flush=True)

            if not is_newer_sequence(frame.sequence, last_seq):
                # Allow restart if sender restarted its sequence near zero.
                if frame.sequence < 10 and (last_seq is None or last_seq > 100):
                    pass
                else:
                    continue

            last_seq = frame.sequence
            last_packet_time = time.monotonic()
            is_active = True
            valid_count += 1
            controller.apply(frame)

            if args.max_packets > 0 and valid_count >= args.max_packets:
                break
    finally:
        controller.reset()
        sock.close()
        print("Server stopped cleanly.", flush=True)

    return 0


if __name__ == "__main__":
    sys.exit(main())
