"""Guided test on a physical phone. The script drives everything it can and asks you to touch the rest.

    python research/harness/run_device.py --run s24u-1
    python research/harness/run_device.py --restore          # if a run was interrupted

It changes one thing on the phone, the list of enabled accessibility services: your own services stay
enabled, test services are added for the steps that need them, and the original list is put back at
the end. An installed RapidFire is used as it is: not reinstalled, and its settings are not changed.

`--dry-run --serial emulator-5560` rehearses the whole flow on an emulator with scripted touches.
"""

import argparse
import json
import subprocess
import sys
import tempfile
import time
from pathlib import Path

from adb import APKS, DETECTOR, INJECTORS, RAPIDFIRE, REPOSITORY, SERVICES, Device, long_path
from run_experiments import Session, metadata

MODEL = "SM-S928U1"
BACKUP = Path(tempfile.gettempdir()) / "touchorigin-accessibility-backup.json"
SETTINGS = ("enabled_accessibility_services", "accessibility_enabled")


class Phone:
    """The person holding the phone."""

    def say(self, text):
        print(f"\n>>> {text}")

    def confirm(self, question):
        return input(f"{question} [yes/no] ").strip().lower() == "yes"

    def act(self, instruction, _script=None):
        self.say(instruction)
        input("    Press Enter here when you are done. ")

    def optional(self, instruction):
        self.say(instruction)
        return input("    Press Enter when done, or type skip. ").strip().lower() != "skip"


class Rehearsal(Phone):
    """Stands in for the person on an emulator."""

    def __init__(self, session):
        from touchscreen import Touchscreen
        self.session = session
        self.session.screen = Touchscreen(session.device)

    def confirm(self, question):
        print(f"{question} [dry run: yes]")
        return True

    def act(self, instruction, script=None):
        self.say(f"[dry run] {instruction}")
        if script:
            script()

    def optional(self, instruction):
        self.say(f"[dry run, skipped] {instruction}")
        return False


class Accessibility:
    """Adds and removes only the test services, never the person's own."""

    def __init__(self, device):
        self.device = device

    def read(self):
        return {name: self.device.shell(f"settings get secure {name}").strip() for name in SETTINGS}

    def save(self):
        if BACKUP.exists():
            raise SystemExit(f"{BACKUP} exists from an interrupted run. Run with --restore first.")
        BACKUP.write_text(json.dumps(self.read()), encoding="utf-8")
        print(f"Saved your accessibility settings to {BACKUP}")

    def restore(self):
        if not BACKUP.exists():
            print("Nothing to restore.")
            return
        for name, value in json.loads(BACKUP.read_text(encoding="utf-8")).items():
            if value in ("null", ""):
                self.device.shell(f"settings delete secure {name}")
            else:
                self.device.shell(f"settings put secure {name} '{value}'")
        BACKUP.unlink()
        print("Your accessibility settings are restored.")

    def use(self, person, *names):
        original = json.loads(BACKUP.read_text(encoding="utf-8"))["enabled_accessibility_services"]
        packages = {component.split("/")[0] for component in SERVICES.values()}
        own = [item for item in original.split(":")
               if item not in ("null", "") and item.split("/")[0] not in packages]
        value = ":".join(own + [SERVICES[name] for name in names])
        if value:
            self.device.shell(f"settings put secure enabled_accessibility_services '{value}'")
            self.device.shell("settings put secure accessibility_enabled 1")
        else:
            self.device.shell("settings delete secure enabled_accessibility_services")
        time.sleep(3)
        for name in names:
            while not self.device._is_ready(name):
                person.act(f"Android did not start the {name} test service. Enable it under "
                           "Settings > Accessibility > Installed apps.")


def only_device():
    listed = subprocess.run([Device("").adb, "devices"], capture_output=True, text=True).stdout.splitlines()[1:]
    ready = [line.split()[0] for line in listed if line.strip().endswith("device")]
    if len(ready) != 1:
        raise SystemExit(f"Need exactly one authorised device, found {len(ready)}. Use --serial.")
    return ready[0]


def preflight(device, dry_run):
    model = device.property("ro.product.model")
    if not dry_run and model != MODEL:
        raise SystemExit(f"Connected device is {model}, not {MODEL}. Nothing was changed.")
    return model


def installed(device, package):
    return f"package:{package}\n" in device.shell(f"pm list packages {package}") + "\n"


def run(device, session, person, accessibility):
    screen = session.screen
    bounds_holder = [None]

    def touches(count, seed):
        return (lambda: session.produce("hardware", bounds_holder[0], count, seed)) if screen else None

    def step(label, instruction, script=None, mode="OBSERVE", platform=False, verify=False):
        def body(bounds):
            bounds_holder[0] = bounds
            person.act(instruction, script)

        session.run(label, body, mode, platform, verify)

    def automatic(label, source, count, mode="OBSERVE", platform=False, verify=False):
        session.run(label, lambda bounds: session.produce(source, bounds, count), mode, platform, verify)

    accessibility.use(person)
    step("origin_hardware_idle-none",
         "Tap inside the large test target about 50 times, as you normally would. Add a few short swipes.",
         touches(50, 1), verify=True)
    step("origin_hardware_idle-none-fast",
         "Now tap inside the target as fast and as steadily as you can for about 20 seconds.",
         touches(100, 2), verify=True)

    accessibility.use(person, "plain")
    step("origin_hardware_idle-plain",
         "A test service is now enabled but idle. Tap inside the target about 50 times, as before.",
         touches(50, 3), verify=True)
    person.say("Do not touch the phone while it taps by itself.")
    automatic("origin_plain", "plain", 100, verify=True)
    for guard, mode, platform in (("observe", "OBSERVE", False), ("platform", "OBSERVE", True),
                                  ("filter", "BLOCK_UNTRUSTED_ACCESSIBILITY", False),
                                  ("strict", "BLOCK_ALL_SYNTHETIC", False)):
        automatic(f"block_plain_{guard}_1", "plain", 30, mode, platform)
    step("block_hardware_strict_1",
         "Blocking of all synthetic input is on. Tap the target 30 times. Every tap should still count.",
         touches(30, 4), mode="BLOCK_ALL_SYNTHETIC")
    session.run("interference_finger-first", lambda bounds: finger_with_injection(session, person, bounds))

    accessibility.use(person, "tool")
    person.say("Do not touch the phone while it taps by itself.")
    automatic("origin_tool", "tool", 100, verify=True)
    for guard, mode, platform in (("observe", "OBSERVE", False), ("platform", "OBSERVE", True),
                                  ("filter", "BLOCK_UNTRUSTED_ACCESSIBILITY", False),
                                  ("strict", "BLOCK_ALL_SYNTHETIC", False)):
        automatic(f"block_tool_{guard}_1", "tool", 30, mode, platform)

    accessibility.use(person)
    automatic("origin_adb", "adb", 30, verify=True)

    accessibility.use(person, "rapidfire")
    step("origin_hardware_idle-rapidfire",
         "RapidFire is enabled. Tap the left half of the target about 50 times without touching its button.",
         touches(50, 5), verify=True)
    if screen:
        session.configure_rapidfire("120hz", "toggle")

    def fire():
        session.produce("rapidfire", bounds_holder[0], 150)

    for repeat in range(1, 4):
        step(f"origin_rapidfire-user_{repeat}",
             f"Round {repeat} of 3: move RapidFire's button over the target if needed, then use it for about "
             "3 seconds the way you normally do (hold, or tap on and tap off).",
             fire if screen else None, verify=True)

    accessibility.use(person, "plain")
    device.home()
    top = device.screen_size()[1] // 3
    if device.command("plain", "overlay", y=top, height=500) == "shown":
        person.act("A tinted strip is on screen. Tap on the strip 20 times.",
                   (lambda: screen.taps(20, (100, top + 150, 980, top + 400), 6, 0)) if screen else None)
        content = device.app_file(INJECTORS["plain"], "overlay.csv")
        (session.folder / "overlay_plain.csv").write_text(content, encoding="utf-8", newline="\n")
        device.command("plain", "hide")

    accessibility.use(person)
    if person.optional("Optional TalkBack check. Turn TalkBack on yourself (hold both volume keys, if you have "
                       "that shortcut). In the next screen, touch the target once, then double-tap it 10 times."):
        step("talkback_activation", "Touch the target once, then double-tap it 10 times.", verify=True)
        person.act("Turn TalkBack off again.")


def finger_with_injection(session, person, bounds):
    left, top, right, bottom = bounds
    screen = session.screen
    person.act("The phone will tap the target 10 times while your finger is on it. Get ready to put one finger "
               "on the upper left of the target and keep moving it slowly, without lifting, for 10 seconds.",
               lambda: screen.down(left + 150, top + 150))
    if not screen:
        time.sleep(3)
    session.device.command("plain", "tap", x=right - 150, y=bottom - 150, count=10, period=500, press=20)
    time.sleep(6)
    if screen:
        screen.move(left + 190, top + 190)
        screen.up()
    else:
        person.say("You can lift your finger.")


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--run", help="name of the data folder")
    parser.add_argument("--serial", help="adb serial; needed when several devices are connected")
    parser.add_argument("--restore", action="store_true", help="put back saved accessibility settings and exit")
    parser.add_argument("--dry-run", action="store_true", help="rehearse on an emulator")
    arguments = parser.parse_args()

    device = Device(arguments.serial or only_device())
    if arguments.dry_run and not device.serial.startswith("emulator-"):
        raise SystemExit("--dry-run is only for emulators.")
    accessibility = Accessibility(device)
    preflight(device, arguments.dry_run)
    if arguments.restore:
        accessibility.restore()
        return
    if not arguments.run:
        parser.error("--run is required")

    data = f"research/data/{arguments.run}/api{device.property('ro.build.version.sdk')}"
    folder = long_path(REPOSITORY / data)
    session = Session(device, folder, scripted=False)
    person = Rehearsal(session) if arguments.dry_run else Phone()
    keep_rapidfire = installed(device, RAPIDFIRE)
    person.say("This installs Touch Origin and two test services"
               + ("" if keep_rapidfire else " and RapidFire")
               + ", temporarily changes which accessibility services are enabled, and records the touches "
                 "made on Touch Origin's screen into this repository.")
    if not person.confirm("Continue?"):
        raise SystemExit("Nothing was changed.")

    folder.mkdir(parents=True, exist_ok=True)
    for package in APKS:
        if package == RAPIDFIRE and keep_rapidfire:
            continue
        device.install(package)
    info = metadata(device)
    info["touch_input"] = "scripted" if arguments.dry_run else "human"
    info["rapidfire_already_installed"] = keep_rapidfire
    info["one_ui"] = device.property("ro.build.version.oneui")
    info["security_patch"] = device.property("ro.build.version.security_patch")
    info["failures"] = {}

    accessibility.save()
    try:
        run(device, session, person, accessibility)
    except BaseException as error:
        info["failures"]["device_run"] = repr(error)
        raise
    finally:
        accessibility.restore()
        (folder / "meta.json").write_text(json.dumps(info, indent=2) + "\n", encoding="utf-8", newline="\n")
        if person.confirm("Remove Touch Origin and the test services from the phone?"):
            for package in APKS:
                if package == RAPIDFIRE and keep_rapidfire:
                    continue
                device.call("uninstall", package, check=False)
    print(f"\nData is in {data}. Analyse it with:")
    print(f"  python research/harness/analyze.py research/data/{arguments.run} research/results/{arguments.run}")


if __name__ == "__main__":
    sys.exit(main())
