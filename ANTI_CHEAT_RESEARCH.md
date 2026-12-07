# Detecting and blocking accessibility-based auto-fire on Android

A case study of RapidFire, an overlay trigger that injects repeated taps through an accessibility service. It is measured with Touch Origin, a separate offline detector written for this study, on Android 14 to 17 emulators and one Galaxy S24 Ultra on 7 December 2026.

## 1. Executive summary

- **Android labels injected taps, and the label held on all four versions.** The accessibility flag together with an unknown tool type matched every accessibility-injected touch-down (1,476 to 2,821 per version) and none of 400 scripted touchscreen touch-downs per version. These markers are set by the platform, so this shows consistent platform behaviour on these images, not detector skill against an adversary.
- **The flag alone is unsafe on Android 14 and 15.** While any gesture-capable service was enabled, even idle, every recorded touchscreen event carried the accessibility flag: all 300 touch-downs recorded with a service enabled, and none of the 100 recorded without one. On Android 16 and 17 none were.
- **Android's own protection works from Android 16, with gaps.** Marking a view as accessibility-data-sensitive stopped non-tool injected taps on 16 and 17 and did nothing to injected touches on 14 and 15. Taps still reached an `Activity.dispatchTouchEvent` override, parent and Activity fallback handlers, and native code reading the input queue.
- **Blocking a tap does not undo its side effect.** On Android 16 and 17 a blocked injected tap still cancelled the player's own finger on the same window whenever it landed while the finger was down.
- **Touch checks do not see everything.** A service can activate a control without any touch event. The app's touch filter did not stop that; Android's protection stopped it for non-tool services on all four versions.
- **Declared accessibility tools pass.** Both Android's protection and the detector's blocking of untrusted injection trust a service that declares itself a tool. The declaration is made by the service.
- **A real phone agreed with the Android 16 emulator** on every check it ran: markers, protection by input path, blocking and cancelled finger touches. It was one Galaxy S24 Ultra, one person, mostly one session per condition ([phone results](#galaxy-s24-ultra-android-16-phone)).

**Main recommendation:** block non-tool injected taps on the fire control, and check every path your input actually takes. Never penalise on the flag alone or on an enabled service alone.

**Main limitations:** mostly emulators with scripted touches, one phone used by one person, no assistive technology, no game engine. Nothing was tested in PUBG Mobile, and what its anti-cheat collects today is unknown.

### Evidence labels

| Label | Meaning |
|---|---|
| **[Code]** | Read directly in this repository |
| **[AOSP]** | Read in public Android source; assumes the device vendor has not changed it |
| **[Measured]** | Observed in emulator run `e1` (section 7) |
| **[Phone]** | Observed in the Galaxy S24 Ultra run `s24u-1` |
| **[Earlier run]** | Observed in the first Android 17 measurements (`research/data/baseline-api37/`) |
| **[Documented]** | Stated in official documentation |
| **[Hypothesis]** | Untested |

## 2. Architecture and input pipeline

Kotlin paths are relative to `app/src/main/java/dev/rapidfire/`. Line numbers refer to commit `6bab6b8`.

### 2.1 Components

| Component | Role | Reference |
|---|---|---|
| `FireService` | Accessibility service; hosts everything on an `rf-input` thread at `URGENT_DISPLAY` priority | `FireService.kt:38-65`, `onServiceConnected` |
| `TriggerOverlay` | Turns touches on the trigger into start and stop | `overlay/TriggerOverlay.kt:170-199`, `onTriggerTouch`, `onHoldTouch` |
| `OverlayWindow` | Creates `TYPE_ACCESSIBILITY_OVERLAY` windows | `overlay/OverlayWindow.kt:82-97`, `createLayoutParams` |
| `TapEngine` | Builds, dispatches and chains gestures | `engine/TapEngine.kt:93-156` |
| Service configuration | `canPerformGestures="true"`, `isAccessibilityTool="false"` | `app/src/main/res/xml/accessibility_service_config.xml:4,7` |
| Manifest | Exported service guarded by `BIND_ACCESSIBILITY_SERVICE` | `app/src/main/AndroidManifest.xml:19-30` |

The manifest requests no permissions, not even internet access or `SYSTEM_ALERT_WINDOW`. The build declares no third-party libraries. The service handles no accessibility events (`FireService.kt:79`) and cannot read window content. It does not use root, `/dev/uinput`, shell injection, hooking or game memory access. **[Code]**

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

### 2.3 The detector

Touch Origin (`detector/`) is a separate app with no permissions and no network access. It classifies each touch (`core/Origin.kt`), can block (`core/BlockPolicy.kt`), measures timing regularity (`core/TimingAnalyzer.kt`) and logs every event. **[Code]**

| Origin | Rule |
|---|---|
| Accessibility service | Flag `0x800` and unknown tool type |
| Accessibility tool | The same plus flag `0x1000`, except on cancel events |
| Flagged hardware | Flag `0x800` with a real tool type; not treated as injection |
| Virtual device | Device ID `-1` without the flag, for example `adb shell input` |
| Hardware | None of the above |

| Mode | Blocks |
|---|---|
| Observe | Nothing |
| Block untrusted accessibility | Non-tool injected touches. Where the tool flag is absent, injection is trusted only if every enabled gesture service declares itself a tool |
| Block all synthetic | All accessibility and virtual-device touches |

## 3. Findings

Counts are touch-downs unless stated. Events within one session are not independent, so no figure here is a population error rate.

### F1. Injected taps carry system markers **[Measured]**

| Property | Injected through accessibility | Emulator touchscreen | `adb shell input` |
|---|---|---|---|
| Flag `0x800` | Always set | Set on 14 and 15 while a gesture service is enabled; otherwise clear | Clear |
| Flag `0x1000` | Tool services on 16 and 17 only | Clear | Clear |
| `getDeviceId()` | `-1` | `4` or `12`, by image | `-1` |
| `getToolType()` | `0` (unknown) | `1` (finger) | `1` (finger) |
| Event times | Whole milliseconds | Not aligned, apart from a few events | Whole milliseconds |

Android hard-codes the unknown tool type, pressure and size of 1.0 and precision of 1 in `MotionEventInjector.java`, and `InputDispatcher.cpp` adds the flag (section 8). **[AOSP]**

### F2. How well each rule separates them **[Measured]**

| Version | Accessibility-injected matched, flag and unknown tool | `adb` matched by the same | Synthetic matched, detector's rule | Touchscreen matched, detector's rule | Touchscreen matched, `0x800` alone |
|---|---|---|---|---|---|
| 14 | 1476/1476 | 0/50 | 1526/1526 | 0/400 | 300/400 |
| 15 | 2821/2821 | 0/50 | 2871/2871 | 0/400 | 300/400 |
| 16 | 2763/2763 | 0/50 | 2813/2813 | 0/400 | 0/400 |
| 17 | 2743/2743 | 0/50 | 2793/2793 | 0/400 | 0/400 |

- The detector's rule is: (`0x800` and unknown tool type) **or** (no `0x800` and device ID `-1`). The second half is what matches `adb`, which carries no flag and reports a finger.
- Requiring flag, unknown tool type and device ID `-1` all at once matched the same accessibility-injected touches and none from `adb`.
- Device ID `-1` alone matched everything synthetic here. Phones may have other virtual devices, so this is not a recommendation to use it alone.
- The accessibility-injected touches are the two test injectors and RapidFire in two modes at two settings.
- The 300 of 400 figure follows from the design: three of the four touchscreen sessions had a gesture service enabled. Read it as 300 of 300 with a service and 0 of 100 without.

No confidence bound is given. The touches are scripted and come in a few sessions, so they are not independent trials and say nothing about people.

### F3. Real touches are marked on Android 14 and 15 **[Measured]**

With no gesture service enabled, none of 210 touchscreen events carried `0x800`. With RapidFire, a non-tool service or a tool service enabled and idle, all 210 did, on both versions. The same held on an activity window, an ordinary app overlay and an accessibility overlay (every one of about 30 downs per condition). The conditions meant to have the service injecting elsewhere did not achieve that on 14 and 15: the first real touch cancelled the injected gesture after 3 to 7 taps, so those runs are in effect more idle runs. On 16 and 17 the injection continued (145 to 150 taps per condition). Device ID and tool type kept their hardware values. On 16 and 17 no condition marked them.

The source explains it: on 14 and 15 `MotionEventInjector.onMotionEvent` adds the marker to real events that pass through it, and it is active whenever an enabled service can perform gestures. Android 16 retains this path when certain platform flags are off (section 8). **[AOSP]** A retail phone could therefore differ from the 16 image. The Galaxy S24 Ultra tested did not mark real touches. **[Phone]**

### F4. The markers can be authenticated **[Measured]**

`InputManager.verifyInputEvent()` returned a verified event for all 3839, 6534, 6420 and 6383 events checked on 14 to 17, and its flag and device ID agreed with the event every time. A call typically took 1 to 3 ms, with 99th percentiles of 37 to 97 ms (host load was not controlled for these timings), so it belongs off the latency-critical path.

On 14 and 15 a verified flag on a real touch is still a real touch: verification confirms what the system set, not that the touch was injected. The tool flag `0x1000` is not part of the signed subset. **[AOSP]** A `null` result is not evidence of cheating: the API documentation says verification can fail during normal operation. **[Documented]**

### F5. The enabled service is visible without permissions **[Measured]**

Touch Origin has no permissions and no `<queries>` entry, and on all four versions it listed `dev.rapidfire/.FireService`, allowed to perform gestures and not an accessibility tool. The platform method applies no package-visibility filter. **[AOSP]** This shows capability, not use.

### F6. Android's protection by input path **[Measured]**

`setAccessibilityDataSensitive(ACCESSIBILITY_DATA_SENSITIVE_YES)`, 3 sessions of 30 injected taps per cell, non-tool service. "Blocked" means the intended consumer received none; "delivered" means it received all 90.

| | Input path | Protection set on | 14 | 15 | 16 | 17 |
|---|---|---|---|---|---|---|
| P1 | Ordinary `View` | the view | delivered | delivered | blocked | blocked |
| P2 | `SurfaceView` with `OnTouchListener` | the SurfaceView | delivered | delivered | blocked | blocked |
| P3 | Same | a parent | delivered | delivered | blocked | blocked |
| P4 | Same | nothing (control) | delivered | delivered | delivered | delivered |
| P5 | Sensitive child; parent and Activity also read | the child | delivered | delivered | **child blocked; parent and Activity received all** | same |
| P6 | `Activity.dispatchTouchEvent` override | content view | delivered | delivered | **delivered** | **delivered** |
| P8 | `NativeActivity` input queue (NDK) | window decor view | delivered | delivered | **delivered** | **delivered** |
| P9 | `filterTouchesWhenObscured` only | the view | delivered | delivered | blocked | blocked |

- P6 reads the same point that every receiver's activity logs, so it is not a separate trial. It is still the internal control for P1 to P3 and P9: on 16 and 17 that point recorded all 90 taps while the protected view received none.
- Taps from the tool fixture reached every consumer on every version.
- Scripted touchscreen touches reached every consumer, with and without an idle service, so the protection blocked no real input here.
- On the 14 and 17 images, 35 and 56 of 1,260 scripted contacts per image never reached the window of the view-based receivers. The unprotected control lost them too. The cause was not identified.
- A repeat on fresh boots of 16 and 17 (run `r1`) reached the same consumers in all 32 receiver-and-input cells. Counts were identical on 16; on 17, five cells of scripted touch differed by one contact in one or two sessions.
- The predictions in `research/EXPERIMENT_PLAN.md`, written before the run, held for every receiver built. P7 (Jetpack GameActivity) was not built.

P5, P6 and P8 follow from Android's dispatch order: the filter belongs to a view, and these consumers run before it, beside it or without it. We read this as a limit developers need to know, not as a platform defect. The reference describes the setting as allowing interactions only from tool services, and does not mention these paths. **[Documented]**

### F7. Blocking compared **[Measured]**

Injected downs reaching the protected control, of those that reached its window. Non-tool fixture and tool fixture: 3 sessions of 30 each.

| Source and guard | 14 | 15 | 16 | 17 |
|---|---|---|---|---|
| Non-tool, no guard | 90/90 | 90/90 | 90/90 | 90/90 |
| Non-tool, Android's protection | 90/90 | 90/90 | 0/90 | 0/90 |
| Non-tool, app block mode | 0/90 | 0/90 | 0/90 | 0/90 |
| RapidFire, Android's protection | 200/200 | 267/267 | 0/160 | 0/197 |
| RapidFire, app block mode | 0/196 | 0/220 | 0/171 | 0/275 |
| Tool, Android's protection | 90/90 | 90/90 | 90/90 | 90/90 |
| Tool, app block mode | 90/90 | 90/90 | 90/90 | 90/90 |
| Tool with a non-tool service also enabled, app block mode | 0/30 | 0/30 | 30/30 | 30/30 |
| Touchscreen, any guard | 90/90 | 90/90 | 90/90 | 90/90 |
| `adb`, no guard, Android's protection or app block mode | 90/90 | 90/90 | 90/90 | 90/90 |
| `adb`, app strict mode | 0/90 | 0/90 | 0/90 | 0/90 |

Android's protection is aimed at accessibility services; it did not affect `adb` input. These counts are touch-downs, not completed clicks.

"App block mode" is "block untrusted accessibility". On 14 and 15 it cannot tell which service injected, so enabling any non-tool service also blocks the user's assistive tool. The stricter "block all synthetic" mode blocked every injected and `adb` touch, including the tool's.

### F8. Activation without a touch **[Measured]**

A test service used `ACTION_CLICK` on the control, five times per cell.

| Guard | Non-tool service | Tool service |
|---|---|---|
| None, app block mode, or app strict mode | 5/5 activated | 5/5 activated |
| Android's protection | 0/5 (the node was not visible to it) | 5/5 activated |

The result was the same on all four versions. No touch event was produced, so a check based on `MotionEvent` cannot see this. RapidFire does not use it.

### F9. Injection and the player's finger interfere **[Measured]**

| | 14 | 15 | 16 | 17 |
|---|---|---|---|---|
| Finger held, then injection: finger cancelled | 30/30 | 30/30 | 30/30 | 30/30 |
| Injection running, then finger: finger cancelled | 0/30 | 0/30 and 0/29 | 30/30 | 25/30 and 26/30 |
| Injected downs at the protected control (aimed at it, finger first) | 30 | 30 | 0 | 0 |

The finger was on a control with Android's protection set. Finger outcomes were the same whether the injection was aimed at that control or elsewhere, except on 17 with injection first, where the two figures are those two aiming points. So on 16 and 17 the protection stops the injected tap from acting, but the player's own gesture is still cancelled: view filtering did not prevent it.

**The share on Android 17 is about timing, not survival.** On 16, 17 and the phone, every finger gesture that had a new injected touch-down while the finger was down was cancelled: 120/120 and 111/111 in `e1`, 119/119 and 102/102 in the repeat `r1`, 17/17 on the phone. The gestures that completed had none: the finger arrived late in the burst of taps or after it. With injection first, the repeat gave 60/60 on 16 and 42/53 on 17 for that reason. This measure was added after the repeat showed the variation. The first analysis also judged overlap against a whole session's injection rather than gesture by gesture; correcting that changed one count, on 15. **[Measured]**

**How far the cancellation reaches (follow-up run `f1`).** Two windows were on screen, the test activity and an overlay strip from another app, and the injector tapped one, the other or neither. Finger already down, 60 gestures per cell:

| Injected taps went to | 14 | 15 | 16 | 17 |
|---|---|---|---|---|
| The finger's window | 60/60 cancelled | 60/60 | 60/60 | 60/60 |
| The other window | **60/60** | 0/60 | 0/60 | 0/60 |
| Nowhere (matched control) | 0/60 | 0/60 | 0/60 | 0/60 |

With the finger put down during injection, 16 and 17 behaved the same way: 56/60 and 56/57 cancelled in the same window, 0/60 and 0/43 in the other. (On 17 the emulator lagged and some touches began after the taps ended; they are not counted.) On 14 and 15 every such finger gesture completed and the injection stopped instead. So the reach was the injected window on 15 to 17, and wider on 14. The reason for the Android 14 difference was not tested. **[Measured]**

On 14, holding RapidFire's own trigger produced one tap per hold, while it tapped repeatedly on 15 to 17. **[Measured]** Android 14's cancelling between a held finger and an injection (section 8) is the likely cause. **[Hypothesis]**

### F10. Cancel events of injected gestures are mislabelled on 16 and 17 **[Measured]**

There are two kinds of injected `ACTION_CANCEL`, and on 16 and 17 they were labelled differently:

| Cancel | 14 and 15 | 16 and 17, and the phone |
|---|---|---|
| RapidFire ends its own pending taps (non-tool) | `0x820` | `0x1820` every time (8 on 16, 5 on 17, 1 on the phone) |
| A finger cancels the non-tool fixture's injection | `0x820` | `0x820` every time |
| A finger cancels the tool fixture's injection | not recorded | `0x1820` |

So on 16 and 17 a cancel sent by a non-tool service's own injector carried the tool flag (`0x1000`). Source marks an injector's cancellation as tool-originated whoever injected it. **[AOSP]** A rule that trusts any event with `0x1000` would misread these; Touch Origin ignores the flag on cancel events.

### F11. Timing and position are machine-regular

With automatic batching, press duration and tap position were constant, and most start-to-start intervals equalled the configured period. The detector's timing verdict was "machine regular" for every RapidFire session with at least 20 taps, on all four versions. **[Measured]** Its thresholds were fixed in advance but never compared with human play, so **no accuracy is claimed for behaviour**.

The first measurements give the detail **[Earlier run]**:

| Setting (press / period) | Taps | Intervals exactly on period | Event press SD | Delivered interval SD |
|---|---|---|---|---|
| Max (1 / 2 ms) | 4,776 | 95.2% | 0 ms | 1.36 ms |
| Game 120 Hz (8 / 17 ms) | 1,173 | 95.1% | 0 ms | 2.64 ms |
| Game 60 Hz (17 / 34 ms) | 588 | 95.1% | 0 ms | 3.03 ms |
| Custom (20 / 100 ms) | 600 | 95.2% | 0 ms | 3.50 ms |

Automatic mode doubles the batch after each success, 1, 2, 4, 8, 16 and then 20 (`engine/TapEngine.kt:133-135`) **[Code]**, and a delay of typically 2-3 ms appears between batches. At the three slower settings all 116 completed runs were exactly 20 taps. Each session used one whole-pixel coordinate. Use event time, not arrival time: delivery adds several milliseconds of noise.

### F12. The overlay is not revealed by the obscured-touch flag **[Earlier run]**

Touches beside the overlay had no obscured flag, with or without the service. Android also lists accessibility windows among the trusted windows exempt from its untrusted-touch blocking. **[Documented]** `filterTouchesWhenObscured` does not detect this overlay. On 16 and 17 it does block non-tool injected taps (P9), because it also makes the view sensitive.

### Galaxy S24 Ultra, Android 16 **[Phone]**

One SM-S928U1 (One UI 8.5, security patch 5 September 2026), used by one person on 7 December 2026. RapidFire was the copy already installed on the phone, not a build from this repository. Counts are touch-downs.

| Check | Result |
|---|---|
| Accessibility-injected touches matched by flag and unknown tool (F2) | 4712/4712: both test injectors and three RapidFire rounds |
| Synthetic touches matched by the detector's rule (F2) | 4742/4742: the above and 30 from `adb` |
| Real touches matched, by the detector's rule or `0x800` alone (F2) | 0/256 |
| Real events marked `0x800` while a service was idle (F3) | 0/587 with the non-tool fixture, 0/554 with RapidFire |
| `verifyInputEvent` agreed on flag and device ID (F4) | 9995/9995; median 190 µs, 99th percentile 960 µs |
| Enabled gesture service listed without permissions (F5) | RapidFire and both fixtures, each with its tool declaration |
| Non-tool taps by input path, protection on (F6), 30 per path | P1, P2, P3, P9 blocked; P5 child blocked but parent and Activity received all 30; P4, P6, P8 delivered |
| Tool taps and real touches by input path (F6) | Reached every consumer |
| Non-tool taps reaching the control (F7) | No guard 30/30; Android's protection, app block mode and strict mode 0/30 |
| Tool taps reaching the control (F7) | No guard, Android's protection and app block mode 30/30; strict mode 0/30 |
| Real touches in strict mode (F7) | 30/30 |
| Finger held, then non-tool injection (F9) | Finger cancelled, 1/1 |
| Finger slide begun during non-tool injection (F9) | Cancelled 17/17: 9 with taps aimed at the protected control, 8 elsewhere. No injected tap reached the control. 3 slides made after the taps ended completed |
| Cancel events (F10) | One RapidFire cancel carried `0x1820`; two cancels of the non-tool fixture carried `0x820` |
| Timing verdict (F11) | "Machine regular" for 3/3 RapidFire rounds (1,019 to 1,938 taps, about 96% of starts exactly 2 ms apart, one position each); "not regular" for 4/4 sessions of the person's own tapping |

Real touches also had device ID `6`, tool type finger, and no whole-millisecond event times (0 of 2425 events). None carried `0x800` in any of the 14 window conditions, or during injection in the sliding test. With the tool fixture injecting elsewhere in the same window, 7 of 11 real taps were cancelled. The matching non-tool condition did not overlap with the injection, and the overlay logs have no times, so those say nothing about touching during injection.

Not run on the phone: activation by accessibility action (F8), RapidFire against either guard, performance, and any assistive tool. Tables are in `research/results/s24u-1/summary.md`.

## 4. Observable fingerprints

| Signal | Scope | Who can see it |
|---|---|---|
| Flag `0x800`, device ID, tool type | Any accessibility-injected gesture | The app receiving the touch |
| Verified flag and device ID | Any accessibility-injected gesture | The app receiving the touch |
| Enabled service with gesture capability | Any such service, used or not | Any app |
| Whole-millisecond event times | Android's gesture injector, and `adb` | The app receiving the touch |
| Constant press, period and coordinate | Simple auto-clickers | The app receiving the touch |
| Runs of 20, or 1-2-4-8-16-20 | RapidFire in automatic mode | The app receiving the touch |
| Touch cancelled before a virtual tap | Injection during multi-touch | The app receiving the touch |
| Package name, service name | RapidFire builds with unchanged names | Any app, through the enabled-service list |

An ordinary app cannot see RapidFire's threads, its calls to `dispatchGesture`, its settings or touches sent to its overlay. Those need system privileges.

**Native games.** The NDK exposes flags, device ID, tool type and event time. The native probe (P8) read the same flag, device ID and tool type as the Java receivers on all four versions. **[Measured]** `AInputEvent_toJava`, needed to pass a native event to `verifyInputEvent`, was added in API 35. **[AOSP]** Whether PUBG Mobile's input layer keeps these fields is unknown.

## 5. Detection and prevention options

### 5.1 Platform protection first

Set `ACCESSIBILITY_DATA_SENSITIVE_YES` on the fire control, then test the path your input really takes (F6). It has no effect on injected touches before Android 16. It also hides the control from non-tool services that read the screen.

### 5.2 Classify each tap

Needed for older versions and for the paths the platform does not cover. For taps on the fire control only:

1. Record tool type, device ID, flags and event time.
2. Treat a tap as accessibility-injected only if it has flag `0x800` **and** an unknown tool type. Record a virtual device ID without the flag separately: it marks other software input, such as `adb`.
3. On 16 and later, treat `0x1000` as marking a declared tool, except on cancel events.
4. Verify a sample of downs with `verifyInputEvent()`, away from latency-critical code.
5. Send per-match counts to the server, not raw touch logs.

The flag constants are hidden from the public SDK, although `getFlags()` is public. Confirm their behaviour on each supported version and vendor.

### 5.3 Play Integrity app access risk

Google's optional `appAccessRiskVerdict` can report `KNOWN_CONTROLLING` or `UNKNOWN_CONTROLLING` when a running app could control the device. Verified accessibility services are excluded. **[Documented]** A sideloaded RapidFire would be expected to produce `UNKNOWN_CONTROLLING`. **[Hypothesis]** It was not tested, and the verdict shows capability rather than use.

### 5.4 Behavioural analysis

Useful features are the share of intervals equal to the most common value, press-duration variance, coordinate variance, run lengths between off-grid gaps, and cancellations followed by virtual taps. These suit triage and review, not automatic bans, until validated against real players.

## 6. Confidence and false positives

Ratings are engineering judgements from the evidence above, not field accuracy.

| Signal | Shows injection? | False-positive risk | Suitable use |
|---|---|---|---|
| Flag `0x800` and unknown tool type together | High | Legitimate accessibility input | Block or neutralise; corroborate before enforcement |
| Same, with flag and device ID verified by the system | Very high | Legitimate accessibility input | Strongest single item of evidence |
| Virtual device ID without the flag | Software input, not through accessibility | Unknown virtual devices on phones | Context; corroborate |
| Flag `0x800` alone | Unsafe on 14 and 15 | Every touch of anyone with a gesture service enabled there | Never alone |
| Enabled gesture service | Low; capability only | High | Context |
| Whole-millisecond timestamps | Medium | Unknown across touch hardware; none in real touches on the one phone | Corroboration |
| Exact period and press | Medium | Unknown; needs a human baseline | Corroboration |
| RapidFire batch pattern | High for this version | Probably low; untested | Tool attribution |
| Tap rate alone | Low | High | Never alone |
| Package name | Low | Low | Context |

### 6.1 Accessibility compatibility

**No assistive technology was tested.** What the measurements do show:

- A service declaring itself a tool passed Android's protection and the app's "block untrusted" mode on every version, as long as, on 14 and 15, no non-tool service was also enabled.
- Anything blocked in "block all synthetic" mode includes assistive tools that inject touches.
- An assistive tool that does not declare itself a tool would be blocked from the protected control from Android 16.
- Scripted real touches were never blocked by any mode.

Which of TalkBack, Switch Access, Voice Access or Samsung's Assistant menu inject touches, use actions or declare themselves tools is untested. The phone script has an optional section for it; all four were skipped in the phone run.

### 6.2 Legitimate sources to protect

| Source | Expected appearance | Status |
|---|---|---|
| Passive capacitive triggers | A normal finger on the real touchscreen | **[Hypothesis]** |
| Electronic triggers that tap automatically | Real touchscreen metadata with regular timing; only behaviour could reveal them | **[Hypothesis]** |
| Phones with built-in trigger mapping | Depends on the manufacturer | **[Hypothesis]** |
| Skilled players | Real metadata; fast, but with variable press, position and timing | **[Hypothesis]** |
| Switch Access, Voice Access and similar | May share the injected markers | **[Hypothesis]** |
| 60, 120 or 144 Hz displays | May affect delivery and movement batching; event time is the safer basis | **[Hypothesis]** beyond 60 Hz |

### 6.3 Why small error rates matter

Suppose 1% of players use injection, a detector catches 99% of them, and it wrongly flags 0.1% of everyone else. About 9% of flagged players would be innocent. This is an illustration, not an estimate for any game.

## 7. Method

### 7.1 Setup **[Measured]**

| Item | Value |
|---|---|
| Devices | Google APIs x86_64 emulators, API 34, 35, 36 and 37, 60 Hz, one at a time. Build fingerprints are in `research/results/e1/summary.md` |
| Apps | Touch Origin, two test injectors (declared tool and non-tool), RapidFire debug build |
| Touchscreen input | Written to the emulator's kernel touch device, so Android treats it as a panel |
| Origins | 100 downs per fixture; 12 RapidFire sessions; 50 `adb` taps; 400 touchscreen downs with no, tool, non-tool or RapidFire service idle |
| Prevention | 3 sessions of 30 per source and guard |
| Coverage | 8 receivers x 4 inputs x 3 sessions of 30 |
| Windows | 14 conditions of 30 touches |
| Residual harm | 4 conditions of 30 trials |
| Window scope (follow-up `f1`, added after the audit) | 10 conditions of 30 trials |
| Repeat (`r1`) | Coverage and residual harm again, on fresh boots of 16 and 17 |
| Actions, interference | 5 per cell; 10 trials per order |

Raw logs are in `research/data/e1/`, one CSV and one JSON per session. `research/README.md` gives the commands. Tables are generated by `research/harness/analyze.py` into `research/results/e1/`.

The phone run used the same apps and `research/harness/run_device.py`, with a person doing the touching. Raw logs are in `research/data/s24u-1/`.

### 7.2 Performance

Three bursts of 1,000 injected taps, 4 ms apart, per version: 6,000 events, run on mains power with no sleep or standby. **[Measured]**

| Version | Classification median | p95 | p99 | Longest | First event of a session (median of 3) | Memory (PSS, one sample) |
|---|---|---|---|---|---|---|
| 14 | 9.9 µs | 35 µs | 157 µs | 6.8 ms | 0.52 ms | 33 MB |
| 15 | 2.5 µs | 9 µs | 17 µs | 5.0 ms | 1.29 ms | 47 MB |
| 16 | 8.9 µs | 27 µs | 146 µs | 17.7 ms | 0.24 ms | 85 MB |
| 17 | 5.6 µs | 30 µs | 124 µs | 97.7 ms | 0.35 ms | 45 MB |

- Classifying a touch normally costs far less than a frame (16.7 ms at 60 Hz). Rare long values exist; their cause was not identified.
- Under this burst of about 500 events a second, median delivery lag was 16 to 223 ms, and on 14 it reached 4.4 s. No run without the detector was made, so how much of that is the detector, its logging or the emulator is unknown.
- These are debug builds on emulators. The differences between versions should not be read as differences between Android releases, and none of this predicts a phone.
- `verifyInputEvent` costs milliseconds (F4) and was off for these runs.

### 7.3 Interruptions and changes

- A first run saved error messages in place of 12 logs and reported success. The harness now waits for each log and fails without it, and `check.py` tests stored logs. That run is kept in `research/data/x1/` and is not used.
- The computer slept during the Android 16 run. Completed experiments were kept and the other seven rerun. A failed Android 15 experiment was rerun alone. Each device's `meta.json` lists every invocation, its source commit and any note.
- The first performance timings were taken on a draining battery and are set aside in `research/data/p0/`.
- The Android 17 run, and probably part of the Android 16 run, happened on battery, partly in standby. The counts above do not depend on host speed; the verification latencies may.
- The analysis pairs each activation with a finger release itself, because the app's own column is wrong when a new touch overtakes a click.
- On the phone, an Android compatibility popup covered the first attempt's test screen; it was dismissed and the run restarted.
- The first two phone sliding attempts had little or no overlap with the injected taps, because the script's order of steps was unclear. They are kept in `research/data/x2/` and `x3/`. The script now counts down before tapping, and the step was repeated.
- The analysis now counts a finger only if it was down while the injector was working, allowing 100 ms. For the finger-cancellation conditions this is judged gesture by gesture, which changed one emulator count (F9). The check also showed that the injecting window conditions on 14 and 15 had not overlapped (F3).

### 7.4 Proposed human comparison

Run everything in the offline detector. No competitive game is needed.

| Item | Design |
|---|---|
| Participants | 30 or more for a pilot, including at least 10 experienced mobile shooter players; informed consent |
| Conditions | Natural tapping, fastest tapping, two-thumb play, passive trigger, electronic trigger, accessibility tool, RapidFire at four settings |
| Devices | Android 14 to 17, at least three manufacturers including Samsung, at 60 and 120 Hz |
| Trials | Ten 10-second trials per condition, in random order with rests |
| Metadata | Flags, device ID, tool type, source, pressure, size, contact axes, verification result |
| Timing | Event-time interval and press duration; arrival time recorded separately |

1. Fix the features and thresholds before opening the test data.
2. Split by participant *and* device, so nobody appears in both training and test sets.
3. Compare distributions with effect sizes, plus Kolmogorov-Smirnov or Anderson-Darling tests adjusted for repeated measures. Ordinary p-values on thousands of taps from one person are misleading.
4. Test periodicity with autocorrelation and the share of intervals equal to the mode.
5. Report false positives per player and per session, with confidence intervals from participant-level bootstrapping.
6. Report accessibility users and electronic-trigger users separately.

With zero false positives in *n* independent players, the 95% upper bound is about 3 / *n*. Showing a rate below 0.1% needs about 3,000 players, and below 0.01% about 30,000. Published work on 1,519 adults measured tapping rate, button-down time and inter-tap variability ([Hubel et al., 2013](https://pubmed.ncbi.nlm.nih.gov/24175464/)), but not touchscreen games.

### 7.5 Next steps

1. Check assistive tools on the phone: `run_device.py --only assistive`.
2. Repeat the phone checks with more sessions and people, and add activation by action, RapidFire against each guard, performance and the non-tool injecting window condition.
3. Build P7 (Jetpack GameActivity) and, if wanted, Unity and Unreal receivers.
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

The emulator results agree with every row they test. Where Android 16 depends on platform flags, the image tested behaved like Android 17, and so did the Galaxy S24 Ultra in what it ran: real touches unmarked, the tool flag present and sensitive views filtering. **[Phone]** Other retail builds may not.

Further points:

- On Android 17, `View.dispatchTouchEvent` (16932) applies the filter before any touch listener and reports a dropped event as not handled. That is why P5's parent and Activity then receive it.
- A view is sensitive if it says so, if it sets `filterTouchesWhenObscured`, or if its parent is sensitive (`View.calculateAccessibilityDataSensitive`, 16184 on Android 17).
- `ViewRootImpl` offers an event to a window's native input queue before the view hierarchy (Android 17: 8510-8540), and `NativeActivity` takes that queue (`NativeActivity.java:133-134`).
- On Android 14, `InputDispatcher.cpp` cancels one device's gesture when another device touches the same window (around 2672-2698). The same code was not found in the later branches.

## 9. Prior work and novelty

The full comparison, with how closely each source was read, is in [research/PRIOR_ART_REVIEW.md](research/PRIOR_ART_REVIEW.md).

| Finding here | Earlier work | Status |
|---|---|---|
| F1, F2: markers of injected taps | [Alibaba Cloud, 2026](https://www.alibabacloud.com/blog/when-ai-agents-take-over-phones-how-to-monitor-on-mobile-devices_603012); [e-Garcia/botlab](https://github.com/e-Garcia/botlab); a comment in AOSP itself | Replication |
| F5: gesture-capable services are visible to any app | Same two | Replication |
| F11: constant timing and position reveal simple auto-clickers | [Kim and Lee, 2015](https://koreascience.or.kr/article/JAKO201533678768401.page); [Wong and Yiu, 2019](https://isyou.info/jowua/papers/jowua-v10n3-4.pdf); [iCreate-Impact/InputGuard](https://github.com/iCreate-Impact/InputGuard) | Replication |
| F9, first row: injected gestures cancel the user's touches | [`dispatchGesture` reference](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService) | Confirmation of documented behaviour |
| F6, F7: sensitive views reject non-tool injected touches | [Google, December 2025](https://android-developers.googleblog.com/2025/12/enhancing-android-security-stop-malware.html) | Confirmation of documented behaviour |
| F3: real touches can carry the same markers | [A third-party Android 13 log](https://github.com/ccch1mneyyy/dsh-Go/issues/296) | Reported before, anecdotally |

Possible contributions are measurements, not mechanisms:

- which game-style input paths the protection covers (F6);
- under which conditions legitimate touches are marked, by version (F3);
- that blocked injection still cancels the player's touch (F9);
- how cancel events of injected gestures are labelled (F10).

For each, the accurate statement is **not found in a targeted search**. No citation chasing, database search or patent search was done, so none should be called new. The checklist for that is in `research/EXPERIMENT_PLAN.md`.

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

| Finding | Logs in `research/data/e1/api*/` | Code and Android source |
|---|---|---|
| F1, F2, F4 | `origin_*` | `core/Origin.kt`; `InputDispatcher.cpp`; `Input.h` |
| F3 | `origin_hardware_idle-*`, `win_*`, `overlay_*` | `MotionEventInjector.onMotionEvent` |
| F5 | any session's `.json` (`gestureServices`) | `AccessibilityManagerService.getEnabledAccessibilityServiceList` |
| F6 | `cov_*`, also in `research/data/r1/` | `coverage/CoverageActivity.kt`, `cpp/probe.c`; `View.java` |
| F7 | `block_*`, `mixed_*` | `core/BlockPolicy.kt` |
| F8 | `action_*`, notes in `meta.json` | `injector/` |
| F9 | `interference_*`, `residual_*`; `research/data/f1/` | `MotionEventInjector.java`, `InputDispatcher.cpp` |
| F10 | `ACTION_CANCEL` rows with tool type 0 | `MotionEventInjector.java` |
| F11 | `origin_rapidfire-*`; `baseline-api37/events/` | `engine/TapEngine.kt` |
| F12 | `baseline-api37/events/ctl_*` | `overlay/OverlayWindow.kt` |

The phone logs use the same file names, in `research/data/s24u-1/api36/`.

## 12. Limitations

- **Mostly emulators.** Google APIs x86_64 images, 60 Hz. One phone model on one build; other phones and updates may differ.
- **Little human data.** Emulator touch is scripted. Phone touch comes from one person, which says nothing about how people vary.
- **No assistive technology.** "Tool" means a test fixture that declares itself one.
- **Not independent samples.** Percentages describe the events recorded, from a few sessions on one image or phone per version; most phone conditions ran once.
- **Platform flags.** Android 16 behaviour depends on flags whose state on retail builds is unknown.
- **Input paths.** No Jetpack GameActivity, Unity or Unreal receiver. The native probe is a minimal `NativeActivity`.
- **Unexplained:** the contacts lost before the window on the 14 and 17 images.
- **Host.** One Windows computer; some runs under battery or standby (section 7.3).
- **Scope.** The markers apply to input injected through accessibility services. Other methods need separate study.
- **PUBG Mobile** was not installed, run, inspected or reverse engineered. Its engine, telemetry and detections are outside the evidence.
- Any client-side check can be tampered with on a compromised device, so combine it with server-side evidence and device integrity.

## 13. Recommendations and disclosure

This is **not a vulnerability in PUBG Mobile**. RapidFire uses a documented Android API, and no game protection was tested or bypassed. The report is best submitted as detection and hardening advice.

### For a game developer

1. **Block first.** Ignore non-tool injected taps on the fire control before considering any penalty.
2. **Use the platform protection, then test your own input path.** Do not rely on it if input is read in `dispatchTouchEvent`, in a parent or Activity fallback, or from a native queue; check the flags there instead.
3. **Do not use the flag alone**, above all on Android 14 and 15. Require flag and unknown tool type together.
4. **Keep the metadata.** Make sure the engine preserves flags, device ID, tool type and event time.
5. **Handle action-based activation.** Set the sensitive property on the control even if you also filter touches.
6. **Expect cancelled touches.** Treat a cancel followed by a virtual-device tap as a sign of injection, not as the player releasing; do not read `0x1000` on a cancel.
7. **Protect accessibility users.** Never penalise an enabled service by itself. Offer an appeal route and test with assistive-technology users before blocking.
8. **Combine signals** before enforcement: verified injection, sustained use on the fire control and gameplay relevance.
9. **Roll out in stages.** Log only, measure false positives, then block, and consider penalties last.
10. **Limit data.** Collect aggregate features for the fire control, not full touch histories or lists of installed services.

### For the Android platform (suggestions)

- Document that the sensitive-view filter does not cover `dispatchTouchEvent` overrides, fallback handlers or native input queues.

### Submission

- Confirm the right recipient first. Tencent publishes a [security response policy](https://en.security.tencent.com/policy), and PUBG has a [HackerOne policy page](https://hackerone.com/pubg/policy_versions). This research did not confirm that either accepts anti-cheat reports for PUBG Mobile.
- Include this report, the commit, the detector source and the logs from the physical device.
- Do not test in live matches or on other people's accounts.
- Agree a publication date with the recipient before sharing the report publicly.

## 14. References

Read on 6 December 2026.

- Android Open Source Project: [frameworks/base](https://android.googlesource.com/platform/frameworks/base/), [frameworks/native](https://android.googlesource.com/platform/frameworks/native/)
- Android Developers: [`AccessibilityService`](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService); [Android 12 behaviour changes](https://developer.android.com/about/versions/12/behavior-changes-all); [Play Integrity verdicts](https://developer.android.com/google/play/integrity/verdicts)
- Google, [Enhancing Android security: stop malware](https://android-developers.googleblog.com/2025/12/enhancing-android-security-stop-malware.html), December 2025
- Alibaba Cloud, [When AI agents take over phones](https://www.alibabacloud.com/blog/when-ai-agents-take-over-phones-how-to-monitor-on-mobile-devices_603012), 2026
- [e-Garcia/botlab](https://github.com/e-Garcia/botlab); [iCreate-Impact/InputGuard](https://github.com/iCreate-Impact/InputGuard); [dsh-Go issue 296](https://github.com/ccch1mneyyy/dsh-Go/issues/296)
- Kim and Lee, [2015](https://koreascience.or.kr/article/JAKO201533678768401.page); Wong and Yiu, [2019](https://isyou.info/jowua/papers/jowua-v10n3-4.pdf); Hubel et al., [2013](https://pubmed.ncbi.nlm.nih.gov/24175464/)
- [arXiv:2608.30038](https://arxiv.org/abs/2608.30038)
- PUBG Mobile and Tencent pages listed in section 10
