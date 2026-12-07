# Prior-art review: Android synthetic input, accessibility automation and mobile anti-cheat

Date: 6 December 2026

## 1. Bottom line

- **Our core detection results are not new.** The accessibility flag, virtual device ID, unknown tool type, service enumeration, platform blocking and timing regularity all appear in earlier work or official documentation.
- **What may be new is measurement, not mechanism:** whether the platform protection actually covers the ways games read touches, how often legitimate input carries the same markers, and what blocking does to the player and to assistive tools.
- **"Not found" is not "does not exist."** This was a targeted web search, not a systematic review (see section 8). No candidate below should be called novel in a publication yet.

### How to read the evidence labels

| Label | Meaning |
|---|---|
| **Read** | I read the primary source |
| **Partial** | Abstract, excerpt or tool summary only |
| **Source** | Derived from reading Android or library source; not run |
| **Ours** | From our case study (`ANTI_CHEAT_RESEARCH.md`, Android 17 emulator) |

## 2. The three named works

### 2.1 Kim and Lee (2015), macro detection from touch events

[Journal of KIISC 25(5):1123-1129](https://koreascience.or.kr/article/JAKO201533678768401.page), DOI 10.13089/JKIISC.2015.25.5.1123. **Read** (Korean body; figures and tables are images and were not read).

- **Threat:** repetitive-play macros, both Android apps (FRep, HiroMacro) and desktop tools driving an emulator.
- **Data:** `getevent` over ADB, converted to MotionEvent-like values: coordinates, touch area, movement count, duration.
- **Method:** (a) touch area is 0 for emulator, mouse and app-injected touches; (b) one coordinate making up most touches indicates a macro; (c) an identical touch sequence across two stages indicates record-and-replay.
- **Evaluation:** three games, five human users with ten sessions each.
- **Result claimed:** 100% accuracy and 0% false positives. The body text states no missed detections; I could not find a false-positive count outside the image tables.
- **Limits:** touch area is device-dependent (a Huawei phone reported 0 for real touches). No numeric threshold is given. The number of macro runs is not stated. Coordinate randomisation defeats rule (b).

**Against ours:** their area signal matches our `touchMajor = 0` observation, and their Huawei exception is a warning not to rely on it. They had human data; we have none. They predate accessibility gesture injection as a mainstream route and the platform markers.

A [2023 student repository](https://github.com/OneCrazyman/Detect_Random_Gamebot) citing this paper addresses coordinate randomisation with clustering, on one game and 15 data points (**Partial**: README only).

### 2.2 Wong and Yiu (2019), auto-clickers in mobile games

[JoWUA 10(3):65-80](https://isyou.info/jowua/papers/jowua-v10n3-4.pdf). **Read** in full. The paper prints DOI 10.22667/JOWUA.2019.09.30.045, but index pages list a DOI ending `.065`; check before citing.

- **Threat:** bidding bots in FIFA Mobile and NBA Live Mobile.
- **Automation tested:** a desktop macro (Pulover's Macro Creator) clicking in the Nox emulator, with 15-pixel offsets. Not Android accessibility injection.
- **Data:** mouse logging on the PC; `getevent` on a rooted phone.
- **Features:** mean distance to k-means cluster centres, normalised by screen resolution; clicks per second.

| Game | Source | Adjusted distance | Clicks per second |
|---|---|---|---|
| FIFA Mobile | Auto-clicker | 0.0150 | 1.20 |
| FIFA Mobile | Human, phone | 0.0255 | 0.49 |
| NBA Live Mobile | Auto-clicker | 0.0165 | 1.11 |
| NBA Live Mobile | Human, phone | 0.0308 | 0.53 |

- **Limits:** no participant count, threshold, error rate or variance is reported. Participants were asked to imitate the bot. The authors state that making the clicker more human-like can escape detection.

**Against ours:** they measure behaviour; we measure provenance. Their rates come from menu bidding and do not transfer to shooter firing (our presets are far faster). Neither study supports a false-positive estimate.

### 2.3 iCreate-Impact/InputGuard

[Repository](https://github.com/iCreate-Impact/InputGuard), created July 2026, no licence. **Read** (Android detector and build files; not run).

- **Android signals:** monkey or test harness; missing or virtual input device (-40); tool type other than finger or stylus (-15); zero-duration tap; constant pressure or size; straight swipes; uniform timing; ADB enabled; known Appium and UiAutomator packages. Score 70 or more is authentic, below 40 synthetic.
- **Not present:** the accessibility flag, accessibility service enumeration, `verifyInputEvent`, blocking, tests or any evaluation.
- **Stated limits:** client-side only; hardware clickers look real; accessibility users may look synthetic; thresholds need tuning.
- It also has a Windows port, which does not bear on Android.

**Derived from the code, not run:** a stationary accessibility-injected tap would lose 40 and 15 points, scoring 45, "uncertain". With ADB enabled it would score 35, "synthetic". So the verdict can turn on a setting unrelated to the tap.

**Naming collision:** our detector module is also called "InputGuard" (`dev.inputguard`), and theirs is older. Rename ours before any release, and do not reuse their unlicensed code.

## 3. Other prior art that overlaps our findings

| Work | What it already covers | Measured results published | Evidence |
|---|---|---|---|
| [Alibaba Cloud blog](https://www.alibabacloud.com/blog/when-ai-agents-take-over-phones-how-to-monitor-on-mobile-devices_603012), April 2026 | Flag `0x800`, gesture-capable service checks, ADB signals; warns of accessibility false positives | None | Read |
| [e-Garcia/botlab](https://github.com/e-Garcia/botlab), October 2026, MIT | Flag `0x800`, device ID, tool/non-tool service listing, `ACTION_CLICK` without touch, tap position and rhythm, data-sensitive view | None | Read (main files) |
| [dsh-Go issue 296](https://github.com/ccch1mneyyy/dsh-Go/issues/296) | Real finger taps on an accessibility overlay carrying `0x800` and device ID -1 on Android 13 vendor builds | Author's logs, 15 of 15 on one phone | Read; third-party, unverified |
| [Click-fraud study, CCS 2021](https://arxiv.org/pdf/2105.11103) | Synthetic and humanised clicks in Android apps | Yes | Partial |
| [FraudDetective, NDSS 2021](https://www.ndss-symposium.org/wp-content/uploads/ndss2021_3B-1_23161_paper.pdf) | Attributing forged touches in ad fraud | Yes | Partial |
| [BeCAPTCHA](https://arxiv.org/pdf/2005.13655) | Human versus bot from touch and motion sensors | Yes | Partial |
| [ActReal, 2026 preprint](https://arxiv.org/abs/2608.30038) | Behavioural touch and sensor detectors often accept input from a privileged system-level executor | Yes | Partial |
| [US patent 11157621](https://image-ppubs.uspto.gov/dirsearch-public/print/downloadPdf/11157621) | Detecting and preventing auto-clicks using hover and fingerprint events | Not applicable | Partial |

ActReal bounds what we may claim: provenance flags identify accessibility injection, not automation in general, and behaviour alone is not a reliable fallback.

## 4. Accessibility security research and official mechanisms

### 4.1 Research

This literature mostly treats accessibility services as a malware channel, not a cheating tool.

- [DVa, USENIX Security 2024](https://www.usenix.org/system/files/sec24summer-prepub-136-xu-haichuan.pdf): extracting victims and abuse vectors from accessibility malware (**Partial**).
- [FAU study of accessibility and UI security](https://www.cs1.tf.fau.de/research/system-security-group/how-androids-ui-security-is-undermined-by-accessibility/): data leakage and attacks with an enabled service; dated (**Partial**).
- [Overlay attacks on vendor Android, NDSS 2024](https://www.ndss-symposium.org/wp-content/uploads/2024-35-paper.pdf) (**Partial**).
- [Banking-app accessibility abuse testing, 2026 preprint](https://arxiv.org/pdf/2601.21258) (**Partial**).
- [Indirect prompt injection through accessibility, 2026 preprint](https://arxiv.org/abs/2608.08939): about agents being hijacked, not about detecting input (**Partial**).

### 4.2 Platform and store mechanisms

| Mechanism | Documented behaviour | Gap for games |
|---|---|---|
| [`accessibilityDataSensitive`](https://developer.android.com/privacy-and-security/risks/tapjacking) | Android 14+: non-tool services cannot read or act on the view. Android 16+: their `dispatchGesture` touches are also blocked | Pages read say nothing about NDK, `NativeActivity`, GameActivity or engines |
| `filterTouchesWhenObscured` | Drops touches on obscured windows; also marks the view data-sensitive | Same |
| [Google's announcement](https://android-developers.googleblog.com/2025/12/enhancing-android-security-stop-malware.html) | A false `isAccessibilityTool` declaration is rejected by Play and blocked by Play Protect | Policy control, not proof of purpose; says little about sideloading |
| [Play AccessibilityService policy](https://support.google.com/googleplay/android-developer/answer/10964491) | Automation tools are not accessibility tools; non-tools need disclosure and consent | Applies to Play distribution |
| [`appAccessRiskVerdict`](https://developer.android.com/google/play/integrity/verdicts) | Reports apps able to capture, control or overlay; excludes verified accessibility services | Shows capability, not use |
| [Advanced Protection, Android 17](https://thehackernews.com/2026/03/android-17-blocks-non-accessibility.html) | Reported to revoke accessibility access from non-tools | Press report of a beta; shipping behaviour not checked. Opt-in, so cheaters need not enable it |
| `dispatchGesture` ([reference](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService)) | Gestures in progress, including the user's, are cancelled | Documented, so our cancellation finding is a confirmation |

The announcement presents `accessibilityDataSensitive` as an Android 16 feature, while the tapjacking page dates its read and action restrictions to Android 14. State the version per behaviour.

### 4.3 Where the filter sits

**Source.** In Android 16 and 17 the drop happens in `View.onFilterTouchEventForSecurity`. `InputDispatcher` only sets flags. In Android 17, `View.dispatchTouchEvent` runs the filter before any touch listener and returns "not handled" for a dropped event.

**Source.** Jetpack [GameActivity](https://android.googlesource.com/platform/frameworks/opt/gamesdk/+/refs/heads/gamesdk-main/game-activity/src/main/java/com/google/androidgamesdk/GameActivity.java) takes touches through an `OnTouchListener` on its `SurfaceView` and forwards device ID, source and flags to native code. Its native event structure also carries per-pointer tool type. Unity's [documentation](https://docs.unity.com/en-us/engine/current/manual/platform-specific/android/developing/application-entries) lists GameActivity as the default entry for new projects.

**Hypotheses that follow, none tested:**

1. GameActivity is protected only if its `SurfaceView` or an ancestor is marked sensitive.
2. A dropped event is "not handled", so it may reach a parent or `Activity.onTouchEvent`. Marking only a child view could then fail for code that reads input there.
3. `NativeActivity` hands its input queue to native code, and may receive events without View filtering. The `ViewRootImpl` routing was **not** verified.

## 5. Comparison with our research

| Our finding | Prior art | Status |
|---|---|---|
| F1: flag, virtual device, unknown tool | Alibaba, botlab, dsh-Go; AOSP comment | **Replication.** Our counts and per-version source table add detail |
| F2: `verifyInputEvent` authenticates the markers | Official API; no anti-automation use found in this search | Minor extension |
| F3: services visible without permission | Alibaba, botlab | Replication |
| F4: whole-millisecond, constant timing | Regularity: 2015, 2019, InputGuard, botlab. Whole-millisecond grid: not found | Mostly replication |
| F5: batch pattern | Specific to our own tool | Not a general result |
| F6: fixed coordinates | 2015, 2019 | Replication |
| F7: injection cancels real touches | Documented in the API reference | Confirmation |
| F8: overlay not marked obscured | Android 12 behaviour notes | Confirmation |
| Sensitive view blocks injected taps | Official documentation | Confirmation on one emulator |

### Weaknesses in our current study

- Runtime evidence is one Android 17 emulator. The new harness has only smoke data on Android 14.
- No human, assistive-tool, vendor-device, native-engine or physical-trigger data.
- No related-work section, and the report's references omit all of section 2.
- The report names a Galaxy S23 Ultra for follow-up; the current workflow targets an S24 Ultra (SM-S928U1).
- The report's suggestion that device ID separates real from flagged touches on Android 15 is challenged by the dsh-Go logs (a different version and window type, so not refuted).

## 6. Research questions

Ranked by usefulness and by how little prior work was found.

| | Question | Closest prior work | What would be new | Confidence it is open |
|---|---|---|---|---|
| **RQ1** | Which game input paths does the Android 16+ protection actually cover? | Official docs describe views only | First measured coverage matrix across View, GameActivity-style, Activity fallback and native queue, with a safe integration recipe | Moderate |
| **RQ2** | When do **legitimate** touches carry accessibility or virtual-device markers? | dsh-Go anecdote; our source reading of Android 14-17 | Measured matrix by version, window type, idle service and vendor | Moderate |
| **RQ3** | What do real assistive tools emit, and which of them does each policy block? | General warnings (Alibaba, InputGuard) | Measured compatibility results for named tools | Moderate |
| **RQ4** | Does blocking protect the player? Injected gestures cancel touches in the system, before any view filter | API reference documents cancellation | Measured residual harm with protection on, by version | Moderate to low |
| **RQ5** | Do per-event classifiers mislabel injected `ACTION_CANCEL`, which our source reading shows is marked as tool-originated? | Not found in one targeted search | A small, concrete pitfall with a fix | Low until run |
| **RQ6** | Do engines preserve the markers up to game code? | GameActivity source carries them | Unity and Unreal measurements | Moderate; GameActivity part already answered by source |

**Not worth pursuing now:** another timing or dispersion classifier. The area is occupied, a credible false-positive rate needs thousands of players, and ActReal shows behavioural detectors can fail against stronger injection.

## 7. Candidate contributions

Each depends on results we do not have yet.

1. A reproducible coverage matrix for the platform protection in game-style input paths (RQ1).
2. An open false-positive test suite for input provenance, covering versions, windows, services and assistive tools (RQ2, RQ3).
3. Developer guidance that states where to set the protection, what it leaves unprotected and whom it affects (RQ1, RQ3, RQ4).

A negative result is also useful: if the protection covers every path, developers can rely on a one-line change.

## 8. Limits of this review

- Targeted web searches only. ACM DL, IEEE Xplore, Google Scholar, patent databases, DBpia full text and Chinese-language literature were not searched systematically.
- Entries marked **Partial** should be read in full before being cited.
- Some pages were read through an automated fetch tool that truncates long documents.
- No third-party code was run.
- Citation chasing was not done: nothing here shows who has cited the 2015 and 2019 papers since.

**Before claiming novelty:** run forward and backward citation searches on both papers, query ACM and IEEE for each RQ, and search the Android issue tracker and AOSP change history for RQ1, RQ2 and RQ5.
