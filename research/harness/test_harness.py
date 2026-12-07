"""Tests of the analysis and the touch scripting with made-up inputs.

    python -m unittest discover research/harness
"""

import csv
import json
import re
import shutil
import tempfile
import unittest
from pathlib import Path

import analyze
import followup
import check
import stats
from run_experiments import merge_meta
from adb import Device, long_path
from touchscreen import EVENT, Touchscreen

COLUMNS = ["kind", "origin", "blocked", "deliveredNs", "eventNs", "action", "pointerCount", "pointerId",
           "toolType", "deviceId", "source", "flags", "x", "y", "pressure", "size", "touchMajor", "xPrecision",
           "yPrecision", "classifyNs", "verifyNs", "verified", "verifiedDeviceId", "verifiedAccessibility",
           "touchBacked"]


def event(origin, action="DOWN", tool="0", device="-1", flag="0x800", kind="window", **extra):
    row = dict.fromkeys(COLUMNS, "")
    row.update(kind=kind, origin=origin, action=action, toolType=tool, deviceId=device, flags=flag,
               eventNs="5000000", deliveredNs="8000000", classifyNs="2000", pressure="1.0", size="1.0")
    row.update(extra)
    return row


def write(folder, name, rows):
    with open(folder / f"{name}.csv", "w", newline="", encoding="utf-8") as handle:
        writer = csv.DictWriter(handle, COLUMNS)
        writer.writeheader()
        writer.writerows(rows)


class FollowupTest(unittest.TestCase):
    def test_only_gestures_with_an_injected_event_inside_them_count(self):
        def row(action, tool, ms, **extra):
            return {"action": action, "toolType": tool, "eventNs": str(ms * 1_000_000), **extra}

        activity = [row("DOWN", "0", 1100, consumer="window"), row("UP", "0", 1150, consumer="window")]
        overlay = [row("ACTION_DOWN", "1", 1000), row("ACTION_UP", "1", 1600),
                   row("ACTION_DOWN", "1", 5000), row("ACTION_UP", "1", 5600)]
        result = followup.outcome(activity, overlay, "overlay", "activity")
        self.assertEqual((result["gestures"], result["cancelled"], result["completed"]), (1, 0, 1))
        self.assertEqual(result["injected_downs_activity"], 1)


class StatisticsTest(unittest.TestCase):
    def test_wilson_matches_published_value(self):
        # 8 of 10 successes has the textbook 95% score interval 0.490 to 0.943.
        low, high = stats.wilson(8, 10)
        self.assertAlmostEqual(low, 0.4902, places=3)
        self.assertAlmostEqual(high, 0.9433, places=3)

    def test_wilson_is_not_empty_at_the_edges(self):
        self.assertEqual(stats.wilson(0, 100)[0], 0.0)
        self.assertGreater(stats.wilson(0, 100)[1], 0.0)
        self.assertEqual(stats.wilson(100, 100)[1], 1.0)
        self.assertLess(stats.wilson(100, 100)[0], 1.0)
        self.assertIsNone(stats.wilson(0, 0))

    def test_percentile_interpolates(self):
        self.assertEqual(stats.percentile([1, 2, 3, 4], 0.5), 2.5)
        self.assertEqual(stats.percentile([7], 0.99), 7)
        self.assertIsNone(stats.percentile([], 0.5))


class LongPathTest(unittest.TestCase):
    def test_a_file_past_the_windows_limit_can_be_written_and_read(self):
        with tempfile.TemporaryDirectory() as directory:
            deep = long_path(Path(directory) / ("x" * 100) / ("y" * 100) / ("z" * 60))
            deep.mkdir(parents=True)
            (deep / "a.csv").write_text("ok", encoding="utf-8")
            self.assertEqual([path.name for path in deep.glob("*.csv")], ["a.csv"])
            shutil.rmtree(long_path(Path(directory) / ("x" * 100)))


class MissingFileTest(unittest.TestCase):
    """A log that was never written must stop the run, not be saved as data."""

    def device(self, *answers):
        device = Device("emulator-0000")
        replies = iter(answers)
        device.call = lambda *args, **kwargs: next(replies)
        return device

    def test_cat_error_is_not_content(self):
        device = self.device("cat: files/a.json: No such file or directory\n", "run-as: unknown package: x\n")
        self.assertEqual(device.app_file("x", "a.json"), "")
        self.assertEqual(device.app_file("x", "a.json"), "")

    def test_waits_for_a_file_written_late(self):
        device = self.device("cat: files/a.csv: No such file or directory\n", "kind,origin\n")
        self.assertEqual(device.wait_for_app_file("x", "a.csv", lambda text: True), "kind,origin\n")

    def test_gives_up_on_a_file_that_never_appears(self):
        device = self.device("cat: files/a.csv: No such file or directory\n")
        with self.assertRaises(RuntimeError):
            device.wait_for_app_file("x", "a.csv", lambda text: True, timeout=0)


class MetaTest(unittest.TestCase):
    def test_a_later_invocation_keeps_earlier_failures_and_sources(self):
        first = merge_meta({}, {"source_commit": "a"}, ["origins", "prevention"], {"origins": "x"}, {"n": 1})
        second = merge_meta(first, {"source_commit": "b"}, ["performance"], {}, {})
        self.assertEqual(second["failures"], {"origins": "x"})
        self.assertEqual(second["notes"], {"n": 1})
        self.assertEqual([i["source_commit"] for i in second["invocations"]], ["a", "b"])
        rerun = merge_meta(second, {"source_commit": "c"}, ["origins"], {}, {})
        self.assertEqual(rerun["failures"], {})


class CheckTest(unittest.TestCase):
    def folder(self, meta, **files):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        folder = Path(directory.name)
        (folder / "meta.json").write_text(json.dumps(meta), encoding="utf-8")
        for name, content in files.items():
            (folder / name.replace("__", ".")).write_text(content, encoding="utf-8")
        return folder

    def test_clean_folder_has_no_problems(self):
        folder = self.folder({"sdk": 36, "failures": {}}, a__csv="kind\n", a__json="{}")
        self.assertEqual(check.problems(folder), [])

    def test_error_text_stored_as_a_log_is_found(self):
        folder = self.folder({"sdk": 36, "failures": {}}, a__csv="cat: files/a.csv: No such file or directory\n",
                             b__json="{", c__csv="")
        self.assertEqual(len(check.problems(folder)), 3)

    def test_unfinished_run_is_found_and_left_out(self):
        folder = self.folder({"failures": {}})
        self.assertEqual(len(check.problems(folder)), 1)
        self.assertFalse(analyze.finished(folder))

    def test_failures_and_uncommitted_code_are_found(self):
        folder = self.folder({"sdk": 36, "failures": {"origins": "x"}, "invocations": [{"uncommitted_changes": True}]})
        self.assertEqual(len(check.problems(folder)), 2)


class AnalysisTest(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.folder = Path(directory.name)

    def test_flag_alone_raises_false_alarms_where_real_touches_are_marked(self):
        write(self.folder, "origin_hardware_idle-plain",
              [event("FLAGGED_HARDWARE", tool="1", device="4") for _ in range(3)])
        write(self.folder, "origin_plain", [event("ACCESSIBILITY_SERVICE") for _ in range(2)])
        rules = analyze.detection(self.folder)["rules"]
        flag = rules["flag 0x800 alone"]
        full = rules["detector (flag, tool type, device)"]
        self.assertEqual(flag["false_alarms_on_touchscreen"]["count"], 3)
        self.assertEqual(full["false_alarms_on_touchscreen"]["count"], 0)
        self.assertEqual(full["detected_synthetic"]["count"], 2)
        self.assertEqual(analyze.idle_marking(self.folder)["plain"]["share"], 1.0)

    def test_prevention_separates_window_control_and_activation(self):
        write(self.folder, "block_plain_filter_1", [event("ACCESSIBILITY_SERVICE", blocked="true")])
        write(self.folder, "block_plain_observe_1", [
            event("ACCESSIBILITY_SERVICE"),
            event("", action="ACTION_DOWN", kind="control"),
            event("", action="", kind="click", touchBacked="true"),
        ])
        matrix = analyze.prevention(self.folder)
        self.assertEqual((matrix["plain/filter"]["window_downs"], matrix["plain/filter"]["control_downs"]), (1, 0))
        self.assertEqual((matrix["plain/observe"]["control_downs"], matrix["plain/observe"]["activations"]), (1, 1))

    def test_activation_without_touch_is_counted(self):
        write(self.folder, "action_plain_observe", [event("", action="", kind="click", touchBacked="false")])
        meta = {"notes": {"accessibility_actions": {"plain_observe": ["clicked"]}}}
        result = analyze.accessibility_actions(self.folder, meta)["plain_observe"]
        self.assertEqual((result["activations"], result["without_touch"], result["touch_events"]), (1, 1, 0))

    def test_a_click_overtaken_by_the_next_touch_still_counts_as_touched(self):
        def control(action, at):
            return event("", action=action, kind="control", deliveredNs=str(at))

        def click(at):
            return event("", action="", kind="click", deliveredNs=str(at), touchBacked="false")

        rows = [control("ACTION_UP", 100), control("ACTION_DOWN", 110), click(120), click(5_000_000_000)]
        self.assertEqual(analyze.untouched(rows), 1)

    def test_a_receiver_without_a_window_log_is_judged_against_the_touches_asked_for(self):
        self.consumers("cov_P8_hardware_1", *[("native", "DOWN", "1", "0x0")] * 10)
        self.assertEqual(analyze.coverage(self.folder, touches=10)["P8/hardware"]["verdict"], "delivered")
        self.assertEqual(analyze.coverage(self.folder)["P8/hardware"]["verdict"], "partial")

    def test_fingers_that_missed_the_injection_are_not_counted(self):
        header = "consumer,action,toolType,deviceId,flags,x,y,eventNs"
        self.raw("residual_mixed_control", header, [
            "window,DOWN,0,-1,0x800,1,1,1000000000", "window,UP,0,-1,0x800,1,1,2000000000",
            "control,DOWN,1,6,0x0,1,1,1500000000", "control,CANCEL,1,6,0x20,1,1,1600000000",
            "control,DOWN,1,6,0x0,1,1,9000000000", "control,UP,1,6,0x0,1,1,9100000000",
        ])
        cell = analyze.residual(self.folder)["mixed/control"]
        self.assertEqual((cell["finger_downs"], cell["ended_cancel"], cell["ended_up"]), (1, 1, 0))
        self.assertEqual(cell["outside_injection"], 1)

    def test_interference_splits_the_two_streams(self):
        write(self.folder, "interference_finger-first",
              [event("HARDWARE", tool="1", device="4"), event("HARDWARE", "CANCEL", tool="1", device="4"),
               event("ACCESSIBILITY_SERVICE")])
        streams = analyze.interference(self.folder)["finger-first"]
        self.assertEqual(dict(streams["finger"]), {"DOWN": 1, "CANCEL": 1})
        self.assertEqual(dict(streams["injected"]), {"DOWN": 1})

    def test_interference_ignores_a_finger_that_lifted_before_the_injection(self):
        practice = [event("HARDWARE", action, tool="1", device="4") for action in ("DOWN", "UP")]
        held = [event("HARDWARE", action, tool="1", device="4") for action in ("DOWN", "CANCEL")]
        injected = event("ACCESSIBILITY_SERVICE")
        for row in practice:
            row["eventNs"] = "1000000000"
        for row in [*held, injected]:
            row["eventNs"] = "9000000000"
        write(self.folder, "interference_finger-first", [*practice, held[0], injected, held[1]])
        streams = analyze.interference(self.folder)["finger-first"]
        self.assertEqual(dict(streams["finger"]), {"DOWN": 1, "CANCEL": 1})

    def raw(self, name, header, lines):
        (self.folder / f"{name}.csv").write_text("\n".join([header, *lines]) + "\n", encoding="utf-8")

    def consumers(self, name, *events):
        self.raw(name, "consumer,action,toolType,deviceId,flags,x,y,eventNs",
                 [f"{consumer},{action},{tool},4,{flag},1,1,1" for consumer, action, tool, flag in events])

    def test_coverage_verdict_follows_the_final_consumer(self):
        self.consumers("cov_P5_plain_1", ("window", "DOWN", "0", "0x800"), ("parent", "DOWN", "0", "0x800"))
        self.consumers("cov_P2_plain_1", *[("listener", "DOWN", "0", "0x800")] * 30)
        cells = analyze.coverage(self.folder)
        self.assertEqual(cells["P5/plain"]["verdict"], "blocked")
        self.assertEqual(cells["P5/plain"]["others"]["parent"], 1)
        self.assertEqual(cells["P2/plain"]["verdict"], "delivered")

    def test_touchscreen_input_is_judged_against_what_reached_the_window(self):
        touch = [("window", "DOWN", "1", "0x0"), ("view", "DOWN", "1", "0x0")]
        self.consumers("cov_P1_hardware_1", *touch * 29)
        self.consumers("cov_P2_hardware_1", *[("window", "DOWN", "1", "0x0")] * 30,
                       *[("listener", "DOWN", "1", "0x0")] * 29)
        self.consumers("cov_P1_plain_1", *[("window", "DOWN", "0", "0x800"), ("view", "DOWN", "0", "0x800")] * 29)
        cells = analyze.coverage(self.folder)
        self.assertEqual(cells["P1/hardware"]["verdict"], "delivered")
        self.assertEqual(cells["P1/hardware"]["window"], [29])
        self.assertEqual(cells["P2/hardware"]["verdict"], "partial")
        self.assertEqual(cells["P1/plain"]["verdict"], "partial")

    def test_assistive_activation_without_touch_is_reported(self):
        write(self.folder, "assist_standin_platform", [event("", kind="click", touchBacked="false")])
        (self.folder / "assist_standin_platform.json").write_text(
            json.dumps({"gestureServices": [{"id": "other", "tool": True}]}), encoding="utf-8")
        entry = analyze.assistive(self.folder)["standin/platform"]
        self.assertEqual((entry["activations"], entry["without_touch"], entry["window_downs"]), (1, 1, 0))
        self.assertEqual(entry["gesture_services_marked_tool"], [True])

    def test_marked_touches_are_read_from_the_window_that_was_touched(self):
        self.consumers("win_app-overlay_plain_idle", ("window", "DOWN", "0", "0x800"))
        self.raw("win_app-overlay_plain_idle.overlay", "action,toolType,deviceId,flags",
                 ["ACTION_DOWN,1,4,0x800", "ACTION_UP,1,4,0x800"])
        cell = analyze.marked_touches(self.folder)["app-overlay_plain_idle"]
        self.assertEqual((cell["downs"], cell["marked_0x800"], cell["device_minus_one"]), (1, 1, 0))

    def test_residual_counts_how_each_finger_gesture_ended(self):
        self.consumers("residual_finger-first_control",
                       ("control", "DOWN", "1", "0x0"), ("control", "CANCEL", "1", "0x0"),
                       ("control", "DOWN", "1", "0x0"), ("control", "MOVE", "1", "0x0"),
                       ("control", "UP", "1", "0x0"), ("window", "DOWN", "0", "0x800"))
        cell = analyze.residual(self.folder)["finger-first/control"]
        self.assertEqual((cell["ended_up"], cell["ended_cancel"], cell["move_arrived"]), (1, 1, 1))
        self.assertEqual((cell["injected_downs_at_window"], cell["injected_downs_at_control"]), (1, 0))

    def test_injected_cancels_report_the_tool_flag(self):
        self.consumers("cov_P1_plain_1", ("window", "CANCEL", "0", "0x1820"), ("window", "CANCEL", "1", "0x20"))
        self.assertEqual(analyze.injected_cancels(self.folder),
                         [{"experiment": "cov", "flags": "0x1820", "tool_flag": True, "events": 1}])

    def test_report_is_written_for_a_device_folder(self):
        device = self.folder / "api34"
        device.mkdir()
        write(device, "origin_plain", [event("ACCESSIBILITY_SERVICE", verified="true", verifyNs="9000",
                                             verifiedDeviceId="-1", verifiedAccessibility="true")])
        meta = {"sdk": 34, "release": "14", "fingerprint": "made/up", "source_commit": "0" * 40, "failures": {}}
        (device / "meta.json").write_text(json.dumps(meta), encoding="utf-8")
        results = analyze.analyze(self.folder)
        self.assertEqual(results[34]["verification"]["flag_agrees"]["count"], 1)
        self.assertIn("## Prevention", analyze.markdown(results))


class FakeDevice:
    def __init__(self):
        self.scripts = []

    def screen_size(self):
        return 1000, 2000

    def shell(self, command, timeout=0):
        if command.startswith("getevent"):
            return ('add device 1: /dev/input/event5\n  name: "panel_1"\n'
                    "    ABS_MT_POSITION_X : value 0, min 0, max 999, fuzz 0\n"
                    "    ABS_MT_POSITION_Y : value 0, min 0, max 3999, fuzz 0\n")
        return ""

    def call(self, *args):
        self.scripts.append(Path(args[1]).read_bytes())


class TouchscreenTest(unittest.TestCase):
    def test_pixels_are_scaled_to_the_panel_axes(self):
        screen = Touchscreen(FakeDevice())
        self.assertEqual(screen.path, "/dev/input/event5")
        self.assertEqual(screen._raw(500, 500), (500, 1000))

    def test_taps_are_reproducible_and_stop_on_the_first_error(self):
        first, second = FakeDevice(), FakeDevice()
        for device in (first, second):
            Touchscreen(device).taps(5, (0, 0, 100, 100), seed=3)
        self.assertEqual(first.scripts, second.scripts)
        frames, script = first.scripts
        self.assertTrue(script.startswith(b"set -e\n"))
        events = [fields[2:] for fields in EVENT.iter_unpack(frames)]
        self.assertEqual(events.count((3, 57, -1)), 5)
        # The script's reads cover the blob exactly, frame after frame.
        reads = [(int(skip), int(count)) for skip, count in re.findall(rb"skip=(\d+) count=(\d+)", script)]
        self.assertEqual(reads[0][0], 0)
        self.assertTrue(all(a + n == b for (a, n), (b, _) in zip(reads, reads[1:])))
        self.assertEqual(sum(count for _, count in reads), len(events))


if __name__ == "__main__":
    unittest.main()
