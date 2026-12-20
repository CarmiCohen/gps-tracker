# Project Issues - Index (Documentation Rule D2)

*The one file read at a session's start. One line per item; full texts in `DOCS/issue_details.md` (standing decisions at its top, then one section per ID: read only what is needed), device and build procedures in `DOCS/operational_notes.md`, what each version did in its commit message (`git log`).*

## ▶️ Resumption State
- **Git**: every version up to Dec20.1 committed, tagged and pushed (`TESTS/TEST_PROCEDURE.md`'s chapter 282.2 edits left uncommitted, Focus 1); relay v6.054 (`4d8c2e1`, O244).
- **Running device tests**: none. The A15's background log (O227 stage C's input) pulled in Dec17.6: 2642 min, 2026-12-15 22:32 to 2026-12-17 18:33, `RECORDINGS/background.jsonl` and `background.txt`.
- **Relay**: live since 2026-12-01, v6.054 since 2026-12-16, `push: on`; Render free plan 5 GB a month.
- **PC**: AGP 9.5.3 (built-in Kotlin), Kotlin 2.4.21, KSP 2.3.14, Hilt 2.60.1, Gradle 9.9.3 (local zip `C:/gradle-downloads`), compileSdk and targetSdk 35; unit tests debug only. Build troubles: `DOCS/operational_notes.md`.
- **Release builds**: R8 on in both apps (keep files `app-*/proguard-rules.pro`); a library failing only in release usually needs a keep rule there.
- **Phones (user decision 2026-12-17, Dec17.7: the Redmi `X` is in the field, the S21FE's Monitor follows the A15)**: Redmi Note 9 (`40e0e4b30406`, MIUI 13, Android 12, Hebrew; adb over Wi-Fi `192.168.1.105:5555`, the cable flaky; installs need the screen unlocked and the prompt tapped, MIUI device notes in `DOCS/operational_notes.md`) = release Sensor Dec17.4 only, as `X` (Phone Setup: 1 item missing, likely MIUI Autostart, App info's switch); Android 12 cannot cut one app's network, so push-only tests need the S21FE. A15 (`R58X40GV2AR`; adb over Wi-Fi at its own address when set up) = release Sensor Dec17.4 only, as `A15` (Phone Setup complete), followed by the S21FE. S21FE (`R5CRC14PG4F`, personal use: check the app in front inside the same `adb shell` command as the taps; Hebrew; map 339 dp at font scale 1.3) = release Monitor Dec17.7 (ID `V3`), follows `A15`; release Monitor Dec19.0 since 2026-12-19, its Siren box off by the user's choice. With several phones connected install pinned (`adb -s <serial> install -r`).
- **Tests on a phone**: never `connectedDebugAndroidTest`; `am instrument` with `HiltTestRunner` (`DOCS/operational_notes.md`).

## 🟢 Status: PASSED (Dec20.1)
Last version: Dec20.1 (O152 step 3a continued): the text builders unit tests check word by word take a `Texts` lookup (`core-ui` `Texts.kt`; the app's resources, in the tests `StringsXmlTexts` reading strings.xml as Android does, shared from `core-ui/src/testShared`): the map dots' labels, the state chips, all Phone Setup step lists (the Sensor's too, still English), the seat teach and verdict notes, the menu bar's motion word, the Sensor setup warning and status lines; HUD units and LED abbreviations stay as symbols; full unit suite 1439/1439, release build passed; phone suites on the A15: `core-ui` 9/9, Monitor 134/136, the two failures (edge-to-edge, duplicate notice) fail the same with Dec20.0's build, so the phone's state (O258, Low); debug Monitor and test APKs removed after; device audit not needed. Before it, Dec20.0 (O152 step 3a, user request): the screen, dialog, notification and toast texts of `app-monitor` and `core-ui` moved to their `values/strings.xml`, English unchanged (`ScreenTextResourceGuardTest`); the text builders checked word by word by unit tests, `core-shared`'s texts and the event messages are left (row 85); Monitor phone suite 136/136 and `core-ui`'s 9/9 on the A15 (debug Monitor and test APKs removed after); full unit suite 1436/1436, release build passed; device audit not needed. Before it, Dec19.0 (O255, O256, O257, user requests; chapter 281 passed): the map's chip strip tap that opens Events hides the grey recent chips raised before it (`StateChipsTest`); acknowledging an alarm brings back the screen shown before it, any app, the map, home or the lock screen, instead of sending the Monitor to the background: the alarm screen has its own task and is removed (`AlarmScreenTaskTest`); the map's choices (buttons hidden, overlays) survive the alarm screen drawn in its place (`MapUnderAlarm`, `MapUnderAlarmTest`); all passed live on the S21FE with release Monitor Dec19.0; chapter 281.2's rest passed; full unit suite 1433/1433; device audit not needed. Dec18.0 and earlier: `git log`.

## 🎯 Next Resumption Focus
**On hold** (user decision 2026-12-17): all sit work: row 104 (O188 with O150, O163 and its limits, O227 stage C, more takes, the live model check) and the sit chapters (O188 part 5, 263.2, 275.2, 284 to 287, 289.2, 290.2): the phone cannot be taped to the tractor's seat. Reopen only when the user says so.
1. Chapter 282.2 (`/effort low`, version Dec19.1): a real drive with release Sensor and Monitor; the phones are set up; 2026-12-20's 90 s outing showed a correct breach and Home again; next a drive of 12 to 15 min outside home, the A15's log streamed to a PC file from the start (`logcat -v time -s REV_Event:* REV_SensorService:*`); docs edits uncommitted until then.
2. O244's device tests (`/effort low`): `DuplicateSensorAlertDeviceTest` on a Sensor phone and `DuplicateSensorNoticeDeviceTest` with a Monitor; then a second Sensor phone under the same ID warns the Monitor with its app closed (`logcat -s REV_Push`).
3. Chapter 283.2 (`/effort low`): the jamming detector in a shielding box, a garage and a lift with the user; then the thresholds.

## Work Queue
Take one item at a time and display it before fixing it (Rule 1); read its section in `DOCS/issue_details.md` first.

| # | Issue | Work | Needs |
| :--- | :--- | :--- | :--- |
| 72 | ISSUE-NOV19.0-O122 | Monitor battery use with its permanent relay link | Very low; last |
| 81 | ISSUE-NOV25.22-O148 | Live audio or video, playback | Very low; discussion only |
| 85 | ISSUE-NOV25.22-O152 | English or Hebrew (RTL): step 3a's screen texts and tested text builders in strings.xml (Dec20.0, Dec20.1); the ViewModel toasts, core-shared and events left, then Hebrew (3b) | Very low; when others use the Monitor |
| 104 | ISSUE-DEC1.6-O188 | Sit detection umbrella (O150, O155, O163, O173): recognition by annotated examples, the sit first; recording, review, live decoder, teach mode, background log (O227 A, B), the decoder drives the sit alarm, barometer, movement shape and heading done; more takes, session 2 and O227 stage C next | **On hold** (user 2026-12-17): the phone cannot be taped to the tractor's seat; then `/effort high` |
| 107 | ISSUE-DEC13.7-O240 | A height panel in the Monitor's Graphs (user request 2026-12-13); design discussion open | `/effort medium`; a Sensor phone with a barometer |
| 108 | ISSUE-DEC17.7-O252 | A satellite map background on the Monitor (user request 2026-12-16): four options, recommendation Esri World Imagery behind a map button | For the future; `/effort medium` |
| 109 | ISSUE-DEC17.8-O253 | One phone (the S21FE) monitoring two Sensors without changing the followed ID (user question 2026-12-17): a second Monitor copy under its own package, or a multi-Sensor Monitor; open question | User decision first; `/effort medium` (second copy) |
| 110 | ISSUE-DEC17.8-O254 | The vehicle loaded onto a truck (user question 2026-12-17): a slow, smooth lift is missed without a barometer; the magnetometer as a new signal; the lift in a sitting period alarms since Dec17.9 | Design discussion; `/effort high`; a field test on the tractor |

## Open Gaps
High and Medium only; the Low ones (mostly "limits": what a finished fix gives up) are in `DOCS/issue_details.md` under Open Gaps. Active warning: Compose `SnapshotStateList` lock verification (monitored).
- **ISSUE-DEC1.6-O188 (Medium, on hold)**: sit detection's open limits (row 104); Low ones under it include O211 to O216, O222, O227 (stage C left), O228, O231, O239, O241, O242 and O246.
- **ISSUE-NOV5.0-O4 (Medium)**: test chapters needing a person or the S21FE.

## Strategic Simplification Ideas
None open.
