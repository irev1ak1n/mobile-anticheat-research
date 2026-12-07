# Prior-art review: Android synthetic input, accessibility automation and mobile anti-cheat

First written 6 December 2026, updated 7 December 2026 after the emulator and phone runs.

## 1. Bottom line

- **The core detection signals are not new.** The accessibility flag, virtual device ID, unknown tool type, service enumeration, platform blocking and timing regularity all appear in earlier work or official documentation.
- **What this study adds is measurement, not mechanism.** Four results were not found in the sources below (section 5).
- **"Not found" is not "does not exist."** This was a targeted web search, not a systematic review (section 7). Nothing here should be called new or first.

### How closely each source was read

| Label | Meaning |
|---|---|
| **Read** | The primary source was read |
| **Partial** | Abstract, excerpt or tool summary only |
| **Source** | Android or library source, read and not run |

## 2. Three works close to the threat

### 2.1 Kim and Lee (2015), macro detection from touch events

[Journal of KIISC 25(5):1123-1129](https://koreascience.or.kr/article/JAKO201533678768401.page), DOI 10.13089/JKIISC.2015.25.5.1123. **Read** (Korean body; figures and tables are images and were not read).

- **Threat:** repetitive-play macros, both Android apps and desktop tools driving an emulator.
- **Method:** touch area of 0 for emulator, mouse and app-injected touches; one coordinate making up most touches; an identical touch sequence across two stages.
- **Evaluation:** three games, five human users with ten sessions each. It claims 100% accuracy and no false positives; no false-positive count was found outside the image tables.
- **Limits:** touch area depends on the device (one phone reported 0 for real touches). No numeric threshold is given.

**Against this study:** they had human data, which this study largely lacks. Their work predates the platform markers.

### 2.2 Wong and Yiu (2019), auto-clickers in mobile games

[JoWUA 10(3):65-80](https://isyou.info/jowua/papers/jowua-v10n3-4.pdf). **Read** in full. The paper prints DOI 10.22667/JOWUA.2019.09.30.045, but index pages list a DOI ending `.065`; check before citing.

- **Threat:** bidding bots in two football and basketball games, driven by a desktop macro in an emulator, not by Android accessibility injection.
- **Features:** spread of click positions around cluster centres, and clicks per second.
- **Limits:** no participant count, threshold, error rate or variance. The authors state that a more human-like clicker can escape detection.

**Against this study:** they measure behaviour; this study measures where an event came from. Neither supports a false-positive estimate.

### 2.3 iCreate-Impact/InputGuard

[Repository](https://github.com/iCreate-Impact/InputGuard), July 2026, no licence. **Read** (Android detector and build files; not run).

- Scores virtual or missing device, tool type, zero-duration taps, constant pressure or size, straight swipes, uniform timing, ADB state and automation packages.
- Does not use the accessibility flag, service enumeration, `verifyInputEvent` or blocking, and publishes no evaluation.

The detector in this repository was renamed to Touch Origin to avoid the name clash. None of their code is used.

## 3. Other work that overlaps the findings

| Work | What it already covers | Published measurements | Read |
|---|---|---|---|
| [Alibaba Cloud blog](https://www.alibabacloud.com/blog/when-ai-agents-take-over-phones-how-to-monitor-on-mobile-devices_603012), April 2026 | Flag `0x800`, gesture-capable service checks, ADB signals; warns of accessibility false positives | None | Read |
| [e-Garcia/botlab](https://github.com/e-Garcia/botlab), October 2026 | Flag `0x800`, device ID, tool and non-tool service listing, `ACTION_CLICK` without touch, tap position and rhythm, data-sensitive view | None | Read (main files) |
| [dsh-Go issue 296](https://github.com/ccch1mneyyy/dsh-Go/issues/296) | Real taps on an accessibility overlay carrying `0x800` and device ID -1 on an Android 13 vendor build | Author's logs, 15 of 15 on one phone | Read; third party, unverified |
| [FGA-Modified issue 119](https://github.com/puruuun/FGA-Modified/issues/119), October 2026 | Injected gestures and the user's touches cancelling each other in a game helper | Reported and reasoned from source, not measured | Read; third party, unverified |
| [Guardsquare, accessibility data sensitive](https://www.guardsquare.com/mobile-app-security-research-center/malware/accessibility-data-sensitive) | The protection as a defence against accessibility malware, API 34 and later; lists no ways around it | None | Read |
| [ActReal, arXiv:2608.30038](https://arxiv.org/abs/2608.30038) (Wang et al., August 2026) | A privileged executor forging touch and motion-sensor data; reports mean attack success of 77.5% per event and 71.1% for both channels together | Yes | Partial (abstract) |
| [Click-fraud study, CCS 2021](https://arxiv.org/pdf/2105.11103) | Synthetic and humanised clicks in Android apps | Yes | Partial |
| [FraudDetective, NDSS 2021](https://www.ndss-symposium.org/wp-content/uploads/ndss2021_3B-1_23161_paper.pdf) | Attributing forged touches in ad fraud | Yes | Partial |
| [BeCAPTCHA](https://arxiv.org/pdf/2005.13655) | Human versus bot from touch and motion sensors | Yes | Partial |
| [US patent 11157621](https://image-ppubs.uspto.gov/dirsearch-public/print/downloadPdf/11157621) | Detecting auto-clicks with hover and fingerprint events | Not applicable | Partial |

ActReal bounds what may be claimed here: the platform markers identify accessibility injection, not automation in general, and behaviour alone is not a reliable fallback.

Accessibility security research mostly treats these services as a malware channel, not a cheating tool: [DVa, USENIX Security 2024](https://www.usenix.org/system/files/sec24summer-prepub-136-xu-haichuan.pdf); [overlay attacks on vendor Android, NDSS 2024](https://www.ndss-symposium.org/wp-content/uploads/2024-35-paper.pdf); [banking-app accessibility abuse testing](https://arxiv.org/pdf/2601.21258); [prompt injection through accessibility](https://arxiv.org/abs/2608.08939) (all **Partial**).

## 4. Official mechanisms

| Mechanism | Documented behaviour | Not addressed by the pages read |
|---|---|---|
| [`accessibilityDataSensitive`](https://developer.android.com/privacy-and-security/risks/tapjacking) | From API 34 only declared tools can read or act on the view. From API 36 `dispatchGesture` touches from non-tools are also blocked | `dispatchTouchEvent` overrides, fallback handlers, native input queues, game engines |
| `filterTouchesWhenObscured` | Also marks the view data-sensitive | Same |
| [Google's announcement](https://android-developers.googleblog.com/2025/12/enhancing-android-security-stop-malware.html), December 2025 | Presents the protection with Android 16; false `isAccessibilityTool` declarations are against Play policy | Games |
| [`dispatchGesture`](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService) | Gestures in progress, including the user's, are cancelled | How far this reaches across windows, and what happens when the view rejects the injected touch |
| [Play AccessibilityService policy](https://support.google.com/googleplay/android-developer/answer/10964491) | Automation tools are not accessibility tools | Sideloaded apps |
| [`appAccessRiskVerdict`](https://developer.android.com/google/play/integrity/verdicts) | Reports apps able to capture, control or overlay; excludes verified accessibility services | Capability, not use |
| [`InputManager.verifyInputEvent`](https://developer.android.com/reference/android/hardware/input/InputManager) | Confirms signed fields of an event; `null` does not mean the event did not come from the system | Use against automation |
| `MotionEvent` reference | Public flag list | Neither `0x800` nor `0x1000` is listed |

AOSP's input dispatcher applies cancellation between devices per window ([change](https://android.googlesource.com/platform/frameworks/native/+/2899c55fc54fc13089396eb41b0c919612b1c16a%5E!/); also described in a [fork's pull request](https://github.com/DerpFest-AOSP/android_frameworks_native/pull/1)) (**Source**, and platform flags may change it). The follow-up experiment `f1` found the same from outside on Android 15 to 17; on Android 14 cancellation also reached a second window.

## 5. This study compared with prior work

Numbering follows `ANTI_CHEAT_RESEARCH.md`.

| Finding | Prior work | Status |
|---|---|---|
| F1, F2: markers of injected touches | Alibaba, botlab, dsh-Go; AOSP source comment | Replication; adds counts and a per-version source table |
| F3: real touches marked on Android 14 and 15 | dsh-Go reported it once on Android 13 | Reported before, anecdotally; adds a controlled matrix by version, service and window |
| F4: `verifyInputEvent` agrees with the markers | Official API | Minor extension |
| F5: enabled services visible without permission | Alibaba, botlab | Replication |
| F6: coverage of the protection by input path | Documentation describes views | **Not found in the targeted search** |
| F7: protection and app filtering block non-tool taps | Official documentation, botlab | Confirmation |
| F8: activation without a touch | Official documentation, botlab | Confirmation |
| F9: injection cancels the user's touch | API reference; FGA-Modified report | Confirmation of documented behaviour |
| F9: cancellation continues when the view rejects the injected tap, and its reach across windows | AOSP change history on per-window cancellation | **Measurement not found in the targeted search** |
| F10: cancel events of a non-tool injector carry the tool flag | Not found; follows from source | **Not found in the targeted search** |
| F11: constant timing and position | Kim and Lee, Wong and Yiu, InputGuard, botlab | Replication |
| F12: overlay not marked obscured | Android 12 behaviour notes | Confirmation |

### The strongest contributions the evidence supports

Each is a measured result on the builds tested. The wording to use is "we did not find a published measurement of this".

1. **Which game-style input paths the protection covers** (F6). Views and their touch listeners are covered; an `Activity.dispatchTouchEvent` override, parent and Activity fallbacks and a native input queue are not. Four emulator versions and one phone.
2. **Rejecting an injected tap does not remove its effect on the player** (F9). The player's gesture in the same window is still cancelled. That injection cancels touches is documented; the measurement with the protection on, by version, is what this adds.
3. **A version-dependent false-positive condition** (F3). With an idle gesture service, real touches carried the accessibility flag on the Android 14 and 15 images and not on 16, 17 or the phone.
4. **A labelling pitfall** (F10). A non-tool service's own cancel events carried the tool flag on 16, 17 and the phone.

## 6. Questions still open

| Question | State |
|---|---|
| What do real assistive tools emit, and which does each policy block? | Not measured |
| Do Jetpack GameActivity, Unity and Unreal preserve the markers, and does the protection cover them? | Not measured. [GameActivity source](https://android.googlesource.com/platform/frameworks/opt/gamesdk/+/refs/heads/gamesdk-main/game-activity/src/main/java/com/google/androidgamesdk/GameActivity.java) takes touches through a listener on its `SurfaceView`, which suggests it is covered when that view is marked (**Source**, untested). Unity's [documentation](https://docs.unity.com/en-us/engine/current/manual/platform-specific/android/developing/application-entries) lists GameActivity as the default for new projects |
| Do other manufacturers' builds behave the same? | One phone model |
| How often would a behaviour rule flag skilled players? | No human study |

A timing or dispersion classifier is not worth pursuing on this evidence: the area is occupied and a credible false-positive rate needs thousands of players.

## 7. Limits of this review

- Targeted web searches only, including a brief one in Chinese. ACM DL, IEEE Xplore, Google Scholar, patent databases and DBpia full text were not searched systematically.
- No citation chasing: nothing here shows who has cited the 2015 and 2019 papers since.
- Entries marked **Partial** should be read in full before being cited.
- One 2025 conference paper that surfaced in search (SCITEPRESS, number 146115) could not be retrieved and is not relied on.
- Some pages were read through a fetch tool that truncates long documents. No third-party code was run.

**Before claiming novelty:** search forward and backward citations, query ACM and IEEE for each contribution, and search the Android issue tracker and AOSP history for contributions 1, 2 and 4.
