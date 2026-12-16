"""Draws the paper's figures as SVG from the audit output and the follow-up results.

    python research/audit/recompute.py
    python research/harness/followup.py --run f1 --analyze
    python research/paper/figures.py

Standard library only. Every count drawn comes from `audit/audit.json` or `results/f1/summary.json`.
"""

import json
import math
from pathlib import Path
from xml.sax.saxutils import escape

HERE = Path(__file__).resolve().parent
RESEARCH = HERE.parent
OUT = HERE / "figures"

INK, MUTED, GRID, AXIS = "#191919", "#666666", "#e7e7e7", "#c2c2c2"
BLUE, ORANGE = "#257de0", "#f47230"
RAMP = ("#84b9f3", "#257de0", "#0f4a96")
BLOCKED_FILL, BLOCKED_EDGE = "#e3f4e6", "#0aac23"
REACHED_FILL, REACHED_EDGE = "#fbe4e4", "#dc3c3d"

PLATFORMS = (("e1/api34", "Android 14", "emulator"), ("e1/api35", "Android 15", "emulator"),
             ("e1/api36", "Android 16", "emulator"), ("e1/api37", "Android 17", "emulator"),
             ("s24u-1/api36", "Android 16", "S24 Ultra"))


def text(x, y, content, size=12, colour=INK, anchor="start", weight=400):
    return (f'<text x="{x:.1f}" y="{y:.1f}" font-size="{size}" fill="{colour}" text-anchor="{anchor}" '
            f'font-weight="{weight}">{escape(str(content))}</text>')


def rect(x, y, w, h, fill, stroke="none", radius=0):
    return (f'<rect x="{x:.1f}" y="{y:.1f}" width="{w:.1f}" height="{h:.1f}" rx="{radius}" fill="{fill}" '
            f'stroke="{stroke}"/>')


def line(x1, y1, x2, y2, colour=GRID, width=1, extra=""):
    return f'<line x1="{x1:.1f}" y1="{y1:.1f}" x2="{x2:.1f}" y2="{y2:.1f}" stroke="{colour}" stroke-width="{width}" {extra}/>'


def column(x, top, base, width, fill):
    """A bar with a rounded data end and a square foot."""
    if base - top < 0.5:
        return ""
    r = min(4, (base - top) / 2, width / 2)
    return (f'<path d="M{x:.1f},{base:.1f} V{top + r:.1f} Q{x:.1f},{top:.1f} {x + r:.1f},{top:.1f} '
            f'H{x + width - r:.1f} Q{x + width:.1f},{top:.1f} {x + width:.1f},{top + r:.1f} V{base:.1f} Z" '
            f'fill="{fill}"/>')


def save(name, width, height, parts):
    OUT.mkdir(exist_ok=True)
    body = "\n".join(part for part in parts if part)
    (OUT / f"{name}.svg").write_text(
        f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {width} {height}" width="{width}" height="{height}" '
        f'font-family="Segoe UI, system-ui, sans-serif">\n<rect width="{width}" height="{height}" fill="#ffffff"/>\n'
        f'{body}\n</svg>\n', encoding="utf-8", newline="\n")


def box(x, y, w, h, title, detail="", fill="#ffffff", stroke=AXIS):
    parts = [rect(x, y, w, h, fill, stroke, 6),
             text(x + w / 2, y + (h / 2 + 4 if not detail else 18), title, 12, INK, "middle", 600)]
    if detail:
        parts.append(text(x + w / 2, y + 33, detail, 10.5, MUTED, "middle"))
    return "".join(parts)


def arrow(x1, y1, x2, y2):
    return line(x1, y1, x2, y2, MUTED, 1.3, 'marker-end="url(#head)"')


def pipeline():
    parts = ['<defs><marker id="head" markerWidth="8" markerHeight="8" refX="6" refY="3" orient="auto">'
             f'<path d="M0,0 L6,3 L0,6 Z" fill="{MUTED}"/></marker></defs>',
             box(20, 14, 190, 44, "Finger", "touch panel"),
             box(250, 14, 230, 44, "Accessibility service", "dispatchGesture()"),
             box(250, 82, 230, 44, "MotionEventInjector", "unknown tool type, device -1"),
             box(20, 150, 460, 44, "InputDispatcher", "adds flag 0x800; one device's gesture can cancel another's in a window"),
             arrow(115, 58, 115, 148), arrow(365, 58, 365, 80), arrow(365, 126, 365, 148),
             box(20, 222, 460, 36, "The window's app process"),
             arrow(250, 194, 250, 220)]
    stops = [(20, "Native input queue", "NativeActivity", True), (180, "dispatchTouchEvent", "Activity override", True),
             (340, "View hierarchy", "security filter here", False)]
    for x, title, detail, exposed in stops:
        parts.append(box(x, 292, 140, 46, title, detail, REACHED_FILL if exposed else BLOCKED_FILL,
                         REACHED_EDGE if exposed else BLOCKED_EDGE))
        parts.append(arrow(x + 70, 258, x + 70, 290))
    parts += [text(160, 358, "Read before the filter: injected taps arrive", 11, MUTED, "middle"),
              text(410, 358, "Sensitive view drops them (16+)", 11, MUTED, "middle")]
    save("fig1_pipeline", 500, 372, parts)


RECEIVERS = (("P1", "view", "Ordinary view"), ("P2", "listener", "SurfaceView touch listener"),
             ("P3", "listener", "Same, parent marked sensitive"), ("P9", "view", "filterTouchesWhenObscured"),
             ("P5", "child", "Sensitive child view"), ("P5", "parent", "… its parent's fallback handler"),
             ("P5", "activity", "… Activity.onTouchEvent fallback"),
             ("P6", "window", "Activity.dispatchTouchEvent"), ("P8", "native", "NativeActivity input queue"),
             ("P4", "listener", "Unprotected control"))


def coverage(audit):
    left, top, cell, row = 230, 52, 90, 26
    parts = [text(8, 16, "Injected taps from a non-tool service, with Android's protection set", 13, INK, weight=600)]
    for i, (_, android, device) in enumerate(PLATFORMS):
        parts.append(text(left + i * cell + cell / 2, top - 14, android, 11, INK, "middle", 600))
        parts.append(text(left + i * cell + cell / 2, top - 2, device, 10, MUTED, "middle"))
    for j, (receiver, consumer, label) in enumerate(RECEIVERS):
        y = top + 6 + j * row
        parts.append(text(8, y + 16, receiver, 11, MUTED))
        parts.append(text(34, y + 16, label, 11.5))
        for i, (key, _, _) in enumerate(PLATFORMS):
            sessions = audit[key]["coverage"][f"{receiver}/plain"]
            counts = [session.get(consumer, 0) for session in sessions]
            x = left + i * cell
            # A fallback handler only runs when the view above it refused the event, so none means "not offered".
            if consumer in ("parent", "activity") and sum(counts) == 0:
                parts += [rect(x + 2, y + 2, cell - 4, row - 4, "#f4f4f4", "none", 4),
                          text(x + cell / 2, y + 17, "not offered", 10, MUTED, "middle")]
                continue
            blocked = sum(counts) == 0
            parts += [rect(x + 2, y + 2, cell - 4, row - 4, BLOCKED_FILL if blocked else REACHED_FILL,
                           BLOCKED_EDGE if blocked else REACHED_EDGE, 4),
                      text(x + cell / 2, y + 17, f"{'✓ blocked' if blocked else '✕ reached'}", 10.5, INK, "middle")]
    foot = top + 6 + len(RECEIVERS) * row + 18
    parts.append(text(8, foot, "Emulators: 3 sessions of 30 taps per cell. Phone: 1 session of 30. Every cell was "
                      "all-or-nothing.", 10.5, MUTED))
    parts.append(text(8, foot + 15, "A fallback handler runs only when the child refuses a touch; on 14 and 15 the "
                      "child took every one (“not offered”).", 10.5, MUTED))
    save("fig2_coverage", left + cell * len(PLATFORMS) + 8, foot + 25, parts)


def cancellation(audit):
    width, height, left, base, plot = 680, 329, 48, 238, 170
    parts = [text(8, 16, "Share of finger gestures cancelled while a non-tool service injected into the same window", 13,
                  INK, weight=600),
             rect(8, 30, 11, 11, BLUE, "none", 2), text(24, 40, "finger already down when injection began", 11, MUTED),
             rect(270, 30, 11, 11, ORANGE, "none", 2), text(286, 40, "finger put down while injection was running", 11, MUTED)]
    for share in (0, 0.25, 0.5, 0.75, 1):
        y = base - share * plot
        parts += [line(left, y, width - 8, y, AXIS if share == 0 else GRID),
                  text(left - 6, y + 4, f"{share:.0%}", 10.5, MUTED, "end")]
    group = (width - left - 8) / len(PLATFORMS)
    for i, (key, android, device) in enumerate(PLATFORMS):
        residual = audit[key]["residual"]
        centre = left + group * i + group / 2
        if key.startswith("s24u"):
            # The phone's held-finger case is a single trial from the interference session, not this experiment.
            first = tuple(audit[key]["held_finger"]["finger-first"])
            second = (sum(v["cancelled"] for v in residual.values()), sum(v["during"] for v in residual.values()))
        else:
            first, second = (tuple(sum(v[field] for k, v in residual.items() if k.startswith(order))
                                   for field in ("cancelled", "during"))
                             for order in ("finger-first", "injection-first"))
        for offset, colour, (cancelled, total) in ((-29, BLUE, first), (5, ORANGE, second)):
            share = cancelled / total
            parts.append(column(centre + offset, base - share * plot, base, 24, colour))
            parts.append(text(centre + offset + 12, base - share * plot - 5, f"{cancelled}/{total}", 10, INK, "middle"))
        parts += [text(centre, base + 18, android, 11.5, INK, "middle", 600),
                  text(centre, base + 32, device, 10.5, MUTED, "middle")]
    notes = ("Counts are gestures, not independent samples. Emulators pool two aiming points; the phone's blue bar is "
             "a single gesture.", "On Android 14 and 15 a new finger touch ended the injected gesture chain instead.",
             "On Android 17, the gestures not cancelled had no new injected touch-down while the finger was down.")
    parts += [text(8, height - 37 + 15 * i, note, 10.5, MUTED) for i, note in enumerate(notes)]
    save("fig3_cancellation", width, height, parts)


def window_scope(followup):
    apis = [api for api in ("34", "35", "36", "37") if api in followup]
    cases = (("Taps into the finger's window", lambda f, t: f == t),
             ("Taps into the other window", lambda f, t: t != "none" and f != t), ("No injection", lambda f, t: t == "none"))
    colours = (RAMP[2], RAMP[1], RAMP[0])
    width, height, left, base, plot = 680, 300, 48, 238, 170
    parts = [text(8, 16, "Finger already down: gestures cancelled, by where the injected taps then went", 13, INK, weight=600)]
    for i, ((name, _), colour) in enumerate(zip(cases, colours)):
        parts += [rect(8 + i * 200, 30, 11, 11, colour, "none", 2), text(24 + i * 200, 40, name, 11, MUTED)]
    for share in (0, 0.25, 0.5, 0.75, 1):
        y = base - share * plot
        parts += [line(left, y, width - 8, y, AXIS if share == 0 else GRID),
                  text(left - 6, y + 4, f"{share:.0%}", 10.5, MUTED, "end")]
    group = (width - left - 8) / len(apis)
    release = {"34": "Android 14", "35": "Android 15", "36": "Android 16", "37": "Android 17"}
    for i, api in enumerate(apis):
        centre = left + group * i + group / 2
        for j, ((_, match), colour) in enumerate(zip(cases, colours)):
            # Finger-first only: on 14 and 15 a finger put down during injection ends the injection instead.
            cells = [v for key, v in followup[api].items()
                     if key.endswith("/finger-first") and match(*key.split("/")[:2])]
            cancelled, total = sum(v["cancelled"] for v in cells), sum(v["gestures"] for v in cells)
            if not total:
                continue
            x = centre - 48 + j * 36
            share = cancelled / total
            parts.append(column(x, base - share * plot, base, 24, colour))
            parts.append(text(x + 12, base - share * plot - 5, f"{cancelled}/{total}", 9.5, INK, "middle"))
        parts.append(text(centre, base + 18, release[api], 11.5, INK, "middle", 600))
        parts.append(text(centre, base + 32, "emulator", 10.5, MUTED, "middle"))
    parts.append(text(8, height - 8, "Two windows: a test activity and another app's overlay strip. Both finger positions "
                      "pooled. “No injection” is the matched control.", 10.5, MUTED))
    save("fig4_window_scope", width, height, parts)


def latency(audit):
    width, left, right, top, row = 680, 110, 660, 62, 34
    low, high = math.log10(1), math.log10(1000)

    def at(value):
        return left + (math.log10(value) - low) / (high - low) * (right - left)

    rows = PLATFORMS[:4]
    height = top + row * len(rows) + 52
    parts = [text(8, 16, "Time to classify one touch event in the detector (log scale)", 13, INK, weight=600)]
    for i, name in enumerate(("median", "95th percentile", "99th percentile")):
        parts += [f'<circle cx="{14 + i * 140}" cy="36" r="5" fill="{RAMP[i]}"/>', text(24 + i * 140, 40, name, 11, MUTED)]
    for tick in (1, 3, 10, 30, 100, 300, 1000):
        parts += [line(at(tick), top - 8, at(tick), top + row * len(rows), GRID),
                  text(at(tick), top + row * len(rows) + 16, f"{tick:,} µs", 10.5, MUTED, "middle")]
    for j, (key, android, device) in enumerate(rows):
        stats = audit[key]["performance"]
        y = top + row * j + row / 2
        parts += [text(8, y + 4, f"{android}", 11.5, INK), line(at(stats["p50"]), y, at(stats["p99"]), y, AXIS, 2)]
        for i, field in enumerate(("p50", "p95", "p99")):
            parts.append(f'<circle cx="{at(stats[field]):.1f}" cy="{y:.1f}" r="5" fill="{RAMP[i]}" stroke="#ffffff" '
                         'stroke-width="2"/>')
        parts.append(text(at(stats["p50"]) - 10, y + 4, f"{stats['p50']}", 10.5, INK, "end"))
        parts.append(text(at(stats["p99"]) + 10, y + 4, f"{stats['p99']:.0f}", 10.5, INK))
    parts.append(text(8, height - 8, "6,000 events per version, debug build on x86_64 emulators. Not a prediction for "
                      "phones.", 10.5, MUTED))
    save("fig5_latency", width, height, parts)


def main():
    audit = json.loads((RESEARCH / "audit" / "audit.json").read_text(encoding="utf-8"))
    pipeline()
    coverage(audit)
    cancellation(audit)
    latency(audit)
    followup = RESEARCH / "results" / "f1" / "summary.json"
    if followup.exists():
        window_scope(json.loads(followup.read_text(encoding="utf-8")))
    print("figures:", ", ".join(sorted(path.name for path in OUT.glob("*.svg"))))


if __name__ == "__main__":
    main()
