"""Small wrapper around adb for one device."""

import os
import re
import subprocess
import sys
import time
from pathlib import Path

DETECTOR = "dev.touchorigin"
RAPIDFIRE = "dev.rapidfire"
INJECTORS = {"plain": "dev.touchorigin.injector.plain", "tool": "dev.touchorigin.injector.tool"}
SERVICES = {
    "rapidfire": "dev.rapidfire/dev.rapidfire.FireService",
    "plain": "dev.touchorigin.injector.plain/dev.touchorigin.injector.InjectorService",
    "tool": "dev.touchorigin.injector.tool/dev.touchorigin.injector.InjectorService",
}
APKS = {
    DETECTOR: "detector/build/outputs/apk/debug/detector-debug.apk",
    RAPIDFIRE: "app/build/outputs/apk/debug/app-debug.apk",
    INJECTORS["plain"]: "injector/build/outputs/apk/plain/debug/injector-plain-debug.apk",
    INJECTORS["tool"]: "injector/build/outputs/apk/tool/debug/injector-tool-debug.apk",
}
REPOSITORY = Path(__file__).resolve().parents[2]


def long_path(path):
    """Lets Windows open a file whose full path exceeds 260 characters."""
    full = os.path.abspath(path)
    if sys.platform != "win32" or full.startswith("\\\\"):
        return Path(full)
    return Path("\\\\?\\" + full)


def sdk_home():
    configured = os.environ.get("ANDROID_HOME")
    return Path(configured) if configured else Path(os.environ["LOCALAPPDATA"]) / "Android" / "Sdk"


class Device:
    def __init__(self, serial):
        self.serial = serial
        self.adb = str(sdk_home() / "platform-tools" / "adb.exe")
        if not Path(self.adb).exists():
            self.adb = "adb"

    def call(self, *args, check=True, timeout=300):
        result = subprocess.run(
            [self.adb, "-s", self.serial, *args], capture_output=True, timeout=timeout, check=False
        )
        output = result.stdout.decode("utf-8", "replace").replace("\r\n", "\n")
        if check and result.returncode != 0:
            raise RuntimeError(f"adb {' '.join(args)} failed: {output}{result.stderr.decode('utf-8', 'replace')}")
        return output

    def shell(self, command, check=True, timeout=300):
        return self.call("shell", command, check=check, timeout=timeout)

    def property(self, name):
        return self.shell(f"getprop {name}").strip()

    def install(self, package):
        self.call("install", "-r", "-t", "--user", "0", str(REPOSITORY / APKS[package]), timeout=600)

    def screen_size(self):
        width, height = re.findall(r"(\d+)x(\d+)", self.shell("wm size"))[-1]
        return int(width), int(height)

    def app_file(self, package, name):
        """Reads a file from a debuggable app's private directory; works without root.

        A file that does not exist reads as empty: `exec-out` would otherwise return cat's error as content.
        """
        content = self.call("exec-out", "run-as", package, "cat", f"files/{name}", check=False)
        return "" if content.startswith(("cat: ", "run-as: ")) else content

    def wait_for_app_file(self, package, name, complete, timeout=45):
        """Waits until the app has written a file in full.

        Android may stop an activity, and so let it save, many seconds after Home is pressed.
        """
        deadline = time.time() + timeout
        while True:
            content = self.app_file(package, name)
            if content and complete(content):
                return content
            if time.time() >= deadline:
                raise RuntimeError(f"{name} was not written within {timeout} s")
            time.sleep(1)

    def remove_app_file(self, package, name):
        self.shell(f"run-as {package} rm -f files/{name}", check=False)

    def home(self):
        self.shell("input keyevent HOME")

    def set_services(self, *names):
        """Enables exactly the named test services and waits until each one is bound."""
        value = ":".join(SERVICES[name] for name in names)
        if value:
            self.shell(f"settings put secure enabled_accessibility_services {value}")
            self.shell("settings put secure accessibility_enabled 1")
        else:
            self.shell("settings delete secure enabled_accessibility_services")
        deadline = time.time() + 30
        while time.time() < deadline:
            time.sleep(1.5)
            dump = self.shell("dumpsys accessibility")
            bound = re.search(r"Bound services:\{(.*?)\}\s*\n\s*Enabled services", dump, re.S)
            ready = all(self._is_ready(name) for name in names)
            if ready and (names or (bound is not None and "Service[" not in bound.group(1))):
                return
        raise RuntimeError(f"services did not become ready: {names}")

    def _is_ready(self, name):
        if name == "rapidfire":
            return "RapidFire trigger" in self.shell("dumpsys accessibility")
        return self.command(name, "hide") == "removed"

    def command(self, variant, name, **extras):
        """Sends a command to a test injector and returns its answer."""
        parts = [f"am broadcast --user 0 -n {INJECTORS[variant]}/dev.touchorigin.injector.CommandReceiver "
                 f"--es cmd {name}"]
        for key, value in extras.items():
            parts.append(f"--ei {key} {value}" if isinstance(value, int) else f"--es {key} {value}")
        output = self.shell(" ".join(parts))
        match = re.search(r'data="(.*?)"', output)
        return match.group(1) if match else output.strip()
