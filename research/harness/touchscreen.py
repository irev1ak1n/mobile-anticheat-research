"""Scripted contacts on an emulator's kernel touchscreen device.

Events written here enter Android through the same driver interface as a real panel, so they carry a
physical device ID and the finger tool type. They are scripted: they say nothing about how people
time or place their touches.
"""

import random
import re
import struct
import tempfile
from pathlib import Path

SYN, KEY, ABS = 0, 1, 3
BTN_TOUCH = 330
SLOT, TRACKING_ID, POSITION_X, POSITION_Y, PRESSURE, TOUCH_MAJOR = 47, 57, 53, 54, 58, 48
# struct input_event on a 64-bit kernel: time (ignored when writing), type, code, value.
EVENT = struct.Struct("<qqHHi")
SCRIPT = "/data/local/tmp/touchorigin_touch.sh"
FRAMES = "/data/local/tmp/touchorigin_touch.bin"


class Touchscreen:
    def __init__(self, device):
        self.device = device
        self.width, self.height = device.screen_size()
        self.path, self.max_x, self.max_y = self._find()

    def _find(self):
        blocks = re.split(r"add device \d+: ", self.device.shell("getevent -lp"))
        candidates = []
        for block in blocks:
            x = re.search(r"ABS_MT_POSITION_X\s*:.*?max (\d+)", block)
            y = re.search(r"ABS_MT_POSITION_Y\s*:.*?max (\d+)", block)
            if x and y:
                path = block.split()[0]
                name = re.search(r'name:\s*"(.*?)"', block)
                candidates.append((name.group(1) if name else "", path, int(x.group(1)), int(y.group(1))))
        if not candidates:
            raise RuntimeError("no multi-touch device found")
        primary = [c for c in candidates if c[0].endswith("_1")] or candidates
        return primary[0][1:]

    def _raw(self, x, y):
        return int(x * (self.max_x + 1) / self.width), int(y * (self.max_y + 1) / self.height)

    def _down(self, slot, x, y):
        rx, ry = self._raw(x, y)
        return [(ABS, SLOT, slot), (ABS, TRACKING_ID, 100 + slot), (ABS, POSITION_X, rx), (ABS, POSITION_Y, ry),
                (ABS, PRESSURE, 400), (ABS, TOUCH_MAJOR, 6), (KEY, BTN_TOUCH, 1), (SYN, 0, 0)]

    def _move(self, slot, x, y):
        rx, ry = self._raw(x, y)
        return [(ABS, SLOT, slot), (ABS, POSITION_X, rx), (ABS, POSITION_Y, ry), (SYN, 0, 0)]

    def _up(self, slot, last):
        events = [(ABS, SLOT, slot), (ABS, TRACKING_ID, -1)]
        if last:
            events.append((KEY, BTN_TOUCH, 0))
        return events + [(SYN, 0, 0)]

    def _run(self, steps, timeout=600):
        """Plays frames (lists of events) and pauses (seconds) as one script on the device.

        Each frame is written by a single process, so press durations stay close to the pauses asked for.
        """
        blob = bytearray()
        # Without `set -e` a refused write would be hidden by the exit status of the next sleep.
        lines = ["set -e"]
        for step in steps:
            if isinstance(step, list):
                lines.append(f"dd if={FRAMES} of={self.path} bs={EVENT.size} skip={len(blob) // EVENT.size} "
                             f"count={len(step)} 2>/dev/null")
                for kind, code, value in step:
                    blob += EVENT.pack(0, 0, kind, code, value)
            else:
                lines.append(f"sleep {step:.3f}")
        with tempfile.TemporaryDirectory() as folder:
            script, frames = Path(folder) / "touch.sh", Path(folder) / "touch.bin"
            script.write_text("\n".join(lines) + "\n", encoding="ascii", newline="\n")
            frames.write_bytes(blob)
            self.device.call("push", str(frames), FRAMES)
            self.device.call("push", str(script), SCRIPT)
        # Writing to /dev/input needs root, which emulator images offer and phones do not.
        self.device.shell(f"su 0 sh {SCRIPT}", timeout=timeout)

    def down(self, x, y, slot=0):
        self._run([self._down(slot, x, y)])

    def move(self, x, y, slot=0):
        self._run([self._move(slot, x, y)])

    def up(self, slot=0, last=True):
        self._run([self._up(slot, last)])

    def hold(self, x, y, seconds):
        self._run([self._down(0, x, y), seconds, self._up(0, True)])

    def taps(self, count, bounds, seed, drag_every=10):
        """`count` contacts at seeded pseudo-random places and durations inside `bounds`."""
        chooser = random.Random(seed)
        left, top, right, bottom = bounds
        steps = []
        for index in range(count):
            x = chooser.randint(left, right)
            y = chooser.randint(top, bottom)
            steps += [self._down(0, x, y), chooser.uniform(0.01, 0.09)]
            if drag_every and index % drag_every == drag_every - 1:
                steps.append(self._move(0, min(right, x + 12), min(bottom, y + 12)))
            steps += [self._up(0, True), chooser.uniform(0.02, 0.12)]
        self._run(steps)
