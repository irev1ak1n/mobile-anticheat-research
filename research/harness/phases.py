"""Phases 1 to 3 of research/EXPERIMENT_PLAN.md: protection coverage, false positives, residual harm."""

import time

from adb import DETECTOR, INJECTORS

# P7 (Jetpack GameActivity) needs a library that is not part of this repository.
RECEIVERS = ("P1", "P2", "P3", "P4", "P5", "P6", "P8", "P9")
# "hardware-idle" is the safety check with a gesture service enabled but not used.
INPUTS = ("hardware", "hardware-idle", "plain", "tool")
REPEATS = 3
TAPS = 30
TRIALS = 30


def record(session, receiver, label, body):
    """Opens one receiver, lets `body(bounds)` produce input and stores what its consumers logged."""
    device = session.device
    native = receiver == "P8"
    stored = "native.csv" if native else f"{label}.csv"
    for name in ("target.txt", "other.txt", "protected.txt", stored):
        device.remove_app_file(DETECTOR, name)
    component = ".coverage.NativeProbeActivity" if native else ".coverage.CoverageActivity"
    device.shell(f"am start -S -n {DETECTOR}/{component} --es receiver {receiver} --es label {label}")
    bounds = session._bounds()
    time.sleep(1.0)
    body(bounds)
    time.sleep(1.0)
    if native and device.app_file(DETECTOR, "protected.txt").strip() != "true":
        raise RuntimeError("the native receiver's window was not marked sensitive")
    device.home()
    time.sleep(1.5)
    content = device.wait_for_app_file(DETECTOR, stored,
                                       lambda text: text.startswith("consumer,") and text.endswith("\n"))
    (session.folder / f"{label}.csv").write_text(content, encoding="utf-8", newline="\n")
    print("   ", label, flush=True)


def coverage(session):
    """RQ1: which ways of reading touches does the sensitive-view protection cover?"""
    for source in INPUTS:
        base = source.split("-")[0]
        service = "plain" if source == "hardware-idle" else None
        session.device.set_services(*((service,) if service else session.services_for(base)))
        for receiver in RECEIVERS:
            for repeat in range(1, REPEATS + 1):
                record(session, receiver, f"cov_{receiver}_{source}_{repeat}",
                       lambda bounds: session.produce(base, bounds, TAPS, seed=200 + repeat))


def windows(session, services=(None, "plain", "tool"), enable=None, touch=None, injections=150, ready=None):
    """RQ2: how are touchscreen touches marked, by window type, enabled service and concurrent injection?

    On a phone, `enable` keeps the person's own services, `touch(area)` asks them to tap and `ready()` waits
    for them before an injection starts.
    """
    device = session.device
    enable = enable or device.set_services
    touch = touch or (lambda area: session.screen.taps(TAPS, area, seed=7, drag_every=0))
    width, tall = device.screen_size()
    device.shell(f"appops set {INJECTORS['plain']} SYSTEM_ALERT_WINDOW allow")
    top, height = tall // 8, 500
    strip = (100, top + 150, width - 100, top + 400)
    for service in services:
        enable(*((service,) if service else ()))
        for window in ("a11y-overlay", "app-overlay", "activity"):
            for load in ("idle", "injecting"):
                if service is None and (window == "a11y-overlay" or load == "injecting"):
                    continue
                label = f"win_{window}_{service or 'none'}_{load}"
                overlay_owner = service if window == "a11y-overlay" else "plain"

                def body(bounds):
                    left, upper, right, lower = bounds
                    if window == "activity":
                        area = (left + 40, upper + 40, right - 40, lower - 40)
                        elsewhere = (width // 2, upper - 100)
                    else:
                        area = strip
                        elsewhere = (width // 2, int(tall * 0.8))
                        command = "overlay" if window == "a11y-overlay" else "appoverlay"
                        answer = device.command(overlay_owner, command, y=top, height=height)
                        if answer != "shown":
                            raise RuntimeError(f"{label}: overlay answered {answer}")
                        time.sleep(1.5)
                    if load == "injecting" and ready:
                        ready()
                    started = time.time()
                    if load == "injecting":
                        device.command(service, "tap", x=elsewhere[0], y=elsewhere[1], count=injections,
                                       period=100, press=20)
                    touch(area)
                    if load == "injecting":
                        time.sleep(max(0.0, injections * 0.1 + 1 - (time.time() - started)))
                    if window != "activity":
                        content = device.wait_for_app_file(INJECTORS[overlay_owner], "overlay.csv",
                                                           lambda text: text.startswith("action,"))
                        (session.folder / f"{label}.overlay.csv").write_text(content, encoding="utf-8", newline="\n")
                        device.command(overlay_owner, "hide" if window == "a11y-overlay" else "hideapp")

                record(session, "P4", label, body)


def residual(session):
    """RQ4: does a protected control stay usable while a non-tool service injects?"""
    device, screen = session.device, session.screen
    device.set_services("plain")
    for order in ("finger-first", "injection-first"):
        for place in ("control", "elsewhere"):
            def body(bounds):
                left, top, right, bottom = bounds
                other = [int(part) for part in device.app_file(DETECTOR, "other.txt").split()]
                if place == "control":
                    point = (right - 150, bottom - 150)
                else:
                    point = ((other[0] + other[2]) // 2, (other[1] + other[3]) // 2)
                finger = (left + 150, top + 150)

                def inject(count):
                    device.command("plain", "tap", x=point[0], y=point[1], count=count, period=100, press=50)

                for _ in range(TRIALS):
                    if order == "finger-first":
                        screen.down(*finger)
                        time.sleep(0.2)
                        inject(1)
                    else:
                        inject(8)
                        time.sleep(0.2)
                        screen.down(*finger)
                    time.sleep(0.4)
                    screen.move(finger[0] + 40, finger[1] + 40)
                    time.sleep(0.2)
                    screen.up()
                    time.sleep(0.8)

            record(session, "R", f"residual_{order}_{place}", body)


PHASES = {"coverage": coverage, "windows": windows, "residual": residual}
