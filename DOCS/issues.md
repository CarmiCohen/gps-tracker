# Project Issues - Index (Documentation Rule D2)

*The one file read at a session's start. One line per item; the full text is in `DOCS/issue_details.md` under the item's ID (read only that section), device procedures in `DOCS/operational_notes.md`. What each version did is in its commit message (`git log`); the long texts before Nov27.5-docs are in tag Nov27.4.*

## ▶️ Resumption State
- **Git**: every version up to Dec2.2 (O189 part 2: targetSdk 35, edge-to-edge) committed, tagged and pushed by Claude; relay v6.050 (`c460e25`) pushed earlier, unchanged.
- **Relay**: LIVE again since 2026-12-01, v6.050 (`c460e25`) deployed by the user, `push: on`; the live checks of focus item 3 go on.
- **PC**: toolchain since Dec2.1: AGP 9.5.3 with built-in Kotlin (no `kotlin-android`), Kotlin 2.4.21, KSP 2.3.14, Hilt 2.60.1, Gradle 9.9.3 (local zip `C:/gradle-downloads`), compileSdk 35, targetSdk 35 since Dec2.2 (edge-to-edge via core-ui's `SystemBarsFrame`); `:core-shared:androidApiCheck` replaces the animalsniffer plugin; unit tests run for debug only (`test` counts about 1005, not 1578). An `am instrument` run with the A15's screen off fails with `No compose hierarchies found`: wake it and `wm dismiss-keyguard` first. A `classes.jar` "used by another process" = the IDE's sync: wait for it; a lint-cache jar locked = an old daemon of another Gradle version: that version's `gradle --stop`. `Daemon compilation failed: null`: `gradlew --stop`, `gradlew clean`. Trust Gradle over the IDE's live analysis. `run_tests.ps1` takes about 100 s: run it in the background. `install_release.ps1 -NoBuild` after a version bump fails as a downgrade: build again.
- **User decisions**: sit detection by a developed recognition algorithm (O188's profiles), no more `SIT_*` tuning (2026-12-01); O181 tuning stops, the NoiseLab tool replaces it (2026-12-01); Rule 17; `//` = continue; O112 waits for the user's false-alarm notes; O122 last; vibration 4 hits in 10 s; noise 2 s within 3 s; MOVING by GPS only; device tests one step at a time, answered by `//`.
- **Wire**: install both apps at Nov23.4 or later together; newer fields (`placeId`, `sit_learn`, `sit_examples`, `occupied`, the rows' `seated`, `sitFor`, `sitAgo`) are ignored by older apps.
- **Phones**: A15 (`R58X40GV2AR`, `adb shell wm dismiss-keyguard`): debug Sensor Dec2.2 (Sensor as `T`, Unrestricted); Monitor uninstalled for the Two-phone test (reinstall debug and pair `V` to `T` only for an A15-only test). S21FE (`R5CRC14PG4F`): release Monitor Dec2.0 (`Allow all the time` granted), Monitor ID `V3`, follows `T` (rows every 10 s; do not re-pair), placement `Chair`, full-screen alarms and Do not disturb access granted (Nov29.36), in personal use: check its foreground app before every tap. With both connected install pinned (`adb -s <serial> install -r`).
- **Tests on a phone**: never `connectedDebugAndroidTest`; `am instrument` with `HiltTestRunner` (`DOCS/operational_notes.md`). Sit data: stream `adb logcat -v time -s REV_Motion:* REV_Event:* REV_SitLearning:*` to a PC file.

## 🟢 Status: PASSED (Dec2.2)
- Dec2.2, ISSUE-DEC2.0-O189 part 2: targetSdk 35 for both apps. Edge-to-edge: each activity calls core-ui's `enableAppEdgeToEdge()` (light navigation bar icons), `RevolutionTheme` lays every screen out in `SystemBarsFrame` (safe drawing area; the status bar keeps its primary strip, the navigation bar stays black, the window background elsewhere), `adjustResize` on the two activities with text fields, the Monitor's pairing screen scrolls above the keyboard; `statusBarColor` gone. The other Android 15 targeting changes need nothing (see the commit). `EdgeToEdgeSetupTest` (5), `EdgeToEdgeLayoutTest` (2, A15); 1005 unit tests, no warning; A15: Monitor 110 of 110, Sensor 41 of 41, release audit clean (cold starts 312 and 453 ms). New: O190 (pairing screen title contrast).
- Dec2.1, ISSUE-DEC2.0-O189 part 1: AGP 9.5.3 on Gradle 9.9.3 with built-in Kotlin (`kotlin-android` and the `jvmTarget` blocks removed), KSP 2.3.14, Hilt 2.60.1, google-services 4.4.4; Kotlin 2.4.21 (KGP 2.2.21 used an API Gradle 9.9 deprecates); the animalsniffer plugin (latest 2.0.1, same API) replaced by the build script's `androidApiCheck` task on the animal-sniffer library (a probe with O25's call failed it); dangling `proguard-rules.pro` references removed; `BuildToolchainTest` (9), `AndroidMinSdkSignatureTest`; 1000 unit tests (release unit runs dropped by AGP 9), no warning; A15: Monitor 108 of 108, Sensor 41 of 41, release audit clean (Sensor cold start 352 ms).
- Dec2.0, ISSUE-NOV10.4-O72: Kotlin 1.9.24 to 2.2.21 with the Compose compiler plugin, Hilt and Room from kapt to KSP (Hilt 2.57.2, Room 2.7.2), AGP 8.7.3, compileSdk 35 (targetSdk 34 kept), Compose BOM 2025.05.01; the build under `--warning-mode all` prints no deprecation and no compiler warning; Room 2.7's parser rejects the alias `stored` (an SQLite keyword), now `kept`; `BuildToolchainTest`. `BackfillGapRecoveryTest`'s two multi-hole tests had failed since Nov29.9's gap merge (same on the Dec1.6 build): their holes now lie further apart than `GAP_MERGE_BRIDGE_ROWS`. A15: Monitor 108 of 108, Sensor 41 of 41, release audit clean (cold starts 295 and 434 ms); Two-phone: the S21FE's Dec2.0 Monitor backfilled and follows `T`. New: O189 (row 105).
- Dec1.6 (documentation only), ISSUE-DEC1.6-O188 (user request): every open sit item (O150, O163, O173 (5), the O155, O163 and O173 limits) under one umbrella, row 104; direction (user decision): a developed recognition algorithm (per-seat profiles, sequence matching, `unknown`), no more `SIT_*` tuning; part 1, the design discussion, comes first. `:core-shared:test` passed.

## 🎯 Next Resumption Focus
1. Row 104, O188 (sit detection umbrella, `/effort high`): part 1, the design discussion, first; then the recordings with the user (chair, then 254.3's car seat). Chapter 257.3 (a walk) with the user at hand. Then O180 (graphs). Without the relay or the user: only items needing a discussion first (O145, O148, O152).
2. SIMP-NOV25.0-S1's look on the S21FE waits for O133 (an alarm both ended and acknowledged, with O147's `after 3 min 5 s`, and an acknowledged one `still active`).
3. O133 (relay live, `/effort low`): the live checks 227.4, 244.3's Monitor Info Light line and backfilled row, 250.3 (STOP and airplane, the Sensor on its own phone), 251.3, 253.2, 254.5, 258.4, 259.3, 263.2, 265.2, 271.3, 273.2, 275.2, 276.2, and 241.3's Render bandwidth a few days after 2026-12-01; then O166 unless the relay leaves Render's free plan.
4. With the S21FE: chapters 272.2 (Sound-off behaviour, needs Sensor and relay) and 274.2 (restart after a reboot, needs the user's consent to reboot); the tap outside the Setup dialog (268.2); O112 once the user has noted false alarms.
5. With the user and the relay: chapter 270.2 (a Sensor reinstall without import, O16).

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
| 99 | ISSUE-NOV27.1-O166 | Relay traffic meter (Sensor keeps the month) | Relay, wire; `/effort medium`; after O133 |
| 100 | ISSUE-NOV30.1-O180 | Graphs: connection, Sitting, Distance from home points first | `/effort medium`; after Nov30.1's sit work |
| 101 | ISSUE-DEC1.2-O184 | Jamming detector: satellite C/N0 + cellular + Wi-Fi drop, wire fields `cellDbm`, `gnssCn0` | `/effort high`; wire change; after O133 |
| 102 | ISSUE-DEC1.3-O187 | Light sensor stuck at 0 lx: tell saturation from darkness better | `/effort high`; the user at the A15 |
| 104 | ISSUE-DEC1.6-O188 | Sit detection umbrella (O150, O163, O173 (5), O155/O163/O173 limits): profile-based sit and stand-up recognition, then Feedback and field checks | `/effort high`; design discussion first; the user on a chair, later a parked car |
| 106 | ISSUE-DEC2.2-O190 | Monitor pairing screen: title black on dark grey | `/effort low`; no device person needed |

## Open Gaps
One line each; the full text is in `DOCS/issue_details.md`. Active warning: Compose `SnapshotStateList` lock verification (monitored).
- **ISSUE-NOV22.5-O133 (High)**: relay back since Dec1.0; the remaining live checks of row 73.
- **ISSUE-DEC1.3-O187 (Medium)**: the A15's light sensor stuck at 0 lx; saturation held since Dec1.4, darkness with blank frames not told apart (row 102).
- **ISSUE-NOV5.0-O4 (Medium)**: test chapters needing a person or the S21FE still outstanding.
- **ISSUE-NOV6.0-O26 (Medium)**: the Sensor never run below API 35 (row 18).
- **ISSUE-NOV5.2-O16 limits (Low)**: the fresh-install clock floor trusts the phone clock (chapter 270.2).
- **ISSUE-NOV5.1-O9 (Low)**: relay cold start longer than the 20 s connection timeout.
- **ISSUE-DEC2.2-O190 (Low)**: the Monitor pairing screen's title is hard to read (row 106).
- **ISSUE-NOV17.12-O112 (Low)**: debounce constants not checked against the user's false alarms.
- **ISSUE-NOV25.25-O154 limits (Low)**: what the knock rules give up.
- **ISSUE-DEC1.6-O188 (Medium)**: sit detection's open limits (O155 sitting period, O163 learning and judging, O173 the sit's end, a stand-up read as a sit) under one umbrella (row 104).
- **ISSUE-NOV27.1-O167 limits (Low)**: the map CLEAR's kept span.
- **ISSUE-NOV27.2-O170 limits (Low)**: the Monitor's own trail in the background (chapter 264).
- **ISSUE-NOV27.1-O168 limits (Low)**: what trail thinning gives up (chapter 265.2 after O133).
- **ISSUE-NOV25.22-O144 limits (Low)**: the limit lines read at the minute's end (chapter 266.2).
- **ISSUE-NOV25.22-O146 limits (Low)**: the connection strip is empty, not red, while the Sensor is offline (chapter 267.2).
- **ISSUE-NOV22.10-O138 limits (Low)**: two alert styles (state, event), the strongest wins; chapter 272.2 on the S21FE.
- **SIMP-NOV22.8-S1 limits (Low)**: rows older than the Sensor's 10,000-row buffer reach a returning Monitor only one per 10 s; the saving needs the Monitor really gone (its link is permanent, O122).
- **ISSUE-NOV25.9-O140 limits (Low)**: every detector runs (battery, pushes of silent kinds), the score's fixed points, no new siren while unacknowledged; chapter 275.2.
- **ISSUE-NOV27.30-O172 limits (Low)**: the own trail from a boot start needs `Allow all the time` (O176); no start before the first unlock; chapter 274.2 on the S21FE.
- **SIMP-NOV22.8-S2 limits (Low)**: a background spell's trail keeps one point per 10 s; fields outside the state set may alarm up to 10 s late; chapter 276.2.
- **ISSUE-NOV30.2-O181 limits (Low)**: a voice across a room, quiet or loud, barely reaches the limit; further tuning by NoiseLab.
- **ISSUE-DEC1.0-O182 limits (Low)**: the light sensor's 0 lx handling: Samsung `light_cct` only, the uncover alert's lux.
- **ISSUE-DEC1.2-O185 limits (Low)**: `SITTING` seen live (Dec1.5), its end not yet; what the strip gives up.
- **ISSUE-NOV11.1-O88 (Low)**: what the alarm push does not yet cover.

## Strategic Simplification Ideas
One line each; the full text is in `DOCS/issue_details.md`.
- **SIMP-NOV23.9-S1** (very low, user decision 2026-11-30): drop the event prefix fallback (its 7 days are up).
- **SIMP-NOV19.6-S1**: Compose `autoSize` for the HUD; unblocked since Dec2.0 (Compose 1.8).
- **SIMP-NOV9.3-S1** (low): R8 for the release builds; possible since Dec2.0.
