# Experiments

Everything here runs offline against this repository's own apps. Nothing is tested against a game or any
other third-party service.

## Layout

| Path | Contents |
|---|---|
| `harness/` | Scripts that create emulators, run the experiments, analyse the logs, and guide a phone test |
| `data/<run>/api<level>/` | Raw logs, one CSV and one JSON per session, and `meta.json` |
| `EXPERIMENT_PLAN.md`, `PRIOR_ART_REVIEW.md` | Questions, predictions and related work |
| `data/baseline-api37/` | The earlier Android 17 measurements, with the probe app and scripts that made them |
| `results/<run>/` | `summary.md` and `summary.json`, generated from `data/<run>/` |
| `audit/` | The final audit, and a second recomputation of the figures from the raw logs |
| `paper/` | Technical paper, executive summary, recommendations, and the scripts that draw and print them |

`data/e1/` is the run the report uses, `data/f1/` the follow-up on window scope, and `data/r1/` a repeat of `coverage` and `residual` on fresh boots of
Android 16 and 17. Two folders are kept for the record and are not analysed: `data/x1/` is an
aborted first run in which some logs were never written, and `data/p0/` holds timings taken on a draining battery.
Their `NOTE.md` files say what happened.

The apps under test are the modules `detector` (Touch Origin), `injector` (test fixture) and `app` (RapidFire).
Touch Origin was called InputGuard until after the first emulator run, so that run's logs use the old package names. It
was renamed because an unrelated, older repository already uses that name.

## Reproduce

Needs Windows, the Android SDK with the emulator and hardware virtualisation, NDK 27.2 with CMake 3.22.1, JDK 17 or
later, and Python 3.10 or later. No Python packages.

1. Build and test:

   ```
   gradlew test assembleDebug
   python -m unittest discover research/harness
   ```

2. Install the system images `google_apis;x86_64` for API 34, 35, 36 and 37. Images may live in the main SDK or
   under `<lab>/sdk/system-images/`, where `<lab>` is `D:/android-lab` or the `ANDROID_LAB` variable. Allow
   about 10 GB per emulator.

3. Run, check and analyse. The runner boots one emulator at a time; two at once did not fit on the 32 GB computer
   used here.

   ```
   python research/harness/run_experiments.py --run <name> --api 34 35 36 37
   python research/harness/check.py research/data/<name>
   python research/harness/analyze.py research/data/<name> research/results/<name>
   ```

   Keep `<name>` short. Windows paths are limited to 260 characters, and committing from a deep folder may need
   `git -c core.longpaths=true`.

   Keep the computer on mains power, awake and otherwise idle. A sleep or an empty battery stops a run part way,
   and a throttled processor makes timings meaningless. Run `performance` on its own:

   ```
   python research/harness/run_experiments.py --run <name> --api 34 35 36 37 --only performance
   ```

## What the experiments do

| Name | Question |
|---|---|
| `origins` | How is each input source classified? Are touchscreen touches marked while a service is idle? |
| `prevention` | What reaches a protected control under no guard, Android's own protection, and the app's two modes? |
| `tool_and_plain_together` | Does the app's fallback still block when a tool and a non-tool service are both enabled? |
| `accessibility_actions` | Can the control be activated with no touch event at all? |
| `overlay_marking` | How are touchscreen touches marked on an accessibility overlay? |
| `interference` | What happens to a finger and an injected tap that overlap? |
| `performance` | How long does classification take, and how much memory does the app use? |

The experiments of `EXPERIMENT_PLAN.md` are separate and are run by name:

```
python research/harness/run_experiments.py --run <name> --only coverage windows residual
```

| Name | Question |
|---|---|
| `coverage` | Which ways of reading touches does the sensitive-view protection cover? |
| `windows` | How are touchscreen touches marked, by window, enabled service and concurrent injection? |
| `residual` | Does a finger on a protected control survive injection? |

## Follow-up, audit and paper

```
python research/harness/followup.py --run f1 --api 36 37 34 35
python research/harness/followup.py --run f1 --analyze
python research/audit/recompute.py
python research/paper/figures.py
python research/paper/build_pdf.py
```

`followup.py` asks whether a finger is cancelled only when injection reaches the same window. It skips conditions
already stored, so it can be restarted. `build_pdf.py` needs an installed Edge or Chrome.

## Reading the data

- **Touchscreen input on emulators is scripted.** It is written to the kernel touch device, so Android treats it
  as a panel, but its timing and placement say nothing about people. False-alarm figures from emulators therefore
  cover event metadata only, not the timing analyser.
- **Events are not independent.** The tables give counts. `summary.json` keeps intervals computed over events, which
  are narrower than the real uncertainty and should not be quoted.
- Log columns are defined in `detector/src/main/java/dev/touchorigin/EventLog.kt`.
- `meta.json` records the system build, and for each invocation the experiments, the source commit and whether the
  apps or harness had uncommitted changes. It holds no device serial number. A commit that only adds logs or
  documents also changes the recorded commit; compare `app/`, `detector/`, `injector/` and `research/harness/`.

## Galaxy S24 Ultra (SM-S928U1)

This is the one part that needs a person. The sections can be run separately; allow about 45 minutes for all of
them. The sections were rehearsed on the Android 16 emulator and then run on a Galaxy S24 Ultra on 7 December 2026
(`data/s24u-1/`, `results/s24u-1/`). The assistive tools were skipped. `data/x2/` and `data/x3/` hold two sliding
attempts that missed the injection and are not analysed.

| Section | Your part |
|---|---|
| `baseline` | Tapping the target, RapidFire rounds |
| `coverage` | About 10 taps on each of 8 screens |
| `windows` | About 10 taps on each of 14 screens |
| `residual` | Sliding a finger while the phone taps elsewhere |
| `assistive` | Turning on TalkBack, Switch Access, Voice Access or Assistant menu yourself; each can be skipped |

Before you start:

1. Turn on Developer options (tap Build number seven times) and USB debugging.
2. If Samsung **Auto Blocker** is on, it can block USB commands and installs. Turn it off for the test and back
   on afterwards.
3. Connect the phone, accept the debugging prompt, and check that `adb devices` shows one device.
4. Close games and banking apps. Some of them react to enabled accessibility services.
5. Build the apps with `gradlew assembleDebug`.
6. Turn on Do Not Disturb and set a long screen timeout. The test services tap the screen by themselves, so do
   not leave a test screen while they are doing so.

Then:

```
python research/harness/run_device.py --run s24u-1
python research/harness/run_device.py --run s24u-1 --only coverage assistive
python research/harness/analyze.py research/data/s24u-1 research/results/s24u-1
```

A rehearsal on an emulator takes the same options: `--dry-run --serial emulator-5564`.

The script checks the model number and asks before changing anything. It keeps your own accessibility services
enabled, adds the test services only while a step needs them, and restores the original list at the end. If the
script is interrupted, run `python research/harness/run_device.py --restore`. An installed RapidFire is used as it
is. Run summaries name only the test services; any other gesture service is recorded as "other", with whether it
declares itself an accessibility tool. Turn USB debugging off, and Auto Blocker on, when you are done.
