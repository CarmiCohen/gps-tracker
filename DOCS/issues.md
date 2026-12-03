# Project Issues - Index (Documentation Rule D2)

*The one file read at a session's start. One line per item; full texts in `DOCS/issue_details.md` (standing decisions at its top, then one section per ID: read only what is needed), device and build procedures in `DOCS/operational_notes.md`, what each version did in its commit message (`git log`).*

## ▶️ Resumption State
- **Git**: every version up to Dec3.0 committed, tagged and pushed; relay v6.051 (`35ddd05`).
- **Relay**: live since 2026-12-01, v6.051 since 2026-12-03 (traffic meter, O166), `push: on`; Render free plan 5 GB a month (46 MB used by 2026-12-03).
- **PC**: AGP 9.5.3 (built-in Kotlin), Kotlin 2.4.21, KSP 2.3.14, Hilt 2.60.1, Gradle 9.9.3 (local zip `C:/gradle-downloads`), compileSdk and targetSdk 35; unit tests debug only (about 1048). Build troubles: `DOCS/operational_notes.md`.
- **Release builds**: R8 on in both apps since Dec2.13 (keep files `app-*/proguard-rules.pro`); a library failing only in release usually needs a keep rule there.
- **Phones**: A15 (`R58X40GV2AR`): release (R8) Sensor Dec3.0 code (`T`, Unrestricted), no Monitor (Two-phone test). S21FE (`R5CRC14PG4F`, personal use: check `com.jd.app.monitor` in front inside the same `adb shell` command as the taps): release (R8) Monitor Dec3.0 code, ID `V3`, follows `T` (do not re-pair), placement `Chair`, one Home Point, radius 150 m, Global Mute on (off only for alarm tests; the debug Monitor's `QUIET_SIREN` adb switch makes those silent), Power alert on, full-screen alarms and DND access granted. With both connected install pinned (`adb -s <serial> install -r`).
- **Tests on a phone**: never `connectedDebugAndroidTest`; `am instrument` with `HiltTestRunner` (`DOCS/operational_notes.md`).

## 🟢 Status: PASSED (Dec3.0)
Last version: Dec3.0 (O166 relay traffic meter, relay v6.051; A15 Info `99 KB of 5.0 GB (0%)`; 1048 unit tests, relay 31). Details: `git log`.

## 🎯 Next Resumption Focus
0. Row 109, O196 (`/effort medium`): draw the trails by time, not the newest 1000 rows; then 265.2's 2-day map.
1. Row 108, O194 (`/effort low`): chapter 279.2, a walk with the A15.
2. Row 73, O133 (`/effort low`): 265.2's outage over a day; the Monitor Info's traffic lines on the S21FE (O166); compare the meter with Render's dashboard after a few days.
3. Row 104, O188 (`/effort high`): design discussion first, then recordings with the user; then O180.
4. Row 107, O191 (`/effort high`, the S21FE with the user).
5. Chapters with the S21FE: 272.2, 274.2 (reboot consent), 268.2; O112 after the user's notes.
6. Chapter 270.2 (O16) with the user and the relay.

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
| 107 | ISSUE-DEC2.3-O191 | Alarm missed while the Monitor's phone is in use: open the alarm screen itself | `/effort high`; the S21FE with the user |
| 109 | ISSUE-DEC3.1-O196 | Map drops the Sensor's walk after ~17 min at home (newest 1000 rows only): draw by time | `/effort medium`; Monitor only, no user needed |
| 108 | ISSUE-DEC2.11-O194 | Home-area breach as a state alarm (done Dec2.12): the walk, chapter 279.2 | `/effort low`; a walk with the A15, another day |

## Open Gaps
High and Medium only; the Low ones (mostly "limits": what a finished fix gives up) are in `DOCS/issue_details.md` under Open Gaps. Active warning: Compose `SnapshotStateList` lock verification (monitored).
- **ISSUE-NOV22.5-O133 (High)**: the remaining live checks (row 73).
- **ISSUE-DEC2.3-O191 (High)**: an alarm on a Monitor phone in use shows only as a heads-up (row 107).
- **ISSUE-DEC2.11-O194 (Medium)**: the breach as a state alarm is not live-tested yet (row 108, chapter 279.2).
- **ISSUE-DEC3.1-O196 (Medium)**: the Monitor's map loses the Sensor's older trail (row 109).
- **ISSUE-DEC1.3-O187 (Medium)**: the A15's light sensor stuck at 0 lx (row 102).
- **ISSUE-DEC1.6-O188 (Medium)**: sit detection's open limits (row 104).
- **ISSUE-NOV5.0-O4 (Medium)**: test chapters needing a person or the S21FE.
- **ISSUE-NOV6.0-O26 (Medium)**: the Sensor never run below API 35 (row 18).

## Strategic Simplification Ideas
None open.
