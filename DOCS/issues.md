# Project Issues - Index (Documentation Rule D2)

*The one file read at a session's start. One line per item; full texts in `DOCS/issue_details.md` (standing decisions at its top, then one section per ID: read only what is needed), device and build procedures in `DOCS/operational_notes.md`, what each version did in its commit message (`git log`).*

## ▶️ Resumption State
- **Git**: every version up to Dec27.0 committed, tagged and pushed; relay v6.058 (`5d167db`) deployed 2026-12-25. The relay stores no rows; the Sensor holds 5000 offline rows in memory, 10 000 history rows in a file.
- **Running device tests**: none. The A15's background log (O227 stage C's input) pulled in Dec17.6 (2642 min): `RECORDINGS/background.jsonl` and `background.txt`.
- **Relay**: live since 2026-12-01, `push: on`; Render free plan 5 GB a month.
- **PC**: AGP 9.5.3 (built-in Kotlin), Kotlin 2.4.21, KSP 2.3.14, Hilt 2.60.1, Gradle 9.9.3 (local zip `C:/gradle-downloads`), compileSdk and targetSdk 35; unit tests debug only. Build troubles: `DOCS/operational_notes.md`.
- **Release builds**: R8 on in both apps (keep files `app-*/proguard-rules.pro`); a library failing only in release usually needs a keep rule there.
- **Phones (user decision 2026-12-17, Dec17.7: the Redmi `X` is in the field, the S21FE's Monitor follows the A15)**: Redmi Note 9 (`40e0e4b30406`, MIUI 13, Android 12, Hebrew; adb over Wi-Fi `192.168.1.105:5555`, the cable flaky; installs need the screen unlocked (swipe only: `wm dismiss-keyguard`), no prompt in Dec25.15; its log keeps seconds (O323): capture live; MIUI device notes in `DOCS/operational_notes.md`) = release Sensor Dec27.0 only, as `X` (Phone Setup complete; its MIUI battery saver must stay `No restrictions`, O335); A15 (`R58X40GV2AR`; adb over Wi-Fi `192.168.1.164:5555`) = release Sensor Dec27.0 `S-A15` (by `install_release.ps1`; Phone Setup complete, English; no screen lock; holds the S21FE Monitor's home area) and release Monitor Dec27.0 `V` (seen following `X` on 2026-12-27; Phone Setup by adb but Samsung's never-sleeping list); Monitor B uninstalled (Dec24.7); S21FE (`R5CRC14PG4F`, adb over Wi-Fi `192.168.1.112:5555` (phone MAC, steady IP); Wi-Fi drop: `adb connect`; reboot: USB, then `adb tcpip 5555`; personal use: check the app in front inside the same `adb shell` command as the taps; Hebrew; map 339 dp at font scale 1.3) = release Monitor Dec27.0 (ID `M-S21`, Hebrew) following `S-A15` (Red alert screen on; light alarm off by the user, as sound; Sensor Connection Offline on, Relay Server Disconnected and Local Internet Offline off); no Sensor app there. Stopping a Sensor for a test: `cmd notification disallow_listener com.jd.app.sensor/com.jd.app.sensor.SilentNotificationListener` then `am force-stop`; restart: `allow_listener`, then open the app (the listener alone leaves the service stopped). With several phones connected install pinned (`adb -s <serial> install -r`).
- **Tests on a phone**: `am instrument` with `HiltTestRunner`, never `connectedDebugAndroidTest`.

## 🟢 Status: PASSED (Dec27.0)
Last version: Dec27.0 (the Hebrew power chip, O326), on all three phones. Chapter 298.2 passed (Dec27.1, docs only): on the S21FE the Hebrew Lift panel, the power chip and a real lift (44 cm with its alert band).

## 🎯 Next Resumption Focus
**On hold** (user decision 2026-12-17): all sit work: row 104 (O188 with O150, O163 and its limits, O227 stage C, more takes, the live model check) and the sit chapters (O188 part 5, 263.2, 275.2, 284 to 287, 289.2, 290.2): the phone cannot be taped to the tractor's seat. Reopen only when the user says so.
**Frozen for now** (user decision 2026-12-27, Dec27.0): chapters 282.2 (with it the live check of the Monitor's chase command, once row 112) and 283.2, row 72 (O122), O266, O262, O269 (row 114), O270 (row 115), O252 (row 108) and O4. Reopen only when the user says so.
1. *(Frozen)* Chapter 282.2 (`/effort low`): release Dec25.6 on the A15 (Sensor) and the S21FE (Monitor); Dec25.6's drive (`RECORDINGS/drive282_dec25.log`) checked breach, Home again and the chips; left: a few minutes outside home with the A15 below 90 % and unplugged, its log written on the phone (`DOCS/operational_notes.md`); also the look at the pages' header icons, the Graphs' cursor and compact view and the Monitor's own GNSS graphs on the S21FE. Left to see: chase mode's live check (O264: the on event, the CHASE chip, fixes at the step, batches, the off event at home; also the Monitor's command: AUTO CHASE / CHASE OFF chip, Off and Automatic by a tap; On by a tap seen on Dec24.15's walk; Dec25.16's resend: `logcat -s REV_ChaseCommand:*` on the Monitor).
2. O244's live check (`/effort low`; its phone tests passed in Dec22.3): a second Sensor phone under the same ID warns the Monitor with its app closed (`logcat -s REV_Push`); needs three phones (two Sensors and the Monitor).
3. *(Frozen)* Chapter 283.2 (`/effort low`): the jamming detectors (O184 and the GPS-only O296) in a shielding box, a garage and a lift with the user; then the thresholds.
4. O274 (`/effort medium`, user request 2026-12-23): an active sonar trial on the Redmi when it is connected; first its support flags only.

## Work Queue
Take one item at a time and display it before fixing it (Rule 1); read its section in `DOCS/issue_details.md` first.

| # | Issue | Work | Needs |
| :--- | :--- | :--- | :--- |
| 72 | ISSUE-NOV19.0-O122 | Monitor battery use with its permanent relay link | Very low; last |
| 81 | ISSUE-NOV25.22-O148 | Live audio or video, playback | Very low; discussion only |
| 104 | ISSUE-DEC1.6-O188 | Sit detection umbrella (O150, O155, O163, O173): recognition by annotated examples, the sit first; recording, review, live decoder, teach mode, background log (O227 A, B), the decoder drives the sit alarm, barometer, movement shape and heading done; more takes, session 2 and O227 stage C next | **On hold** (user 2026-12-17): the phone cannot be taped to the tractor's seat; then `/effort high` |
| 107 | ISSUE-DEC13.7-O240 | A height panel in the Monitor's Graphs (user request 2026-12-13); design discussion open | `/effort medium`; a Sensor phone with a barometer |
| 108 | ISSUE-DEC17.7-O252 | A satellite map background on the Monitor (user request 2026-12-16): four options, recommendation Esri World Imagery behind a map button | For the future; `/effort medium` |
| 110 | ISSUE-DEC17.8-O254 | The vehicle loaded onto a truck (user question 2026-12-17): a slow, smooth lift is missed without a barometer; the magnetometer as a new signal; the lift in a sitting period alarms since Dec17.9 | Design discussion; `/effort high`; a field test on the tractor |
| 114 | ISSUE-DEC23.1-O269 | Noise and light judged by the event's shape (a sharp rise that stays vs headlights, slow swells); step 1 first: the two alarms off, tamper evidence only (user decision 2026-12-23) | After some days of step 1; `/effort high` |
| 115 | ISSUE-DEC23.1-O270 | A noise and light background learned for the place | After O269; `/effort high` |
| 116 | ISSUE-DEC26.5-O340 | Review all Phone Setup items on every Sensor phone, judged by their effect; whether to require a complete setup (recommendation: warn, never block) | Medium; design discussion, `/effort high` |
| 117 | ISSUE-DEC26.5-O341 | The Monitor's own GNSS status: the same silent-status check as the Sensor's (O335) | Low; `/effort medium` |
| 118 | ISSUE-DEC27.0-O342 | Graphs past 7 days (user question 2026-12-27): a second level of 10-minute or hourly summaries kept 60 to 90 days | Design discussion; `/effort medium` |

## Open Gaps
High and Medium only; the Low ones (mostly "limits": what a finished fix gives up) are in `DOCS/issue_details.md` under Open Gaps. Active warning: Compose `SnapshotStateList` lock verification (monitored).
- **ISSUE-DEC26.4-O336 (Medium)**: a jamming alarm on the A15 from all satellites dropping to 0 at once (an engine pause, not a jammer); `/effort high`.
- **ISSUE-DEC26.3-O333 (Medium)**: two `S-A15` alarms (Dec25.13) reached neither Monitor; cause unknown; `/effort high`.
- **ISSUE-DEC25.10-O323 (Medium)**: Play services' location sensors keep the Redmi's sensor driver at about 15 % CPU; design discussion, `/effort high`.
- **ISSUE-DEC25.6-O317 (Medium)**: a false GPS jump on a stopped, untouched phone (10 m in 1 s at a claimed 1 m); a recognition algorithm needed; design discussion, `/effort high`.
- **ISSUE-DEC1.6-O188 (Medium, on hold)**: sit detection's open limits (row 104); Low ones under it include O211 to O216, O222, O227 (stage C left), O228, O231, O239, O241, O242, O246 and O261 (possible false lifts of a Sensor lying still, Dec22.4: the user is asked whether the A15 was moved).
- **ISSUE-NOV5.0-O4 (Medium)**: test chapters needing a person or the S21FE.
- Low, in `DOCS/issue_details.md`: O326 limits (the integrated height is not a true height; a short lift is cut at the scale's edge in the long views); O338 limits (a wrong place held a few seconds is trusted; a jump marker may be lost); O335 limits (the Phone Setup button's check not seen live; at least 60 s blind after a background start); O337 ("since the Sensor phone restarted" after an app update); the limits of O332, O327 to O329 (not yet seen on a phone), O325, O320, O322, O314, O316, O315, O313, O312, O310, O308, O306, O307, O304, O305, O300 to O303, O297, O299, O296, O294, O293, O291, O292, O290, O288, O289, O285 to O287, O284, O283, O282, O269 step 1, O277, O276, O272, O271, O262, O266, O264 and O267; O311 (known limitation, user decision 2026-12-25: the relay checks no key); O309 (Hebrew only).

## Strategic Simplification Ideas
- **SIMP-DEC26.2-S1** (future discussion): the Sensor's held-back alert count, unread since O328.
