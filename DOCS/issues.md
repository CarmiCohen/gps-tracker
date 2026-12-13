# Project Issues - Index (Documentation Rule D2)

*The one file read at a session's start. One line per item; full texts in `DOCS/issue_details.md` (standing decisions at its top, then one section per ID: read only what is needed), device and build procedures in `DOCS/operational_notes.md`, what each version did in its commit message (`git log`).*

## ▶️ Resumption State
- **Git**: every version up to Dec13.1 committed, tagged and pushed; relay v6.051 (`35ddd05`).
- **Running device test**: none; the A15 back online since 2026-12-13 10:35.
- **Relay**: live since 2026-12-01, v6.051 since 2026-12-03 (traffic meter, O166), `push: on`; Render free plan 5 GB a month (46 MB used by 2026-12-03).
- **PC**: AGP 9.5.3 (built-in Kotlin), Kotlin 2.4.21, KSP 2.3.14, Hilt 2.60.1, Gradle 9.9.3 (local zip `C:/gradle-downloads`), compileSdk and targetSdk 35; unit tests debug only (about 1200). Build troubles: `DOCS/operational_notes.md`.
- **Release builds**: R8 on in both apps since Dec2.13 (keep files `app-*/proguard-rules.pro`); a library failing only in release usually needs a keep rule there.
- **Phones**: A15 (`R58X40GV2AR`): release (R8) Sensor Dec11.0 (`T`, Unrestricted, CAMERA granted; after an install open the Sensor app for the camera and microphone types), debug Monitor Dec13.1 (`V`, follows `T`; uninstall before a Two-phone test; daily trail folder Download/GPS-Tracker picked). S21FE (`R5CRC14PG4F`, personal use: check `com.jd.app.monitor` in front inside the same `adb shell` command as the taps): release (R8) Monitor Dec10.2 (since 2026-12-10, user request; `Appear on top` allowed), ID `V3`, follows `T` (do not re-pair), placement `Chair`, one Home Point, radius 150 m, Silent off (since Dec4.0 Silent stops only the siren: alarms are still raised and recorded), Power alert on, full-screen alarms and DND access granted. With both connected install pinned (`adb -s <serial> install -r`).
- **Tests on a phone**: never `connectedDebugAndroidTest`; `am instrument` with `HiltTestRunner` (`DOCS/operational_notes.md`).

## 🟢 Status: PASSED (Dec13.1)
Last version: Dec13.1: O233 (new, user request): old positions gray on the map: the Sensor's dot gray with `Last seen N ago` once it is not heard (TRK's 35 s rule), the Monitor's own dot gray with `Last GPS fix N ago` when its GPS LED is (`MarkerFreshness.kt`); debug Monitor Dec13.1 on the A15, the Sensor heard there showed green without a label, the gray state not yet seen live (chapter 294.2); the Monitor's whole phone suite run: new Medium gap O234 (3 failures, also at Dec13.0); 1351 unit tests. Before it, Dec13.0, code only, not yet on a phone (chapter 293): O232 resolved: the S21FE's Events of the outage night showed the disconnect alarm ended and raised again at each blink of the Monitor's own link (its wake); a raised tracker-offline alarm is now kept until a row is heard, and an acknowledged one is raised again every 5 min like a breach (user decision 2026-12-13); O133's open-ended outage stopped by the user after about 13 h, the hole of 3067 rows backfilled in 4 s, the graphs continuous, the day-long goal not reached; 1345 unit tests. Before it, Dec12.0, code only: O225 resolved: the Sensor's seat wiring moved from `SensorService` into core-shared `SensorSeat` (the event log behind the new `EventRecorder`), tested by `SensorSeatTest` (12); core-ui runs its own instrumented tests, `SeatTeachScreensTest` (7) passed on the A15 in its own test app during O133's outage (pids unchanged); release Monitor Dec12.0 built for the S21FE (install allowed by the user 2026-12-12, the phone not yet connected); 1342 unit tests. Before it, Dec11.3, code only, not yet on a phone (needs session 1's model): O188's item 5: the seat decoder drives the sit alarm while it knows the seat (`SeatAlarmJudge`): a fixed sit waits for it (alarmed at once when its unsettled decoding agrees; a settled sit alarms, a knock, shift or quiet seat does not; unknown or nothing within 15 s: the fixed rule's alarm); a decoded sit on a seat known empty alarms alone; its stand-up ends the sitting period, the 15 min quiet end guards it; the fixed rules unchanged without a model, the state unknown or the phone moved; new Low gap O231; O188's left-to-do list corrected; O133's outage stepped: 2 h passed, the open-ended step running; 1330 unit tests. Before it, Dec11.2 (LEARN leftovers removed), Dec11.1 (O224, O218, O226), Dec11.0 (O210's code part, chapter 291), Dec10.3 (O228 to O230, O221, O223, O219; chapter 290; device audit clean) and earlier: `git log`.

## 🎯 Next Resumption Focus
0. Chapter 294.2 (O233, `/effort low`): the gray dots and their labels live on the A15 (the Sensor stopped for a minute), then O234 (`/effort medium`): the three failing Monitor phone tests.
1. When the S21FE is connected (install allowed by the user 2026-12-12): release Monitor Dec13.0 there (`TESTS/install_release.ps1 -Serial R5CRC14PG4F -Apps monitor`, the Monitor in front first), then chapter 293 (O232: the disconnect alarm through the S21FE's wake, its 5 min repeat; `/effort low`) and chapter 290 with the A15 on the chair.
2. Row 105, O210 (`/effort low`): chapter 291.2 (1) and (3), the Monitor's page on the S21FE after item 1; the Sensor page's refusal cases on the A15 after O133's outage (its read-only part passed 2026-12-11).
3. Row 104, O188 (the left-to-do list in its section): with Dec10.2 on the A15 (chapter 284 done without a model; 289.2's after-drive text goes with 282.2's drive; the adb-pushed file rename shows with chapter 285's first retrain), the phone on the chair's frame, session 1 of `TESTS/record_session1.txt` (about 5 min, `/effort low`), then `TESTS/evaluate_recordings.ps1` and `RECORDINGS/timelines.html` (`/effort high` if the label models need rethinking; also settles O212, the synthetic takes' realism); then `TESTS/push_seat_model.ps1 -Seat empty` and a live check with `logcat -s REV_SeatLive REV_SeatAlarm` (the decoder-driven sit alarm, Dec11.3: sits, knocks and stand-ups on the chair) and the span events on the Monitor (first check that the pushed model loads); session 2 (`TESTS/record_session2.txt`, about 9 min) only if it goes well; also move the phone off its place for over 10 s and back: `REV_SeatLive` paused and resumed, the two events on the Monitor; then chapter 285 (retraining), chapter 286 (correcting span events) and chapter 287 (the decoder's strip in the Graphs). O227 stage C after a few days of the background log and session 1.
4. Row 73, O133 (`/effort low`): 265.2's outage over a day: 2 h and 13 h passed (Dec13.0); over 24 h only when the user wants it.
5. Chapters with the S21FE: 274.2 (reboot consent), 268.2 (a tap outside); O112 after the user's notes.
6. Chapter 270.2 (O16) with the user and the relay.
7. Chapters 280.2 and 281.2 (`/effort low`): the new SPAN dialog, and the Siren / Red alert screen checkboxes with an inhibited light, on the phones, with the next Monitor install (and a Sensor install for its `Inhibited` texts).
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
| 104 | ISSUE-DEC1.6-O188 | Sit detection umbrella (O150, O155, O163, O173): ML sequence learning and identification by annotated examples, the sit first; recording mode (Dec8.0), label models (Dec8.1), recording plan (Dec8.2), review (Dec8.3), dry run (Dec8.4), session 2 plan and sensor pauses (Dec8.5), hard dry run (Dec8.6), timelines page (Dec8.7), preflight (Dec8.8), live decoder (Dec8.9), moved-phone watch (Dec8.10) and pause (Dec8.11), phone-position check (Dec8.12), settled change (Dec8.14), span events on the Monitor (Dec9.0), teach mode (Dec9.1), retraining on the Sensor (Dec9.2), correcting span events (Dec9.3), the decoder's strip in the Graphs' Sitting panel (Dec9.4), seated chair moves in session 2 (Dec9.5), review fixes (Dec9.6), background log (Dec9.7, O227 stage A), the seat's calm reference (Dec9.8, O227 stage B), one learning system: LEARN removed (Dec10.0, leftovers Dec11.2), the decoder drives the sit alarm (Dec11.3) done; session 1 when the A15 is back, then the barometer feature | `/effort high`; design discussion first; the user on a chair, later a parked car |
| 105 | ISSUE-DEC7.5-O210 | Phone Setup review by role: code part (live status on both pages, buttons, texts) done in Dec11.0; chapter 291 on the phones left | The user at the S21FE; A15 for the Sensor page |

## Open Gaps
High and Medium only; the Low ones (mostly "limits": what a finished fix gives up) are in `DOCS/issue_details.md` under Open Gaps. Active warning: Compose `SnapshotStateList` lock verification (monitored).
- **ISSUE-NOV22.5-O133 (High)**: the remaining live checks (row 73).
- **ISSUE-DEC1.6-O188 (Medium)**: sit detection's open limits (row 104); Low ones under it include O211 to O217, O220, O222, O227 (O227: the seat's calm reference, stage C left), O228's limits and O231 (the decoder-driven sit alarm).
- **ISSUE-DEC13.1-O234 (Medium)**: three Monitor phone tests fail on the A15, also at Dec13.0 (graphs title, two setup texts).
- **ISSUE-NOV5.0-O4 (Medium)**: test chapters needing a person or the S21FE.
- **ISSUE-NOV6.0-O26 (Medium)**: the Sensor never run below API 35 (row 18).

## Strategic Simplification Ideas
None open.
