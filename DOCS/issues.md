# Project Issues - Index (Documentation Rule D2)

*The one file read at a session's start. One line per item; full texts in `DOCS/issue_details.md` (standing decisions at its top, then one section per ID: read only what is needed), device and build procedures in `DOCS/operational_notes.md`, what each version did in its commit message (`git log`).*

## ▶️ Resumption State
- **Git**: every version up to Dec9.7 committed, tagged and pushed; relay v6.051 (`35ddd05`).
- **Relay**: live since 2026-12-01, v6.051 since 2026-12-03 (traffic meter, O166), `push: on`; Render free plan 5 GB a month (46 MB used by 2026-12-03).
- **PC**: AGP 9.5.3 (built-in Kotlin), Kotlin 2.4.21, KSP 2.3.14, Hilt 2.60.1, Gradle 9.9.3 (local zip `C:/gradle-downloads`), compileSdk and targetSdk 35; unit tests debug only (about 1200). Build troubles: `DOCS/operational_notes.md`.
- **Release builds**: R8 on in both apps since Dec2.13 (keep files `app-*/proguard-rules.pro`); a library failing only in release usually needs a keep rule there.
- **Phones**: A15 (`R58X40GV2AR`): release (R8) Sensor Dec7.6 (`T`, Unrestricted, CAMERA granted by `pm grant`; after an install open the Sensor app for the camera type; Dec7.7 not yet installed: the A15 left adb at 21:10), debug Monitor Dec7.4 (`V`, follows `T`; database v5; uninstall before a Two-phone test; daily trail folder Download/GPS-Tracker picked, `2026-W49/` holds test days Dec05 and Dec06). Dec7.4 changed the graph wire: the S21FE's Monitor Dec4.0 gets no Sitting, Distance or per-second data from this Sensor until it is updated. S21FE (`R5CRC14PG4F`, personal use: check `com.jd.app.monitor` in front inside the same `adb shell` command as the taps): release (R8) Monitor Dec4.0 (`Appear on top` allowed), ID `V3`, follows `T` (do not re-pair), placement `Chair`, one Home Point, radius 150 m, Silent off (since Dec4.0 Silent stops only the siren: alarms are still raised and recorded), Power alert on, full-screen alarms and DND access granted. With both connected install pinned (`adb -s <serial> install -r`).
- **Tests on a phone**: never `connectedDebugAndroidTest`; `am instrument` with `HiltTestRunner` (`DOCS/operational_notes.md`).

## 🟢 Status: PASSED (Dec9.7)
Last version: Dec9.7, O227 (under O188), stage A of the seat's calm reference: each feature row carries `vibration` (the spread inside the 100 ms row: about 5 to 25 Hz with the accelerometer at about 50 Hz; a new CSV column, not yet a model feature); the Sensor logs each minute of the live rows (hour, percentiles of energy, vibration and tilt step, the decoder's seat state) to `files/models/background.jsonl` (7 days); `TESTS/pull_background.ps1` pulls it and writes `RECORDINGS/background.txt`; 1300 unit tests; not yet on a phone (chapter 288). Before it, Dec9.6, O188: fixes from a read-only recheck of O188: the teach page holds alerts only while the Monitor is seen and at most 30 min; every Retrain and Undo is answered; a retrained model that fails to load keeps the undo history; a span correction sets the live state only within the decoder's present run with no newer evidence (also from an unknown state); the tilt step is the turn between rows' gravity directions, the same in takes and live (seat model file version 3, `push_seat_model.ps1` needs Dec9.6); the review's other findings are Low gaps O217 to O226; the left-to-do list is in O188's section. Not yet on a phone. Before it, Dec9.5, O188: session 2 gains W01 and W02, the chair swivelled and rolled with a sitter, labelled `OTHER` like an empty roll (the seat stays occupied, never a stand-up), rehearsed in `Session2DryRunTest`; 1281 unit tests. Before it, Dec9.4, O188: the Graphs' Sitting panel has a second strip, the seat decoder's state per minute (unknown, empty, occupied, phone moved) with its sits and stand-ups, under the fixed rules' strip (user decision 2026-12-09: compare until the decoder drives the alarm); new graph fields at the end (older Monitors ignore them). Before it, Dec9.3: correcting or confirming a span event on the Monitor: `Right` / `Wrong, it was...` in a seat decoder event's details make its rows an example for the next retrain, the newest correction also puts the live seat state right; `Remove this example` (Events details, teach page) deletes a taught or judged example; new wire `seat_verdict`; 1279 unit tests; not yet on a phone (chapters 284 to 286; device audit for Dec9.1 to Dec9.3's service changes with the next A15 install: the A15 is off adb). Details: `git log`.

## 🎯 Next Resumption Focus
0. Row 102, O187: install Dec9.7 (Sensor and a debug Monitor; the device audit of Completion step 1 for Dec9.1 to Dec9.7's service changes; chapter 288; first check that the Sensor reads, renames and deletes adb-pushed files in `Android/data` (O188); includes Dec7.7, the O188 recording fixes, the live decoder, the moved-phone watch and pause, the gravity direction per row and the span events; `record_demo.ps1` needs Dec8.14 or later, `push_seat_model.ps1` Dec9.6; O227's device checks: the background log written and pulled, the Sensor's CPU and the log's size) on the A15 when it is back on adb (`/effort low`); then with the user at the A15: office light, light off, light on in the dark, screen off (details).
1. Row 73, O133 (`/effort low`): 265.2's outage over a day (the A15 in airplane mode with the Sensor running for over 24 h, then the S21FE's `REV_Backfill` `Requested` line).
2. Row 105, O210 (`/effort medium`): Phone Setup review, the Monitor's page on the S21FE, then the Sensor's on the A15.
3. Row 104, O188 (the left-to-do list in its section): with Dec9.6 on the A15, chapter 284 (teach mode, `/effort low`); then, the phone on the chair's frame, session 1 of `TESTS/record_session1.txt` (about 5 min, `/effort low`), then `TESTS/evaluate_recordings.ps1` and `RECORDINGS/timelines.html` (`/effort high` if the label models need rethinking; also settles O212, the synthetic takes' realism); then `TESTS/push_seat_model.ps1 -Seat empty` and a live check with `logcat -s REV_SeatLive` and the span events on the Monitor (first check that the pushed model loads); session 2 (`TESTS/record_session2.txt`, about 9 min) only if it goes well; also move the phone off its place for over 10 s and back: `REV_SeatLive` paused and resumed, the two events on the Monitor; then chapter 285 (retraining), chapter 286 (correcting span events) and chapter 287 (the decoder's strip in the Graphs). O227 stage B (the calm reference, `/effort high`) can be built before the A15 returns.
5. Chapters with the S21FE: 274.2 (reboot consent), 268.2 (a tap outside); O112 after the user's notes.
6. Chapter 270.2 (O16) with the user and the relay.
7. Chapters 280.2 and 281.2 (`/effort low`): the new SPAN dialog, and the Siren / Red alert screen checkboxes with an inhibited light, on the phones, with the next Monitor install (and a Sensor install for its `Inhibited` texts).
8. Chapter 282.2 (`/effort low`): a real drive with release Sensor Dec7.4 on the A15 (installed) and Monitor Dec7.4 on the S21FE, when the user allows that install.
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
| 102 | ISSUE-DEC1.3-O187 | Light sensor stuck at 0 lx: the camera as a second light meter; phases 1 and 2 done, install and light tests left | `/effort high`; the user at the A15 |
| 104 | ISSUE-DEC1.6-O188 | Sit detection umbrella (O150, O155, O163, O173): ML sequence learning and identification by annotated examples, the sit first; recording mode (Dec8.0), label models (Dec8.1), recording plan (Dec8.2), review (Dec8.3), dry run (Dec8.4), session 2 plan and sensor pauses (Dec8.5), hard dry run (Dec8.6), timelines page (Dec8.7), preflight (Dec8.8), live decoder (Dec8.9), moved-phone watch (Dec8.10) and pause (Dec8.11), phone-position check (Dec8.12), settled change (Dec8.14), span events on the Monitor (Dec9.0), teach mode (Dec9.1), retraining on the Sensor (Dec9.2), correcting span events (Dec9.3), the decoder's strip in the Graphs' Sitting panel (Dec9.4), seated chair moves in session 2 (Dec9.5), review fixes (Dec9.6), background log (Dec9.7, O227 stage A) done; session 1 when the A15 is back, then the barometer feature | `/effort high`; design discussion first; the user on a chair, later a parked car |
| 105 | ISSUE-DEC7.5-O210 | Phone Setup review by role: Monitor page on the S21FE, then Sensor page; each item checked, text corrected, how to make it green | The user at the S21FE; A15 for the Sensor page |

## Open Gaps
High and Medium only; the Low ones (mostly "limits": what a finished fix gives up) are in `DOCS/issue_details.md` under Open Gaps. Active warning: Compose `SnapshotStateList` lock verification (monitored).
- **ISSUE-NOV22.5-O133 (High)**: the remaining live checks (row 73).
- **ISSUE-DEC1.3-O187 (Medium)**: the A15's light sensor stuck at 0 lx (row 102).
- **ISSUE-DEC1.6-O188 (Medium)**: sit detection's open limits (row 104); Low ones under it include O211 to O227 (O227: the seat's calm reference, stages A to C).
- **ISSUE-NOV5.0-O4 (Medium)**: test chapters needing a person or the S21FE.
- **ISSUE-NOV6.0-O26 (Medium)**: the Sensor never run below API 35 (row 18).

## Strategic Simplification Ideas
None open.
