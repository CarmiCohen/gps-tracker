# Project Issues - Index (Documentation Rule D2)

*The one file read at a session's start. One line per item; full texts in `DOCS/issue_details.md` (standing decisions at its top, then one section per ID: read only what is needed), device and build procedures in `DOCS/operational_notes.md`, what each version did in its commit message (`git log`).*

## ▶️ Resumption State
- **Git**: every version up to Dec6.4 committed, tagged and pushed; relay v6.051 (`35ddd05`).
- **Relay**: live since 2026-12-01, v6.051 since 2026-12-03 (traffic meter, O166), `push: on`; Render free plan 5 GB a month (46 MB used by 2026-12-03).
- **PC**: AGP 9.5.3 (built-in Kotlin), Kotlin 2.4.21, KSP 2.3.14, Hilt 2.60.1, Gradle 9.9.3 (local zip `C:/gradle-downloads`), compileSdk and targetSdk 35; unit tests debug only (about 1101). Build troubles: `DOCS/operational_notes.md`.
- **Release builds**: R8 on in both apps since Dec2.13 (keep files `app-*/proguard-rules.pro`); a library failing only in release usually needs a keep rule there.
- **Phones**: A15 (`R58X40GV2AR`): release (R8) Sensor Dec3.0 code (`T`, Unrestricted), debug Monitor Dec6.4 code (database v5; uninstall before a Two-phone test); Sensor Dec6.4 not installed yet (user decision 2026-12-07). S21FE (`R5CRC14PG4F`, personal use: check `com.jd.app.monitor` in front inside the same `adb shell` command as the taps): release (R8) Monitor Dec4.0 (`Appear on top` allowed), ID `V3`, follows `T` (do not re-pair), placement `Chair`, one Home Point, radius 150 m, Silent off (since Dec4.0 Silent stops only the siren: alarms are still raised and recorded), Power alert on, full-screen alarms and DND access granted. With both connected install pinned (`adb -s <serial> install -r`).
- **Tests on a phone**: never `connectedDebugAndroidTest`; `am instrument` with `HiltTestRunner` (`DOCS/operational_notes.md`).

## 🟢 Status: PASSED (Dec6.4)
Last version: Dec6.4 (O208: a GPS jump is judged by the GPS's measured speed, no longer by the phone's shaking, which made a car drive all jumps; O209: the Monitor's trail is red while out of the home area, with a ring at each 5-minute reminder; unit-tested, migration checked on the A15). Details: `git log`.

## 🎯 Next Resumption Focus
1. Row 73, O133 (`/effort low`): 265.2's outage over a day; compare the meter with Render's dashboard after a few days.
3. Row 104, O188 (`/effort high`): design discussion first, then recordings with the user; then O180.
5. Chapters with the S21FE: 274.2 (reboot consent), 268.2 (a tap outside); O112 after the user's notes.
6. Chapter 270.2 (O16) with the user and the relay.
7. Chapters 280.2 and 281.2 (`/effort low`): the new SPAN dialog, and the Siren / Red alert screen checkboxes with an inhibited light, on the phones, with the next Monitor install (and a Sensor install for its `Inhibited` texts).
8. Chapter 282.2 (`/effort low`): a real drive with release Sensor Dec6.4 on the A15 and Monitor Dec6.4 on the S21FE, when the user allows the install.

## Work Queue
Take one item at a time and display it before fixing it (Rule 1); read its section in `DOCS/issue_details.md` first.

| # | Issue | Work | Needs |
| :--- | :--- | :--- | :--- |
| 18 | ISSUE-NOV6.0-O26 | Run the Sensor on the Redmi Note 9 (API 31) | The user; relay live |
| 72 | ISSUE-NOV19.0-O122 | Monitor battery use with its permanent relay link | Very low; last |
| 73 | ISSUE-NOV22.5-O133 | Relay live again: the remaining live checks | The user at the A15 for some |
| 78 | ISSUE-NOV25.22-O145 | Trails: automatic daily save to a folder | Discussion first |
| 81 | ISSUE-NOV25.22-O148 | Live audio or video, playback | Very low; discussion only |
| 85 | ISSUE-NOV25.22-O152 | English or Hebrew (RTL) | Large; decide whether worth it |
| 100 | ISSUE-NOV30.1-O180 | Graphs: connection, Sitting, Distance from home points first | `/effort medium`; after O188 |
| 101 | ISSUE-DEC1.2-O184 | Jamming detector: satellite C/N0 + cellular + Wi-Fi drop, wire fields `cellDbm`, `gnssCn0` | `/effort high`; wire change; after O133 |
| 102 | ISSUE-DEC1.3-O187 | Light sensor stuck at 0 lx: tell saturation from darkness better | `/effort high`; the user at the A15 |
| 104 | ISSUE-DEC1.6-O188 | Sit detection umbrella (O150, O155, O163, O173): profile-based sit and stand-up recognition | `/effort high`; design discussion first; the user on a chair, later a parked car |

## Open Gaps
High and Medium only; the Low ones (mostly "limits": what a finished fix gives up) are in `DOCS/issue_details.md` under Open Gaps. Active warning: Compose `SnapshotStateList` lock verification (monitored).
- **ISSUE-NOV22.5-O133 (High)**: the remaining live checks (row 73).
- **ISSUE-DEC1.3-O187 (Medium)**: the A15's light sensor stuck at 0 lx (row 102).
- **ISSUE-DEC1.6-O188 (Medium)**: sit detection's open limits (row 104).
- **ISSUE-NOV5.0-O4 (Medium)**: test chapters needing a person or the S21FE.
- **ISSUE-NOV6.0-O26 (Medium)**: the Sensor never run below API 35 (row 18).

## Strategic Simplification Ideas
None open.
