# Revised experimental plan

Date: 6 December 2026. Companion to `PRIOR_ART_REVIEW.md`.

## What changes

| Before | After |
|---|---|
| Headline: injected taps are detectable | Headline: what the protection covers, and whom it wrongly affects |
| One receiver type (View) | Several game-style input paths |
| Timing verdicts as an experiment of interest | Timing kept as a recorded feature only; no accuracy claim |
| Real-touch controls as a side check | False positives as a primary outcome |
| Report presents findings | Report separates **replication** from **candidate contribution** |

Scope limits are unchanged: offline apps and our own fixtures only; no live games; no evasion, concealment or randomisation work; no external publication without permission.

## Phase 0: finish the baseline (mostly built)

Run the existing harness on API 34-37 as it stands (origins, prevention, tool and plain together, accessibility actions, overlay marking, interference, performance). Label origin, prevention and timing results as replication.

Add to the report: related work, the S24 Ultra correction, and the evidence labels from the review. Rename the detector module and package.

## Phase 1: protection coverage (RQ1, highest priority)

**Receivers**, each a screen in the detector that counts what reaches the final consumer:

| ID | Input path | Protection set on | Prediction on API 36-37 for a non-tool service |
|---|---|---|---|
| P1 | Ordinary View | the view | blocked |
| P2 | SurfaceView with `OnTouchListener` | the SurfaceView | blocked |
| P3 | Same | a parent | blocked |
| P4 | Same | nothing | delivered |
| P5 | Sensitive child, input also read by parent and `Activity.onTouchEvent` | the child | blocked at child, **may arrive** at the fallbacks |
| P6 | `Activity.dispatchTouchEvent` override | content view | **delivered** to the override |
| P7 | Real Jetpack GameActivity | its SurfaceView | blocked |
| P8 | `NativeActivity` input queue | window decor view | **unknown** |
| P9 | `filterTouchesWhenObscured` only | the view | blocked |

Predictions come from reading source and are written here before any run. Record them as confirmed or refuted.

- **Inputs:** scripted touchscreen, non-tool fixture, tool fixture.
- **Versions:** API 34-37. On 34 and 35 delivery is expected; that is the negative control.
- **Size:** 3 sessions of 30 taps per cell. Report per session; taps are not independent.
- **Also record:** the flags, device ID and tool type seen by native code (P7, P8).
- **Order:** P1-P6 and P9 first (no new toolchain), then P7 and P8, which need the NDK.
- **Optional:** Unity and Unreal builds (RQ6). Needs those tools installed and licences accepted, so ask first.

**Safety check:** every receiver must still get scripted touchscreen input with protection on. A protection that blocks real touches fails.

## Phase 2: false positives (RQ2, RQ3)

**2a. Real touches under varied conditions**, emulators then S24 Ultra:

| Factor | Levels |
|---|---|
| Window | activity; accessibility overlay; ordinary app overlay |
| Gesture-capable service | none; idle non-tool; idle tool; actively injecting elsewhere |
| Version | API 34, 35, 36, 37; S24 Ultra |

Outcome: share of real touch DOWN events carrying each marker, and what each blocking mode would have dropped.

API 33 would directly test the dsh-Go report. It needs another system image and a lower `minSdk`; decide after 2a on 34.

**2b. Assistive tools** on the S24 Ultra: Switch Access, Voice Access, TalkBack double-tap, and any vendor assistant touch menu. Record for each whether input arrives as touch or as an accessibility action, its markers, and whether each protection mode blocks it. Check first whether each tool declares `isAccessibilityTool`.

Report these as compatibility observations on named versions, not as rates. This needs your hands on the phone. Testing with disabled users would need consent and ethics review and is out of scope.

**2c. Physical triggers**, only if you own one: passive capacitive and electronic. Same recording.

## Phase 3: residual harm (RQ4) and cancel marking (RQ5)

- Extend the interference scenario: finger held on a **protected** control while the non-tool fixture injects (a) onto that control and (b) elsewhere. Reverse the order too. 30 trials per cell.
- Outcome: was the finger gesture cancelled, did the control stay usable, and did a blocked injection still end the player's touch?
- Count injected `ACTION_CANCEL` events and which origin a per-event classifier assigns them. Re-run the detector's block policy with those events included and excluded.

## Phase 4: deferred

A human timing study (report section 7.3) only if a behavioural claim is wanted. It needs participants, consent and a much larger sample than a pilot.

## What would count as a contribution

| Outcome | Use |
|---|---|
| Any path in Phase 1 receives injected taps despite the protection | Developer guidance with a reproduction. Check whether it is documented behaviour first; if it looks like a platform defect, report privately to Google before writing about it |
| All paths covered | Useful negative result: a verified one-line defence |
| Real touches marked in some condition | Concrete rule against flag-only enforcement |
| Assistive tool blocked | Compatibility warning naming tool and version |

## Before any novelty claim

- [ ] Forward and backward citation search on the 2015 and 2019 papers
- [ ] ACM DL, IEEE Xplore and Scholar queries for RQ1-RQ5
- [ ] Android issue tracker and AOSP change history for RQ1, RQ2, RQ5
- [ ] Read in full every **Partial** source that will be cited
- [ ] Reproduce on at least one physical device

## Needed from you

- S24 Ultra connected and USB debugging allowed (Phase 2a-2b).
- A yes or no on installing the NDK if it is not present (P7, P8), and on Unity or Unreal builds.

## Changes made before running Phase 1 (6 December 2026)

These were written before any coverage run.

- **P8 prediction changed from unknown to delivered.** Further source reading: `ViewRootImpl` sends an event to the
  window's input queue (`NativePostImeInputStage`) before the view hierarchy (`ViewPostImeInputStage`), and
  `NativeActivity` takes that queue. The view filter therefore runs only for events native code leaves unhandled
  (`android16-release` and `android17-release`; not yet run).
- **P7 is not built.** It needs the Jetpack `games-activity` library, which has not been downloaded.
- **NDK 27.2 was already installed**, so P8 needed no installation.
- **Inputs:** a fourth input, touchscreen touches with a gesture service enabled but idle, was added to the safety check.
- **Phase 2a:** the "activity, no service" and idle cells are repeated with the new receivers so that all cells share one
  method.

## Outcomes (runs `e1` and `s24u-1`, 7 December 2026)

Details are in `ANTI_CHEAT_RESEARCH.md`, `results/e1/summary.md` and `results/s24u-1/summary.md`.

| Item | Outcome |
|---|---|
| Phase 0 | Run on API 34-37 |
| P1, P2, P3, P9 predicted blocked on 36-37 | Confirmed |
| P4 predicted delivered | Confirmed |
| P5 predicted blocked at the child, may arrive at the fallbacks | Confirmed; it did arrive at the parent and `Activity.onTouchEvent` |
| P6 and P8 predicted delivered | Confirmed |
| API 34-35 expected to deliver | Confirmed |
| P7, Unity, Unreal | Not built |
| Safety check: scripted touchscreen input still arrives | Arrived with and without protection; some contacts on 34 and 37 never reached the window, unprotected control included |
| Phase 2a on emulators | Done. Real-touch marking on 34-35 only |
| Phase 2a on the S24 Ultra (run `s24u-1`) | Run by one person; no real touch was marked. The non-tool injecting activity condition did not overlap, and overlap on overlays is unknown |
| Phases 2b and 2c | Not done; the assistive tools were skipped in the phone run |
| Phase 3 | Done |
| Phase 4 | Deferred |
| Added later: window scope (`f1`) and a repeat of coverage and cancellation on 16 and 17 (`r1`) | Done |

The "before any novelty claim" checklist is still open.
