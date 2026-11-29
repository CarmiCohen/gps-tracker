# Project Issues - Index (Documentation Rule D2)

*The one file read at a session's start. One line per item; the full text is in `DOCS/issue_details.md` under the item's ID (read only that section), device procedures in `DOCS/operational_notes.md`. What each version did is in its commit message (`git log`); the long texts before Nov27.5-docs are in tag Nov27.4.*

## ▶️ Resumption State
- **Git**: Nov29.44 (O174) and Nov29.42 (compact Alerts and Siren setup screens) committed, tagged and pushed by Claude; Nov29.40 (the Monitor's own trail after a reboot, O176) committed, tagged and pushed by Claude; Nov29.36 was Phone Setup asking only for what the Monitor declares; relay v6.050 (`c460e25`) pushed earlier, unchanged.
- **Relay**: SUSPENDED (O133): after Render's reset (probably 2026-12-01) the user deploys relay v6.050; then the live checks of focus item 3.
- **PC**: `Daemon compilation failed: null`: `gradlew --stop`, `gradlew clean`. Trust Gradle over the IDE's live analysis. `run_tests.ps1` takes about 100 s: run it in the background. `install_release.ps1 -NoBuild` after a version bump fails as a downgrade: build again.
- **User decisions**: Rule 17; `//` = continue; O112 waits for the user's false-alarm notes; O122 last; vibration 4 hits in 10 s; noise 2 s within 3 s; MOVING by GPS only; device tests one step at a time, answered by `//`.
- **Wire**: install both apps at Nov23.4 or later together; newer fields (`placeId`, `sit_learn`, `sit_examples`, `occupied`, the rows' `seated`, `sitFor`, `sitAgo`) are ignored by older apps.
- **Phones**: A15 (`R58X40GV2AR`, `adb shell wm dismiss-keyguard`): debug Sensor Nov29.35 as `T` (installed over Nov29.6, data kept), debug Monitor with Nov29.44's code (still named Nov29.42; unpaired, `Allow all the time` granted, notifications on; rebooted for 274.3). S21FE (`R5CRC14PG4F`): release Monitor Nov29.40 (`Allow all the time` granted), `V`, `Tracker ID: T2` (do not re-pair), placement `Chair`, full-screen alarms and Do not disturb access granted (Nov29.36), in personal use: check its foreground app before every tap. With both connected install pinned (`adb -s <serial> install -r`).
- **Tests on a phone**: never `connectedDebugAndroidTest`; `am instrument` with `HiltTestRunner` (`DOCS/operational_notes.md`). Sit data: stream `adb logcat -v time -s REV_Motion:* REV_Event:* REV_SitLearning:*` to a PC file.

## 🟢 Status: PASSED (Nov29.44)
- Nov29.44, ISSUE-NOV29.33-O174: the Monitor's backfill merges only holes not yet asked, so an answered or pending hole is never bridged into a new request; `BackfillLedgerTest`, `BackfillContentionTest` (A15, real time instead of `runTest`).
- Nov29.42: the Alerts & Sensors and Siren & Audio setup screens lost their empty gaps between rows and sections; `CompactSetupScreensTest` (A15).
- Nov29.40, ISSUE-NOV29.36-O176: the Monitor declares `ACCESS_BACKGROUND_LOCATION`; Phone Setup item 1 is `Allow All the Time` (asks for it after a first grant, else App info); a background start (boot, push, sticky restart) takes the location type only with it, so a start from the screen adds it later; `OwnTrailSessionTest`, `MonitorSetupScreenTest`, `SetupNavigationTest` (A15); chapter 274.3 passed on the A15 (reboot, app never opened: `Foreground, location type: true`). Play needs a background-location declaration for the Monitor.
- Nov29.36, ISSUE-NOV29.35-O175: the Monitor's Phone Setup asks only for what the Monitor declares: item 1 `Allow only while using the app` (no `Allow all the time`), no Appear on Top item (the alarm screen opens by its full-screen notification), items renumbered; no manifest change (user decision 2026-11-29); `MonitorSetupScreenTest`, `SetupNavigationTest` on the A15; chapter 256.3. On the A15 256.2's microphone, Do not disturb and `Notification categories` steps were confirmed.
- Nov29.35, ISSUE-NOV25.25-O159: every item of the Monitor's and the Sensor's Phone Setup lists exact numbered steps taken from the real pages of the A15 and the S21FE (Appear on top and Do not disturb have the switch in the list row, full screen is `Allow permission`, Samsung's `Never sleeping apps` path); `SetupNavigationTest`, `SensorPhoneSetupStepsTest` on the A15; chapter 256.2 lists what stayed unverified on a phone.
- Nov29.34 (documentation only): on the S21FE chapters 256.1 (all 7 Phone Setup buttons), 268.2 (Setup dialog, Back), 269.2 (HUD columns) passed, 272.2's layout passed, 274.2's update part passed (`App update while paired`); the S21FE now runs the release Monitor Nov29.33.
- Nov29.33, SIMP-NOV22.8-S2: the Monitor tells the Sensor (`monitor_view`, every 30 s) whether it is on screen; with none on screen the Sensor sends one row per 10 s (alarms, held alerts and state changes at once), names the paced rows (`pf`), and the Monitor never asks for them (user decision 2026-11-29); chapter 276.2 waits for the relay.
- Nov29.32, ISSUE-NOV25.9-O140: every Sensor detector always runs, its switch only chooses siren or silent (`Use Microphone` apart); the Monitor scores the evidence of 3 min and raises `Tamper suspected` (own switch and slider; Global Mute silences it; Home Points do not count); chapter 275.2 waits for the relay.
- Nov29.31, ISSUE-NOV25.25-O159: Monitor `Phone Setup` (title), battery opens this app's Unrestricted dialog, notifications its own page, exact steps per item, the siren test only on SIREN; `MonitorSetupScreenTest`, `SetupNavigationTest` on the A15; chapter 256.1 waits for the S21FE.
- Nov29.30, ISSUE-NOV27.30-O172: `MonitorBootReceiver` starts the session after a reboot or an update while paired; the session's base type is `remoteMessaging` on API 34+; chapter 274.2 waits for the S21FE.
- Nov29.8, ISSUE-NOV22.10-O138: SIREN & AUDIO SETUP has STATE ALARMS and EVENT ALARMS, each with Sound, Vibration and a volume share (defaults: as before); several pending groups sound with the strongest style; `SirenSoundTest`; chapter 272.2 waits for the S21FE.

## 🎯 Next Resumption Focus
1. With the user at hand: the device audit of Nov29.32 and Nov29.33 on the A15 (SensorService and MonitorSessionService changed; skipped to leave the A15's Sensor untouched), chapters 271.2 and 266.2 on the A15, O163 part 4 after 254.3's car recording, chapter 258.3, 257.3. Without the relay or the user: O179 (a flaky test, the A15 by `am instrument` only), O177 (two Monitor Phone Setup items); otherwise only items needing a discussion first (O145, O148, O152).
2. SIMP-NOV25.0-S1's look on the S21FE waits for O133 (an alarm both ended and acknowledged, with O147's `after 3 min 5 s`, and an acknowledged one `still active`).
3. O133: after the reset, deploy relay v6.050, then the live checks 182.2, 226.3, 227.4, 237.3, 237.4, 238.2, 240.3, 241.3, 244.3, 249.3, 250.3, 251.3, 253.2, 254.5, 258.4, 259.3, 263.2, 265.2, 271.3, 273.2, 275.2, 276.2; then O166 unless the relay leaves Render's free plan.
4. Right after item 3, before new features: O72 in one dedicated version (`/effort high`, plan in its Open Gap).
5. With the S21FE: chapters 272.2 (Sound-off behaviour, needs Sensor and relay) and 274.2 (restart after a reboot, needs the user's consent to reboot); the tap outside the Setup dialog (268.2); O112 once the user has noted false alarms.
6. With the user and the relay: chapter 270.2 (a Sensor reinstall without import, O16).

## Work Queue
Take one item at a time and display it before fixing it (Rule 1); read its section in `DOCS/issue_details.md` first.

| # | Issue | Work | Needs |
| :--- | :--- | :--- | :--- |
| 18 | ISSUE-NOV6.0-O26 | Run the Sensor on the Redmi Note 9 (API 31) | The user; relay live; before O72 |
| 72 | ISSUE-NOV19.0-O122 | Monitor battery use with its permanent relay link | Very low; last |
| 73 | ISSUE-NOV22.5-O133 | Bring the relay back (deploy v6.050, checks) | Blocked until Render's reset |
| 78 | ISSUE-NOV25.22-O145 | Trails: automatic daily save to a folder | Discussion first |
| 81 | ISSUE-NOV25.22-O148 | Live audio or video, playback | Very low; discussion only |
| 83 | ISSUE-NOV25.22-O150 | Sit detection: car seat 254.3, barometer 254.4, relay 254.5 | The user in a parked car |
| 85 | ISSUE-NOV25.22-O152 | English or Hebrew (RTL) | Large; decide whether worth it |
| 96 | ISSUE-NOV26.0-O163 | Sit for many seats: part 4, Feedback, left | `/effort high`; after 254.3 |
| 99 | ISSUE-NOV27.1-O166 | Relay traffic meter (Sensor keeps the month) | Relay, wire; `/effort medium`; after O133 |

## Open Gaps
One line each; the full text is in `DOCS/issue_details.md`. Active warning: Compose `SnapshotStateList` lock verification (monitored).
- **ISSUE-NOV22.5-O133 (High)**: relay suspended (Render free bandwidth); reset, deploy and checks of row 73.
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
- **ISSUE-NOV29.40-O179 (Low)**: `OwnTrailRecordingTest#aNewMonitorIdTakesTheNextFixes` fails about 1 run in 4 on the A15 (a fix right after an ID change filed under the old ID).
- **ISSUE-NOV29.36-O177 (Low)**: the Monitor's Phone Setup has no "Pause app activity if unused" and no Samsung "Never sleeping apps" item, which the Sensor's has.
- **ISSUE-NOV29.36-O178 (Low)**: Samsung's Never sleeping apps picker on the A15 does not list GPS Sensor, so the Sensor's step "Tick 'GPS Sensor' … Add" cannot be followed there.
- **ISSUE-NOV27.30-O172 limits (Low)**: the own trail from a boot start needs `Allow all the time` (O176); no start before the first unlock; chapter 274.2 on the S21FE.
- **SIMP-NOV22.8-S2 limits (Low)**: a background spell's trail keeps one point per 10 s; fields outside the state set may alarm up to 10 s late; chapter 276.2.
- **ISSUE-NOV11.1-O88 (Low)**: what the alarm push does not yet cover.

## Strategic Simplification Ideas
One line each; the full text is in `DOCS/issue_details.md`.
- **SIMP-NOV23.9-S1**: drop the event prefix fallback once both phones ran Nov23.9+ for 7 days.
- **SIMP-NOV19.6-S1**: Compose `autoSize` for the HUD; blocked by O72.
- **SIMP-NOV9.3-S1** (low): R8 for the release builds, after O72.
