"""Runs the detection, prevention and compatibility experiments on emulators.

    python research/harness/run_experiments.py --run 2026-12-07 --api 34 35 36 37

Build the four debug APKs first. Results go to research/data/<run>/api<level>/.
"""

import argparse
import json
import subprocess
import sys
import time
from pathlib import Path

import lab
from adb import APKS, DETECTOR, INJECTORS, RAPIDFIRE, REPOSITORY, long_path
from phases import PHASES
from touchscreen import Touchscreen

GUARDS = {
    "observe": ("OBSERVE", False),
    "platform": ("OBSERVE", True),
    "filter": ("BLOCK_UNTRUSTED_ACCESSIBILITY", False),
    "strict": ("BLOCK_ALL_SYNTHETIC", False),
}
SOURCES = ("hardware", "rapidfire", "plain", "tool", "adb")
PRESETS = {"120hz": (8, 17), "60hz": (17, 34)}
FIRE_MODES = {"hold": 0, "toggle": 1}


def is_json(text):
    try:
        json.loads(text)
    except ValueError:
        return False
    return True


class Session:
    def __init__(self, device, folder, scripted=True):
        self.device = device
        self.folder = folder
        # Only emulators allow scripted contacts; on a phone the person touches the screen.
        self.screen = Touchscreen(device) if scripted else None
        self.notes = {}
        self.preset = "120hz"
        self.fire_mode = "hold"

    # --- detector -------------------------------------------------------------------------

    def run(self, label, body, mode="OBSERVE", platform=False, verify=False):
        """Opens a fresh detector, lets `body` produce input over its target and stores the log."""
        device = self.device
        for name in ("target.txt", f"{label}.csv", f"{label}.json"):
            device.remove_app_file(DETECTOR, name)
        device.shell(
            f"am start -S -n {DETECTOR}/.GuardActivity --es label {label} --es mode {mode} "
            f"--ez platform {str(platform).lower()} --ez verify {str(verify).lower()}"
        )
        bounds = self._bounds()
        time.sleep(1.0)
        body(bounds)
        time.sleep(1.0)
        device.home()
        # The app writes the summary after the event log, so a readable summary means both are complete.
        summary = device.wait_for_app_file(DETECTOR, f"{label}.json", is_json)
        events = device.wait_for_app_file(DETECTOR, f"{label}.csv", lambda text: text.startswith("kind,"))
        for extension, content in (("csv", events), ("json", summary)):
            (self.folder / f"{label}.{extension}").write_text(content, encoding="utf-8", newline="\n")
        print("   ", label, flush=True)

    def _bounds(self):
        deadline = time.time() + 45
        while time.time() < deadline:
            time.sleep(1)
            parts = self.device.app_file(DETECTOR, "target.txt").split()
            if len(parts) == 4 and all(part.lstrip("-").isdigit() for part in parts):
                return tuple(int(part) for part in parts)
        raise RuntimeError("detector did not report its target")

    # --- input sources --------------------------------------------------------------------

    def configure_rapidfire(self, preset, fire_mode):
        self.preset, self.fire_mode = preset, fire_mode
        press, interval = PRESETS[preset]
        self.device.shell(
            f"am start -f 0x10008000 -n {RAPIDFIRE}/.benchmark.BenchmarkActivity "
            f"--ei mode {FIRE_MODES[fire_mode]} --ei pressMs {press} --ei intervalMs {interval} "
            f"--ei batch 0 --ez customTarget false"
        )
        time.sleep(2)

    def trigger_point(self):
        """RapidFire's default trigger position; the finger lands beside the hole at its centre."""
        return int(self.screen.width * 0.8) + 25, int(self.screen.height * 0.7)

    def produce(self, source, bounds, count, seed=1):
        device = self.device
        left, top, right, bottom = bounds
        x, y = (left + right) // 2, (top + bottom) // 2
        if source == "hardware":
            inset = 40
            # Stay left of RapidFire's trigger, so that a scripted touch never starts it by accident.
            clear = min(right - inset, int(self.screen.width * 0.65))
            self.screen.taps(count, (left + inset, top + inset, clear, bottom - inset), seed)
        elif source == "rapidfire":
            seconds = round(count * PRESETS[self.preset][1] / 1000, 2)
            if self.fire_mode == "hold":
                self.screen.hold(*self.trigger_point(), seconds)
            else:
                self.screen.hold(*self.trigger_point(), 0.03)
                time.sleep(seconds)
                self.screen.hold(*self.trigger_point(), 0.03)
        elif source in INJECTORS:
            answer = device.command(source, "tap", x=x, y=y, count=count, period=100, press=20)
            if answer != "tapping":
                raise RuntimeError(f"{source} injector answered {answer}")
            time.sleep(count * 0.1 + 1.0)
        elif source == "adb":
            device.shell(f"i=0; while [ $i -lt {count} ]; do input tap {x} {y}; i=$((i+1)); done", timeout=600)
        else:
            raise ValueError(source)

    def services_for(self, source):
        return (source,) if source in ("rapidfire", "plain", "tool") else ()

    # --- experiments ----------------------------------------------------------------------

    def origins(self):
        """How each source is classified, and whether real touches are marked while a service is idle."""
        for idle in ((), ("rapidfire",), ("plain",), ("tool",)):
            self.device.set_services(*idle)
            name = idle[0] if idle else "none"
            self.run(f"origin_hardware_idle-{name}", lambda b: self.produce("hardware", b, 100, seed=11), verify=True)
        self.device.set_services("rapidfire")
        for fire_mode in FIRE_MODES:
            for preset in PRESETS:
                self.configure_rapidfire(preset, fire_mode)
                for repeat in range(1, 4):
                    self.run(f"origin_rapidfire-{fire_mode}_{preset}_{repeat}",
                             lambda b: self.produce("rapidfire", b, 200), verify=True)
        for variant in INJECTORS:
            self.device.set_services(variant)
            self.run(f"origin_{variant}", lambda b: self.produce(variant, b, 100), verify=True)
        self.device.set_services()
        self.run("origin_adb", lambda b: self.produce("adb", b, 50), verify=True)

    def prevention(self):
        """What reaches the protected control for every source under every guard."""
        for source in SOURCES:
            self.device.set_services(*self.services_for(source))
            if source == "rapidfire":
                # Toggle mode, because up to Android 14 a held finger and the injected taps cancel each other.
                self.configure_rapidfire("120hz", "toggle")
            for guard, (mode, platform) in GUARDS.items():
                for repeat in range(1, 4):
                    self.run(f"block_{source}_{guard}_{repeat}",
                             lambda b: self.produce(source, b, 30, seed=100 + repeat), mode, platform)

    def tool_and_plain_together(self):
        """On versions without the tool flag, a second non-tool service removes the trust in tools."""
        self.device.set_services("tool", "plain")
        for source in INJECTORS:
            self.run(f"mixed_{source}_filter", lambda b: self.produce(source, b, 30), "BLOCK_UNTRUSTED_ACCESSIBILITY")

    def accessibility_actions(self):
        """Activation through the accessibility tree, which produces no touch event."""
        results = {}
        for variant in INJECTORS:
            self.device.set_services(variant)
            for guard, (mode, platform) in GUARDS.items():
                answers = []

                def click(_bounds):
                    for _ in range(5):
                        answers.append(self.device.command(variant, "click", target="touchorigin-target"))
                        time.sleep(0.3)

                self.run(f"action_{variant}_{guard}", click, mode, platform)
                results[f"{variant}_{guard}"] = answers
        self.notes["accessibility_actions"] = results

    def overlay_marking(self):
        """How real touches are marked when they land on an accessibility overlay."""
        for variant, package in INJECTORS.items():
            self.device.set_services(variant)
            self.device.home()
            time.sleep(1)
            top = self.screen.height // 3
            if self.device.command(variant, "overlay", y=top, height=500) != "shown":
                raise RuntimeError("overlay not shown")
            time.sleep(1.5)
            self.screen.taps(30, (100, top + 150, self.screen.width - 100, top + 400), seed=7, drag_every=0)
            time.sleep(1)
            content = self.device.wait_for_app_file(package, "overlay.csv", lambda text: text.startswith("action,"))
            self.device.command(variant, "hide")
            (self.folder / f"overlay_{variant}.csv").write_text(content, encoding="utf-8", newline="\n")
            print("    overlay", variant, flush=True)

    def interference(self):
        """Whether injected taps and a finger on the same window cancel each other."""
        self.device.set_services("plain")

        def finger_first(bounds):
            left, top, right, bottom = bounds
            for _ in range(10):
                self.screen.down(left + 150, top + 150)
                time.sleep(0.4)
                self.device.command("plain", "tap", x=right - 150, y=bottom - 150, count=1, period=100, press=20)
                time.sleep(0.6)
                self.screen.move(left + 190, top + 190)
                time.sleep(0.2)
                self.screen.up()
                time.sleep(0.4)

        def injection_first(bounds):
            left, top, right, bottom = bounds
            for _ in range(10):
                self.device.command("plain", "tap", x=right - 150, y=bottom - 150, count=20, period=100, press=50)
                time.sleep(0.6)
                self.screen.down(left + 150, top + 150)
                time.sleep(0.4)
                self.screen.move(left + 190, top + 190)
                time.sleep(0.2)
                self.screen.up()
                time.sleep(1.8)

        self.run("interference_finger-first", finger_first)
        self.run("interference_injection-first", injection_first)

    def performance(self):
        """Many events in one run to time classification on the receiving thread."""
        self.device.set_services("plain")

        def burst(bounds):
            left, top, right, bottom = bounds
            self.device.command("plain", "tap", x=(left + right) // 2, y=(top + bottom) // 2, count=1000,
                                period=4, press=2)
            time.sleep(12)

        for repeat in range(1, 4):
            self.run(f"perf_burst_{repeat}", burst)
        meminfo = {}

        def memory(bounds):
            burst(bounds)
            meminfo["detector"] = self.device.shell(f"dumpsys meminfo {DETECTOR}")

        self.run("perf_memory", memory)
        (self.folder / "meminfo.txt").write_text(meminfo["detector"], encoding="utf-8", newline="\n")


EXPERIMENTS = ("origins", "prevention", "tool_and_plain_together", "accessibility_actions", "overlay_marking",
               "interference", "performance")


def metadata(device):
    commit = subprocess.run(["git", "rev-parse", "HEAD"], cwd=REPOSITORY, capture_output=True, text=True)
    dirty = subprocess.run(["git", "status", "--porcelain", "app", "detector", "injector", "research/harness"], cwd=REPOSITORY,
                           capture_output=True, text=True)
    width, height = device.screen_size()
    return {
        "sdk": int(device.property("ro.build.version.sdk")),
        "release": device.property("ro.build.version.release"),
        "fingerprint": device.property("ro.build.fingerprint"),
        "model": device.property("ro.product.model"),
        "screen": [width, height],
        "source_commit": commit.stdout.strip(),
        "uncommitted_changes": bool(dirty.stdout.strip()),
        "started": time.strftime("%Y-%m-%dT%H:%M:%S%z"),
        "talkback_installed": "talkback" in device.shell("pm list packages --user 0").lower(),
    }


def merge_meta(old, new, chosen, failures, notes):
    """One folder can be filled by several invocations; none may hide another's failures or source."""
    kept = {name: error for name, error in old.get("failures", {}).items() if name not in chosen}
    invocation = {key: new.get(key) for key in ("started", "source_commit", "uncommitted_changes")}
    return {
        **new,
        "failures": {**kept, **failures},
        "notes": {**old.get("notes", {}), **notes},
        "invocations": old.get("invocations", []) + [{**invocation, "experiments": list(chosen)}],
    }


def run_on(device, run, chosen):
    folder = long_path(REPOSITORY / "research" / "data" / run / f"api{device.property('ro.build.version.sdk')}")
    folder.mkdir(parents=True, exist_ok=True)
    for package in APKS:
        device.install(package)
    # A touch script left over from an interrupted run would add touches to this one.
    device.shell("su 0 pkill -f touchorigin_touch", check=False)
    info = metadata(device)
    session = Session(device, folder)
    info["touch_device"] = [session.screen.path, session.screen.max_x, session.screen.max_y]
    info["touch_input"] = "scripted"
    failures = {}
    try:
        for name in chosen:
            print("  ", name, flush=True)
            try:
                PHASES[name](session) if name in PHASES else getattr(session, name)()
            except Exception as error:  # keep the other experiments' data and report this one
                failures[name] = repr(error)
                print("    FAILED", error, flush=True)
    finally:
        device.set_services()
        previous = folder / "meta.json"
        old = json.loads(previous.read_text(encoding="utf-8")) if previous.exists() else {}
        info = merge_meta(old, info, chosen, failures, session.notes)
        previous.write_text(json.dumps(info, indent=2) + "\n", encoding="utf-8", newline="\n")
    return failures


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--run", required=True, help="name of the data folder")
    parser.add_argument("--api", type=int, nargs="+", default=[34, 35, 36, 37], choices=sorted(lab.IMAGES))
    parser.add_argument("--only", nargs="+", default=list(EXPERIMENTS), choices=[*EXPERIMENTS, *PHASES],
                        help="default: the baseline experiments; coverage, windows and residual are separate")
    arguments = parser.parse_args()
    failed = {}
    for api in arguments.api:
        print(f"== API {api}", flush=True)
        device, process = lab.boot(api)
        try:
            failures = run_on(device, arguments.run, arguments.only)
        finally:
            lab.stop(device, process)
        if failures:
            failed[api] = failures
    print("failures:", failed or "none")
    sys.exit(1 if failed else 0)


if __name__ == "__main__":
    main()
