# Project Issues - Index (Documentation Rule D2)

*The one file read at a session's start. One line per item; full texts in `DOCS/issue_details.md` (standing decisions at its top, then one section per ID: read only what is needed), device and build procedures in `DOCS/operational_notes.md`, what each version did in its commit message (`git log`).*

## ▶️ Resumption State
- **Git**: every version up to Dec22.7 committed, tagged and pushed (Dec22.7 includes the earlier uncommitted chapter 282.2 edits of `TESTS/TEST_PROCEDURE.md`); relay v6.054 (`4d8c2e1`, O244). The relay stores no rows: the Sensor holds up to 5000 offline rows in memory and 10 000 history rows in a file (user question 2026-12-22).
- **Running device tests**: none. The A15's background log (O227 stage C's input) pulled in Dec17.6: 2642 min, 2026-12-15 22:32 to 2026-12-17 18:33, `RECORDINGS/background.jsonl` and `background.txt`.
- **Relay**: live since 2026-12-01, v6.054 since 2026-12-16, `push: on`; Render free plan 5 GB a month.
- **PC**: AGP 9.5.3 (built-in Kotlin), Kotlin 2.4.21, KSP 2.3.14, Hilt 2.60.1, Gradle 9.9.3 (local zip `C:/gradle-downloads`), compileSdk and targetSdk 35; unit tests debug only. Build troubles: `DOCS/operational_notes.md`.
- **Release builds**: R8 on in both apps (keep files `app-*/proguard-rules.pro`); a library failing only in release usually needs a keep rule there.
- **Phones (user decision 2026-12-17, Dec17.7: the Redmi `X` is in the field, the S21FE's Monitor follows the A15)**: Redmi Note 9 (`40e0e4b30406`, MIUI 13, Android 12, Hebrew; adb over Wi-Fi `192.168.1.105:5555`, the cable flaky; installs need the screen unlocked and the prompt tapped, MIUI device notes in `DOCS/operational_notes.md`) = release Sensor Dec17.4 only, as `X` (Phone Setup: 1 item missing, likely MIUI Autostart, App info's switch); Android 12 cannot cut one app's network, so push-only tests need the S21FE. A15 (`R58X40GV2AR`; adb over Wi-Fi at its own address when set up) = release Sensor `S-A15` (Phone Setup complete) and release Monitor B (`com.jd.app.monitor.b`, ID `M-A15`, Dec22.4's code shown as Dec22.3), unpaired since 2026-12-22 (user decision: the S21FE's Sensor app `S-S21` was gone, so Monitor B kept alarming "no connection"); S21FE (`R5CRC14PG4F`, personal use: check the app in front inside the same `adb shell` command as the taps; Hebrew; map 339 dp at font scale 1.3) = release Monitor Dec22.7 (ID `M-S21`) following `S-A15`; no Sensor app there. Nobody follows `X` now. Stopping a Sensor for a test: `cmd notification disallow_listener com.jd.app.sensor/com.jd.app.sensor.SilentNotificationListener` then `am force-stop` (`allow_listener` restarts it in the background). With several phones connected install pinned (`adb -s <serial> install -r`).
- **Tests on a phone**: never `connectedDebugAndroidTest`; `am instrument` with `HiltTestRunner` (`DOCS/operational_notes.md`).

## 🟢 Status: PASSED (Dec22.7)
Last version: Dec22.7 (O263, O265, user's small items): Info's detection settings read as their save time ("saved 14:05", "נשמרו 2026-12-19 22:02", "defaults, never saved"), also in the Sensor's applied event; Graphs: the Monitor's off time as light stripes (not brown, which was taken for red), a key for the backgrounds (empty, gray, stripes) behind a Summary (תקציר) button with the service stops and Monitor off time (hidden by default; the gold warning and event time stay), each summary on its own line, the off time no longer repeated in the connection summary, line height 1.25 em (the seat legend tight); full unit suite 1500/1500, debug and release builds passed, phone tests GraphsLayoutTest 4/4 and GraphsDirectionTest 2/2 on the A15; seen on the S21FE (release Monitor Dec22.7); device audit not needed. Queue added: O264 chase mode, O266 combined graphs. Before it, Dec22.6 (O262, user's small items): the Monitor starts in English (Android 13+, once per install); the map opens without its buttons; zoom buttons are magnifier icons without text; the Sensor's "System Idle" readable (theme text color, dimmed); the alarm screen names the app (`GPS Monitor B`) under ALARM; an ended alarm reads "at hh:mm:ss (event ended)" / "ב-... (האירוע הסתיים)", the Hebrew Sensor after a comma, the sit alarm "נגיעה או ישיבה ב<seat>"; the HUD shows IDs as typed (lowercase, Hebrew; IDs stay case-sensitive, O262 limit 1); full unit suite 1497/1497, debug and release builds passed, Monitor phone tests 28/28 on the A15. Before it: `git log`.

## 🎯 Next Resumption Focus
**On hold** (user decision 2026-12-17): all sit work: row 104 (O188 with O150, O163 and its limits, O227 stage C, more takes, the live model check) and the sit chapters (O188 part 5, 263.2, 275.2, 284 to 287, 289.2, 290.2): the phone cannot be taped to the tractor's seat. Reopen only when the user says so.
1. Chapter 282.2 (`/effort low`, version Dec19.1): a real drive with release Sensor and Monitor; the phones are set up; 2026-12-20's 90 s outing showed a correct breach and Home again; next a drive of 12 to 15 min outside home, the A15's log streamed to a PC file from the start (`logcat -v time -s REV_Event:* REV_SensorService:*`).
2. O244's live check (`/effort low`; its phone tests passed in Dec22.3): a second Sensor phone under the same ID warns the Monitor with its app closed (`logcat -s REV_Push`); needs three phones (two Sensors and the Monitor), so when the Redmi is back.
3. Chapter 283.2 (`/effort low`): the jamming detector in a shielding box, a garage and a lift with the user; then the thresholds.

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
| 112 | ISSUE-DEC22.7-O264 | Chase mode: after a breach on a low battery, the Sensor runs only its location (user 2026-12-22) | Design discussion; `/effort high` |
| 114 | ISSUE-DEC22.7-O266 | Monitor and Sensor graphs combined (battery, temperature, connection), each phone in its own colour (user 2026-12-22) | `/effort medium`; the third pair to decide |

## Open Gaps
High and Medium only; the Low ones (mostly "limits": what a finished fix gives up) are in `DOCS/issue_details.md` under Open Gaps. Active warning: Compose `SnapshotStateList` lock verification (monitored).
- **ISSUE-DEC1.6-O188 (Medium, on hold)**: sit detection's open limits (row 104); Low ones under it include O211 to O216, O222, O227 (stage C left), O228, O231, O239, O241, O242, O246 and O261 (possible false lifts of a Sensor lying still, Dec22.4: the user is asked whether the A15 was moved).
- **ISSUE-NOV5.0-O4 (Medium)**: test chapters needing a person or the S21FE.
- Low, in `DOCS/issue_details.md`: O262 limits (IDs case-sensitive, English default on Android 13+ only, Hebrew look not yet seen on a phone).

## Strategic Simplification Ideas
None open.
