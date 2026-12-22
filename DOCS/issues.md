# Project Issues - Index (Documentation Rule D2)

*The one file read at a session's start. One line per item; full texts in `DOCS/issue_details.md` (standing decisions at its top, then one section per ID: read only what is needed), device and build procedures in `DOCS/operational_notes.md`, what each version did in its commit message (`git log`).*

## ▶️ Resumption State
- **Git**: every version up to Dec22.10 committed, tagged and pushed; relay v6.054 (`4d8c2e1`, O244). The relay stores no rows: the Sensor holds up to 5000 offline rows in memory and 10 000 history rows in a file (user question 2026-12-22).
- **Running device tests**: none. The A15's background log (O227 stage C's input) pulled in Dec17.6: 2642 min, 2026-12-15 22:32 to 2026-12-17 18:33, `RECORDINGS/background.jsonl` and `background.txt`.
- **Relay**: live since 2026-12-01, v6.054 since 2026-12-16, `push: on`; Render free plan 5 GB a month.
- **PC**: AGP 9.5.3 (built-in Kotlin), Kotlin 2.4.21, KSP 2.3.14, Hilt 2.60.1, Gradle 9.9.3 (local zip `C:/gradle-downloads`), compileSdk and targetSdk 35; unit tests debug only. Build troubles: `DOCS/operational_notes.md`.
- **Release builds**: R8 on in both apps (keep files `app-*/proguard-rules.pro`); a library failing only in release usually needs a keep rule there.
- **Phones (user decision 2026-12-17, Dec17.7: the Redmi `X` is in the field, the S21FE's Monitor follows the A15)**: Redmi Note 9 (`40e0e4b30406`, MIUI 13, Android 12, Hebrew; adb over Wi-Fi `192.168.1.105:5555`, the cable flaky; installs need the screen unlocked and the prompt tapped, MIUI device notes in `DOCS/operational_notes.md`) = release Sensor Dec17.4 only, as `X` (Phone Setup: 1 item missing, likely MIUI Autostart, App info's switch); Android 12 cannot cut one app's network, so push-only tests need the S21FE. A15 (`R58X40GV2AR`; adb over Wi-Fi at its own address when set up) = release Sensor `S-A15` (Phone Setup complete) and release Monitor B (`com.jd.app.monitor.b`, Dec22.10), unpaired since 2026-12-22 (user decision: the S21FE's Sensor app `S-S21` was gone, so Monitor B kept alarming "no connection"); S21FE (`R5CRC14PG4F`, personal use: check the app in front inside the same `adb shell` command as the taps; Hebrew; map 339 dp at font scale 1.3) = release Monitor Dec22.10 (ID `M-S21`) following `S-A15`; no Sensor app there. Nobody follows `X` now. Stopping a Sensor for a test: `cmd notification disallow_listener com.jd.app.sensor/com.jd.app.sensor.SilentNotificationListener` then `am force-stop` (`allow_listener` restarts it in the background). With several phones connected install pinned (`adb -s <serial> install -r`).
- **Tests on a phone**: never `connectedDebugAndroidTest`; `am instrument` with `HiltTestRunner` (`DOCS/operational_notes.md`).

## 🟢 Status: PASSED (Dec22.10)
Last version: Dec22.10 (O267, the user's review of the Monitor's Graphs on the S21FE): summary lines without units (the unit is in the title), so each fits one line; the Battery key names charging once; the Seat strip's colour key behind the Summary button; scales in two round steps (0/5000/10k, -80/-40/0, 0/150k/300k; counts by whole numbers) with short axis labels in the normal font; full unit suite 1517/1517, debug and release builds passed; phone tests GraphsDirectionTest and OverlayHeaderIconTest 4/4, GraphsLayoutTest and TextFitTest 9/9 on the A15; seen on the S21FE (release Monitor Dec22.10); device audit not needed. Before it, Dec22.9 (O264 stage 1, O266 limit 5): chase mode on the Sensor: after a breach below 90 % battery without outside power, only the location, the breach alarm, GNSS status and the cell signal run (microphone, motion, seat and light closed, Info "Paused (chase mode)", no mic-off alarm); a fix every 5 s down to 50 %, 15 s down to 20 %, 30 s below, the location request following, a fix current for its step + 5 s; rows in batches at most 30 s apart (alarm, start and end rows at once); events on, step and off (home again, on power); the `chase` row flag and the Monitor's gold CHASE chip; the Monitor's one-phone graphs draw their main line in their phone's colour (the Sensor's green, Sensor rows purple), thin lines kept; full unit suite 1514/1514, debug and release builds passed; no phone test (a live chase needs a breach below 90 %); device audit not needed (the start-up path is unchanged; the new code runs only in chase mode). Before it: `git log`.

## 🎯 Next Resumption Focus
**On hold** (user decision 2026-12-17): all sit work: row 104 (O188 with O150, O163 and its limits, O227 stage C, more takes, the live model check) and the sit chapters (O188 part 5, 263.2, 275.2, 284 to 287, 289.2, 290.2): the phone cannot be taped to the tractor's seat. Reopen only when the user says so.
1. Chapter 282.2 (`/effort low`, version Dec19.1): a real drive with release Sensor and Monitor; the phones are set up; 2026-12-20's 90 s outing showed a correct breach and Home again; next a drive of 12 to 15 min outside home, the A15's log streamed to a PC file from the start (`logcat -v time -s REV_Event:* REV_SensorService:*`). Install Dec22.9 first and drive with the A15 below 90 % and unplugged: chase mode's live check (O264: the on event, the CHASE chip, fixes at the step, batches, the off event at home).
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
| 112 | ISSUE-DEC22.7-O264 | Chase mode stage 2: the Monitor's command to force chase mode on or off (stage 1, the Sensor's automatic mode and the CHASE chip, done in Dec22.9) | `/effort medium`; after the live check in 282.2 |
| 113 | ISSUE-DEC22.10-O267 | A graph's scale fitting the usual values, a spike above it drawn dashed (user decision 2026-12-22): Latency's 9555 ms minute flattens the rest | `/effort medium`; at a later opportunity |

## Open Gaps
High and Medium only; the Low ones (mostly "limits": what a finished fix gives up) are in `DOCS/issue_details.md` under Open Gaps. Active warning: Compose `SnapshotStateList` lock verification (monitored).
- **ISSUE-DEC1.6-O188 (Medium, on hold)**: sit detection's open limits (row 104); Low ones under it include O211 to O216, O222, O227 (stage C left), O228, O231, O239, O241, O242, O246 and O261 (possible false lifts of a Sensor lying still, Dec22.4: the user is asked whether the A15 was moved).
- **ISSUE-NOV5.0-O4 (Medium)**: test chapters needing a person or the S21FE.
- Low, in `DOCS/issue_details.md`: O262 limits (IDs case-sensitive, English default on Android 13+ only, Hebrew look not yet seen on a phone); O266 limits (the Sensor app's Graphs to follow the Monitor's later, Sensor-stop gray over the Monitor's lines); O264 limits (wake lock kept, graphs and Info run, motion re-arms after chase, not seen live); O267 limits (Seat key behind Summary, round scales may leave height unused, summary of the first line only).

## Strategic Simplification Ideas
None open.
