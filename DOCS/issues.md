# Project Issues - Index (Documentation Rule D2)

*The one file read at a session's start. One line per item; full texts in `DOCS/issue_details.md` (standing decisions at its top, then one section per ID: read only what is needed), device and build procedures in `DOCS/operational_notes.md`, what each version did in its commit message (`git log`).*

## ▶️ Resumption State
- **Git**: every version up to Dec14.0 committed, tagged and pushed; relay v6.051 (`35ddd05`).
- **Running device test**: none; the A15 back online since 2026-12-13 10:35.
- **Relay**: live since 2026-12-01, v6.051 since 2026-12-03 (traffic meter, O166), `push: on`; Render free plan 5 GB a month (46 MB used by 2026-12-03).
- **PC**: AGP 9.5.3 (built-in Kotlin), Kotlin 2.4.21, KSP 2.3.14, Hilt 2.60.1, Gradle 9.9.3 (local zip `C:/gradle-downloads`), compileSdk and targetSdk 35; unit tests debug only (about 1200). Build troubles: `DOCS/operational_notes.md`.
- **Release builds**: R8 on in both apps since Dec2.13 (keep files `app-*/proguard-rules.pro`); a library failing only in release usually needs a keep rule there.
- **Phones**: A15 (`R58X40GV2AR`): release (R8) Sensor Dec13.4 (`T`, Unrestricted, all permissions granted again after chapter 291.2 (2); after an install open the Sensor app for the camera and microphone types), no Monitor (debug Dec13.6 uninstalled for the Two-phone test 2026-12-14; when reinstalled: `V` follows `T`, its own Siren off, daily trail folder Download/GPS-Tracker). S21FE (`R5CRC14PG4F`, personal use: check `com.jd.app.monitor` in front inside the same `adb shell` command as the taps): release (R8) Monitor Dec13.7 (since 2026-12-14, user consent; `Appear on top` allowed; Siren box unchecked), ID `V3`, follows `T` (do not re-pair), placement `Chair`, one Home Point, radius 150 m, Silent off (since Dec4.0 Silent stops only the siren: alarms are still raised and recorded), Power alert on, full-screen alarms and DND access granted. With both connected install pinned (`adb -s <serial> install -r`).
- **Tests on a phone**: never `connectedDebugAndroidTest`; `am instrument` with `HiltTestRunner` (`DOCS/operational_notes.md`).

## 🟢 Status: PASSED (Dec14.0)
Last version: Dec14.0: device tests only, both phones over adb (the user consented to using the S21FE): release Monitor Dec13.7 installed on the S21FE; chapter 293.2 (O232) (1) to (4) passed with the A15 cut by airplane mode: the alarm at once, a repeat 5 min after each acknowledgement (none while one is unacknowledged), nothing at the wake after 10 min locked, the end when the A15 came back, no repeat after; the siren part left (the S21FE's Siren box unchecked, every line `(silent)`). Before it, Dec13.7: O188 part 4, the barometer feature, code only: the per-row pressure step replaced by each movement's settled pressure change (median of the quiet rows on each side, in units of the barometer's own noise, `MotionRowFeatures.SETTLE_PRESSURE`), seat model file version 5 (`push_seat_model.ps1` needs code 321); synthetic takes with barometer noise and drift: the hard takes unchanged (exact 12/13, seat changes 13/13), a sit moving like a knock told apart 17/20, knocks 18/20 (without a barometer a guess) (`BarometerDryRunTest` 2, `MotionRecordingTest` +4); new Low gap O239 (its limits); 1366 unit tests. Before it, Dec13.6 (O238: an emptied span field draws All; chapter 280.2, 281.2's checkboxes), Dec13.5 (O237 opened, frame F2 passed; Samsung names corrected), Dec13.4 (O236: App info when Android no longer asks), Dec13.3 (chapter 294.2 passed, O234), Dec13.2 (O235: map buttons regrouped), Dec13.1 (O233: old positions gray on the map), Dec13.0 (O232: a raised tracker-offline alarm kept until a row is heard, repeated every 5 min once acknowledged; code only, chapter 293; O133's 13 h outage), Dec12.0 (O225: `SensorSeat`), Dec11.3 (O188's item 5: the seat decoder drives the sit alarm, `SeatAlarmJudge`; Low gap O231), Dec11.2 (LEARN leftovers removed), Dec11.1 (O224, O218, O226), Dec11.0 (O210's code part, chapter 291), Dec10.3 (O228 to O230, O221, O223, O219; chapter 290; device audit clean) and earlier: `git log`.

## 🎯 Next Resumption Focus
1. Chapter 293.2's siren part (`/effort low`, the user near the S21FE): tick its Siren box, cut the A15 (airplane mode, Wi-Fi off) for about 7 min: the siren with the alarm and with the repeat 5 min after the acknowledgement; then chapter 290 with the A15 on the chair.
2. Row 106, O237 frame F4 (`/effort low`): chapter 291.2 (1) and (3), the Monitor's page on the S21FE (Monitor Dec13.7 there since Dec14.0, with the corrected Samsung names).
3. Row 104, O188 (the left-to-do list in its section): with Dec10.2 on the A15 (chapter 284 done without a model; 289.2's after-drive text goes with 282.2's drive; the adb-pushed file rename shows with chapter 285's first retrain), the phone on the chair's frame, session 1 of `TESTS/record_session1.txt` (about 5 min, `/effort low`), then `TESTS/evaluate_recordings.ps1` and `RECORDINGS/timelines.html` (`/effort high` if the label models need rethinking; also settles O212, the synthetic takes' realism); then `TESTS/push_seat_model.ps1 -Seat empty` and a live check with `logcat -s REV_SeatLive REV_SeatAlarm` (the decoder-driven sit alarm, Dec11.3: sits, knocks and stand-ups on the chair) and the span events on the Monitor (first check that the pushed model loads); session 2 (`TESTS/record_session2.txt`, about 9 min) only if it goes well; also move the phone off its place for over 10 s and back: `REV_SeatLive` paused and resumed, the two events on the Monitor; then chapter 285 (retraining), chapter 286 (correcting span events) and chapter 287 (the decoder's strip in the Graphs). O227 stage C after a few days of the background log and session 1.
4. Row 73, O133 (`/effort low`): 265.2's outage over a day: 2 h and 13 h passed (Dec13.0); over 24 h only when the user wants it.
5. Chapters with the S21FE: 274.2 (reboot consent), 268.2 (a tap outside); O112 after the user's notes.
6. Chapter 270.2 (O16) with the user and the relay.
7. Chapter 281.2's rest (`/effort low`, the user at the A15, the Monitor on the S21FE): Siren off, screen on, Light off: a light gives `(inhibited)`; Light on: a red alert without siren; screen off, Siren on: a tilt sounds the siren with only the notification.
8. Chapter 282.2 (`/effort low`): a real drive with release Sensor and Monitor Dec10.2 (both installed); also 289.2's after-drive question text.
9. Chapter 283.2 (`/effort low`): the jamming detector in a shielding box, a garage and a lift with the user; then set the thresholds from the noted levels.

## Work Queue
Take one item at a time and display it before fixing it (Rule 1); read its section in `DOCS/issue_details.md` first.

| # | Issue | Work | Needs |
| :--- | :--- | :--- | :--- |
| 18 | ISSUE-NOV6.0-O26 | Run the Sensor on the Redmi Note 9 (API 31) | The user; relay live |
| 72 | ISSUE-NOV19.0-O122 | Monitor battery use with its permanent relay link | Very low; last |
| 73 | ISSUE-NOV22.5-O133 | Relay live again: the remaining live checks | The user at the A15 for some |
| 81 | ISSUE-NOV25.22-O148 | Live audio or video, playback | Very low (confirmed 2026-12-08); discussion only |
| 85 | ISSUE-NOV25.22-O152 | English or Hebrew (RTL) | Deferred (user 2026-12-07); very low |
| 104 | ISSUE-DEC1.6-O188 | Sit detection umbrella (O150, O155, O163, O173): ML sequence learning and identification by annotated examples, the sit first; recording mode (Dec8.0), label models (Dec8.1), recording plan (Dec8.2), review (Dec8.3), dry run (Dec8.4), session 2 plan and sensor pauses (Dec8.5), hard dry run (Dec8.6), timelines page (Dec8.7), preflight (Dec8.8), live decoder (Dec8.9), moved-phone watch (Dec8.10) and pause (Dec8.11), phone-position check (Dec8.12), settled change (Dec8.14), span events on the Monitor (Dec9.0), teach mode (Dec9.1), retraining on the Sensor (Dec9.2), correcting span events (Dec9.3), the decoder's strip in the Graphs' Sitting panel (Dec9.4), seated chair moves in session 2 (Dec9.5), review fixes (Dec9.6), background log (Dec9.7, O227 stage A), the seat's calm reference (Dec9.8, O227 stage B), one learning system: LEARN removed (Dec10.0, leftovers Dec11.2), the decoder drives the sit alarm (Dec11.3), the settled pressure change (Dec13.7, barometer) done; session 1 when the A15 is back | `/effort high`; design discussion first; the user on a chair, later a parked car |
| 106 | ISSUE-DEC13.5-O237 | Phone Setup per phone and role, six frames: F1 A15 Sensor (passed), F2 A15 Monitor (passed, Dec13.5), F3 S21FE Sensor, F4 S21FE Monitor (chapter 291.2 (1), (3)), F5 Redmi Note 9 Sensor, F6 Redmi Note 9 Monitor (F5, F6: no Xiaomi items yet); O210 merged in | Each phone; the user at the S21FE; the Redmi with O26 |
| 107 | ISSUE-DEC13.7-O240 | A height panel in the Monitor's Graphs (user request 2026-12-13); design discussion open (accelerometer, GPS) | `/effort medium`; a Sensor phone with a barometer to see it live |

## Open Gaps
High and Medium only; the Low ones (mostly "limits": what a finished fix gives up) are in `DOCS/issue_details.md` under Open Gaps. Active warning: Compose `SnapshotStateList` lock verification (monitored).
- **ISSUE-NOV22.5-O133 (High)**: the remaining live checks (row 73).
- **ISSUE-DEC1.6-O188 (Medium)**: sit detection's open limits (row 104); Low ones under it include O211 to O217, O220, O222, O227 (O227: the seat's calm reference, stage C left), O228's limits, O231 (the decoder-driven sit alarm) and O239 (the settled pressure change).
- **ISSUE-NOV5.0-O4 (Medium)**: test chapters needing a person or the S21FE.
- **ISSUE-NOV6.0-O26 (Medium)**: the Sensor never run below API 35 (row 18).

## Strategic Simplification Ideas
None open.
