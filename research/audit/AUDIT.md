# Final audit

7 December 2026. Covers the emulator run `e1`, the Galaxy S24 Ultra run `s24u-1`, the follow-up run `f1`, the repeat run `r1`, the report (`ANTI_CHEAT_RESEARCH.md`), the method and the prior-art comparison.

"Independent" here means a second script and a second reading, by the same author as the study. It is not a review by another person, and that is still worth getting.

## 1. Verdict

The measurements stand and no stored log had to be withdrawn. The problems were in how some results were described, in one rule the report recommended without having measured it as described, in one missing control, and in how overlap was judged for finger cancellation (one count changes). All are corrected or listed below.

## 2. What was checked

| Check | How |
|---|---|
| Headline counts | `recompute.py` reads the raw CSVs, shares no code with the main analysis and applies each rule to raw event fields. Output in `audit.json` |
| Integrity of stored logs | `check.py` passes for `e1`, `s24u-1` and `r1` |
| Code references in report section 2 | Compared with the source; `app/` is unchanged since the commit cited |
| Prior art | The closest official pages and third-party sources were read again, with new targeted searches |

**Not re-verified in this audit:** the Android source line numbers in report section 8; the PUBG Mobile pages in section 10; the figures from the earlier Android 17 run (parts of F11, and F12).

## 3. Claim by claim

| Finding | Verdict | Note |
|---|---|---|
| F1 markers | Confirmed | |
| F2 rule performance | **Corrected** | See 4.1 to 4.3 |
| F3 marking of real touches on 14 and 15 | Confirmed | An earlier correction stands: the "injecting" window conditions on 14 and 15 never overlapped the finger |
| F4 verification | Confirmed | 3,839 / 6,534 / 6,420 / 6,383 emulator and 9,995 phone events, all agreeing |
| F5 service visibility | Confirmed | From each run's session metadata |
| F6 coverage | Confirmed, qualified | See 4.4 |
| F7 blocking | Confirmed, **completed** | `adb` rows were missing: Android's protection does not stop `adb` |
| F8 action activation | Confirmed | Five per cell; not run on the phone |
| F9 finger cancellation | Confirmed, **extended and reworded** | See 4.5, 4.6, sections 6 and 7 |
| F10 cancel labelling | Confirmed, **narrowed** | Only an injector's own cancel carried the tool flag; cancels caused by a finger did not |
| F11 timing | Confirmed for `e1` and the phone | Six Android 14 sessions had too few taps for a verdict |
| Performance table | Confirmed | Recomputed to the same values |
| Phone table | Confirmed | |

## 4. Corrections

1. **The rule was described wrongly.** The report called it "flag, tool type and device ID together". What was measured is: (flag and unknown tool type) or (no flag and device ID -1). Requiring all three at once, which the report recommended, matches every accessibility-injected touch and **no** `adb` touch. The recommendation is now "flag and unknown tool type", with device ID -1 recorded separately.
2. **"300 of 400" overstated how much was learned.** It comes from the design: 300 of 300 touch-downs with a service enabled, 0 of 100 without.
3. **Intervals were misleading.** Wilson intervals over thousands of clustered events look precise and are not. They are gone from the report and the generated tables.
4. **P6 is not a separate experiment.** It reads the point every receiver already logs. It is an internal control for the view-based receivers.
5. **Cancellation lacked a matched control.** Earlier data had no cancellations without injection (0 of 760 touch-downs and 0 of 76 moving gestures per emulator version, 0 of 286 on the phone), but from different gestures and timing. The follow-up adds the control.
6. **Overlap was judged too loosely.** A finger counted as "during injection" if it fell anywhere between a session's first and last injected event, although each trial had its own short burst. It is now judged gesture by gesture. Of the first run's counts, one changes: Android 15, injection first and aimed elsewhere, 30 gestures become 29. My first audit pass missed this; the repeat run exposed it.

## 5. Method and statistical validity

**Sound**

- Every consumer of every condition logs raw events, so claims can be recounted.
- Controls are built in: an unprotected receiver, tool against non-tool services, real against injected input, protection on and off.
- Coverage predictions were written before the run.
- The phone reproduced the Android 16 emulator on each check it ran.
- Failed, interrupted and unusable runs are kept and labelled (`x1`, `x2`, `x3`, `p0`).

**Weak**

- **No inferential statistics are justified.** The unit that varies is the device, build or person, and there are four emulator images, one phone and one person. Results are existence observations: "this happened on these builds".
- **Not out-of-sample.** The classification rule was designed from Android source and earlier runs on the same platform. Its 100% match describes platform labelling.
- **One experimenter, no blinding, fixed condition order.** Only coverage and residual harm were repeated on a second boot, on 16 and 17.
- **Scripted touches are mechanical.** They test event metadata, not behaviour.
- **Debug builds**, and emulator timings are not phone timings.
- **The phone's auto-fire app** was the installed copy, not built from the audited commit.
- **Unexplained:** 35 and 56 of 1,260 scripted contacts lost before the window on the 14 and 17 images; fewer click callbacks than touch-downs at the control for every source, unguarded real touches included. Results here rest on touch-downs, not clicks.

**Consequence:** no detection accuracy, false-positive rate or prevalence can be claimed, and none is.

## 6. Follow-up experiment `f1`

Added during the audit and run on all four emulator versions with no failures. Two windows on screen, a test activity and an overlay strip from another app; 10 conditions of 30 trials. Code: `../harness/followup.py`. Logs: `../data/f1/`. Table: `../results/f1/summary.md`.

Finger already down (the order that tests every version):

| Injected taps went to | 14 | 15 | 16 | 17 |
|---|---|---|---|---|
| The finger's window | 60/60 cancelled | 60/60 | 60/60 | 60/60 |
| The other window | 60/60 | 0/60 | 0/60 | 0/60 |
| Nowhere | 0/60 | 0/60 | 0/60 | 0/60 |

Finger put down during injection: 16 cancelled 56/60 in the same window and 0/60 in the other; 17 cancelled 56/57 and 0/43. On 14 and 15 the finger gestures completed and the injection stopped, so that order says nothing about reach there.

A stricter recount in `recompute.py`, requiring an injected event strictly inside the gesture, gives the same pattern. Its totals differ by a few gestures from the table in `results/f1/`, which allows 100 ms.

**Effect on claims:** the matched control is clean. F9 now reads: within the injected window on Android 15 to 17, wider on 14. Why 14 differs is untested.

## 7. Repeat run `r1`

Coverage and residual harm, run again on fresh boots of Android 16 and 17, same system images. No failures.

| | Android 16 | Android 17 |
|---|---|---|
| Coverage cells reaching the same consumers as `e1` | 32 of 32 | 32 of 32 |
| Cells with identical counts | 32 | 27; the other five are scripted touch, off by one contact in one or two sessions |
| Held finger cancelled | 60/60 | 60/60 |
| Finger put down during injection, cancelled | 60/60 | 42/53 (first run: 51/60) |
| Cancelled, of gestures with an injected touch-down during them | 119/119 | 102/102 |

The one figure that moved, on 17, is explained by the last row: the gestures that completed never met a new injected tap. The share cancelled "during injection" therefore depends on timing and should not be quoted as a rate. The measure in the last row was chosen after seeing the difference, so read it as an explanation, not a prediction. One further cancellation on 16 had no touch-down strictly inside it.

The lost scripted contacts on 17 did not repeat exactly, so they are not purely a property of the generated touches.

## 8. Contributions, separated from known results

**Strongest, as measurements not found in a targeted search**

1. Which game-style input paths Android's protection covers (F6).
2. A rejected injected tap still cancels the user's gesture (F9).
3. When real touches carry the accessibility flag, by version (F3).
4. Injector cancel events carrying the tool flag (F10).

**Replications or confirmations:** the markers (F1, F2), verification (F4), service listing (F5), blocking of non-tool injection (F7), action activation (F8), cancellation itself (F9), timing regularity (F11), the obscured flag (F12).

Details and sources are in `../PRIOR_ART_REVIEW.md`. None of the four should be called new or first without a systematic search.

## 9. Remaining experiments

| Experiment | Class | Needs | State |
|---|---|---|---|
| Matched no-injection control for cancellation | **Essential** | Emulator | **Done** (`f1`) |
| Whether cancellation stays within a window | **Essential**, to word F9 correctly | Emulator | **Done** (`f1`) |
| Repeat coverage and cancellation on fresh boots | Optional: the phone and four images already agree | Emulator, mains power | **Done** for 16 and 17 (`r1`); not for 14 and 15 |
| Assistive tools | Optional for the measurements; **essential before advising anyone to block in production** | Your phone | Not run |
| More phones and manufacturers | Optional; essential before saying "Android 16 phones" | Other devices | Not run |
| Jetpack GameActivity, Unity, Unreal | Optional; essential before any statement about game engines | Downloads and installs, with your permission | Not run |
| Human tapping study | Essential before any behaviour accuracy claim; none is made | Participants and consent | Not run |
| Play Integrity app access risk | Optional | A Play Console app | Not run |

## 10. Before sending anything out

- Fill in the author name, contact and availability statement in `../paper/`.
- Have someone else read the method.
- Check the venue's or recipient's rules on disclosing tools used in preparing the work, including AI assistance.
- Decide whether raw logs may be shared. They hold build fingerprints and the phone's model and build number, and no serial number.
