"""Recomputes the report's figures straight from the raw logs.

    python research/audit/recompute.py

Deliberately shares no code with `harness/analyze.py` and ignores the app's own `origin` column wherever a rule can be
evaluated from the raw event fields, so that agreement between the two means something. Writes `audit.json` next to
this file. The runs read are `data/e1` (emulators), `data/s24u-1` (Galaxy S24 Ultra), the follow-up `data/f1` and the repeat `data/r1`.
"""

import csv
import json
import os
from collections import Counter, defaultdict
from pathlib import Path

HERE = Path(__file__).resolve().parent
DATA = HERE.parent / "data"
RUNS = {"e1": ("api34", "api35", "api36", "api37"), "s24u-1": ("api36",)}
ACCESSIBILITY, TOOL = 0x800, 0x1000


def full(path):
    """A path that Windows opens even past 260 characters."""
    text = str(path)
    return "\\\\?\\" + text if os.name == "nt" and not text.startswith("\\\\?\\") else text


def read(path):
    with open(full(path), newline="", encoding="utf-8") as handle:
        return list(csv.DictReader(handle))


def logs(folder, prefix):
    for name in sorted(os.listdir(full(folder))):
        if name.startswith(prefix) and name.endswith(".csv") and not name.endswith(".overlay.csv"):
            yield name[:-4], read(folder / name)


def flag(row):
    return int(row["flags"], 16)


RULES = {
    # What the app does (core/Origin.kt), written out again from the raw fields.
    "classifier": lambda r: (bool(flag(r) & ACCESSIBILITY) and r["toolType"] == "0")
    or (not flag(r) & ACCESSIBILITY and r["deviceId"] == "-1"),
    # What the report's recommendation describes: all three markers at once.
    "all_three": lambda r: bool(flag(r) & ACCESSIBILITY) and r["toolType"] == "0" and r["deviceId"] == "-1",
    "flag_and_tool": lambda r: bool(flag(r) & ACCESSIBILITY) and r["toolType"] == "0",
    "flag_alone": lambda r: bool(flag(r) & ACCESSIBILITY),
    "device_alone": lambda r: r["deviceId"] == "-1",
}


def window_events(rows, action="DOWN"):
    return [r for r in rows if r["kind"] == "window" and (action is None or r["action"] == action)]


def origins(folder):
    """Rule hits per source, counted both by touch-down and by session."""
    out = {}
    for label, rows in logs(folder, "origin_"):
        part = label.split("_")[1]
        source = "hardware" if part == "hardware" else "rapidfire" if part.startswith("rapidfire") else part
        entry = out.setdefault(source, {"sessions": 0, "downs": 0, "per_session": [],
                                        "hits": Counter(), "sessions_all": Counter(), "sessions_none": Counter()})
        events = window_events(rows)
        entry["sessions"] += 1
        entry["downs"] += len(events)
        entry["per_session"].append(len(events))
        for name, rule in RULES.items():
            hits = sum(map(rule, events))
            entry["hits"][name] += hits
            entry["sessions_all"][name] += bool(events) and hits == len(events)
            entry["sessions_none"][name] += hits == 0
    return out


def idle(folder):
    out = {}
    for label, rows in logs(folder, "origin_hardware_idle-"):
        events = window_events(rows, None)
        out[label.split("idle-")[1]] = [sum(bool(flag(r) & ACCESSIBILITY) for r in events), len(events)]
    return out


def verification(folder):
    checked = agreed = 0
    for _, rows in logs(folder, "origin_"):
        for r in window_events(rows, None):
            if not r["verified"]:
                continue
            checked += 1
            agreed += (r["verified"] == "true" and r["verifiedDeviceId"] == r["deviceId"]
                       and (r["verifiedAccessibility"] == "true") == bool(flag(r) & ACCESSIBILITY))
    return [agreed, checked]


def timing(folder):
    out = defaultdict(Counter)
    for name in sorted(os.listdir(full(folder))):
        if name.startswith("origin_") and name.endswith(".json"):
            with open(full(folder / name), encoding="utf-8") as handle:
                summary = json.load(handle)
            part = name[:-5].split("_")[1]
            source = "hardware" if part == "hardware" else "rapidfire" if part.startswith("rapidfire") else part
            taps = len(window_events(read(folder / (name[:-5] + ".csv"))))
            out[source][f"{summary['timingVerdict']}{'' if taps >= 20 else ' (<20 taps)'}"] += 1
    return out


def blocking(folder):
    out = {}
    for label, rows in logs(folder, "block_"):
        _, source, guard, _ = label.split("_")
        entry = out.setdefault(f"{source}/{guard}", Counter())
        entry["sessions"] += 1
        entry["window"] += len(window_events(rows))
        entry["control"] += sum(1 for r in rows if r["kind"] == "control" and r["action"] == "ACTION_DOWN")
        entry["clicks"] += sum(1 for r in rows if r["kind"] == "click")
    for label, rows in logs(folder, "mixed_"):
        out[f"mixed-{label.split('_')[1]}/filter"] = Counter(
            sessions=1, window=len(window_events(rows)),
            control=sum(1 for r in rows if r["kind"] == "control" and r["action"] == "ACTION_DOWN"),
            clicks=sum(1 for r in rows if r["kind"] == "click"))
    return out


def actions(folder):
    return {label[7:]: sum(1 for r in rows if r["kind"] == "click") for label, rows in logs(folder, "action_")}


def coverage(folder):
    """Downs per consumer per session. Injected sources count only rows with tool type unknown."""
    out = defaultdict(list)
    for label, rows in logs(folder, "cov_"):
        _, receiver, source, _ = label.split("_")
        injected = not source.startswith("hardware")
        downs = Counter(r["consumer"] for r in rows
                        if r["action"] in ("DOWN", "ACTION_DOWN") and (r["toolType"] == "0") == injected)
        out[f"{receiver}/{source}"].append(dict(downs))
    return out


def gestures(rows, consumer):
    """The finger's gestures at one consumer, as (down time, end time, how it ended)."""
    found, start = [], None
    for r in rows:
        if r["consumer"] != consumer or r["toolType"] == "0":
            continue
        if r["action"] == "DOWN":
            start = int(r["eventNs"])
        elif r["action"] in ("UP", "CANCEL") and start is not None:
            found.append((start, int(r["eventNs"]), r["action"]))
            start = None
    return found


def residual(folder):
    """Finger outcomes, and how close each cancellation was to an injected touch-down.

    A gesture is `during` the injection if some injected event lies within it, 100 ms allowed. The first analysis
    compared against the session's whole injection span instead, which also counted late gestures no tap ever met."""
    out = {}
    for label, rows in logs(folder, "residual_"):
        injected = sorted(int(r["eventNs"]) for r in rows
                          if r["consumer"] == "window" and r["toolType"] == "0" and r["action"] == "DOWN")
        fingers = gestures(rows, "control")
        events = [int(r["eventNs"]) for r in rows if r["toolType"] == "0"]
        during = [g for g in fingers if any(g[0] - 100_000_000 <= at <= g[1] + 100_000_000 for at in events)]
        gaps = [min(abs(end - at) for at in injected) / 1e6 for _, end, how in during if how == "CANCEL"]
        out[label[9:]] = {
            "during": len(during),
            "cancelled": sum(g[2] == "CANCEL" for g in during),
            "completed": sum(g[2] == "UP" for g in during),
            "outside": len(fingers) - len(during),
            "outside_cancelled": sum(g[2] == "CANCEL" for g in fingers if g not in during),
            "cancel_to_injected_down_ms": [round(min(gaps), 1), round(max(gaps), 1)] if gaps else None,
            "injected_at_control": sum(1 for r in rows if r["consumer"] == "control" and r["toolType"] == "0"
                                       and r["action"] == "DOWN"),
        }
    return out


def held_finger(folder):
    """The single-gesture interference sessions: finger gestures that overlapped injection, as [cancelled, total]."""
    out = {}
    for label, rows in logs(folder, "interference_"):
        window = [r for r in rows if r["kind"] == "window"]
        injected = sorted(int(r["eventNs"]) for r in window if r["toolType"] == "0")
        fingers = gestures([dict(r, consumer="window") for r in window], "window")
        during = [g for g in fingers if injected and g[0] <= injected[-1] + 100_000_000
                  and g[1] >= injected[0] - 100_000_000]
        out[label[13:]] = [sum(g[2] == "CANCEL" for g in during), len(during)]
    return out


def by_injected_down(folder):
    """Residual gestures split by whether an injected touch-down happened while the finger was down, each side as
    [cancelled, gestures]. A gesture that survived such a touch-down would show up in `with_down`."""
    out = {"with_down": [0, 0], "without_down": [0, 0]}
    for _, rows in logs(folder, "residual_"):
        downs = [int(r["eventNs"]) for r in rows
                 if r["consumer"] == "window" and r["toolType"] == "0" and r["action"] == "DOWN"]
        for start, end, how in gestures(rows, "control"):
            side = out["with_down" if any(start <= at <= end for at in downs) else "without_down"]
            side[0] += how == "CANCEL"
            side[1] += 1
    return out


def finger_cancels_without_injection(folder):
    """Cancelled touchscreen gestures in every session where nothing was injected: the background rate."""
    cancelled = total = 0
    for prefix in ("origin_hardware_", "block_hardware_"):
        for _, rows in logs(folder, prefix):
            total += len(window_events(rows))
            cancelled += len(window_events(rows, "CANCEL"))
    return [cancelled, total]


def drags_without_injection(folder):
    """The same, but only gestures that moved, which is what the interference experiments did with the finger."""
    moved = cancelled = 0
    for prefix in ("origin_hardware_", "block_hardware_"):
        for _, rows in logs(folder, prefix):
            moving = False
            for r in rows:
                if r["kind"] != "window":
                    continue
                if r["action"] == "DOWN":
                    moving = False
                elif r["action"] == "MOVE":
                    moving = True
                elif r["action"] in ("UP", "CANCEL") and moving:
                    moved += 1
                    cancelled += r["action"] == "CANCEL"
    return [cancelled, moved]


def cancel_flags(folder):
    """Injected CANCEL events by service and flag value."""
    out = Counter()
    for prefix in ("origin_", "block_", "mixed_", "interference_", "residual_", "win_"):
        for label, rows in logs(folder, prefix):
            for r in rows:
                if r.get("action") == "CANCEL" and r["toolType"] == "0" and r.get("kind", r.get("consumer")) == "window":
                    service = ("tool" if "_tool" in label else "rapidfire" if "rapidfire" in label else "plain")
                    out[f"{prefix[:-1]}/{service}/{r['flags']}"] += 1
    return out


def performance(folder):
    """Classification time on the receiving thread, in microseconds, without each session's first event."""
    later, first = [], []
    for _, rows in logs(folder, "perf_burst_"):
        times = [int(r["classifyNs"]) / 1000 for r in window_events(rows, None)]
        first.append(times[0])
        later.extend(times[1:])
    if not later:
        return None
    later.sort()

    def at(fraction):
        position = (len(later) - 1) * fraction
        low = int(position)
        high = min(low + 1, len(later) - 1)
        return round(later[low] + (later[high] - later[low]) * (position - low), 1)

    return {"events": len(later) + len(first), "p50": at(0.5), "p95": at(0.95), "p99": at(0.99),
            "max": round(later[-1], 1), "first_event_median": round(sorted(first)[len(first) // 2], 1)}


def window_scope(folder):
    """The follow-up, recounted with a stricter rule than `followup.py`: an injected event must fall inside the
    gesture, with no allowance. Counts are [cancelled, gestures] by whether injection reached the finger's window."""
    out = defaultdict(lambda: [0, 0])
    for name in sorted(os.listdir(full(folder))):
        if not (name.startswith("x_") and name.endswith(".overlay.csv")):
            continue
        _, finger, target, _ = name[: -len(".overlay.csv")].split("_")
        activity = [r for r in read(folder / (name[: -len(".overlay.csv")] + ".csv")) if r["consumer"] == "window"]
        overlay = read(folder / name)
        injected = [int(r["eventNs"]) for r in activity + overlay if r["toolType"] == "0"]
        rows = activity if finger == "activity" else overlay
        mine = gestures([dict(r, consumer="w", action=r["action"].replace("ACTION_", "")) for r in rows], "w")
        if target != "none":
            mine = [g for g in mine if any(g[0] <= at <= g[1] for at in injected)]
        case = "no injection" if target == "none" else "same window" if target == finger else "other window"
        out[case][0] += sum(g[2] == "CANCEL" for g in mine)
        out[case][1] += len(mine)
    return out


def main():
    result = {}
    for run, apis in RUNS.items():
        for api in apis:
            folder = DATA / run / api
            result[f"{run}/{api}"] = {
                "origins": origins(folder),
                "idle_marking": idle(folder),
                "verification": verification(folder),
                "timing": timing(folder),
                "blocking": blocking(folder),
                "actions": actions(folder),
                "coverage": coverage(folder),
                "residual": residual(folder),
                "by_injected_down": by_injected_down(folder),
                "held_finger": held_finger(folder),
                "finger_cancels_without_injection": finger_cancels_without_injection(folder),
                "drags_without_injection": drags_without_injection(folder),
                "cancel_flags": cancel_flags(folder),
                "performance": performance(folder),
            }
    for folder in sorted((DATA / "f1").glob("api*")):
        result[f"f1/{folder.name}"] = {"window_scope": window_scope(folder)}
    # The repeat of coverage and residual on fresh boots, set against the same cells of the first run.
    for api in ("api36", "api37"):
        if (DATA / "r1" / api).exists():
            again = {"coverage": coverage(DATA / "r1" / api), "residual": residual(DATA / "r1" / api),
                     "by_injected_down": by_injected_down(DATA / "r1" / api)}
            first = result[f"e1/{api}"]
            cells = sorted(first["coverage"])
            # A cell agrees when every consumer's count matches session by session, ignoring session order.
            same = [cell for cell in cells if sorted(map(sorted, (d.items() for d in first["coverage"][cell])))
                    == sorted(map(sorted, (d.items() for d in again["coverage"].get(cell, []))))]
            verdicts = [cell for cell in cells
                        if {k for d in first["coverage"][cell] for k, v in d.items() if v}
                        == {k for d in again["coverage"].get(cell, []) for k, v in d.items() if v}]
            again["compared_with_e1"] = {"cells": len(cells), "same_consumers_reached": len(verdicts),
                                         "identical_counts": len(same),
                                         "differing": {cell: [first["coverage"][cell], again["coverage"].get(cell)]
                                                       for cell in cells if cell not in same}}
            result[f"r1/{api}"] = again
    (HERE / "audit.json").write_text(json.dumps(result, indent=1, sort_keys=True) + "\n", encoding="utf-8",
                                     newline="\n")
    return result


if __name__ == "__main__":
    main()
