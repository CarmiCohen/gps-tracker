# Project Issues - Index (Documentation Rule D2)

*The one file read at a session's start. One line per item; full texts in `DOCS/issue_details.md` (standing decisions at its top, then one section per ID: read only what is needed), device and build procedures in `DOCS/operational_notes.md`, what each version did in its commit message (`git log`).*

## ▶️ Resumption State
- **Git**: every version up to Dec17.4 committed, tagged and pushed; relay v6.054 (`4d8c2e1`, O244).
- **Running device tests**: the A15's background log (O227 stage C's input) since 2026-12-15 22:32: pull after 2 to 3 days.
- **Relay**: live since 2026-12-01, v6.054 since 2026-12-16, `push: on`; Render free plan 5 GB a month.
- **PC**: AGP 9.5.3 (built-in Kotlin), Kotlin 2.4.21, KSP 2.3.14, Hilt 2.60.1, Gradle 9.9.3 (local zip `C:/gradle-downloads`), compileSdk and targetSdk 35; unit tests debug only. Build troubles: `DOCS/operational_notes.md`.
- **Release builds**: R8 on in both apps (keep files `app-*/proguard-rules.pro`); a library failing only in release usually needs a keep rule there.
- **Phones (user decision 2026-12-17: the Redmi is the Monitor, the A15 the Sensor, nothing else on either)**: Redmi Note 9 (`40e0e4b30406`, MIUI 13, Android 12, Hebrew; adb over Wi-Fi `192.168.1.105:5555`, the cable flaky; MIUI device notes in `DOCS/operational_notes.md`) = release Monitor Dec17.2 only (ID `V`), follows `T`; Android 12 cannot cut one app's network, so push-only tests need the S21FE. A15 (`R58X40GV2AR`, in the tractor; adb over Wi-Fi at its own address when set up) = release Sensor Dec16.3 as `T`, the background log running; on 2026-12-17 it reported `MICROPHONE_NEEDS_TAP` (the Monitor's alarm `Tracker noise detection off`): open the Sensor once; its seat model is the old version 6: push version 7 (`TESTS/push_seat_model.ps1 -Seat empty -Serial ...`). S21FE (`R5CRC14PG4F`, personal use: check the app in front inside the same `adb shell` command as the taps; Hebrew; map 339 dp at font scale 1.3) = release Monitor Dec17.2, follows `T`. With several phones connected install pinned (`adb -s <serial> install -r`).
- **Tests on a phone**: never `connectedDebugAndroidTest`; `am instrument` with `HiltTestRunner` (`DOCS/operational_notes.md`).

## 🟢 Status: PASSED (Dec17.4)
Last version: Dec17.4 (O250, test code only, user request: the Redmi's 8 Monitor phone-test failures): the device tests used the installed Monitor's own settings, whose trail marks for `T` hid the backfill tests' rows and which the tests changed; now their own files, reset per test (settings with the Siren box off, identity `V` unpaired); `HiltTestRunner` closes a Hilt screen started with no test's component (a live alarm crashed runs); Phone Setup steps per maker; the compact HUD check without a phone-dependent ratio. Full Monitor phone suite 134/134 on the A15 and on the Redmi with a live alarm; full unit suite passed; device audit not needed. Before it, Dec17.3 (docs, chapter 296 passed): 296.2 on the S21FE with release Monitor Dec17.2 (Graphs 1 min and 6 min only Noise and Light, 1 h all back; EXPORT with the whole toast `Settings saved in GPS-Tracker/Settings`; IMPORT's picker in `Settings`); 296.3 on the Redmi as `Xi` with release Sensor Dec17.2 (the wrench green, EXPORT with the same whole toast, 1 min only Noise and Light). Before it, Dec17.2 (O237 F6, closed): the Monitor's Phone Setup on the Redmi (MIUI 13, Android 12): new Xiaomi items `Autostart` (app-op 10008), `Pop-Up Windows` (MIUI's `Display pop-up windows while running in the background`, 10021) and `Lock Screen` (`Show on Lock screen`, 10020), the last two by MIUI's `Other permissions` page; DND access and Appear on top steps by maker (Android's own lists open the app's page: `Allow Do Not Disturb`, `Allow display over other apps`); passed on the Redmi with a debug Monitor (each status, button and Done; the alarm screen opened over another app and over the lock screen), then uninstalled; full unit suite passed; device audit not needed. Before it, Dec17.1 (O141, user request): the save toasts were cut at two lines (`...`): the settings export of both apps and the map's trail SAVE now show what was saved and the folder only (`Settings saved in GPS-Tracker/Settings`), the full path stays in Events (`core-shared` `savedFileToast`, `SavedFileToastTest`); full unit suite passed; device audit not needed. Before it, Dec17.0 (docs, O26 closed): chapter 297.3 passed: the release Sensor ran overnight on the Redmi as `Xi` with the screen off (one process from 23:35 to 07:24, 3 882 rows, no silence notice on the S21FE Monitor); the MIUI device notes moved to `DOCS/operational_notes.md`. Before it, Dec16.7 (O26, O237 F5, user request): the Sensor on the Redmi Note 9 (API 31, the first run below API 35) as `Xi`; its Phone Setup checked item by item against MIUI: new item `Xiaomi 'Autostart'` (MIUI's app-op 10008; off, a reboot leaves the Sensor off unless notification access is on), MIUI's steps for battery (`No restrictions`), Keep When Unused, Notifications, Notification Access and `App permissions` (shared with the Monitor's page), and both pages read their status again for 5 s after each return (MIUI applies the battery change late); `SensorPhoneSetupStepsTest` passed on the Redmi (its stale precise-location step fixed); full unit suite passed; device audit not needed (setup texts and status only). Before it, Dec16.6 (O247 short graph periods, O248 settings folder, O249 each app's wrench), Dec16.5 and Dec16.4 (map layout and the Monitor purple), Dec16.3 (O188 movement shape and heading, seat model version 7), Dec16.2 to Dec16.0, Dec15.x and earlier: `git log`.

## 🎯 Next Resumption Focus
1. Row 104, O188: (a) O227 stage C (`/effort high`) once the A15's background log holds 2 to 3 days: `TESTS/pull_background.ps1`, then the design; (b) more takes with the magnetometer when the user wants; misses left: A09, B04, R06, R07, W04, W06; (c) push the version 7 model to the A15 and a timed live check (`logcat -s REV_SeatLive REV_SeatAlarm`); then chapter 290.2 (4), 285, 286 and 287.
2. Row 73, O133 (`/effort low`): 265.2's outage over 24 h only when the user wants it.
3. Chapter 281.2's rest (`/effort low`, the user at the Sensor): Siren off, screen on, Light off: a light gives `(inhibited)`; Light on: a red alert without siren; screen off, Siren on: a tilt sounds the siren with only the notification.
4. Chapter 282.2 (`/effort low`): a real drive with release Sensor and Monitor; also 289.2's after-drive question text, and 290.2 (2) if the car seat tilts the phone over 2.5 deg under a sit.
5. O244's device tests (`/effort low`): `DuplicateSensorAlertDeviceTest` on a Sensor phone and `DuplicateSensorNoticeDeviceTest` with a Monitor; then a second Sensor phone under the same ID warns the Monitor with its app closed (`logcat -s REV_Push`).
6. Chapter 283.2 (`/effort low`): the jamming detector in a shielding box, a garage and a lift with the user; then the thresholds.

## Work Queue
Take one item at a time and display it before fixing it (Rule 1); read its section in `DOCS/issue_details.md` first.

| # | Issue | Work | Needs |
| :--- | :--- | :--- | :--- |
| 72 | ISSUE-NOV19.0-O122 | Monitor battery use with its permanent relay link | Very low; last |
| 73 | ISSUE-NOV22.5-O133 | Relay live again: the remaining live checks | The user at the Sensor for some |
| 81 | ISSUE-NOV25.22-O148 | Live audio or video, playback | Very low; discussion only |
| 85 | ISSUE-NOV25.22-O152 | English or Hebrew (RTL) | Deferred (user 2026-12-07); very low |
| 104 | ISSUE-DEC1.6-O188 | Sit detection umbrella (O150, O155, O163, O173): recognition by annotated examples, the sit first; recording, review, live decoder, teach mode, background log (O227 A, B), the decoder drives the sit alarm, barometer, movement shape and heading done; more takes, session 2 and O227 stage C next | `/effort high`; design discussion first; the user on a chair, later a parked car |
| 107 | ISSUE-DEC13.7-O240 | A height panel in the Monitor's Graphs (user request 2026-12-13); design discussion open | `/effort medium`; a Sensor phone with a barometer |

## Open Gaps
High and Medium only; the Low ones (mostly "limits": what a finished fix gives up) are in `DOCS/issue_details.md` under Open Gaps. Active warning: Compose `SnapshotStateList` lock verification (monitored).
- **ISSUE-NOV22.5-O133 (High)**: the remaining live checks (row 73).
- **ISSUE-DEC1.6-O188 (Medium)**: sit detection's open limits (row 104); Low ones under it include O211 to O216, O222, O227 (stage C left), O228, O231, O239, O241, O242 and O246.
- **ISSUE-NOV5.0-O4 (Medium)**: test chapters needing a person or the S21FE.

## Strategic Simplification Ideas
None open.
