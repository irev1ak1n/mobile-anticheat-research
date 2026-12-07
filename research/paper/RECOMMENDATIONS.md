# Defending touch controls against accessibility injection: recommendations for game security engineers

These follow from measurements on Android 14 to 17 emulator images and one Galaxy S24 Ultra on Android 16, using test apps. No game or game engine was tested. Treat each as a starting point to verify in your own build, not as a guarantee.

They address one method only: touches injected by an ordinary app through `AccessibilityService.dispatchGesture`, and activation through accessibility actions. They do not address root, modified clients, kernel or USB input, `adb`-driven tools or hardware triggers.

## Priority list

| # | Do this | Effort | Basis |
|---|---|---|---|
| 1 | Mark sensitive controls with Android's protection | Small | F6, F7, F8 |
| 2 | Find where your build really reads touches, and test that path | Small | F6 |
| 3 | Check events yourself where the protection does not reach, and on Android 14 and 15 | Medium | F1, F2, F3 |
| 4 | Neutralise the tap; do not penalise on one event | Design | F3, limits |
| 5 | Handle cancelled player gestures deliberately | Medium | F9, F10 |
| 6 | Verify and report aggregates server-side | Medium | F4 |
| 7 | Test with assistive technology before enforcing | Medium | Not measured here |
| 8 | Roll out in stages and keep an appeal route | Process | Limits |

## 1. Use the platform protection

```kotlin
if (Build.VERSION.SDK_INT >= 34) {
    fireControl.setAccessibilityDataSensitive(View.ACCESSIBILITY_DATA_SENSITIVE_YES)
}
```

What it did in testing:

| Android | Injected touches from a non-tool service | Activation by accessibility action from a non-tool service |
|---|---|---|
| 14, 15 | **Not blocked** | Blocked |
| 16, 17 | Blocked on view-based paths | Blocked |

Services that declare `isAccessibilityTool` passed. The declaration is made by the service itself; Play policy restricts it, sideloaded apps are outside that policy. The protection did not stop `adb shell input`.

## 2. Test the path your input really takes

On Android 16 and 17, with the protection set, injected taps still reached:

- an `Activity.dispatchTouchEvent` override;
- the parent view's and the Activity's `onTouchEvent`, when only a child was marked (the child refuses the event, so Android offers it upwards);
- native code reading the input queue of a `NativeActivity`.

They were blocked at an ordinary view, a `SurfaceView` with a touch listener, a `SurfaceView` whose parent was marked, and a view with `filterTouchesWhenObscured`.

**To check your build:** install a small test service of your own that calls `dispatchGesture` and declares `isAccessibilityTool="false"`, aim it at your control on an Android 16 or later device, and count what your game logic receives. Count at the game logic, not at the view. Jetpack GameActivity, Unity and Unreal were not tested; do not assume either result for them.

## 3. Check events where the protection does not reach

The two flag constants are hidden from the public SDK, although `getFlags()` is public. Confirm them on each Android version and manufacturer you support.

```kotlin
private const val FLAG_ACCESSIBILITY = 0x800        // hidden: FLAG_IS_ACCESSIBILITY_EVENT
private const val FLAG_ACCESSIBILITY_TOOL = 0x1000  // hidden: FLAG_INJECTED_FROM_ACCESSIBILITY_TOOL

fun injectedByAccessibility(event: MotionEvent, pointer: Int = event.actionIndex): Boolean =
    event.flags and FLAG_ACCESSIBILITY != 0 &&
        event.getToolType(pointer) == MotionEvent.TOOL_TYPE_UNKNOWN

/** Android 16 and later. Do not read the tool flag from a cancel event. */
fun fromDeclaredTool(event: MotionEvent): Boolean =
    event.actionMasked != MotionEvent.ACTION_CANCEL && event.flags and FLAG_ACCESSIBILITY_TOOL != 0
```

```c
// Native input path. `index` is the pointer the action refers to.
bool injected = (AMotionEvent_getFlags(event) & 0x800) != 0 &&
                AMotionEvent_getToolType(event, index) == AMOTION_EVENT_TOOL_TYPE_UNKNOWN;
```

These snippets restate the rule measured here. They are illustrations, not a tested library.

Rules for using them:

- **Never act on the flag alone.** On the Android 14 and 15 images, every real touch carried `0x800` while any gesture-capable service was enabled, even idle.
- **A device ID of `-1` without the flag** marks other software input (`adb` in testing). Log it separately. Real phones may have legitimate virtual devices.
- **Confirm your engine keeps these fields.** An input layer that forwards only position and phase has thrown the evidence away.
- **Telling tools apart:** before Android 16 there is no tool flag. You can list enabled gesture services and their `isAccessibilityTool` declaration, but that shows what could have injected, not what did.

## 4. Neutralise first

- Ignore the injected tap for the game action. Do not crash, kick or announce.
- Do not penalise because a service is enabled, because one event carried a marker, or because tapping is fast.
- Behaviour rules (constant interval, constant press, one coordinate) are useful for triage. They were not compared with human play here, so no accuracy is known.

## 5. Expect the player's own touch to be cancelled

Dispatching a gesture cancels touches in progress; Android documents this. In testing, it still happened when the protection rejected the injected tap, so **blocking does not leave the player unaffected**.

- In testing, the cancellation hit the window being tapped. On Android 15 to 17 a second window was unaffected; on Android 14 it was cancelled too. **Moving a control to its own window is not a defence:** whoever injects chooses where to tap.
- Treat `ACTION_CANCEL` as an end with no action: release held inputs, and do not fire on release.
- A cancel that coincides with a virtual-device touch-down in the same window is worth recording: in testing the two were usually within a millisecond.
- Do not trust the tool flag on a cancel. A non-tool service's own cancel events carried it on Android 16 and 17.
- A player affected by another app's injection is not necessarily the one who chose to run it.

## 6. Verify and aggregate

```kotlin
// Off the latency-critical path, on a sample of touch-downs.
val verified = inputManager.verifyInputEvent(event) as? VerifiedMotionEvent
val flaggedBySystem = verified?.getFlag(FLAG_ACCESSIBILITY)
```

- It agreed with the event's flag and device ID on every event checked. Typical cost was 1 to 3 ms on emulators and 190 µs on the phone, with slow outliers.
- It confirms what the system set, not that a touch was injected: on Android 14 and 15 a real touch can carry a verified flag.
- `null` is not evidence of cheating.
- The tool flag is not part of the signed data.
- A client report can be forged on a compromised device. Combine it with server-side game data and device integrity signals. Send per-match counts, not touch histories or app lists.

## 7. Accessibility users

No assistive technology was tested. Before blocking anything:

- Test TalkBack, Switch Access, Voice Access and the manufacturers' assistant menus with your controls.
- Expect an assistive app that does not declare itself a tool to be blocked from a protected control on Android 16 and later.
- Expect the protection to hide the control from non-tool services that read the screen.
- On Android 14 and 15, a filter that cannot tell services apart will block an assistive tool whenever another non-tool service is also enabled.
- Blocking all synthetic input blocks assistive tools by design.

## 8. Rollout

1. Log only, per version and manufacturer.
2. Compare with confirmed-legitimate players, including accessibility users and players with physical triggers.
3. Neutralise injected taps on the controls that matter.
4. Consider penalties last, on several independent signals, with an appeal route.

With zero false positives among *n* independent players, the 95% upper bound on the rate is about 3 / *n*. Claiming a rate below 0.1% needs about 3,000 such players.
