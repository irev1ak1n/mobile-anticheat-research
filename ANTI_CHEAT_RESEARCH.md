# Detecting accessibility-based auto-fire on Android

A case study of RapidFire, an overlay trigger that injects repeated taps through an accessibility service. Source references are to commit `6bab6b8`. Measurements were taken on 6 December 2026.

## 1. Executive summary

RapidFire is detectable by an ordinary foreground app. No root access, special permission or statistical model is needed.

- **Android labels the taps.** All 15,916 injected events recorded by an unprivileged test app carried the accessibility flag `0x800`, device ID `-1` and tool type `UNKNOWN`. None of the 406 events from the emulator's touchscreen did.
- **The label can be authenticated.** `InputManager.verifyInputEvent()` confirmed the flag and device ID for all 361 injected DOWN and UP events checked.
- **The service is visible.** The test app could list the enabled service and its gesture capability, even when Android hid the RapidFire package from it.
- **The taps can be blocked.** Marking the receiving view as accessibility-data-sensitive blocked every injected tap on the Android 17 emulator (0 delivered, against 364 without it). Real touches still arrived.
- **Timing is a weaker, secondary signal.** The event timestamps are machine-regular, but no human baseline was collected, so this report makes no measured claim about separating RapidFire from skilled players by timing alone.

**Main recommendation:** prefer blocking injected taps on the fire control over banning accounts. If enforcement is needed, require several independent signals. Accessibility services are legitimate, and on Android 15 the `0x800` flag alone can also appear on real touches (section 6.1).

**Main limitation:** nothing was tested in PUBG Mobile, on a Samsung device, or on a running Android 15 or 16 system. What PUBG Mobile's anti-cheat collects today is unknown.

### Evidence labels

| Label | Meaning |
|---|---|
| **[Code]** | Verified fact: read directly in this repository |
| **[AOSP]** | Verified in public Android source; assumes the device vendor has not changed it |
| **[Measured]** | Experimental finding: observed on the Android 17 emulator described in section 7 |
| **[Documented]** | Stated in official documentation |
| **[Hypothesis]** | Untested |

## 2. Architecture and input pipeline

Kotlin paths are relative to `app/src/main/java/dev/rapidfire/`.

### 2.1 Components

| Component | Role | Reference |
|---|---|---|
| `FireService` | Accessibility service; hosts everything on an `rf-input` thread at `URGENT_DISPLAY` priority | `FireService.kt:38-65`, `onServiceConnected` |
| `TriggerOverlay` | Turns touches on the trigger into start and stop | `overlay/TriggerOverlay.kt:170-199`, `onTriggerTouch`, `onHoldTouch` |
| `OverlayWindow` | Creates `TYPE_ACCESSIBILITY_OVERLAY` windows | `overlay/OverlayWindow.kt:82-97`, `createLayoutParams` |
| `TapEngine` | Builds, dispatches and chains gestures | `engine/TapEngine.kt:93-156` |
| Service configuration | `canPerformGestures="true"`, `isAccessibilityTool="false"` | `app/src/main/res/xml/accessibility_service_config.xml:4,7` |
| Manifest | Exported service guarded by `BIND_ACCESSIBILITY_SERVICE` | `app/src/main/AndroidManifest.xml:19-30` |

The manifest requests no permissions, not even internet access or `SYSTEM_ALERT_WINDOW`. The build declares no third-party libraries. The service handles no accessibility events (`FireService.kt:79`) and cannot read window content. **[Code]**

It does not use root, `/dev/uinput`, shell injection, hooking or game memory access. **[Code]**

### 2.2 From finger to injected tap

```text
finger on trigger overlay
  -> TriggerOverlay.onHoldTouch          app, rf-input thread
  -> TapEngine.dispatchNextGesture       1 to 20 taps per gesture
  -> AccessibilityService.dispatchGesture
  -> MotionEventInjector                 system_server, schedules each DOWN and UP
  -> InputDispatcher                     adds the accessibility flag
  -> foreground app's window
```

1. `startFiring` calls `TapEngine.start`, which dispatches immediately (`overlay/TriggerOverlay.kt:95-100`, `engine/TapEngine.kt:68-74`).
2. `gestureOf` creates each tap as a stroke starting at `index * periodMs` and lasting `pressMs` (`engine/TapEngine.kt:152-156`).
3. Android schedules the individual events. The app communicates once per gesture, not once per tap.
4. The next gesture is sent only after the previous result arrives (`engine/TapEngine.kt:123-143`).
5. On release, `stop` cancels the taps still pending (`engine/TapEngine.kt:76-91`).

When the tap point is under the trigger, `updateTouchableRegion` cuts a 3 x 3 pixel hole in the overlay's touch area so taps reach the app below (`overlay/TriggerOverlay.kt:158-168`). **[Code]**

## 3. Confirmed findings

### F1. Injected taps carry explicit system markers

| Property | Injected (15,916 events) | Emulator touchscreen (406 events) |
|---|---|---|
| Flag `0x800` | Always set | Never set |
| `getDeviceId()` | `-1` (virtual) | `4` (touchscreen) |
| `getToolType()` | `0` (unknown) | `1` (finger) |
| `getSource()` | `0x1002` | `0x5002` |
| `getPressure()` / `getSize()` | `1.0` / `1.0` | `0.39` / near 0 |
| `getTouchMajor()` | `0.0` | `0.31` |
| X / Y precision | `1.0` / `1.0` | `30.34` / `14.00` |

**[Measured]** Pressure, size, contact area, source and precision for real touches depend on the hardware; the emulator's values should not be used as thresholds.

The injected values come from Android, not RapidFire. Android 15 and 16 hard-code the unknown tool type, pressure and size of 1.0, precision of 1 and the virtual device ID in `MotionEventInjector.java` (lines 484-494 and 520-530). `InputDispatcher.cpp` adds the flag (lines 4882 and 4879); its comment says this is "to allow apps to distinguish them". **[AOSP]**

RapidFire relies on the same marker to recognise its own taps (`engine/MotionEvents.kt:6-7`, `isInjected`). **[Code]**

### F2. The markers can be authenticated

`InputManager.verifyInputEvent()` returned a verified event for 361 of 361 injected DOWN and UP events, with device ID `-1` and flag `0x800` set. For 402 of 402 touchscreen events it returned device ID `4` with the flag clear. **[Measured]**

Android 15 and 16 include this flag in the signed subset (`Input.h`, `VERIFIED_MOTION_EVENT_FLAGS`, lines 127 and 142). **[AOSP]** A `null` result is not evidence of cheating: the API documentation says verification can fail during normal operation. **[Documented]**

### F3. The enabled service is visible without permissions

| Query from the test app | No `<queries>` entry | With accessibility `<queries>` |
|---|---|---|
| `getEnabledAccessibilityServiceList()` | `dev.rapidfire/.FireService`, gestures allowed, not an accessibility tool | Same |
| `Settings.Secure` enabled-services string | Contains the service | Contains the service |
| `getPackageInfo("dev.rapidfire")` | Not found | Found |

**[Measured]** The Android 15 and 16 implementations of `getEnabledAccessibilityServiceList` contain no package-visibility filter (`AccessibilityManagerService.java`, from lines 1339 and 1493). **[AOSP]**

This shows capability, not use. An enabled service may never touch the game.

### F4. Event timestamps follow an exact grid

`pressMs`, `intervalMs` and the stroke offsets are whole milliseconds with no variation (`settings/TriggerSettings.kt:31`, `engine/TapEngine.kt:152-156`). **[Code]**

| Setting (press / period) | Taps | Intervals exactly on period | Event press SD | Delivered interval SD |
|---|---|---|---|---|
| Max (1 / 2 ms) | 4,776 | 95.2% | 0 ms | 1.36 ms |
| Game 120 Hz (8 / 17 ms) | 1,173 | 95.1% | 0 ms | 2.64 ms |
| Game 60 Hz (17 / 34 ms) | 588 | 95.1% | 0 ms | 3.03 ms |
| Custom (20 / 100 ms) | 600 | 95.2% | 0 ms | 3.50 ms |

**[Measured]** SD is standard deviation. Every completed tap had exactly the configured press duration.

All 15,916 injected events had timestamps on a whole millisecond. None of the 404 touchscreen events other than cancellations did. Two system-generated `ACTION_CANCEL` events did, so cancellations must be excluded from this test. **[Measured]**

Use event time, not arrival time. Delivery adds several milliseconds of noise: at the 120 Hz setting only 56% of *arrival* intervals were within 1 ms of the period.

### F5. Batching leaves a repeating pattern

Automatic mode doubles the batch after each success: 1, 2, 4, 8, 16, then 20 (`engine/TapEngine.kt:133-135`). A small extra delay can appear between batches because the next one waits for a result. The batch size is kept between sessions until the service restarts. **[Code]**

- The first session showed runs of 1, 2, 4, 8, 16 and then 20 taps.
- At the three slower settings, all 116 completed runs were exactly 20 taps long.
- The delay between batches was typically 2-3 ms longer than the period, ranging from 1 to 10 ms at those settings.

**[Measured]** The 95% figure in F4 follows from this: 19 of every 20 intervals are inside a batch.

This pattern is specific to the current implementation and automatic setting. On Android 15, real finger movement cancels pending injected events, so shorter and irregular runs are expected there. **[AOSP]** for the cancellation, **[Hypothesis]** for the resulting pattern.

### F6. Coordinates never vary

Each session used one whole-pixel coordinate, with no `ACTION_MOVE` events and pointer ID 0 throughout. **[Measured]** The path is a single point (`engine/TapEngine.kt:170`), calculated from rounded window positions (`overlay/TriggerOverlay.kt:138-152`). **[Code]**

### F7. Injected taps cancel the player's other touches

| Scenario | Result in the test app |
|---|---|
| Finger already held, trigger then pressed | Finger received `ACTION_CANCEL` 1.1 ms before the first injected tap |
| Trigger held, second finger then pressed | Finger received `ACTION_CANCEL` 5.7 ms after touching |

**[Measured]**, one run each. The cancelled finger produced no further events even though it stayed down and moved. A repeated pattern of real-touch cancellation followed at once by a virtual-device tap is therefore a useful corroborating signal. Cancellation alone is common and proves nothing.

### F8. The overlay is not revealed by the obscured-touch flag

Touches beside the overlay had no obscured flag, with or without the service running. **[Measured]** Android also lists accessibility windows among the trusted windows exempt from its untrusted-touch blocking. **[Documented]** ([Android 12 behaviour changes](https://developer.android.com/about/versions/12/behavior-changes-all)) `filterTouchesWhenObscured` should therefore not be relied on here. A real touch passing directly through the overlay was not tested.

## 4. Observable fingerprints

| Signal | Scope | Who can see it |
|---|---|---|
| Flag `0x800`, device ID, tool type | Any accessibility-injected gesture | The app receiving the touch |
| Verified flag and device ID | Any accessibility-injected gesture | The app receiving the touch |
| Enabled service with gesture capability | Any such service, used or not | Any app |
| Whole-millisecond event times | Android's gesture injector | The app receiving the touch |
| Constant press, period and coordinate | Simple auto-clickers | The app receiving the touch |
| Runs of 20, or 1-2-4-8-16-20 | RapidFire in automatic mode | The app receiving the touch |
| Touch cancelled before a virtual tap | Injection during multi-touch | The app receiving the touch |
| Package name, service name | RapidFire builds with unchanged names | Any app, subject to F3 |

An ordinary app cannot see RapidFire's threads, its calls to `dispatchGesture`, its settings or touches sent to its overlay. Those need system privileges.

**Native games.** The NDK exposes `AMotionEvent_getFlags`, `AInputEvent_getDeviceId`, `AMotionEvent_getToolType` and `AMotionEvent_getEventTime`, so a native engine can read the main markers. `AInputEvent_toJava`, needed to pass a native event to `verifyInputEvent`, was added in API 35 (`include/android/input.h`). **[AOSP]** The native path was not run. Whether PUBG Mobile's input layer keeps these fields is unknown.

## 5. Detection and prevention options

### 5.1 Block injected taps on the fire control

`View.setAccessibilityDataSensitive(ACCESSIBILITY_DATA_SENSITIVE_YES)` is a public API. In Android 16 source, such a view drops touches from services that do not declare themselves accessibility tools (`View.java:16674`, `onFilterTouchEventForSecurity`). The check depends on a platform flag and is absent from the Android 15 source. **[AOSP]**

| Run | Normal view: injected taps | Sensitive view: injected taps | Real touch delivered |
|---|---|---|---|
| 1 | 121 | 0 | Yes, both |
| 2 | 122 | 0 | Yes, both |
| 3 | 121 | 0 | Yes, both |

**[Measured]** on Android 17, with one real touch per view per run.

Limits:

- It works in Android's view dispatch. A game that reads a native input queue directly may bypass it and would need its own check.
- It also hides the view's content from services that are not declared accessibility tools.
- The tool declaration is made by the service itself, so this is a policy boundary rather than proof of purpose.

### 5.2 Classify each tap

On API 30 and later, for taps on the fire control only:

1. Record tool type, device ID, flags and event time.
2. Verify a sample of DOWN events with `verifyInputEvent()`, away from latency-critical code.
3. Treat a tap as *injected* only if it has flag `0x800`, a virtual device ID **and** an unknown tool type.
4. Send per-match counts to the server, not raw touch logs.

The flag constant is hidden in the Android 15 and 16 SDKs, although `getFlags()` is public. Confirm its behaviour on each supported version.

### 5.3 Play Integrity app access risk

Google's optional `appAccessRiskVerdict` can report `KNOWN_CONTROLLING` or `UNKNOWN_CONTROLLING` when a running app could control the device. `UNKNOWN` covers apps that were not installed by Google Play or preloaded. Verified accessibility services are excluded. **[Documented]** ([Integrity verdicts](https://developer.android.com/google/play/integrity/verdicts))

A sideloaded RapidFire would be expected to produce `UNKNOWN_CONTROLLING`. **[Hypothesis]** It was not tested, and the verdict shows capability rather than use.

### 5.4 Behavioural analysis

Useful features are the share of intervals equal to the most common value, press-duration variance, coordinate variance, run lengths between off-grid gaps, and cancellations followed by virtual taps. These suit triage and review, not automatic bans, until validated against real players.

## 6. Confidence and false positives

Ratings are engineering judgements based on the evidence above, not measured field accuracy.

| Signal | Shows injection? | False-positive risk | Suitable use |
|---|---|---|---|
| Flag, virtual device and unknown tool together | High | Legitimate accessibility input | Block or neutralise; corroborate before enforcement |
| Same, verified by the system | Very high | Legitimate accessibility input | Strongest single item of evidence |
| Flag `0x800` alone | Medium; unsafe on Android 15 | High for accessibility users | Never alone |
| Enabled gesture service | Low; capability only | High | Context |
| Whole-millisecond timestamps | Medium to high | Unknown across touch hardware | Corroboration |
| Exact period and press | Medium | Unknown; needs a human baseline | Corroboration |
| RapidFire batch pattern | High for this version | Probably low; untested | Tool attribution |
| Tap rate alone | Low | High | Never alone |
| Package name | Low | Low | Context |

### 6.1 The Android 15 flag problem

In Android 15 source, `MotionEventInjector.onMotionEvent` adds the accessibility marker to **real** events that pass through it (`MotionEventInjector.java:117-139`). The injector is active whenever an enabled service can perform gestures (`AccessibilityManagerService.java:2958-2959`). A person using their own finger while such a service is enabled could therefore produce flagged events. Android 16 retains this path when certain platform flags are off. **[AOSP]**

The Android 17 emulator did not do this: 0 of 200 real events were flagged while RapidFire was enabled. **[Measured]** Device ID and tool type should still separate the two cases on Android 15, because real events are passed on with their original values. That needs testing on a device.

### 6.2 Legitimate sources to protect

| Source | Expected appearance | Status |
|---|---|---|
| Passive capacitive triggers | A normal finger on the real touchscreen | **[Hypothesis]** |
| Electronic triggers that tap automatically | Real touchscreen metadata with regular timing; only behaviour could reveal them | **[Hypothesis]** |
| Phones with built-in trigger mapping | Depends on the manufacturer | **[Hypothesis]** |
| Skilled players | Real metadata; fast, but with variable press, position and timing | **[Hypothesis]** |
| Switch Access, Voice Access and similar | May share the injected markers; Android 16 can add a separate tool flag, `0x1000` | **[AOSP]** for the flag |
| 60, 120 or 144 Hz displays | May affect delivery and movement batching; event time is the safer basis | **[Hypothesis]** beyond 60 Hz |

### 6.3 Why small error rates matter

Suppose 1% of players use injection, a detector catches 99% of them, and it wrongly flags 0.1% of everyone else. About 9% of flagged players would be innocent. This is an illustration, not an estimate for any game.

## 7. Experimental methodology

### 7.1 What was run

- **Device:** Android 17 (API 37) Google APIs x86_64 emulator, 1080 x 2340, 60 Hz.
- **Trigger:** debug build of commit `6bab6b8`, hold mode, tap point under the trigger, automatic batching.
- **Receiver:** a separate app with no permissions that logged every `MotionEvent` (appendix A). One variant added a `<queries>` entry.
- **Trigger input:** a kernel-level touch written to the emulator's touchscreen with `sendevent`, held for 10 s (Max), 20 s (both game presets) or 60 s (custom).
- **Control input:** 100 scripted touches with the service on and 100 with it off, also through `sendevent`.

The control shows how Android reports **touchscreen hardware**. It is scripted, so it says nothing about **human timing**. Events within a session are also not independent samples, so the counts above should not be read as a population error rate.

### 7.2 Existing diagnostics

`TouchPadView.onTouchEvent` records arrival and event times (`diagnostics/TouchPadView.kt:33-44`), and `DiagnosticsReport` summarises intervals, rate, lag and cancellations (`diagnostics/DiagnosticsReport.kt`). `BenchmarkActivity` in the debug build allows scripted settings. The repository has no automated tests.

The diagnostics screen is not sufficient for this research: it runs inside RapidFire's own process, discards flags, device ID, pressure and coordinates, and exports only summaries.

### 7.3 Proposed human comparison

Run everything in the offline receiver app. No competitive game is needed.

| Item | Design |
|---|---|
| Participants | 30 or more for a pilot, including at least 10 experienced mobile shooter players; informed consent |
| Conditions | Natural tapping, fastest tapping, two-thumb play, passive trigger, electronic trigger, accessibility tool, RapidFire at four settings |
| Devices | Android 14 to 17, at least three manufacturers including Samsung, at 60 and 120 Hz |
| Trials | Ten 10-second trials per condition, in random order with rests |
| Metadata | Flags, device ID, tool type, source, pressure, size, contact axes, verification result |
| Timing | Event-time interval and press duration; arrival time recorded separately |

**Analysis**

1. Fix the features and thresholds before opening the test data.
2. Split by participant *and* device, so nobody appears in both training and test sets.
3. Compare distributions with effect sizes, plus Kolmogorov-Smirnov or Anderson-Darling tests adjusted for repeated measures. Ordinary p-values on thousands of taps from one person are misleading.
4. Test periodicity with autocorrelation and the share of intervals equal to the mode.
5. Report false positives per player and per session, with confidence intervals from participant-level bootstrapping.
6. Report accessibility users and electronic-trigger users separately.

**Sample size.** With zero false positives in *n* independent players, the 95% upper bound is about 3 / *n*. Showing a rate below 0.1% needs about 3,000 players, and below 0.01% about 30,000. A 30-person pilot can guide feature choice but cannot justify automatic bans.

Published work offers a starting point: a study of 1,519 adults measured tapping rate, button-down time and inter-tap variability ([Hubel et al., 2013](https://pubmed.ncbi.nlm.nih.gov/24175464/)). It used a tapping test, not touchscreen games, so it does not replace this experiment.

### 7.4 Priority follow-ups

1. Repeat F1 to F7 on a Galaxy S24 Ultra (SM-S928U1) with its current One UI release.
2. On Android 15, record real touches with a gesture-capable service enabled but idle. This tests the false-positive risk in section 6.1.
3. Repeat section 5.1 on Android 16, with both a view-based and a native receiver.
4. Request a Play Integrity app access risk verdict with RapidFire enabled and disabled.

## 8. Android behaviour by version

Read from the `android14-release` to `android17-release` branches of [frameworks/base](https://android.googlesource.com/platform/frameworks/base/) and [frameworks/native](https://android.googlesource.com/platform/frameworks/native/) on 6 December 2026. Numbers are line numbers in those files and may move. Manufacturers can change any of this. **[AOSP]** throughout.

`MEI` is `MotionEventInjector.java`, `AMS` is `AccessibilityManagerService.java`.

| Behaviour | 14 | 15 | 16 | 17 |
|---|---|---|---|---|
| Injected events have unknown tool type and pressure, size and precision of 1 (MEI) | 484-493 | 484-493 | 520-529 | 504-513 |
| Device ID of injected events | virtual keyboard constant (-1) | same | same | virtual touchscreen constant |
| Accessibility flag `0x800` added (`InputDispatcher.cpp`) | 4599 | 4882 | 4879 | 5049 |
| Tool flag `0x1000` | none | none | 4883, only if a platform flag is on | 5053 |
| Real touches passing through the injector (MEI `onMotionEvent`) | pending injection cancelled, **real event flagged** (118-139) | same | depends on two platform flags (121-152) | passed on unmodified (122-142) |
| `0x800` is part of the signed subset (`Input.h`); `0x1000` is not | 112-113 | 127-128 | 142-143 | 257-260 |
| Sensitive view drops non-tool injected touches (`View.onFilterTouchEventForSecurity`) | no (15699) | no (16484) | only if a platform flag is on (16674) | yes (17031) |
| Cancellation of an injected gesture is marked tool-originated, whoever injected it (MEI) | no tool flag | no tool flag | only if a platform flag is on (349-362) | yes (336-346) |
| Enabled services listed without package-visibility filtering (AMS) | 1274 | 1339 | 1493 | 1824 |
| Injector active while a gesture-capable service is enabled (AMS) | 2590 | 2959 | 3166 | 3617 |

Further points:

- On Android 17, `View.dispatchTouchEvent` (16932) applies the filter before any touch listener and reports a dropped event as not handled.
- A view is sensitive if it says so, if it sets `filterTouchesWhenObscured`, or if its parent is sensitive (`View.calculateAccessibilityDataSensitive`, 16184 on Android 17).
- `ViewRootImpl` offers an event to a window's native input queue before the view hierarchy (Android 17: 8510-8540), and `NativeActivity` takes that queue (`NativeActivity.java:133-134`). The view filter therefore should not protect input that native code reads from the queue.
- On Android 14, `InputDispatcher.cpp` cancels one device's gesture when another device touches the same window (around 2672-2698). The same code was not found in the later branches.
- The NDK exposes device ID, flags and tool type (`android/input.h`); converting a native event for verification needs API 35.

## 9. Prior work and novelty

The full comparison, with how closely each source was read, is in [research/PRIOR_ART_REVIEW.md](research/PRIOR_ART_REVIEW.md). In short:

| Finding here | Earlier work | Status |
|---|---|---|
| Accessibility flag, virtual device and unknown tool type mark injected taps | [Alibaba Cloud, 2026](https://www.alibabacloud.com/blog/when-ai-agents-take-over-phones-how-to-monitor-on-mobile-devices_603012); [e-Garcia/botlab](https://github.com/e-Garcia/botlab); a comment in AOSP itself | Replication |
| Gesture-capable services are visible to any app | Same two | Replication |
| Constant timing and position reveal simple auto-clickers | [Kim and Lee, 2015](https://koreascience.or.kr/article/JAKO201533678768401.page); [Wong and Yiu, 2019](https://isyou.info/jowua/papers/jowua-v10n3-4.pdf); [iCreate-Impact/InputGuard](https://github.com/iCreate-Impact/InputGuard) | Replication |
| Injected gestures cancel the user's touches | [`dispatchGesture` reference](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService) | Confirmation of documented behaviour |
| Sensitive views reject non-tool injected touches | [Google, December 2025](https://android-developers.googleblog.com/2025/12/enhancing-android-security-stop-malware.html) | Confirmation of documented behaviour |
| Real touches can carry the same markers | [A third-party Android 13 log](https://github.com/ccch1mneyyy/dsh-Go/issues/296) | Reported before, anecdotally |

Possible contributions are measurements, not mechanisms: which game input paths the platform protection covers, when legitimate input is marked, what blocking does to the player and to assistive tools, and how the cancel events of an injected gesture are labelled. For each, the accurate statement is **not found in a targeted search**. No citation chasing, database search or patent search was done, so none should be called new.

Behaviour-only detection should not be presented as a fallback: a [2026 preprint](https://arxiv.org/abs/2608.30038) reports that behavioural detectors often accept input from a privileged executor (abstract only read).

## 10. What is publicly known about PUBG Mobile's anti-cheat

| Source | What it says |
|---|---|
| [Device ban announcement, 2021](https://www.pubgmobile.com/webplat/info/news_version3/35372/60662/60663/60724/60725/60727/m22521/202112/906608.shtml) | A device on which the system finds cheating is permanently banned |
| [Anti-cheating notice, 2020](https://www.pubgmobile.com/webplat/info/news_version3/35372/57705/57706/57821/57822/57823/m22591/202009/870829.shtml) | A modified Android client was detected by static and dynamic analysis, and its users were banned |
| [Weekly ban report on X](https://x.com/PUBGMOBILE/status/2012404522002604414) | Counts of banned accounts and devices (seen as a search excerpt only) |
| [Tencent ACE documentation](https://www.tencentcloud.com/document/product/1018/30303), updated June 2026 | Tencent's commercial product detects modifiers, speed hacks, virtual environments and debugging, and hardens game files |

None of these mentions accessibility services, injected touches, auto-clickers or touch triggers. The ACE pages do not say what PUBG Mobile uses. A targeted search found no official statement on how PUBG Mobile treats input automation; this says nothing about what it detects.

## 11. Evidence index

| Finding | Repository evidence | Android evidence |
|---|---|---|
| F1 markers | `engine/MotionEvents.kt:6-7` | `MotionEventInjector.java:484-494` (15), `520-530` (16); `InputDispatcher.cpp:4882` (15), `4879` (16) |
| F2 verification | None; platform behaviour | `Input.h:127-128` (15), `142-143` (16); `VerifiedMotionEvent.java:120-130` |
| F3 visibility | `accessibility_service_config.xml:4,7`; `AndroidManifest.xml:19-30` | `AccessibilityManagerService.java:1339` (15), `1493` (16) |
| F4 timing | `TapEngine.kt:152-156`; `TriggerSettings.kt:31`; `MainActivity.kt:108-110` | `MotionEventInjector.java:217-233` (15), `243-260` (16) |
| F5 batching | `TapEngine.kt:93-143` | None; app behaviour |
| F6 coordinates | `TapEngine.kt:170`; `TriggerOverlay.kt:138-152` | None; app behaviour |
| F7 cancellation | `TouchPadView.kt:55-63` counts it | Measured only |
| F8 overlay | `OverlayWindow.kt:82-97` | Measured only |
| Blocking | None; not used by the app | `View.java:16674` (16) |

Android line numbers refer to the `android15-release` and `android16-release` branches as read on 6 December 2026, and may move. Sources: [frameworks/base](https://android.googlesource.com/platform/frameworks/base/) and [frameworks/native](https://android.googlesource.com/platform/frameworks/native/).

Raw event logs are not included in the repository. Appendix A describes how to regenerate them.

## 12. Technical limitations

- One emulator and one Android version were measured. Samsung may change any of this behaviour.
- Android 15 and 16 conclusions come from reading source. The state of platform flags on retail devices is unknown.
- There is no human data, physical-trigger data or accessibility-tool data.
- Touch interference was measured once per scenario.
- PUBG Mobile was not installed, run, inspected or reverse engineered. Its engine, telemetry and current detections are outside the evidence.
- The markers apply to input injected through accessibility services. Other methods need separate study.
- Any client-side check can be tampered with on a compromised device, so results should be combined with server-side evidence and device integrity.

## 13. Responsible disclosure

This is **not a vulnerability in PUBG Mobile**. RapidFire uses a documented Android API, and no game protection was tested or bypassed. The report is best submitted as detection and hardening advice.

### Recommendations for the game's developer

1. **Block first.** Ignore or neutralise non-tool injected taps on the fire control, using the platform protection where the input path supports it.
2. **Keep the metadata.** Make sure the engine's input layer preserves flags, device ID, tool type and event time.
3. **Combine signals.** Require verified injection, sustained use on the fire control and gameplay relevance before any penalty.
4. **Protect accessibility users.** Never penalise an enabled service by itself. Offer an appeal route and test with assistive-technology users.
5. **Roll out in stages.** Log only, then measure false positives, then block, and consider penalties last.
6. **Limit data.** Collect aggregate features for the fire control, not full touch histories or lists of installed services.

### Submission

- Confirm the right recipient first. Tencent publishes a [security response policy](https://en.security.tencent.com/policy), and PUBG has a [HackerOne policy page](https://hackerone.com/pubg/policy_versions). This research did not confirm that either accepts anti-cheat reports for PUBG Mobile; in-game customer support can be asked for the correct contact.
- Include this report, the commit, the receiver source and fresh logs from a physical device.
- Do not test in live matches or on other people's accounts.
- Agree a publication date with the recipient before sharing the report publicly.

## Appendix A. Reproducing the measurements

Create an app with no permissions and use this view as its whole content. Write the rows to a file in `onPause`.

```kotlin
class ProbeView(context: Context) : View(context) {
    private val inputManager = context.getSystemService(InputManager::class.java)
    val rows = mutableListOf<String>()

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val deliveredNs = System.nanoTime()
        val index = event.actionIndex
        val action = event.actionMasked
        val verified = if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_UP) {
            inputManager.verifyInputEvent(event) as? VerifiedMotionEvent
        } else {
            null
        }
        rows += listOf(
            deliveredNs, event.eventTimeNanos, MotionEvent.actionToString(action),
            event.getPointerId(index), event.getToolType(index), event.deviceId, event.source, event.flags,
            event.getX(index), event.getY(index), event.getPressure(index), event.getSize(index),
            event.getTouchMajor(index), event.xPrecision, event.yPrecision,
            verified?.deviceId, verified?.getFlag(0x800),
        ).joinToString(",")
        return true
    }
}
```

`verifyInputEvent` is a blocking system call. Turn it off for the timing runs, as was done here.

1. Install the RapidFire debug build and enable its accessibility service.
2. Choose the settings, for example:

   ```shell
   adb shell am start -n dev.rapidfire/.benchmark.BenchmarkActivity --ei mode 0 --ei pressMs 8 --ei intervalMs 17 --ei batch 0 --ez customTarget false
   ```

3. Open the probe app and hold the trigger, touching it away from its exact centre. Release, leave the app and collect the log.
4. Repeat with ordinary touches, with the service on and off.
5. For the blocking test, call `setAccessibilityDataSensitive(View.ACCESSIBILITY_DATA_SENSITIVE_YES)` on the view.
6. For F3, log `AccessibilityManager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)`.

Do not capture the screen with `uiautomator` during a run: it temporarily suspends accessibility services.

**Calculations.** Intervals are differences between consecutive DOWN event times. Press duration is UP minus DOWN event time. A run ends at any interval that differs from the configured period. The final, incomplete run of each session is excluded.
