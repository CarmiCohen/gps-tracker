# Project Issues - Index (Documentation Rule D2)

*The one file read at a session's start. One line per item; full texts in `DOCS/issue_details.md` (standing decisions at its top, then one section per ID: read only what is needed), device and build procedures in `DOCS/operational_notes.md`, what each version did in its commit message (`git log`).*

## ▶️ Resumption State
- **Git**: every version up to Dec16.7 committed, tagged and pushed; relay v6.054 (`4d8c2e1`, O244). Uncommitted on purpose: an earlier Monitor change (`toastFolder` in `MonitorViewModel.kt`, its test in `MonitorSettingsFileTest.kt`: the export toast names `GPS-Tracker/Settings`): ask the user whether to keep it.
- **Running device tests**: the Redmi's overnight run as Sensor `Xi` since 2026-12-16 23:35 (chapter 297.3); the A15's background log (O227 stage C's input) since 2026-12-15 22:32: pull after 2 to 3 days.
- **Relay**: live since 2026-12-01, v6.054 since 2026-12-16, `push: on`; Render free plan 5 GB a month.
- **PC**: AGP 9.5.3 (built-in Kotlin), Kotlin 2.4.21, KSP 2.3.14, Hilt 2.60.1, Gradle 9.9.3 (local zip `C:/gradle-downloads`), compileSdk and targetSdk 35; unit tests debug only. Build troubles: `DOCS/operational_notes.md`.
- **Release builds**: R8 on in both apps (keep files `app-*/proguard-rules.pro`); a library failing only in release usually needs a keep rule there.
- **Phones (user request 2026-12-16, Dec16.7: the Redmi replaces the A15 as test Sensor)**: Redmi Note 9 (`40e0e4b30406`, MIUI 13, Android 12, Hebrew; adb over Wi-Fi `192.168.1.105:5555`, the cable flaky; MIUI device notes in `issue_details.md` O26) = release Sensor Dec16.7, ID `Xi`, Phone Setup all Done, Autostart on, notification access on. A15 (`R58X40GV2AR`, on the chair's frame; adb over Wi-Fi at its own address when set up) = release Sensor Dec16.3 as `T`, the background log running; its seat model is the old version 6: push version 7 (`TESTS/push_seat_model.ps1 -Seat empty -Serial ...`). S21FE (`R5CRC14PG4F`, personal use: check the app in front inside the same `adb shell` command as the taps; Hebrew; map 339 dp at font scale 1.3) = release Monitor Dec16.6's first build, follows `Xi` (the user may switch to `T`). With several phones connected install pinned (`adb -s <serial> install -r`).
- **Tests on a phone**: never `connectedDebugAndroidTest`; `am instrument` with `HiltTestRunner` (`DOCS/operational_notes.md`).

## 🟢 Status: PASSED (Dec16.7)
Last version: Dec16.7 (O26, O237 F5, user request): the Sensor on the Redmi Note 9 (API 31, the first run below API 35) as `Xi`; its Phone Setup checked item by item against MIUI: new item `Xiaomi 'Autostart'` (MIUI's app-op 10008; off, a reboot leaves the Sensor off unless notification access is on), MIUI's steps for battery (`No restrictions`), Keep When Unused, Notifications, Notification Access and `App permissions` (shared with the Monitor's page), and both pages read their status again for 5 s after each return (MIUI applies the battery change late); `SensorPhoneSetupStepsTest` passed on the Redmi (its stale precise-location step fixed); full unit suite passed; device audit not needed (setup texts and status only). Before it, Dec16.6 (O247 short graph periods, O248 settings folder, O249 each app's wrench; chapter 296 on a phone pending), Dec16.5 and Dec16.4 (map layout and the Monitor purple), Dec16.3 (O188 movement shape and heading, seat model version 7), Dec16.2 to Dec16.0, Dec15.x and earlier: `git log`.

## 🎯 Next Resumption Focus
1. Chapter 297.3 (`/effort low`): the Redmi's overnight run as `Xi` (from 2026-12-16 23:35): `pidof com.jd.app.sensor` and the service's start time unchanged, `logcat -s REV_SensorService` rows continuing, no MIUI restriction; the S21FE Monitor's Events: no silence notice for `Xi`. Then close row 18 (O26).
2. O237 F6 (`/effort high`): the Monitor on the Redmi: Autostart, MIUI's `Display pop-up windows while running in the background` and `Show on Lock screen` items for the alarm screen.
3. Chapter 296 (`/effort low`): 296.2 on the S21FE after reinstalling release Monitor Dec16.7 (Graphs 1 min and 6 min, EXPORT and IMPORT in `Settings`); 296.3 with a release Sensor (green wrench, EXPORT).
4. Row 104, O188: (a) O227 stage C (`/effort high`) once the A15's background log holds 2 to 3 days: `TESTS/pull_background.ps1`, then the design; (b) more takes with the magnetometer when the user wants; misses left: A09, B04, R06, R07, W04, W06; (c) push the version 7 model to the A15 and a timed live check (`logcat -s REV_SeatLive REV_SeatAlarm`); then chapter 290.2 (4), 285, 286 and 287.
5. Row 73, O133 (`/effort low`): 265.2's outage over 24 h only when the user wants it.
6. Chapter 281.2's rest (`/effort low`, the user at the Sensor): Siren off, screen on, Light off: a light gives `(inhibited)`; Light on: a red alert without siren; screen off, Siren on: a tilt sounds the siren with only the notification.
7. Chapter 282.2 (`/effort low`): a real drive with release Sensor and Monitor; also 289.2's after-drive question text, and 290.2 (2) if the car seat tilts the phone over 2.5 deg under a sit.
8. O244's device tests (`/effort low`): `DuplicateSensorAlertDeviceTest` on a Sensor phone and `DuplicateSensorNoticeDeviceTest` with a Monitor; then a second Sensor phone under the same ID warns the Monitor with its app closed (`logcat -s REV_Push`).
9. Chapter 283.2 (`/effort low`): the jamming detector in a shielding box, a garage and a lift with the user; then the thresholds.

## Work Queue
Take one item at a time and display it before fixing it (Rule 1); read its section in `DOCS/issue_details.md` first.

| # | Issue | Work | Needs |
| :--- | :--- | :--- | :--- |
| 18 | ISSUE-NOV6.0-O26 | The Sensor on the Redmi Note 9 (API 31): running since Dec16.7; the overnight run left | The Redmi on Wi-Fi |
| 72 | ISSUE-NOV19.0-O122 | Monitor battery use with its permanent relay link | Very low; last |
| 73 | ISSUE-NOV22.5-O133 | Relay live again: the remaining live checks | The user at the Sensor for some |
| 81 | ISSUE-NOV25.22-O148 | Live audio or video, playback | Very low; discussion only |
| 85 | ISSUE-NOV25.22-O152 | English or Hebrew (RTL) | Deferred (user 2026-12-07); very low |
| 104 | ISSUE-DEC1.6-O188 | Sit detection umbrella (O150, O155, O163, O173): recognition by annotated examples, the sit first; recording, review, live decoder, teach mode, background log (O227 A, B), the decoder drives the sit alarm, barometer, movement shape and heading done; more takes, session 2 and O227 stage C next | `/effort high`; design discussion first; the user on a chair, later a parked car |
| 106 | ISSUE-DEC13.5-O237 | Phone Setup per phone and role: F1 to F5 passed (F5 Redmi Sensor, Dec16.7); F6 Redmi Monitor left | The Redmi |
| 107 | ISSUE-DEC13.7-O240 | A height panel in the Monitor's Graphs (user request 2026-12-13); design discussion open | `/effort medium`; a Sensor phone with a barometer |

## Open Gaps
High and Medium only; the Low ones (mostly "limits": what a finished fix gives up) are in `DOCS/issue_details.md` under Open Gaps. Active warning: Compose `SnapshotStateList` lock verification (monitored).
- **ISSUE-NOV22.5-O133 (High)**: the remaining live checks (row 73).
- **ISSUE-DEC1.6-O188 (Medium)**: sit detection's open limits (row 104); Low ones under it include O211 to O216, O222, O227 (stage C left), O228, O231, O239, O241, O242 and O246.
- **ISSUE-NOV5.0-O4 (Medium)**: test chapters needing a person or the S21FE.
- **ISSUE-NOV6.0-O26 (Medium)**: the Sensor below API 35: running on the Redmi, the overnight run left (row 18).

## Strategic Simplification Ideas
None open.
