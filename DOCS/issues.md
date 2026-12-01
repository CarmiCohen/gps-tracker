# Project Issues - Index (Documentation Rule D2)

*The one file read at a session's start. One line per item; the full text is in `DOCS/issue_details.md` under the item's ID (read only that section), device procedures in `DOCS/operational_notes.md`. What each version did is in its commit message (`git log`); the long texts before Nov27.5-docs are in tag Nov27.4.*

## ▶️ Resumption State
- **Git**: Dec1.0 (relay back, O182 light sensor 0 lx) committed, tagged and pushed by Claude; Nov30.4 (O181 noise limit ceiling, near-miss log) committed, tagged and pushed by Claude; Nov30.1 (sit limits, `REV_Stillness`, 271.2, O180 queued) committed, tagged and pushed by Claude; Nov30.0 (device audit, documentation only) committed, tagged and pushed by Claude; Nov29.46 (O178) committed, tagged and pushed by Claude; Nov29.45 (O177, O179) too; Nov29.44 (O174) and Nov29.42 (compact Alerts and Siren setup screens) committed, tagged and pushed by Claude; Nov29.40 (the Monitor's own trail after a reboot, O176) committed, tagged and pushed by Claude; Nov29.36 was Phone Setup asking only for what the Monitor declares; relay v6.050 (`c460e25`) pushed earlier, unchanged.
- **Relay**: LIVE again since 2026-12-01, v6.050 (`c460e25`) deployed by the user, `push: on`; the live checks of focus item 3 go on.
- **PC**: `Daemon compilation failed: null`: `gradlew --stop`, `gradlew clean`. Trust Gradle over the IDE's live analysis. `run_tests.ps1` takes about 100 s: run it in the background. `install_release.ps1 -NoBuild` after a version bump fails as a downgrade: build again.
- **User decisions**: Rule 17; `//` = continue; O112 waits for the user's false-alarm notes; O122 last; vibration 4 hits in 10 s; noise 2 s within 3 s; MOVING by GPS only; device tests one step at a time, answered by `//`.
- **Wire**: install both apps at Nov23.4 or later together; newer fields (`placeId`, `sit_learn`, `sit_examples`, `occupied`, the rows' `seated`, `sitFor`, `sitAgo`) are ignored by older apps.
- **Phones**: A15 (`R58X40GV2AR`, `adb shell wm dismiss-keyguard`): debug Sensor Dec1.0, debug Monitor Nov29.46 (data kept; Sensor as `T`, Unrestricted; Monitor `V` paired to `T` for focus item 3, `Allow all the time` granted, notifications on). S21FE (`R5CRC14PG4F`): release Monitor Nov29.40 (`Allow all the time` granted), Monitor ID `V3`, follows `T` (rows every 10 s; do not re-pair), placement `Chair`, full-screen alarms and Do not disturb access granted (Nov29.36), in personal use: check its foreground app before every tap. With both connected install pinned (`adb -s <serial> install -r`).
- **Tests on a phone**: never `connectedDebugAndroidTest`; `am instrument` with `HiltTestRunner` (`DOCS/operational_notes.md`). Sit data: stream `adb logcat -v time -s REV_Motion:* REV_Event:* REV_SitLearning:*` to a PC file.

## 🟢 Status: PASSED (Dec1.0)
- Dec1.0, ISSUE-DEC1.0-O182 and O133: the A15's light sensor reads exactly 0 lx under a close torch (saturated) and for a moment in a steady room (glitch); a 0 is now replaced by Samsung's `light_cct` lux (unclamped: about 150,000 lx under a torch), else a rising-frame saturation or a 5 s glitch hold; no factor over a 0 lx background; `LightSaturationTest`, `LightDetectorTest`; on the A15 the torch alerts while on, glitches and 9 untouched minutes gave no alert, a cover reads 1 to 2 lx. Relay v6.050 deployed: 182.2, 238.2, 240.3, 237.3, 237.4, 244.3 (not its backfill) and 241.3 (not the bandwidth) passed.
- Nov30.4, ISSUE-NOV30.2-O181: the noise limit (background + jump) is capped at -40 dBFS yet stays at least 10 dB over the background, so a loud room no longer pushes it near full scale; a noise loud for 2 s at 10 dB over the background that raised no alert is logged once it ends (`Acoustic near miss: loudest, background, limit, above it`); `AcousticDetectorTest`; on the A15 (quiet room, background -73) speech peaked -53, loud speech -50, a shout -43 dBFS at 2 to 3 m (user decision: ceiling -40, not -30); the short graph scale moved to O180.
- Nov30.1, ISSUE-NOV26.0-O163 and ISSUE-NOV25.22-O150: the sit jolt limit is 0.20 g (gentle sits measured 0.21 to 0.24 g on the office chair and a car seat); a 10 s window with a breathing band across of 1.4 mg or more is a sitter's movement; the Sensor logs every window as `REV_Stillness` (a still sitter still matches the empty seat); `StillnessMeterTest`, `MotionSentinelTest.aGentleSitOf021GIsASit`; chapter 271.2 passed on the A15, 266.2's Light passed (Noise to check); O180 queued.
- Nov30.0 (documentation only): Nov29.32 and Nov29.33's device audit passed on the A15 (release builds, both apps clean); debug builds restored.
- Nov29.46, ISSUE-NOV29.36-O178: on the A15 One UI's Never sleeping apps picker leaves an Unrestricted app out (GPS Sensor appeared once Optimized; restored); step 3 of both apps' Samsung item says so; step 4's Remove path read on the A15; `SensorPhoneSetupStepsTest`, `SetupNavigationTest` (A15); chapter 256.6.
- Nov29.45, ISSUE-NOV29.36-O177 and ISSUE-NOV29.40-O179: the Monitor's Phone Setup adds `Keep the Monitor When Unused` (Android 11+) and Samsung `Never sleeping apps`, numbered from one item list; `MonitorSetupItemsTest`, `SetupNavigationTest` (A15); chapter 256.5's buttons wait for the S21FE. `OwnTrailRecordingTest` waits for the recorder's ID switch (6 of 6 runs passed on the A15).
- Nov29.44, ISSUE-NOV29.33-O174: the Monitor's backfill merges only holes not yet asked, so an answered or pending hole is never bridged into a new request; `BackfillLedgerTest`, `BackfillContentionTest` (A15, real time instead of `runTest`).
- Nov29.40, ISSUE-NOV29.36-O176: the Monitor declares `ACCESS_BACKGROUND_LOCATION`; Phone Setup item 1 is `Allow All the Time` (asks for it after a first grant, else App info); a background start (boot, push, sticky restart) takes the location type only with it, so a start from the screen adds it later; `OwnTrailSessionTest`, `MonitorSetupScreenTest`, `SetupNavigationTest` (A15); chapter 274.3 passed on the A15 (reboot, app never opened: `Foreground, location type: true`). Play needs a background-location declaration for the Monitor.

## 🎯 Next Resumption Focus
1. With the user at hand: O181's ceiling in a loud room (steady sound at about -50 dBFS, a voice at 2 to 3 m; read the `Acoustic near miss` lines; it replaces 266.2's Noise check), 254.3's car recording with the 0.20 g limit (the A15 armed before getting in), O163 part 4 after it, chapter 258.3, 257.3. Then O180 (graphs). Without the relay or the user: only items needing a discussion first (O145, O148, O152).
2. SIMP-NOV25.0-S1's look on the S21FE waits for O133 (an alarm both ended and acknowledged, with O147's `after 3 min 5 s`, and an acknowledged one `still active`).
3. O133 (relay live, `/effort low`): the live checks 226.3, 227.4, 244.3's backfilled row, 249.3, 250.3, 251.3, 253.2, 254.5, 258.4, 259.3, 263.2, 265.2, 271.3, 273.2, 275.2, 276.2, and 241.3's Render bandwidth a few days after 2026-12-01; then O166 unless the relay leaves Render's free plan.
4. Right after item 3, before new features: O72 in one dedicated version (`/effort high`, plan in its Open Gap).
5. With the S21FE: chapters 272.2 (Sound-off behaviour, needs Sensor and relay) and 274.2 (restart after a reboot, needs the user's consent to reboot); the tap outside the Setup dialog (268.2); O112 once the user has noted false alarms.
6. With the user and the relay: chapter 270.2 (a Sensor reinstall without import, O16).

## Work Queue
Take one item at a time and display it before fixing it (Rule 1); read its section in `DOCS/issue_details.md` first.

| # | Issue | Work | Needs |
| :--- | :--- | :--- | :--- |
| 18 | ISSUE-NOV6.0-O26 | Run the Sensor on the Redmi Note 9 (API 31) | The user; relay live; before O72 |
| 72 | ISSUE-NOV19.0-O122 | Monitor battery use with its permanent relay link | Very low; last |
| 73 | ISSUE-NOV22.5-O133 | Relay live again: the remaining live checks | The user at the A15 for some |
| 78 | ISSUE-NOV25.22-O145 | Trails: automatic daily save to a folder | Discussion first |
| 81 | ISSUE-NOV25.22-O148 | Live audio or video, playback | Very low; discussion only |
| 83 | ISSUE-NOV25.22-O150 | Sit detection: car seat 254.3, barometer 254.4, relay 254.5 | The user in a parked car |
| 85 | ISSUE-NOV25.22-O152 | English or Hebrew (RTL) | Large; decide whether worth it |
| 96 | ISSUE-NOV26.0-O163 | Sit for many seats: part 4, Feedback, left | `/effort high`; after 254.3 |
| 99 | ISSUE-NOV27.1-O166 | Relay traffic meter (Sensor keeps the month) | Relay, wire; `/effort medium`; after O133 |
| 100 | ISSUE-NOV30.1-O180 | Graphs: connection, Sitting, Distance from home points first | `/effort medium`; after Nov30.1's sit work |

## Open Gaps
One line each; the full text is in `DOCS/issue_details.md`. Active warning: Compose `SnapshotStateList` lock verification (monitored).
- **ISSUE-NOV22.5-O133 (High)**: relay back since Dec1.0; the remaining live checks of row 73.
- **ISSUE-NOV5.0-O4 (Medium)**: test chapters needing a person or the S21FE still outstanding.
- **ISSUE-NOV6.0-O26 (Medium)**: the Sensor never run below API 35 (row 18).
- **ISSUE-NOV5.2-O16 limits (Low)**: the fresh-install clock floor trusts the phone clock (chapter 270.2).
- **ISSUE-NOV5.1-O9 (Low)**: relay cold start longer than the 20 s connection timeout.
- **ISSUE-NOV10.4-O72 (Low)**: Kotlin 1.9.24 kapt Gradle 9 deprecation; upgrade planned (focus 4).
- **ISSUE-NOV17.12-O112 (Low)**: debounce constants not checked against the user's false alarms.
- **ISSUE-NOV25.25-O154 limits (Low)**: what the knock rules give up.
- **ISSUE-NOV25.23-O155 limits (Low)**: what the sitting period gives up.
- **ISSUE-NOV26.0-O163 learning limits (Low)**: what learning, judging and the after-drive question give up.
- **ISSUE-NOV27.1-O167 limits (Low)**: the map CLEAR's kept span.
- **ISSUE-NOV27.2-O170 limits (Low)**: the Monitor's own trail in the background (chapter 264).
- **ISSUE-NOV27.1-O168 limits (Low)**: what trail thinning gives up (chapter 265.2 after O133).
- **ISSUE-NOV25.22-O144 limits (Low)**: the limit lines read at the minute's end (chapter 266.2).
- **ISSUE-NOV25.22-O146 limits (Low)**: the connection strip is empty, not red, while the Sensor is offline (chapter 267.2).
- **ISSUE-NOV29.4-O173 limits (Low)**: what the sit's end gives up (late quiet end, no length after a restart or a missed end row).
- **ISSUE-NOV22.10-O138 limits (Low)**: two alert styles (state, event), the strongest wins; chapter 272.2 on the S21FE.
- **SIMP-NOV22.8-S1 limits (Low)**: rows older than the Sensor's 10,000-row buffer reach a returning Monitor only one per 10 s; the saving needs the Monitor really gone (its link is permanent, O122).
- **ISSUE-NOV25.9-O140 limits (Low)**: every detector runs (battery, pushes of silent kinds), the score's fixed points, no new siren while unacknowledged; chapter 275.2.
- **ISSUE-NOV27.30-O172 limits (Low)**: the own trail from a boot start needs `Allow all the time` (O176); no start before the first unlock; chapter 274.2 on the S21FE.
- **SIMP-NOV22.8-S2 limits (Low)**: a background spell's trail keeps one point per 10 s; fields outside the state set may alarm up to 10 s late; chapter 276.2.
- **ISSUE-NOV30.2-O181 limits (Low)**: the -40 dBFS ceiling not yet tried in a loud room; a voice across a quiet room barely reaches the default limit.
- **ISSUE-DEC1.0-O182 limits (Low)**: the light sensor's 0 lx handling: Samsung `light_cct` only, the uncover alert's lux.
- **ISSUE-NOV11.1-O88 (Low)**: what the alarm push does not yet cover.

## Strategic Simplification Ideas
One line each; the full text is in `DOCS/issue_details.md`.
- **SIMP-NOV23.9-S1** (very low, user decision 2026-11-30): drop the event prefix fallback (its 7 days are up).
- **SIMP-NOV19.6-S1**: Compose `autoSize` for the HUD; blocked by O72.
- **SIMP-NOV9.3-S1** (low): R8 for the release builds, after O72.
