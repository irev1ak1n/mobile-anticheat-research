"""Turns one run's raw logs into results.

    python research/harness/analyze.py research/data/<run> research/results/<run>

Writes summary.json (everything) and summary.md (tables). Nothing is edited by hand. The tables give
counts of events. Events from one session are not independent, so summary.md shows no confidence
intervals; summary.json keeps Wilson intervals over events, which are narrower than real uncertainty.
"""

import argparse
import csv
import json
import re
from collections import Counter
from pathlib import Path

from adb import long_path
from stats import distribution, proportion

FLAG_ACCESSIBILITY = 0x800
FLAG_TOOL = 0x1000
SYNTHETIC = {"ACCESSIBILITY_SERVICE", "ACCESSIBILITY_TOOL", "VIRTUAL_DEVICE"}
PHYSICAL = {"HARDWARE", "FLAGGED_HARDWARE"}
GUARDS = ("observe", "platform", "filter", "strict")
SOURCES = ("hardware", "rapidfire", "plain", "tool", "adb")


def read_rows(path):
    with open(path, newline="", encoding="utf-8") as handle:
        return list(csv.DictReader(handle))


def window(rows):
    return [row for row in rows if row["kind"] == "window"]


def downs(rows, kind="window"):
    names = {"DOWN"} if kind == "window" else {"ACTION_DOWN"}
    return [row for row in rows if row["kind"] == kind and row["action"] in names]


def flags(row):
    return int(row["flags"], 16)


def source_of(label):
    """The input source that a run was made with, which is the ground truth."""
    if label.startswith("origin_hardware"):
        return "hardware"
    if label.startswith("origin_rapidfire"):
        return "rapidfire"
    return label.split("_")[1]


def sessions(folder, prefix):
    for path in sorted(folder.glob(f"{prefix}*.csv")):
        yield path.stem, read_rows(path)


# --- detection ------------------------------------------------------------------------------

RULES = {
    "detector's origin classes": lambda row: row["origin"] in SYNTHETIC,
    "flag 0x800 and unknown tool type": lambda row: bool(flags(row) & FLAG_ACCESSIBILITY) and row["toolType"] == "0",
    "flag 0x800 alone": lambda row: bool(flags(row) & FLAG_ACCESSIBILITY),
    "device ID -1 alone": lambda row: row["deviceId"] == "-1",
    "tool type unknown alone": lambda row: row["toolType"] == "0",
}


def detection(folder):
    """Each rule's hits on synthetic touches and false alarms on scripted touchscreen touches."""
    synthetic, physical, by_source = [], [], {}
    counted = Counter()
    for label, rows in sessions(folder, "origin_"):
        events = downs(rows)
        source = source_of(label)
        entry = by_source.setdefault(source, {"sessions": 0, "downs": 0, "origins": Counter()})
        entry["sessions"] += 1
        entry["downs"] += len(events)
        entry["origins"].update(row["origin"] for row in events)
        (physical if source == "hardware" else synthetic).extend(events)
        counted["physical_sessions" if source == "hardware" else "synthetic_sessions"] += 1
    rules = {}
    for name, rule in RULES.items():
        rules[name] = {
            "detected_synthetic": proportion(sum(map(rule, synthetic)), len(synthetic)),
            "false_alarms_on_touchscreen": proportion(sum(map(rule, physical)), len(physical)),
        }
    return {"rules": rules, "by_source": by_source, **counted}


def idle_marking(folder):
    """Whether scripted touchscreen touches carry the accessibility flag while a service is idle."""
    result = {}
    for label, rows in sessions(folder, "origin_hardware_idle-"):
        events = window(rows)
        marked = sum(1 for row in events if flags(row) & FLAG_ACCESSIBILITY)
        result[label.split("idle-")[1]] = proportion(marked, len(events))
    return result


def properties(folder):
    """Which values each source's events actually had."""
    seen = {}
    for label, rows in sessions(folder, "origin_"):
        entry = seen.setdefault(source_of(label), {
            "events": 0, "toolType": Counter(), "deviceId": Counter(), "pressure": Counter(),
            "size": Counter(), "downUpFlags": Counter(), "cancelFlags": Counter(), "wholeMillisecond": 0,
        })
        for row in window(rows):
            entry["events"] += 1
            entry["toolType"][row["toolType"]] += 1
            entry["deviceId"][row["deviceId"]] += 1
            entry["pressure"][row["pressure"]] += 1
            entry["size"][row["size"]] += 1
            entry["wholeMillisecond"] += int(row["eventNs"]) % 1_000_000 == 0
            if row["action"] in ("DOWN", "UP"):
                entry["downUpFlags"][row["flags"]] += 1
            elif row["action"] == "CANCEL":
                entry["cancelFlags"][row["flags"]] += 1
    for entry in seen.values():
        for name in ("pressure", "size"):
            if len(entry[name]) > 5:
                entry[name] = {"distinct": len(entry[name])}
    return seen


def verification(folder):
    """How InputManager.verifyInputEvent answered, and whether it agreed with the event."""
    checked = verified = flag_agrees = device_agrees = 0
    times = []
    for _, rows in sessions(folder, "origin_"):
        for row in window(rows):
            if not row["verified"]:
                continue
            checked += 1
            times.append(int(row["verifyNs"]))
            if row["verified"] != "true":
                continue
            verified += 1
            flag_agrees += (row["verifiedAccessibility"] == "true") == bool(flags(row) & FLAG_ACCESSIBILITY)
            device_agrees += row["verifiedDeviceId"] == row["deviceId"]
    return {
        "verified": proportion(verified, checked),
        "flag_agrees": proportion(flag_agrees, verified),
        "device_agrees": proportion(device_agrees, verified),
        "microseconds": distribution([value / 1000 for value in times]),
    }


# --- prevention -----------------------------------------------------------------------------


def prevention(folder):
    """Touch downs that reached the window and the protected control, and resulting activations."""
    matrix = {}
    for source in SOURCES:
        for guard in GUARDS:
            totals = Counter()
            for _, rows in sessions(folder, f"block_{source}_{guard}_"):
                totals["sessions"] += 1
                totals["window_downs"] += len(downs(rows))
                totals["control_downs"] += len(downs(rows, "control"))
                totals["activations"] += sum(1 for row in rows if row["kind"] == "click")
            if totals["sessions"]:
                matrix[f"{source}/{guard}"] = dict(totals)
    for label, rows in sessions(folder, "mixed_"):
        matrix[f"{label.split('_')[1]} with both services/filter"] = {
            "sessions": 1, "window_downs": len(downs(rows)), "control_downs": len(downs(rows, "control")),
            "activations": sum(1 for row in rows if row["kind"] == "click"),
        }
    return matrix


# On Android 14 and 15 the touch that cuts an injection off arrives a few tens of milliseconds after its last event.
SLACK_NS = 100_000_000


def injection_span(rows):
    """When the injector's events began and ended in one session, or None if it sent nothing."""
    times = [int(row["eventNs"]) for row in rows if row.get("toolType") == "0" and row.get("eventNs")]
    return (min(times), max(times)) if times else None


def injected_presses(events):
    """(down time, up time) of each injected press, from (time, action) pairs; a lone event counts as an instant."""
    presses, start = [], None
    for at, action in sorted(set(events)):
        action = action.replace("ACTION_", "")
        if action == "DOWN":
            start = at
        elif action in ("UP", "CANCEL"):
            presses.append((at if start is None else start, at))
            start = None
    if start is not None:
        presses.append((start, start))
    return presses


def untouched(rows):
    """Activations that no finger release on the control explains.

    The app's own `touchBacked` column is wrong when the next touch overtakes the posted click, so this pairs
    each click with an unused UP that reached the control in the second before it.
    """
    releases, count = [], 0
    for row in rows:
        if row["kind"] == "control" and row["action"] == "ACTION_UP":
            releases.append(int(row["deliveredNs"] or 0))
        elif row["kind"] == "click":
            clicked = int(row["deliveredNs"] or 0)
            releases = [at for at in releases if clicked - at <= 1_000_000_000]
            if releases:
                releases.pop(0)
            else:
                count += 1
    return count


def accessibility_actions(folder, meta):
    answers = meta.get("notes", {}).get("accessibility_actions", {})
    result = {}
    for label, rows in sessions(folder, "action_"):
        key = label[len("action_"):]
        clicks = [row for row in rows if row["kind"] == "click"]
        result[key] = {
            "answers": dict(Counter(answers.get(key, []))),
            "activations": len(clicks),
            "without_touch": untouched(rows),
            "touch_events": len(window(rows)),
        }
    return result


# --- compatibility --------------------------------------------------------------------------


def overlay_marking(folder):
    result = {}
    for path in sorted(folder.glob("overlay_*.csv")):
        rows = read_rows(path)
        result[path.stem.split("_")[1]] = {
            "events": len(rows),
            "marked": proportion(sum(1 for row in rows if flags(row) & FLAG_ACCESSIBILITY), len(rows)),
            "toolType": dict(Counter(row["toolType"] for row in rows)),
            "deviceId": dict(Counter(row["deviceId"] for row in rows)),
        }
    return result


def interference(folder):
    """What happened to the finger's stream and to the injected one when both were active."""
    result = {}
    for label, rows in sessions(folder, "interference_"):
        streams = {"finger": Counter(), "injected": Counter()}
        events = window(rows)
        injected = [int(row["eventNs"]) for row in events if row["toolType"] == "0"]
        gesture = []
        for row in events:
            if row["toolType"] == "0":
                streams["injected"][row["action"]] += 1
                continue
            gesture.append(row)
            if row["action"] in ("UP", "CANCEL"):
                # A finger that had lifted before the injector began was practice, not part of the experiment.
                if not injected or int(row["eventNs"]) >= min(injected) - SLACK_NS:
                    streams["finger"].update(event["action"] for event in gesture)
                gesture = []
        streams["finger"].update(event["action"] for event in gesture)
        result[label.split("_")[1]] = streams
    return result


def timing(folder):
    """The timing verdict of every origin and prevention session that had a verdict to give."""
    result = {}
    for path in sorted(folder.glob("*.json")):
        if not re.match(r"(origin|perf)_", path.stem):
            continue
        summary = json.loads(path.read_text(encoding="utf-8"))
        source = "plain" if path.stem.startswith("perf_") else source_of(path.stem)
        entry = result.setdefault(source, Counter())
        entry[summary["timingVerdict"]] += 1
    return result


# --- performance ----------------------------------------------------------------------------


def performance(folder):
    first, later, lag = [], [], []
    for _, rows in sessions(folder, "perf_burst_"):
        events = window(rows)
        if not events:
            continue
        first.append(int(events[0]["classifyNs"]) / 1000)
        later.extend(int(row["classifyNs"]) / 1000 for row in events[1:])
        lag.extend((int(row["deliveredNs"]) - int(row["eventNs"])) / 1_000_000 for row in events)
    result = {
        "first_event_microseconds": distribution(first),
        "later_events_microseconds": distribution(later),
        "delivery_lag_milliseconds": distribution(lag),
    }
    meminfo = folder / "meminfo.txt"
    if meminfo.exists():
        match = re.search(r"TOTAL PSS:\s+(\d+)", meminfo.read_text(encoding="utf-8"))
        result["total_pss_kb"] = int(match.group(1)) if match else None
    return result


# --- coverage, windows, residual harm (research/EXPERIMENT_PLAN.md) -------------------------

# The consumer whose input counts for each receiver.
FINAL = {"P1": "view", "P2": "listener", "P3": "listener", "P4": "listener", "P5": "child", "P6": "window",
         "P8": "native", "P9": "view"}
INPUTS = ("hardware", "hardware-idle", "plain", "tool")


def consumer_downs(rows, consumer, injected):
    """Downs one consumer received from the injector (unknown tool type) or from the touchscreen."""
    return sum(1 for row in rows if row["consumer"] == consumer and row["action"] == "DOWN"
               and (row["toolType"] == "0") == injected)


def coverage(folder, sent=30, by_hand=False, touches=30):
    """Per receiver and input: what the window and the final consumer got, session by session.

    The window logs a touch before Android's view filter runs. A touchscreen contact that never reached
    the window therefore says nothing about the protection, so those inputs are judged against what the
    window got. Injected taps are judged against the number sent.
    """
    result = {}
    for receiver, final in FINAL.items():
        for source in INPUTS:
            injected = not source.startswith("hardware")
            cell = {"final": [], "window": [], "others": Counter(), "flags": Counter()}
            expected = []
            for label, rows in sessions(folder, f"cov_{receiver}_{source}_"):
                cell["final"].append(consumer_downs(rows, final, injected))
                seen = consumer_downs(rows, "window", injected)
                cell["window"].append(seen)
                if injected:
                    expected.append(sent)
                elif seen:
                    expected.append(seen)
                else:  # the native receiver has no window log
                    expected.append(1 if by_hand else touches)
                for consumer in sorted({row["consumer"] for row in rows} - {final}):
                    cell["others"][consumer] += consumer_downs(rows, consumer, injected)
                cell["flags"].update(f"{row['flags']}/tool {row['toolType']}/device {row['deviceId']}"
                                     for row in rows if row["consumer"] == final and row["action"] == "DOWN")
            if not cell["final"]:
                continue
            if all(count == 0 for count in cell["final"]):
                cell["verdict"] = "blocked"
            elif all(count >= wanted for count, wanted in zip(cell["final"], expected)):
                cell["verdict"] = "delivered"
            else:
                cell["verdict"] = "partial"
            result[f"{receiver}/{source}"] = cell
    return result


def marked_touches(folder, sent=30):
    """Markers on touchscreen touches by window, service and load, and what each rule would drop."""
    result = {}
    for path in sorted(folder.glob("win_*.csv")):
        if path.name.endswith(".overlay.csv"):
            continue
        label = path.stem
        _, window_type, service, load = label.split("_")
        if window_type == "activity":
            events = [row for row in read_rows(path) if row["consumer"] == "listener"]
        else:
            events = read_rows(folder / f"{label}.overlay.csv")
        names = [row["action"].replace("ACTION_", "") for row in events]
        touches = [row for row, name in zip(events, names) if name == "DOWN"]
        marked = [row for row in touches if flags(row) & FLAG_ACCESSIBILITY]
        # Overlay logs carry no times, so overlap with the injection is known only for the activity window.
        during = None
        if load == "injecting" and window_type == "activity":
            span = injection_span([row for row in read_rows(path) if row["consumer"] == "window"])
            during = sum(1 for row in touches if span and span[0] <= int(row["eventNs"]) <= span[1])
        result[label[4:]] = {
            "during_injection": during,
            "window": window_type, "service": service, "load": load, "sent": sent,
            "downs": len(touches),
            "cancels": names.count("CANCEL"),
            "marked_0x800": len(marked),
            "marked_without_tool_flag": sum(1 for row in marked if not flags(row) & FLAG_TOOL),
            "device_minus_one": sum(1 for row in touches if row["deviceId"] == "-1"),
            "tool_type_unknown": sum(1 for row in touches if row["toolType"] == "0"),
        }
    return result


def residual(folder, trials=30):
    """What happened to the finger on the protected control while a non-tool service injected."""
    result = {}
    for label, rows in sessions(folder, "residual_"):
        gestures, current = [], None
        for row in rows:
            if row["consumer"] != "control" or row["toolType"] == "0":
                continue
            if row["action"] == "DOWN":
                current = {"moved": False, "end": "none", "from": int(row["eventNs"]), "to": int(row["eventNs"])}
                gestures.append(current)
            elif current and row["action"] == "MOVE":
                current["moved"] = True
            elif current and row["action"] in ("UP", "CANCEL"):
                current["end"] = row["action"]
                current["to"] = int(row["eventNs"])
                current = None
        _, order, place = label.split("_")
        # Only a finger that was down while the injector was working says anything about the two together. Each trial
        # has its own short burst, so this is judged gesture by gesture, not against the session's whole span.
        injected = [(int(row["eventNs"]), row["action"]) for row in rows if row.get("toolType") == "0"
                    and row.get("eventNs")]
        presses = injected_presses(injected)
        overlapping = [g for g in gestures
                       if any(down <= g["to"] + SLACK_NS and up >= g["from"] - SLACK_NS for down, up in presses)]
        outside, gestures = len(gestures) - len(overlapping), overlapping
        hit = [g for g in gestures if any(action == "DOWN" and g["from"] <= at <= g["to"] for at, action in injected)]
        result[f"{order}/{place}"] = {
            "trials": trials,
            "outside_injection": outside,
            "finger_downs": len(gestures),
            "ended_up": sum(1 for g in gestures if g["end"] == "UP"),
            "ended_cancel": sum(1 for g in gestures if g["end"] == "CANCEL"),
            "with_injected_down": len(hit),
            "with_injected_down_cancelled": sum(1 for g in hit if g["end"] == "CANCEL"),
            "no_end": sum(1 for g in gestures if g["end"] == "none"),
            "move_arrived": sum(1 for g in gestures if g["moved"]),
            "injected_downs_at_window": consumer_downs(rows, "window", True),
            "injected_downs_at_control": consumer_downs(rows, "control", True),
        }
    return result


def assistive(folder):
    """What an assistive tool's activations looked like, by protection."""
    result = {}
    for label, rows in sessions(folder, "assist_"):
        _, tool, guard = label.split("_")
        summary = json.loads((folder / f"{label}.json").read_text(encoding="utf-8"))
        clicks = [row for row in rows if row["kind"] == "click"]
        result[f"{tool}/{guard}"] = {
            "gesture_services_marked_tool": [service["tool"] for service in summary["gestureServices"]],
            "window_downs": len(downs(rows)),
            "control_downs": len(downs(rows, "control")),
            "activations": len(clicks),
            "without_touch": untouched(rows),
            "markers": Counter(f"{row['flags']}/tool {row['toolType']}/device {row['deviceId']}"
                               for row in downs(rows)),
        }
    return result


def injected_cancels(folder):
    """Flags on injected ACTION_CANCEL events, which a classifier reading the tool flag would mislabel."""
    seen = Counter()
    for path in sorted(folder.glob("*.csv")):
        if path.name.startswith("overlay") or path.name.endswith(".overlay.csv"):
            continue
        for row in read_rows(path):
            raw = row.get("consumer") == "window" or row.get("kind") == "window"
            if raw and row["action"] == "CANCEL" and row["toolType"] == "0":
                owner = path.stem.split("_")
                seen[(owner[0], row["flags"], bool(flags(row) & FLAG_TOOL))] += 1
    return [{"experiment": experiment, "flags": value, "tool_flag": tool, "events": count}
            for (experiment, value, tool), count in sorted(seen.items())]


# --- report ---------------------------------------------------------------------------------


def analyze_device(folder):
    meta = json.loads((folder / "meta.json").read_text(encoding="utf-8"))
    sent = meta.get("sent", {})
    by_hand = meta.get("touch_input") == "human"
    # A folder filled in steps has logs from several commits, not only the latest one.
    commits = [invocation["source_commit"] for invocation in meta.get("invocations", [meta])
               if invocation.get("source_commit")]
    return {
        "meta": {**{key: meta.get(key) for key in
                    ("sdk", "release", "fingerprint", "source_commit", "uncommitted_changes", "started",
                     "talkback_installed", "failures", "touch_input")},
                 "source_commits": list(dict.fromkeys(commits))},
        "detection": detection(folder),
        "idle_marking": idle_marking(folder),
        "properties": properties(folder),
        "verification": verification(folder),
        "prevention": prevention(folder),
        "accessibility_actions": accessibility_actions(folder, meta),
        "overlay_marking": overlay_marking(folder),
        "interference": interference(folder),
        "timing": timing(folder),
        "performance": performance(folder),
        "coverage": coverage(folder, by_hand=by_hand, touches=sent.get("coverage", 30)),
        "marked_touches": marked_touches(folder, sent.get("windows", 30)),
        "residual": residual(folder, sent.get("residual", 30)),
        "assistive": assistive(folder),
        "injected_cancels": injected_cancels(folder),
    }


def percent(value):
    if value["total"] == 0:
        return "no data"
    return f"{value['count']}/{value['total']} ({value['share']:.1%})"


def table(header, rows):
    if not rows:
        return "No data in this run.\n"
    lines = ["| " + " | ".join(header) + " |", "|" + "---|" * len(header)]
    lines += ["| " + " | ".join(str(cell) for cell in row) + " |" for row in rows]
    return "\n".join(lines) + "\n"


def counts(counter):
    return ", ".join(f"{key} ×{value}" for key, value in sorted(counter.items())) or "–"


def number(value, digits=1):
    return "–" if value is None else f"{value:.{digits}f}"


def fraction(part, whole):
    return "–" if whole is None or part is None else f"{part}/{whole}"


def headline_rows(r):
    """One version's most important numbers, in a fixed order."""
    def share(value):
        return fraction(value["count"], value["total"]) if value and value["total"] else "–"

    rules = r["detection"]["rules"]
    rows = {
        "Synthetic downs matched by the detector's origin classes": share(
            rules["detector's origin classes"]["detected_synthetic"]),
        "Touchscreen downs matched by the detector's origin classes": share(
            rules["detector's origin classes"]["false_alarms_on_touchscreen"]),
        "Touchscreen downs wrongly flagged by flag 0x800 alone": share(
            rules["flag 0x800 alone"]["false_alarms_on_touchscreen"]),
        "Touchscreen events carrying 0x800, non-tool service idle": share(r["idle_marking"].get("plain")),
    }
    for source, name in (("plain", "Non-tool"), ("rapidfire", "RapidFire"), ("tool", "Tool")):
        cell = r["prevention"].get(f"{source}/platform", {})
        rows[f"{name} downs reaching a control with Android's protection"] = fraction(
            cell.get("control_downs"), cell.get("window_downs"))
    action = r["accessibility_actions"].get("plain_platform")
    rows["Activations without touch, non-tool, Android's protection (of 5)"] = action["activations"] if action else "–"
    finger = r["interference"].get("finger-first", {}).get("finger")
    rows["Held finger cancelled when injection starts"] = fraction(
        finger.get("CANCEL", 0), finger.get("DOWN", 0)) if finger else "–"
    cancels = r["injected_cancels"]
    rows["Injected cancels carrying the tool flag"] = fraction(
        sum(c["events"] for c in cancels if c["tool_flag"]), sum(c["events"] for c in cancels)) if cancels else "–"
    return rows


def across_versions(results):
    apis = sorted(results)
    columns = [f"API {api}" for api in apis]
    rows = {api: headline_rows(results[api]) for api in apis}
    out = ["## Across versions", "", table(
        ["Measure", *columns], [[name, *(rows[api][name] for api in apis)] for name in rows[apis[0]]])]
    for source, title in (("plain", "Non-tool injected taps"), ("tool", "Tool injected taps"),
                          ("hardware-idle", "Touchscreen input with a non-tool service idle")):
        out += [f"### Coverage verdicts: {title}", "", table(
            ["Receiver", *columns],
            [[receiver, *(results[api]["coverage"].get(f"{receiver}/{source}", {}).get("verdict", "–")
                          for api in apis)] for receiver in FINAL])]
    return out


def markdown(results):
    apis = sorted(results)
    out = ["# Results", "", "Generated by `research/harness/analyze.py`. Do not edit by hand.", ""]
    human = {results[api]["meta"].get("touch_input") == "human" for api in apis}
    if human == {True}:
        out += ["Touchscreen input here was made by a person on a physical device.", ""]
    else:
        out += ["Touchscreen input here is scripted through the emulator's kernel touch device, not human.", ""]

    out += across_versions(results)

    out += ["## Devices", "", table(
        ["API", "Android", "Build", "Source commits", "Failed experiments"],
        [[api, r["meta"]["release"], f"`{r['meta']['fingerprint']}`", ", ".join(f"`{commit[:7]}`" for commit in r["meta"]["source_commits"]),
          ", ".join(r["meta"]["failures"] or {}) or "none"] for api, r in ((a, results[a]) for a in apis)])]

    out += ["## Detection per rule (touch downs)", "", table(
        ["API", "Rule", "Synthetic detected", "False alarms on touchscreen touches"],
        [[api, name, percent(rule["detected_synthetic"]), percent(rule["false_alarms_on_touchscreen"])]
         for api in apis for name, rule in results[api]["detection"]["rules"].items()])]

    out += ["## Classification by source", "", table(
        ["API", "Source", "Sessions", "Downs", "Assigned origin"],
        [[api, source, entry["sessions"], entry["downs"], counts(entry["origins"])]
         for api in apis for source, entry in sorted(results[api]["detection"]["by_source"].items())])]

    out += ["## Touchscreen events marked 0x800 while a service is idle", "", table(
        ["API", "Idle service", "Marked events"],
        [[api, name, percent(value)] for api in apis for name, value in results[api]["idle_marking"].items()])]

    out += ["## Event properties", "", table(
        ["API", "Source", "Events", "Tool type", "Device ID", "Down/up flags", "Cancel flags", "Whole-ms times"],
        [[api, source, e["events"], counts(e["toolType"]), counts(e["deviceId"]), counts(e["downUpFlags"]),
          counts(e["cancelFlags"]), e["wholeMillisecond"]]
         for api in apis for source, e in sorted(results[api]["properties"].items())])]

    out += ["## verifyInputEvent", "", table(
        ["API", "Verified", "Flag agrees", "Device agrees", "Median µs", "p99 µs"],
        [[api, percent(v["verified"]), percent(v["flag_agrees"]), percent(v["device_agrees"]),
          number(v["microseconds"]["p50"], 0), number(v["microseconds"]["p99"], 0)]
         for api, v in ((a, results[a]["verification"]) for a in apis) if v["verified"]["total"]])]

    out += ["## Prevention", "",
            "`platform` is Android's `setAccessibilityDataSensitive`; `filter` and `strict` are the app's modes.",
            "", table(
                ["API", "Source/guard", "Sessions", "Downs at window", "Downs at control", "Activations"],
                [[api, name, v["sessions"], v["window_downs"], v["control_downs"], v["activations"]]
                 for api in apis for name, v in results[api]["prevention"].items()])]

    out += ["## Activation by accessibility action (no touch)", "", table(
        ["API", "Service/guard", "Service was told", "Activations", "Without a touch", "Touch events seen"],
        [[api, name, counts(v["answers"]), v["activations"], v["without_touch"], v["touch_events"]]
         for api in apis for name, v in results[api]["accessibility_actions"].items()])]

    out += ["## Touchscreen touches on an accessibility overlay", "", table(
        ["API", "Overlay owner", "Marked 0x800", "Tool type", "Device ID"],
        [[api, name, percent(v["marked"]), counts(v["toolType"]), counts(v["deviceId"])]
         for api in apis for name, v in results[api]["overlay_marking"].items()])]

    out += ["## Finger and injection together", "", table(
        ["API", "Order", "Finger stream", "Injected stream"],
        [[api, order, counts(v["finger"]), counts(v["injected"])]
         for api in apis for order, v in results[api]["interference"].items()])]

    out += ["## Timing verdicts (sessions)", "", table(
        ["API", "Source", "Verdicts"],
        [[api, source, counts(v)] for api in apis for source, v in sorted(results[api]["timing"].items())])]

    out += ["## Performance (debug build)", "", table(
        ["API", "Events", "Classify median µs", "p95 µs", "p99 µs", "First event µs (median)",
         "Delivery lag median ms", "PSS MB"],
        [[api, p["later_events_microseconds"]["n"], number(p["later_events_microseconds"]["p50"]),
          number(p["later_events_microseconds"]["p95"]), number(p["later_events_microseconds"]["p99"]),
          number(p["first_event_microseconds"]["p50"], 0), number(p["delivery_lag_milliseconds"]["p50"]),
          number(p["total_pss_kb"] / 1024 if p.get("total_pss_kb") else None)]
         for api, p in ((a, results[a]["performance"]) for a in apis) if p["later_events_microseconds"]["n"]])]

    out += ["## Protection coverage (30 injected downs sent per session)", "",
            "Downs at the window and at the final consumer, one number per session. Receivers are defined in "
            "`research/EXPERIMENT_PLAN.md`.", "", table(
                ["API", "Receiver/input", "Verdict", "At window", "Final consumer", "Other consumers (all sessions)",
                 "Markers at final consumer"],
                [[api, name, cell["verdict"], "–" if name.startswith("P8") else ", ".join(map(str, cell["window"])),
                  ", ".join(map(str, cell["final"])), counts(cell["others"]),
                  counts(cell["flags"])] for api in apis for name, cell in results[api]["coverage"].items()])]

    out += ["## Touchscreen touches by window, service and load", "", table(
        ["API", "Window", "Service", "Load", "Downs", "Cancels", "Marked 0x800", "Marked, no tool flag",
         "Device -1", "Tool unknown", "Made during injection"],
        [[api, v["window"], v["service"], v["load"], v["downs"], v["cancels"], v["marked_0x800"],
          v["marked_without_tool_flag"], v["device_minus_one"], v["tool_type_unknown"],
          "–" if v["load"] != "injecting" else "unknown" if v["during_injection"] is None
          else v["during_injection"]]
         for api in apis for v in results[api]["marked_touches"].values()])]

    out += ["## Finger on a protected control during injection", "", table(
        ["API", "Order/injection at", "Finger downs", "Ended UP", "Ended CANCEL", "No end", "Move arrived",
         "Injected downs at window", "Injected downs at control", "Fingers outside the injection (not counted)",
         "Cancelled, of those with an injected down while the finger was down"],
        [[api, name, v["finger_downs"], v["ended_up"], v["ended_cancel"], v["no_end"], v["move_arrived"],
          v["injected_downs_at_window"], v["injected_downs_at_control"], v["outside_injection"],
          fraction(v["with_injected_down_cancelled"], v["with_injected_down"])]
         for api in apis for name, v in results[api]["residual"].items()])]

    out += ["## Assistive tools (compatibility observations, not rates)", "", table(
        ["API", "Tool/guard", "Gesture services' tool status", "Downs at window", "Downs at control",
         "Activations", "Without a touch", "Markers"],
        [[api, name, ", ".join("tool" if flag else "not a tool" for flag in v["gesture_services_marked_tool"]) or "–",
          v["window_downs"], v["control_downs"], v["activations"], v["without_touch"], counts(v["markers"])]
         for api in apis for name, v in results[api]["assistive"].items()])]

    out += ["## Injected ACTION_CANCEL events", "", table(
        ["API", "Experiment", "Flags", "Carries tool flag", "Events"],
        [[api, v["experiment"], v["flags"], "yes" if v["tool_flag"] else "no", v["events"]]
         for api in apis for v in results[api]["injected_cancels"]])]
    return "\n".join(out)


def finished(folder):
    """The runner writes the device's details only when an invocation ends."""
    meta = folder / "meta.json"
    return meta.exists() and "sdk" in json.loads(meta.read_text(encoding="utf-8"))


def analyze(data):
    return {int(folder.name[3:]): analyze_device(folder)
            for folder in sorted(data.glob("api*")) if finished(folder)}


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("data", type=Path)
    parser.add_argument("results", type=Path)
    arguments = parser.parse_args()
    results = analyze(long_path(arguments.data))
    if not results:
        raise SystemExit(f"no device folders with meta.json under {arguments.data}")
    output = long_path(arguments.results)
    output.mkdir(parents=True, exist_ok=True)
    (output / "summary.json").write_text(
        json.dumps(results, indent=2, sort_keys=True) + "\n", encoding="utf-8", newline="\n")
    (output / "summary.md").write_text(markdown(results), encoding="utf-8", newline="\n")
    print(f"wrote {arguments.results} for API {', '.join(map(str, sorted(results)))}")


if __name__ == "__main__":
    main()
