"""Creates, boots and stops one headless emulator per Android version.

Everything the emulators write goes under ANDROID_LAB (default D:/android-lab). The folder needs
sdk/system-images/android-<api>/google_apis/x86_64 for each version not already in the main SDK.
"""

import os
import subprocess
import time
from pathlib import Path

from adb import Device, sdk_home

IMAGES = {34: "android-34", 35: "android-35", 36: "android-36", 37: "android-37.0"}
PORTS = {34: 5560, 35: 5562, 36: 5564, 37: 5566}
CONFIG = """AvdId={name}
abi.type=x86_64
tag.id=google_apis
image.sysdir.1=system-images/{image}/google_apis/x86_64/
hw.cpu.arch=x86_64
hw.cpu.ncore=4
hw.ramSize=3072
hw.lcd.width=1080
hw.lcd.height=2340
hw.lcd.density=440
hw.keyboard=yes
hw.gpu.enabled=yes
hw.gpu.mode=swiftshader_indirect
disk.dataPartition.size=6G
fastboot.forceColdBoot=yes
showDeviceFrame=no
"""


def lab_root():
    return Path(os.environ.get("ANDROID_LAB", "D:/android-lab"))


def _link(link, target):
    if not link.exists():
        link.parent.mkdir(parents=True, exist_ok=True)
        subprocess.run(["cmd", "/c", "mklink", "/J", str(link), str(target)], check=True, capture_output=True)


def prepare(api):
    lab, sdk, image = lab_root(), sdk_home(), IMAGES[api]
    for part in ("emulator", "platform-tools", "platforms"):
        _link(lab / "sdk" / part, sdk / part)
    if not (lab / "sdk" / "system-images" / image).exists():
        _link(lab / "sdk" / "system-images" / image, sdk / "system-images" / image)
    name = f"guard{api}"
    folder = lab / "avd" / f"{name}.avd"
    folder.mkdir(parents=True, exist_ok=True)
    (folder / "config.ini").write_text(CONFIG.format(name=name, image=image))
    (lab / "avd" / f"{name}.ini").write_text(f"avd.ini.encoding=UTF-8\npath={folder}\ntarget={image}\n")
    for extra in ("home", "tmp", "logs"):
        (lab / extra).mkdir(parents=True, exist_ok=True)
    return name


def booted(device):
    try:
        return device.shell("getprop sys.boot_completed", check=False, timeout=30).strip() == "1"
    except subprocess.TimeoutExpired:  # a busy host can make a booting emulator this slow to answer
        return False


def boot(api, timeout=900):
    name = prepare(api)
    lab = lab_root()
    environment = dict(
        os.environ,
        ANDROID_SDK_ROOT=str(lab / "sdk"),
        ANDROID_HOME=str(lab / "sdk"),
        ANDROID_AVD_HOME=str(lab / "avd"),
        ANDROID_EMULATOR_HOME=str(lab / "home"),
        TMP=str(lab / "tmp"),
        TEMP=str(lab / "tmp"),
    )
    log = open(lab / "logs" / f"{name}.log", "w")
    process = subprocess.Popen(
        [str(lab / "sdk" / "emulator" / "emulator.exe"), "-avd", name, "-port", str(PORTS[api]), "-no-window",
         "-no-audio", "-no-snapshot", "-no-boot-anim", "-gpu", "swiftshader_indirect"],
        env=environment, stdout=log, stderr=subprocess.STDOUT,
    )
    device = Device(f"emulator-{PORTS[api]}")
    deadline = time.time() + timeout
    while time.time() < deadline:
        if process.poll() is not None:
            raise RuntimeError(f"emulator exited; see {log.name}")
        if booted(device):
            # A freshly created emulator keeps working for minutes after boot, and its "not responding"
            # dialogs would take the focus from the detector.
            device.shell("settings put global hide_error_dialogs 1")
            time.sleep(120)
            device.shell("am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS", check=False)
            device.shell("input keyevent 82", check=False)
            device.shell("settings put system screen_off_timeout 1800000")
            device.shell("svc power stayon true", check=False)
            return device, process
        time.sleep(5)
    process.kill()
    raise RuntimeError("emulator did not finish booting")


def stop(device, process):
    device.call("emu", "kill", check=False)
    try:
        process.wait(timeout=90)
    except subprocess.TimeoutExpired:
        process.kill()
