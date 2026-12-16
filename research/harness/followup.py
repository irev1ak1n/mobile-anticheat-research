"""Follow-up from the audit: is a finger cancelled only when injection reaches the same window?

    python research/harness/followup.py --run f1 --api 36 37 34 35     # run on emulators
    python research/harness/followup.py --run f1 --analyze             # table from the stored logs

Two windows are on screen: the test activity and, above it, an overlay strip belonging to the test injector. The same
scripted finger movement is made on one of them while a non-tool service injects into the activity, into the overlay,
or not at all. Finger and injection timings match the earlier residual experiment.
"""

import argparse
import csv
import json
import time

import lab
from adb import APKS, DETECTOR, INJECTORS, REPOSITORY, long_path
from phases import TRIALS, record
from run_experiments import Session, merge_meta, metadata

WINDOWS = ("activity", "overlay")
ORDERS = ("finger-first", "injection-first")
SLACK_NS = 100_000_000
CONDITIONS = [(finger, "none", "finger-first") for finger in WINDOWS] + [
    (finger, target, order) for finger in WINDOWS for target in WINDOWS for order in ORDERS]


def run_condition(session, finger, target, order):
    device, screen = session.device, session.screen
    width, tall = device.screen_size()
    strip_top, strip_height = tall // 8, 500
    label = f"x_{finger}_{target}_{order}"

    def body(bounds):
        left, top, right, bottom = bounds
        if device.command("plain", "appoverlay", y=strip_top, height=strip_height) != "shown":
            raise RuntimeError(f"{label}: no overlay")
        time.sleep(1.5)
        points = {"activity": ((left + 150, top + 150), (right - 150, bottom - 150)),
                  "overlay": ((250, strip_top + 250), (width - 250, strip_top + 250))}
        start = points[finger][0]
        aim = None if target == "none" else points[target][1]

        def inject(count):
            if aim:
                device.command("plain", "tap", x=aim[0], y=aim[1], count=count, period=100, press=50)

        for _ in range(TRIALS):
            if order == "finger-first":
                screen.down(*start)
                time.sleep(0.2)
                inject(1)
            else:
                inject(8)
                time.sleep(0.2)
                screen.down(*start)
            time.sleep(0.4)
            screen.move(start[0] + 40, start[1] + 40)
            time.sleep(0.2)
            screen.up()
            time.sleep(0.8)
        content = device.wait_for_app_file(INJECTORS["plain"], "overlay.csv", lambda text: text.startswith("action,"))
        (session.folder / f"{label}.overlay.csv").write_text(content, encoding="utf-8", newline="\n")
        device.command("plain", "hideapp")

    record(session, "P4", label, body)


def run_on(device, run):
    folder = long_path(REPOSITORY / "research" / "data" / run / f"api{device.property('ro.build.version.sdk')}")
    folder.mkdir(parents=True, exist_ok=True)
    for package in APKS:
        device.install(package)
    device.shell("su 0 pkill -f touchorigin_touch", check=False)
    info = metadata(device)
    session = Session(device, folder)
    info["touch_input"] = "scripted"
    failures = {}
    device.shell(f"appops set {INJECTORS['plain']} SYSTEM_ALERT_WINDOW allow")
    device.set_services("plain")
    try:
        for condition in CONDITIONS:
            name = "_".join(condition)
            if (folder / f"x_{name}.overlay.csv").exists() and (folder / f"x_{name}.csv").exists():
                continue  # kept from an interrupted run
            try:
                run_condition(session, *condition)
            except Exception as error:  # keep the other conditions and report this one
                failures[name] = repr(error)
                print("    FAILED", name, error, flush=True)
    finally:
        device.set_services()
        previous = folder / "meta.json"
        old = json.loads(previous.read_text(encoding="utf-8")) if previous.exists() else {}
        info = merge_meta(old, info, ["followup"], failures, {})
        previous.write_text(json.dumps(info, indent=2) + "\n", encoding="utf-8", newline="\n")
    return failures


def read(path):
    with open(path, newline="", encoding="utf-8") as handle:
        return list(csv.DictReader(handle))


def outcome(activity_rows, overlay_rows, finger, target):
    """Finger gestures by how they ended, counting only those that overlapped the injection when there was one."""
    logs = {"activity": [row for row in activity_rows if row["consumer"] == "window"], "overlay": overlay_rows}
    injected = [int(row["eventNs"]) for rows in logs.values() for row in rows if row["toolType"] == "0"]
    gestures, start = [], None
    for row in logs[finger]:
        if row["toolType"] == "0":
            continue
        action = row["action"].replace("ACTION_", "")
        if action == "DOWN":
            start = int(row["eventNs"])
        elif action in ("UP", "CANCEL") and start is not None:
            gestures.append((start, int(row["eventNs"]), action))
            start = None
    if injected:
        # Each trial has its own short burst, so overlap is judged against the nearest injected event, not one span.
        gestures = [g for g in gestures if any(g[0] - SLACK_NS <= at <= g[1] + SLACK_NS for at in injected)]
    injected_by_window = {name: sum(1 for row in rows if row["toolType"] == "0"
                                    and row["action"].replace("ACTION_", "") == "DOWN")
                          for name, rows in logs.items()}
    return {
        "gestures": len(gestures),
        "cancelled": sum(g[2] == "CANCEL" for g in gestures),
        "completed": sum(g[2] == "UP" for g in gestures),
        "injected_downs_activity": injected_by_window["activity"],
        "injected_downs_overlay": injected_by_window["overlay"],
        "injection_target": target,
    }


def analyze(run):
    base = long_path(REPOSITORY / "research" / "data" / run)
    result = {}
    for folder in sorted(base.glob("api*")):
        for finger, target, order in CONDITIONS:
            name = f"x_{finger}_{target}_{order}"
            if not (folder / f"{name}.overlay.csv").exists():
                continue
            result.setdefault(folder.name[3:], {})[f"{finger}/{target}/{order}"] = outcome(
                read(folder / f"{name}.csv"), read(folder / f"{name}.overlay.csv"), finger, target)
    out = REPOSITORY / "research" / "results" / run
    out.mkdir(parents=True, exist_ok=True)
    (out / "summary.json").write_text(json.dumps(result, indent=1, sort_keys=True) + "\n", encoding="utf-8",
                                      newline="\n")
    lines = ["# Follow-up: finger cancellation by window", "",
             "Generated by `research/harness/followup.py`. Do not edit by hand.", "",
             f"{TRIALS} scripted finger movements per condition on emulators. A gesture counts, when something was",
             "injected, only if an injected event fell within it (100 ms allowance).", "",
             "| API | Finger on | Injection into | Order | Counted | Cancelled | Completed | Injected downs "
             "(activity / overlay) |", "|---|---|---|---|---|---|---|---|"]
    for api, cells in result.items():
        for key, v in cells.items():
            finger, target, order = key.split("/")
            lines.append(f"| {api} | {finger} | {target} | {'–' if target == 'none' else order} | {v['gestures']} | "
                         f"{v['cancelled']} | {v['completed']} | {v['injected_downs_activity']} / "
                         f"{v['injected_downs_overlay']} |")
    (out / "summary.md").write_text("\n".join(lines) + "\n", encoding="utf-8", newline="\n")
    print("\n".join(lines))


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--run", required=True)
    parser.add_argument("--api", type=int, nargs="+", default=[36, 37, 34, 35], choices=sorted(lab.IMAGES))
    parser.add_argument("--analyze", action="store_true")
    arguments = parser.parse_args()
    if arguments.analyze:
        analyze(arguments.run)
        return
    failed = {}
    for api in arguments.api:
        print(f"== API {api}", flush=True)
        device, process = lab.boot(api)
        try:
            failures = run_on(device, arguments.run)
        finally:
            lab.stop(device, process)
        if failures:
            failed[api] = failures
    print("failures:", failed or "none")
    raise SystemExit(1 if failed else 0)


if __name__ == "__main__":
    main()
