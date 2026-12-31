# Test Procedure - GPS Tracker (vNov23.4 - EXHAUSTIVE VERIFICATION BASELINE)

This document outlines the end-to-end manual testing protocol for the GPS Tracker application, ensuring high-assurance logic and forensic continuity.

**Chapter status** (merged from `CHAPTER_TRIAGE.md` in Nov8.102-Documentation, SIMP-NOV8.100-S2): each chapter has one `**Status: <codes>** - <notes>` line under its heading, based on the running code and the tests executed. A chapter is verified at least in part when its codes include L or A; `TESTS/audit_line.ps1` counts these as QA and fails if a chapter has no status line. Codes: **L** verified live on hardware; **A** covered by a passing automated test of the real behavior; **T** a test is possible but does not exist yet; **H** needs a person or a physical action, not executed; **S** needs the S21FE or a second viewer, not executed; **D** the feature is not wired into the running apps, so it cannot pass, decision needed; **N** obsolete since the app split, retirement proposed. Chapter 0 items: `OPERATIONAL_FORENSIC_AUDIT.md`; stress sections: `TEST_FORENSIC_STRESS_PROTOCOL.md`.

---

## Chapter 0 - Operational Forensic Audit
**Moved:** to a separate file; each item carries its own status line there.
**Link:** [OPERATIONAL_FORENSIC_AUDIT.md](OPERATIONAL_FORENSIC_AUDIT.md)

---

## Chapter 1 - Deployment & Initial Launch
**Status: L / D** - Install and version verified; `PLATINUM` branding does not exist
*   **1.1 Environment Reset:** Uninstall existing versions.
*   **1.2 Deployment:** Deploy via Android Studio (Nov7.8).
*   **1.3 Version Verification:** Confirm string matches `Nov2.24_PLATINUM`.
*   **1.6 Branding Audit:** Verify the "Platinum" branding and JD logos are centered.

## Chapter 2 - Setup and Configuration (Bypass Active)
**Status: N / L** - 2.1 and 2.2 retired; 2.3 target ID survived `install -r` live (chapter 24). `IdentityPersistenceTest` only re-reads the same manager, and editing the self ID in the UI then reopening was not exercised
*   **2.3 ID Persistence:** Modify IDs, close (X), and reopen. Confirm preservation.

## Chapter 3 - Tracker Mode & Sensor Telemetry
**Status: L / H / D** - HUD verified; 3.2 shake is physical; 3.3 has no JNI, lux, or tilt
*   **3.1 Main Screen Completeness:** Verify HUD elements and Stationary status.
*   **3.2 Physical Sentinel & Stealth Audit (R872):** Shake device for 5s; verify ABSOLUTE STEALTH (Dark screen, silent).
*   **3.3 Sensor JNI Bridge Verification:** Confirm `Lux` or `Tilt` values update in HUD/Logs.

## Chapter 4 - Viewer Mode & Remote Sync
**Status: L** - 4.3 to 4.6 verified; 4.2 verified in Nov7.3: alarms appear on the Monitor only (chapter 129.7), and `SensorStealthGuardTest` keeps the Sensor silent
*   **4.2 Remote HUD Sync:** Verify Alarm manifest ONLY appears on Viewer.
*   **4.3 State Sync:** Confirm Tracker and Viewer HUD transition between states simultaneously.
*   **4.4 Dual HUD Status Lines Audit:** Verify the Monitor displays two distinct status lines: Line 1 (Local Device) with a local GPS LED in **purple (`#A855F7` since Dec16.4; orange-brown `#D2691E` Nov19.2 to Dec16.3, cyan up to Nov19.1)**, and Line 2 (Sensor / Tracker) with a sensor GPS LED in **Green (`#10B981`)** when connected.
*   **4.5 Dual Centering Buttons Audit:** Verify map controls feature two distinct centering buttons: **`SENSOR`** (Green icon) and **`LOCAL`** (purple icon since Dec16.4, orange-brown Nov19.2 to Dec16.3).
*   **4.6 Connection-Aware Auto-Centering Audit:** 
    *   *Disconnected State:* Confirm that when devices are not connected, the local line reflects local GPS status and the map automatically centers around the monitor device.
    *   *Connected State:* Confirm that when connected, each GPS LED reflects its device correctly and the map auto-centers around the known device (Sensor if both known).
    *   *User Override:* Confirm that tapping `SENSOR` or `LOCAL` buttons immediately centers the camera on the respective device and locks/follows that target.

## Chapter 5 - GNSS & Persistence Gap (Physical)
**Status: D / L** - 5.1 no `SIGNAL LOSS` state; 5.2 verified
*   **5.1 GNSS Zombie:** Shield in metal box (60s). Verify `SIGNAL LOSS` and recovery.
*   **5.2 Marker Persistence:** Kill app; confirm historical trail markers persist.

## Chapter 6 - Forensic Stress & Heat Mitigation
**Status: D / A** - Injection buttons do not exist; 6.2 10s interval automated, but no `Cooling Mode` text exists
*   **6.1 Stress Latching:** Trigger "FORENSIC STRESS TEST". Verify `JAMMER SUSPICION` and `GPS_STALL` markers.
*   **6.2 Heat Mitigation (R133):** Trigger thermal simulation; verify "Cooling Mode" and 10s sampling interval.

## Chapter 7 - Map & Geofencing (Expansion Phase)
**Status: D** - No anchor or geofence on the live path
*   **7.1 Stationary Anchor:** Verify "ANCHOR LOCKED" badge appears after IMU confidence > 90%.
*   **7.2 Geofence Breakout:** Move device > 20m from anchor. Confirm transition to "MOVING".
*   **7.3 Uncertainty Drift (R460):** Force GPS Stall; verify accuracy buffer growth.

## Chapter 8 - Alarm & Siren Logic (Authority Audit)
**Status: L / A** - 8.1 automated by `SensorStealthGuardTest`; 8.2 verified on the A15 in chapter 129.7. 8.3 retired in Nov7.3
*   **8.1 Siren Suppression (Tracker):** Confirm NO local audio or red-screen. Automated by `SensorStealthGuardTest` (chapter 129.5).
*   **8.2 Siren Authority (Viewer):** Confirm Viewer triggers full-screen Red Alert and a siren that sounds until acknowledged (user decision, 2026-11-07; chapter 129).

## Chapter 9 - Acoustic & Tamper Escalation
**Status: A / H** - 9.1 built in Nov8.103-Microphone as a 30 dB jump above the background, not an absolute 85 dB (phones measure dBFS): `AcousticDetectorTest`, `AcousticAlarmTest`; a real noise is chapter 161.4. 9.2 is the acknowledge of chapter 129
*   **9.1 Acoustic Breach:** Produce noise (>85dB). Verify `ACOUSTIC_ALERT` triggers.
*   **9.2 Siren Override:** Silence active siren; verify `ACK` event is logged.

## Chapter 11 - Geofence Predictive Breach (R71)
**Status: D** - `SentinelLogic` is tested but unused by the Sensor
*   **11.1 Predictive Breach:** Move device towards boundary at speed; verify alarm triggers 2.0s BEFORE breach.

## Chapter 12 - Maintenance & Pruning
**Status: D** - No pressure control
*   **12.1 Database Pressure:** Trigger 100Hz Log Pressure. Verify `PruningWorker` reduces count.

## Chapter 13 - Remote Command Execution
**Status: D** - No command channel
*   **13.1 Mode Switch Audit:** Change Tracker mode from Viewer. Verify HUD updates within 5s.

## Chapter 14 - UI Performance & Ribbons
**Status: L** - Rotation verified
*   **14.1 Ribbon Persistence:** Toggle orientation. Confirm ribbons do not overlap.
*   **14.2 Frame Stability:** Observe Logcat for "Skipped frames" during sensor bursts.

## Chapter 15 - Power & Battery Tamper
**Status: D** - Not implemented
*   **15.1 Power Tamper:** Unplug USB. Verify `POWER_TAMPER` event (±10ms).

## Chapter 16 - Network Resilience
**Status: L** - About 7s reconnection after data loss
*   **16.1 Relay Handoff:** Toggle Wi-Fi OFF. Verify `MOBILE` reconnection < 15s.

## Chapter 17 - Forensic Export
**Status: D** - No export
*   **17.1 Export Verification:** Verify `.json` contains hardware-IDs and scrubbed path metadata.

## Chapter 18 - System Integrity & Hardening
**Status: D** - No diagnostics screen
*   **18.1 Diagnostics Live-Refresh:** Revoke Overlay permission; verify UI updates to "DENIED".
*   **18.2 Temporal Authority:** Set Viewer time -2m; verify HUD remains Green.

## Chapter 19 - Multi-Peer Consistency
**Status: L** - Failed in Nov10.7 (A15 Sensor, Monitors on the A15 and the S21FE, production relay): of three noise alarms the S21FE was 11.2 s, 17.0 s, and 0.24 s behind the A15 Monitor, with both phones on LTE at about 25 ms to the relay (ISSUE-NOV10.7-O73)
*   **19.1 Parallel Sync:** Connect two Viewers; verify simultaneous HUD updates (<2s delta).

## Chapter 20 - Hard Reboot Continuity
**Status: L** - Sensor restarted by itself within a few minutes; sequence continued
*   **20.1 Reboot Recovery:** Force restart device; verify `TrackerService` resumes and captures boot event.

## Chapter 21 - High-Speed Kinematics (Rule 1.322)
**Status: D** - `SentinelLogic` is tested but unused by the Sensor
*   **21.1 Velocity Promotion:** Simulate > 100 km/h movement. Verify status is `MOVING` and NOT `JUMP`.

## Chapter 22 - Identity & Alias Uniqueness (R499)
**Status: D** - No alias field
*   **22.1 Alias Verification:** Modify device alias in Settings. Confirm reflected in Export/Viewer HUD.

## Chapter 23 - Power Policy & Doze Deferral (R497)
**Status: L** - 12m47s in forced deep idle: wake lock held, telemetry continued
*   **23.1 Doze Entry:** Force idle; confirm telemetry log pulse persists (R497).

## Chapter 24 - Database Schema & Migration Integrity
**Status: L** - `install -r` kept the pairing and data; Room version unchanged, so no schema migration was exercised
*   **24.1 Migration Audit:** Install Nov2.24 over Nov2.23. Verify all trail markers rendered correctly.

## Chapter 25 - Map Follow & UI Performance
**Status: L / D / A** - 25.1 verified; 25.2 ghost mode not wired; 25.3 automated
*   **25.1 Follow Modes:** Toggle between Tracker, Viewer, and Auto follow.
*   **25.2 Ghost Mode:** Wait 35s without telemetry; verify markers dim to `Slate500`.
*   **25.3 Pruning:** Verify polyline points do not exceed 1000.

## Chapter 26 - Alarm Suppression & Cooldowns
**Status: D** - Sensor violations are never sent or received; 26.2 and 26.3 retired in Nov7.3
*   **26.1 Bootstrap Phase:** Trigger violation within 60s of launch; verify NO alarm.

## Chapter 27 - System Health Alarms
**Status: L / A** - 27.1 and 27.2 verified on the A15 in chapter 129.7 with a simulated 15% battery and 47°C, and automated in `MonitorAlarmsTest`
*   **27.1 Critical Battery:** Simulate 9% battery; verify alert.
*   **27.2 High Temp:** Trigger thermal event; verify `High Temp` alert.

## Chapter 28 - Advanced Tamper Escalation
**Status: A / D** - Lift built in Nov9.0-LiftTilt (20 cm by accelerometer, 0.8 m by barometer): `MotionSentinelTest`, `MotionAlarmTest`; a real pickup is chapter 162.4. Shock built in Nov9.2-Vibration (0.5 g by default, `Tamper / Vibration Sensor`): chapter 164. Proximity retired with ISSUE-NOV5.2-O11 Group 7
*   **28.1 Shock & Lift:** Simulate >0.8G shock or >0.8m lift. Verify triggers.
*   **28.2 Proximity:** Trigger proximity breach; verify alert.

## Chapter 29 - Connectivity Alarms (Non-Critical)
**Status: D** - Relay and signal alarms are the next slice
*   **29.1 Signal/Relay Loss:** Disable Wi-Fi; verify notification-only alert (No siren).

## Chapter 30 - Map Settings & Persistence (R800)
**Status: D** - Only in `OsmMap`, which has no callers
*   **30.1 Tools Overlay:** Toggle the orange-brown gear (purple up to Dec16.3); verify Map Tools visibility.
*   **30.2 Back = Commit:** Change settings and exit via Back; verify re-init and commit.

## Chapter 31 - Accessibility & Screen Reader (R69)
**Status: H** - Needs a person with TalkBack
*   **31.1 TalkBack Audit:** Navigate HUD with TalkBack; ensure content descriptions reflect live telemetry.

## Chapter 32 - Display Scaling & Density (R67)
**Status: L** - Failed, fixed, and verified
*   **32.1 Dynamic Font Scaling:** Increase font to "Largest"; verify no HUD clipping or overlap.

## Chapter 33 - Map Follow Mode Transitions (R1.61)
**Status: D** - Only in `OsmMap`, which has no callers
*   **33.1 Camera Actions:** Verify camera centering via `SharedFlow<CameraAction>` during mode switch.

## Chapter 34 - Siren Z-Index & System-Wide Overlay (Issue #1402)
**Status: D** - Alarm screen only reachable through unused FCM path
*   **34.1 Overlay Authority:** Launch another app; trigger siren. Verify Red Alert obscures third-party app.

## Chapter 35 - Forensic Chain of Custody (R66)
**Status: D** - No export
*   **35.1 Log Integrity:** Verify exported JSON contains hardware-ID hashes and scrubbed metadata.

## Chapter 36 - Proximity Pocket Rejection (R86)
**Status: D** - Only accelerometer and gravity are registered
*   **36.1 Cross-talk Audit:** Cover sensor with cloth; verify engine rejects false-positive "Near" triggers.

## Chapter 37 - Light Sensor Blinding Recovery (R85)
**Status: D** - Only accelerometer and gravity are registered
*   **37.1 Saturation Recovery:** Expose sensor to direct sunlight; verify recovery within 2s.

## Chapter 38 - Input Validation & Relay Sanitization (R91)
**Status: L** - Malformed URLs rejected
*   **38.1 URL Injection:** Attempt malformed Relay URLs; verify SettingsRepository sanitizes input.

## Chapter 39 - Forensic Buffer Rollover (R83)
**Status: A** - `ForensicBufferSchemaTest`, `ForensicStressAuditTest`
*   **39.1 Wrap-around Logic:** Generate 10,000+ entries; verify rollover prevents corruption.

## Chapter 40 - Multi-Viewer Payload Stress (R25)
**Status: S** - Needs extra devices
*   **40.1 Parallel Load:** Connect 5 Viewers; verify RTT < 500ms for all.

## Chapter 41 - Dark Mode Contrast Audit (R51)
**Status: L** - App stays usable; HUD colors are fixed
*   **41.1 Readability:** Toggle Dark Mode; verify telemetry ribbons remain legible.

## Chapter 42 - Landscape Layout Stability (R52)
**Status: L** - No overlap
*   **42.1 Orientation Audit:** Rotate to Landscape; verify HUD ribbons do not overlap map controls.

## Chapter 43 - Barometric Lift Precision (R76)
**Status: A / S** - Barometric lift built in Nov9.0-LiftTilt and automated in `MotionSentinelTest` (1 m in 5 s alerts; weather drift and a door slam do not); needs a phone with a barometer (the A15 has none)
*   **43.1 Lift Verification:** Raise device 1m rapidly; verify `LIFT_ALERT` triggers before GPS.

## Chapter 44 - Magnetometer & Compass Interference (R87)
**Status: D** - Only accelerometer and gravity are registered
*   **44.1 Interference Rejection:** Place near electronics; verify compass heading remains stable.

## Chapter 45 - Thermal Throttling Hysteresis (R88)
**Status: A** - Interval hysteresis automated by `ThermalHysteresisTest`, but no `Cooling Mode` text exists
*   **45.1 Boundary Stability:** Maintain temp at 46°C; verify "Cooling Mode" does not oscillate.

## Chapter 46 - WorkManager Expedited Execution (R31)
**Status: D** - Periodic work cannot be expedited
*   **46.1 Android 14+ Policies:** Verify Maintenance workers execute as "Expedited".

## Chapter 48 - Activity Recognition Motion Stability (R36)
**Status: D** - Activity recognition and auto-tune not used
*   **48.1 False-Positive Rejection:** Shake device while in a vehicle; verify status remains `MOVING`.

## Chapter 49 - Charging State Sampling Acceleration (R39)
**Status: L** - 100ms while charging is by design; verified live, and no automated test asserts it
*   **49.1 Power Connected:** Plug in charger; verify telemetry sampling rate accelerates.

## Chapter 50 - Maintenance Worker Periodic Integrity Check (R40)
**Status: L** - Trail worker ran 15 minutes apart on the A15; it is the only scheduled worker
*   **50.1 Background Audit:** Ensure background cleanup tasks run successfully every 15 minutes.

## Chapter 51 - Denied Microphone Recovery (Rule 1.15)
**Status: L** - Nov8.103-Microphone on the A15: denied shows `Microphone: Audio Denied` and `GRANT MICROPHONE`; granting through it gives `Listening`. A revoke while running was not done (Android restarts the app)
*   **51.1 Revocation Audit:** Revoke Microphone permission at runtime. Verify HUD shows "Audio Denied".

## Chapter 52 - Denied Overlay Recovery (Rule 1.16)
**Status: D** - No microphone or overlay use
*   **52.1 Revocation Audit:** Revoke Overlay permission in background. Verify prompt upon relaunch.

## Chapter 53 - History Ribbon Aggregation (1h Audit)
**Status: H** - 1 hour run not executed; `PipelineSoakTest` does not check polylines
*   **53.1 Aggregation Accuracy:** Track for 1 hour. Verify polyline points match raw entries.

## Chapter 54 - Foreground Service Sticky Restart
**Status: L** - Restarted in under 10s
*   **54.1 OS Recovery Audit:** Force kill app; verify OS restarts Foreground Service within 60s.

## Chapter 55 - WebSocket Reconnection Backoff
**Status: L** - Retries observed
*   **55.1 Relay Downtime Audit:** Disable Relay; confirm app uses exponential backoff with jitter.

## Chapter 56 - Protocol Version Mismatch
**Status: D** - No version check
*   **56.1 Relay Safety Audit:** Simulate unsupported protocol version. Verify user notification.

## Chapter 57 - Large Payload Fragmentation
**Status: L** - Backfill arrived in 7 chunks through a local v6.044 relay
*   **57.1 Log Sync Audit:** Sync 500+ entries. Ensure payload is fragmented.

## Chapter 58 - Signature Collision Resilience
**Status: A** - `SignalingQueueTest.testPartitionDeduplicationAndBufferFlag` only. `LogRepository` does not exist, and duplicates stored by the Monitor are untested (ISSUE-NOV5.2-O16)
*   **58.1 Deduplication Audit:** Inject duplicate entries. Verify rejection by `LogRepository`.

## Chapter 59 - High-Contrast Mode Accessibility
**Status: H** - Needs a person in high-contrast mode
*   **59.1 Contrast Audit:** Enable System High-Contrast; verify HUD readability.

## Chapter 60 - Overlay Transparency (Simulated Sunlight)
**Status: H** - Needs real sunlight
*   **60.1 Visibility Audit:** Verify HUD visibility under max brightness.

## Chapter 61 - Stationary Drift Mitigation (Urban Multipath)
**Status: D** - `SentinelLogic` is tested but unused by the Sensor
*   **61.1 Anchor Stability:** Simulate 5m GPS drift. Anchor must remain locked if IMU > 90%.

## Chapter 62 - Jump Engine Tier 3 Suppression
**Status: D** - `SentinelLogic` is tested but unused by the Sensor
*   **62.1 Signal Bounce Audit:** Simulate 50m "Jump". Verify rejection by Sentinel Logic.

## Chapter 63 - Adaptive Vibration Floor Convergence
**Status: D** - Activity recognition and auto-tune not used
*   **63.1 Floor Audit:** Observe floor for 300s. Verify convergence without oscillation.

## Chapter 64 - Acoustic Duty Cycle Latency
**Status: D** - The Sensor microphone listens continuously since Nov8.103-Microphone; there is no duty cycle, decision needed (retire, or build one for battery)
*   **64.1 Power-Save Audit:** Verify no missed breaches during microphone cycling.

## Chapter 65 - High-Memory Pressure Service Restart
**Status: L** - Sequence continues after a crash
*   **65.1 LMK Restoration:** Simulate Low Memory Kill (LMK). Verify `sequenceId` continuity.

## Chapter 66 - Database Transaction Atomicity
**Status: A** - `ForensicEntryIntegrityTest` opens files left in the state an interrupted write or power loss leaves; damaged entries are skipped (ISSUE-NOV6.0-O20). States are simulated; physical power loss was not run
*   **66.1 Power Loss Audit:** Crash during DB write. Verify no corrupted entries.

## Chapter 67 - Write-Ahead-Log (WAL) Performance
**Status: A** - `WalPerformanceTest`: burst writes under 10 ms each (ISSUE-NOV6.0-O23)
*   **67.1 Burst Latency Audit:** Trigger 100Hz burst. Latency must remain < 10ms.

## Chapter 68 - Indexing Speed (50k+ History Points)
**Status: A** - `IndexingSpeedTest`: 50,000+ trail points queried in under 2 s (ISSUE-NOV6.0-O23)
*   **68.1 Scale Audit:** Populate 50,000 points. Rendering/queries must complete in < 2s.

## Chapter 69 - WorkManager Worker Chaining
**Status: D** - No `MaintenanceWorker` exists
*   **69.1 Maintenance Audit:** Verify `MaintenanceWorker` triggers `PruningWorker`.

## Chapter 70 - Hilt Lifecycle during Process Death
**Status: L** - Monitor recovered
*   **70.1 Restoration Audit:** Verify Hilt dependencies re-injected correctly after process death.

## Chapter 72 - Local Log Encryption Performance
**Status: D** - `CryptoUtils` is unused
*   **72.1 Overhead Audit:** measure latency with encryption. Overhead must be < 5ms.

## Chapter 73 - Permission Revoking in Foreground
**Status: L** - Engine stops cleanly
*   **73.1 Immediate Halt Audit:** Revoke Location. Engine must stop immediately.

## Chapter 74 - Log Stripping Regex Bench
**Status: D** - `CryptoUtils` is unused
*   **74.1 CPU Usage Audit:** Measure load during log cleaning. Must consume < 5% CPU.

## Chapter 75 - UI State Flow Emission Frequency
**Status: A** - `UiRateTest` and `HudRateTest` cover 2 Hz rate limiting for trail and HUD flows (ISSUE-NOV6.0-O21)
*   **75.1 Throttle Audit:** Verify aggregation at maximum of 2Hz.

## Chapter 76 - Samsung DOZE_SUSPEND Flicker Audit (R290)
**Status: H** - Needs Samsung deep sleep observed by a person
*   **76.1 Display Noise Audit:** Enable Samsung deep sleep; verify HUD ribbons do not flicker or ghost.

## Chapter 77 - A15 GNSS Hysteresis Cooling (R274)
**Status: D** - Cooling window not wired
*   **77.1 Cooling Stability:** Rapid temp drop; verify 10s cooling window before signal re-acquisition.

## Chapter 79 - Forensic Trace Scrubbing (R779)
**Status: D** - No export
*   **79.1 Metadata Sanitization:** Verify absolute removal of path/HW-ID metadata in forensic logs.

## Chapter 81 - Signaling Tick-Loop Resumption (R314)
**Status: D** - Described behavior not found in the running apps
*   **81.1 Tick-Loop Audit:** Verify proactive loop initiation on every peer pulse receipt.

## Chapter 82 - Accuracy Window Buffer Filling (R316)
**Status: D** - Described behavior not found in the running apps
*   **82.1 State Restoration:** Verify restoration logic fills accuracy buffer during load.

## Chapter 83 - Main-Thread Stall Watchdog (R33)
**Status: A** - `RealWatchdogRecoveryTest`: heartbeat stall detection and recovery thresholds (ISSUE-NOV6.0-O23)
*   **83.1 ANR Recovery:** Block main thread for 5s; verify automatic engine recovery.

## Chapter 85 - Side-Effect Persistence Authority (R492)
**Status: D** - Described behavior not found in the running apps
*   **85.1 Persistence Routing:** Verify role-agnostic routing for all telemetry side-effects.

## Chapter 86 - Remote Integrity Prefix Shielding (R493)
**Status: D** - Described behavior not found in the running apps
*   **86.1 State Shielding:** Verify evaluation states are shielded from remote peer visibility.

## Chapter 87 - Activity-Scoped Routing Unification (R494)
**Status: A** - Overlay flags, dialog states, and follow mode use `rememberSaveable` in MonitorActivity and AdminActivity, persisting across rotation and configuration changes (ISSUE-NOV6.0-O22)
*   **87.1 ViewModel SSOT:** Audit activity-scoped navigation for stability during configuration changes.

## Chapter 88 - Hydration Staggering Determinism (R495)
**Status: D** - No staggered hydration runs: `hydrationLevel` is only reached through `OsmMap`, which has no callers. `HydrationStaggeringAuditTest` only times `delay(100)`
*   **88.1 Startup Order:** Verify repository hydration order under CPU/IO saturation.

## Chapter 90 - Unified Doze-Emergency Override (R497)
**Status: D** - Described behavior not found in the running apps
*   **90.1 Sleep Wakeup:** Verify priority geofence alarms wake the device from deep sleep.

## Chapter 91 - Hardware Poke Boundary Precision (R498)
**Status: D** - Described behavior not found in the running apps
*   **91.1 Boundary Matching:** Audit inclusive matching logic for sensor polling thresholds.

## Chapter 93 - Programmatic 24h Soak Simulation (R500)
**Status: A** - `SoakSimulationTest`: 24 h soak sequence continuity and zero loss (ISSUE-NOV6.0-O23)
*   **93.1 Soak Stability:** Verify zero forensic loss over 24-hour simulation cycle.

## Chapter 95 - Foreground Notification Action Life (R41)
**Status: D** - Described behavior not found in the running apps
*   **95.1 Action Persistence:** Verify "Stop" action works after process death/sticky restart.

## Chapter 96 - Map Follow Mode Transitions (R1.61)
**Status: D** - Only in `OsmMap`, which has no callers
*   **96.1 Camera Centering:** Audit camera centering via `SharedFlow<CameraAction>` in all modes.

## Chapter 97 - Marker Pooling Efficiency (Issue #147)
**Status: D** - Described behavior not found in the running apps
*   **97.1 Heap Stability:** Verify memory stability during 50-marker violation bursts.

## Chapter 98 - Geofence Uncertainty Growth (Issue #431)
**Status: D** - `SentinelLogic` is tested but unused by the Sensor
*   **98.1 Radius Caps:** Audit radius cap at 33.3m/s during signal loss or stall.

## Chapter 99 - Settings Wheel Layout (R1.62)
**Status: D** - Only in `OsmMap`, which has no callers
*   **99.1 Orientation Metrics:** Verify orientation-aware height metrics for all Map UI overlays.

## Chapter 100 - Final SOT Compliance Check (R45)
**Status: D** - Cannot pass while D chapters remain
*   **100.1 Requirement Parity:** Final verification that system state matches all requirements in SOT_MASTER_REQUIREMENTS.md.

## Chapter 101 - Manual Tracker ID Customization & Version Display (Nov3.21)
**Status: L / A** - Verified
*   **101.1 Manual Device ID Entry:** Verify that users can manually set custom device IDs (any non-blank sequence of characters, including single-character IDs) via the Sensor configuration settings overlay and Monitor pairing wizard.
*   **101.2 Version Name Display:** Verify that the application version name is visible on the first screen of both the Sensor (`AdminActivity`) and Monitor (`MonitorActivity`).

## Chapter 102 - Telemetry Session Activation & Parameter Configuration (Nov3.21)
**Status: L / A** - Verified
*   **102.1 Telemetry Session Initialization:** Verify that pairing a Tracker ID in the Monitor app automatically initiates `MonitorSessionService` and connects to the signaling relay, transitioning from "Waiting for Telemetry..." to live trail rendering.
*   **102.2 Parameter & ID Configuration:** Verify setting Viewer/Tracker IDs in the Pairing Wizard and configuring Custom IDs / Factory Defaults via the Sensor Settings Gear overlay.

## Chapter 103 - Default Tracker & Monitor ID Verification (Nov4.0)
**Status: L / A** - Verified
*   **103.1 Default Tracker ID ("T"):** Verify that the Sensor generates Default Tracker ID `"T"` upon identity generation/reset, and that the Monitor pairing wizard pre-fills `"T"` in the Tracker ID text field.
*   **103.2 Default Monitor ID ("V"):** Verify that the Monitor generates Default Monitor ID `"V"` upon identity generation/reset.

## Chapter 104 - Advanced Relay Partition Tolerance & Telemetry Edge Synchronization (Nov4.3)
**Status: A** - `SignalingResilienceTest`
*   **104.1 Partition Tolerance Sequence Deduplication:** Verify that `SignalingQueue` correctly deduplicates incoming sequence IDs and tags partitioned/buffered updates with `isBuffered = true` during network disconnection and flapping.
*   **104.2 Edge Telemetry Buffering & Batch Polling:** Verify robust backpressure handling, batch polling, and re-queueing of pending telemetry batches upon reconnection without data loss or duplication.

## Chapter 105 - Cloud Relay Server Revival & Default OnRender Relay URL Configuration (Nov4.21)
**Status: L** - Verified
*   **105.1 Cloud Relay Server Health & Last Rows:** Verify that `relay-server/index.js` responds successfully to HTTP health checks (`200 OK`) and replays each Sensor's last row from memory, writing no file (Dec28.14: `relay.test.js`, `registry.test.js` `LastRows`).
*   **105.2 Default OnRender Relay URL Fallback:** Verify that `MonitorSessionService` defaults to `https://gps-survival-relay.onrender.com` when no custom relay URL is configured in DataStore, enabling seamless out-of-the-box cross-network communication between physical devices (`A15` and `S21FE`).

## Chapter 106 - HUD Integration & Status LED Verification (Nov4.22-addHUD)
**Status: L** - Verified
*   **106.1 Relay Server Connection LED (SRV):** Verify that the SRV status badge displays active green when connected to the signaling relay server (`SignalingClient.isConnected = true`) and inactive red when disconnected, across both Monitor and Sensor applications.
*   **106.2 Local GPS Fix LED (GPS):** Verify that the GPS status badge displays active green when local device location fix is active and fresh (<35s) and inactive red when stale or unavailable, on both devices.
*   **106.3 Peer Activity & Device Link LED (TRK / VWR):** Verify that the Monitor app displays active green TRK badge when target telemetry is received within 35s, and the Sensor app displays active green VWR badge when signaling link to viewer is active.
*   **106.4 Data Integrity & Watchdog LEDs (DAT / WDG):** Verify that the DAT badge displays active green when INT, SRV, and Peer links are all active, and WDG badge reflects active background service health.

## Chapter 107 - Relay Server URL Setup & Configuration Option (Nov4.27)
**Status: L** - Verified
*   **107.1 Sensor Relay URL Configuration:** Verify that users can view and edit the Relay Server URL in `SettingsOverlay` (`AdminActivity.kt` / `:app-sensor`), apply custom URLs, and reset to default (`https://gps-survival-relay.onrender.com`), and that `SensorViewModel` and `SensorService` reactively reconnect `SignalingClient` upon changes.
*   **107.2 Monitor Relay URL Configuration:** Verify that Monitor app users can view and configure the Relay Server URL during pairing (`PairingWizard`) and via the Setup & Info dialog (`MonitorScreen`).

## Chapter 108 - Pre-Revolution Map Functionality & Specifications (Nov4.28)
**Status: D** - Only in `OsmMap`, which has no callers
*   **108.1 Map Tools Overlay & Settings Wheel:** Verify `MapSettingsToggle` toggle button and `MapToolsOverlay` quick action tools (`IN`/`OUT`, `TRACKER`/`VIEWER`, `JUMP`/`OUT`, `SAVE`/`LOAD`, `ADD`/`DEL`/`FENCE`, `CLEAR`).
*   **108.2 Dual Trail Management & Export/Import:** Verify independent polyline rendering for Tracker and Viewer trails, trail clearing, and manual JSON trail export (`SAVE`) / import (`LOAD`).
*   **108.3 Home Points & Geofence Boundary Circles:** Verify Home Point marker display, tap-to-add (`ADD`), marker-tap-to-remove (`DEL`), async geofence boundary circles (`Polygon.pointsAsCircle`), and fence visibility toggle (`FENCE`).
*   **108.4 Spatial Violation Markers & Accuracy Buffers:** Verify purple/pink Jump alert markers (`JUMP`), red Out-of-Range geofence breach markers (`OUT`), independent visibility toggles, and uncertainty accuracy circles.

## Chapter 109 - Alarming Setup & Alert Management Audit (Nov4.30)
**Status: H / D** - Since Nov7.3 the Monitor switches for the four chapter 129 alarms, Global Mute, and the Siren & Audio settings drive real alarms, and `TEST SIREN AUDIO` plays on the Monitor. The other switches still drive nothing, and the Sensor's test button does nothing (ISSUE-NOV7.3-O38)
*   **109.1 Alert Management Overlay & Bulk Controls:** Verify that users can open `AlertManagementOverlay` from Sensor settings or Monitor setup, toggle master Global Mute, configure individual alert categories (Communication, Geofence/Location, Power/Device Health, Storage Integrity, and Sentinel Motion Sensors such as Tamper, Tilt, Acoustic, and Lift with vibration/tilt sensitivity sliders), and use `ALL ON` / `RESET ALL` bulk actions.
*   **109.2 Siren Sound & Audio Setup Overlay:** Verify that users can open `AlarmSoundOverlay`, test siren audio output (`TEST SIREN AUDIO` / `STOP`), select siren sound wave types (`Siren`, `Chimes`, `Pulse`), configure audio behaviors (haptic vibration, override Silent/DND, force max volume), and adjust custom app volume mode and volume slider levels.
*   **109.3 DataStore Persistence:** Verify that `AlertSettings` and siren type selections persist across app restarts and reboots via DataStore.

## Chapter 110 - Device-Specific Setup & Hardware Hardening Audit (Nov4.31)
**Status: D** - `DeviceProfileManager` is never called
*   **110.1 Hardware Capabilities & Performance Profiling:** Verify `HardwareCapabilities` correctly profiles device manufacturer and model characteristics, automatically assigning `PerformanceTier.STAGGERED` for budget tier hardware (such as Samsung A15 SM-A155F) and `PerformanceTier.STANDARD` for flagship/standard hardware (such as Samsung S21FE).
*   **110.2 Vendor Power Management & WakeLock Escalation:** Verify `DeviceHardeningStrategy` enforces vendor-specific power management policies, wake lock renewals, and watchdog scheduling for Samsung and Huawei devices.
*   **110.3 Background Transition Hardening Window:** Verify that `DeviceHardeningStrategy` detects app background transitions and applies the 60-second background escalation window to eliminate jitter spikes on staggered tier devices.

## Chapter 111 - System Tools & Diagnostics Menu Audit (Nov4.32)
**Status: D** - The Tools overlay had only empty actions and was removed in Nov12.3; its absence is checked by chapter 183 (ISSUE-NOV10.8-O76)
*   **111.1 Tools Option Under Top Menu Bar:** Verify that a dedicated **Tools** option (refresh/tools icon button) is positioned directly under the top menu bar alongside the Setup (`Build`) and Settings (`Settings`) gear icons in both Sensor (`AdminActivity`) and Monitor (`MonitorActivity`) applications.
*   **111.2 System Tools & Diagnostics Overlay:** Verify that tapping the Tools option opens `ToolsOverlay` with quick action buttons:
    - **Trigger High-Frequency Burst (100Hz)**
    - **Prune Database & Reclaim Cache**
    - **Trigger Test Alarm / Violation**
    - **Reset Service Watchdog**
*   **111.3 Action Dispatch & Response:** Verify that activating any tool action dispatches the appropriate logging/maintenance event and can be successfully closed via the `CLOSE (X)` button.

## Chapter 112 - Revived Sound & Setup Options Audit (Nov4.33)
**Status: D** - Screens open, but most actions are empty. The three Monitor `MAINTENANCE` actions only unpair, after a confirmation since Nov7.1 (ISSUE-NOV7.1-O35)
*   **112.1 Clean Setup Overlay & Maintenance Actions:** Verify that users can open `CleanSetupOverlay` from settings in both Sensor and Monitor apps, and perform maintenance actions including clearing home points/geofence, resetting operational statistics, and triggering full system re-initialization.
*   **112.2 Phone Setup Guide Overlay:** Verify that users can open `PhoneSetupOverlay` to inspect device manufacturer/model profiling, guided permission check steps (Location, Battery Unrestricted, Appear on top, Notifications, Do not disturb, Full-screen alarms, Home Points), and launch each item's settings screen (chapter 256).
*   **112.3 Sound & Alert Setup Integration:** Verify full integration and accessibility of `AlarmSoundOverlay` and `AlertManagementOverlay` from configuration menus in both Sensor and Monitor applications.

## Chapter 113 - Upper Menu Line Expansion Audit (Nov4.34)
**Status: L / D** - Since Nov12.3 the bars hold Setup, Settings, Map (Monitor only) and Info; Tools removed, Events and Graphs hidden until ISSUE-NOV10.8-O84 (chapter 183); Events back since Nov15.4 (chapter 190), Graphs still hidden
*   **113.1 Expanded Quick Navigation Icons:** Verify that the upper menu line across both Sensor (`AdminActivity`) and Monitor (`MonitorActivity`) applications includes direct one-tap navigation buttons for Setup (`Build`), Settings (`Settings`), Tools (`Refresh`), Map (`Place`), Events (`Menu`), Graphs (`Star`), and Info (`Info`).
*   **113.2 Action Dispatch:** Verify that tapping each upper menu action correctly dispatches the intended navigation event, opens the corresponding overlay/dialog, or logs telemetry feedback.

## Chapter 114 - Monitor Hardware Deployment, UI Single-Line Fitting & HUD Telemetry Formatting Audit (Nov4.35)
**Status: L / A** - Since Nov12.3 the Monitor bar's Setup, Settings / Re-pair, Map, Info and Close fit at 320 dp (`HudLayoutAuditTest`); Tools, Events and Graphs are gone (chapter 183)
*   **114.1 Hardware Deployment & Live Telemetry Monitoring:** Verify deployment of `:app-monitor` to target hardware (Samsung S21FE / connected device R58X40GV2AR) and verify live logcat monitoring and telemetry status handling.
*   **114.2 Upper Menu Header Single-Line Fitting:** Verify that the upper menu header bar (`Surface` / `Row`) across both Sensor (`AdminActivity`) and Monitor (`MonitorActivity`) applications fits title text (`MONITOR: ...` / `SENSOR: ...`) and all 7 action buttons (Setup, Settings, Tools, Map, Events, Graphs, Info) and Disconnect button without text wrapping or layout distortion.
*   **114.3 HUD Telemetry Formatting & Text Ellipsization:** Verify that `HudStatusBar` row 2 metadata formatting correctly preserves telemetry status text (`🔋100%|🌡️30°|A:...|AGE:0s`, since Nov18.3) without truncating the age parameter, and applies single-line ellipsization (`TextOverflow.Ellipsis`) to device identity strings.

## Chapter 115 - Dual Device Hardware Deployment & Telemetry Logcat Audit (Nov4.36)
**Status: L** - Verified
*   **115.1 Dual Device Simultaneous Deployment:** Verify concurrent deployment of `:app-monitor` to Samsung S21FE (`R5CRC14PG4F`) and `:app-sensor` to Samsung A155 (`R58X40GV2AR`).
*   **115.2 Sensor Service Telemetry Generation:** Verify that `SensorService` on A155 continuously generates and queues telemetry updates (`REV_SensorService: Telemetry sent. Seq: ... | Interval: 10000ms`) without memory leaks or thread exhaustion.
*   **115.3 Monitor UI & Event Log Verification:** Verify that `MonitorActivity` on S21FE maintains stable UI rendering, handles back navigation events cleanly, and logs telemetry events to system logcat.

## Chapter 116 - Decoupled Peer LED Signaling & Relay-Independent Status Audit (Nov4.37)
**Status: L** - Verified
*   **116.1 Server Connection LED (SRV):** Verify that the `SRV` status badge on both Monitor and Sensor applications displays active GREEN ONLY when connected to the Relay Server (`SignalingClient.isConnected = true`), and displays RED otherwise.
*   **116.2 Tracker Peer Connection LED (TRK):** Verify that the `TRK` status badge on the Monitor application displays active GREEN ONLY when connected to the TRACKER (`T`), independent of relay server connection state, and displays RED otherwise.
*   **116.3 Viewer Peer Connection LED (VWR):** Verify that the `VWR` status badge on the Sensor application displays active GREEN ONLY when connected to a VIEWER (`V`), independent of relay server connection state, and displays RED otherwise.
*   **116.4 Peer Connection & Alarm Event Test Evaluation Rule:** Verify test evaluation criteria for peer connection tests:
    - *Therefore, if there is an active connection — the test PASSED.*
    - *Else if there is an alarm or at least an event logged — the test PASSED OK.*
    - *Else — the test FAILED.*

## Chapter 118 - HUD Direction, Compact Spacing & Real-Position Map Centering (Nov5.0)
**Status: L** - Verified
*   **118.1 HUD Left-To-Right Authority:** Verify that `HudStatusBar` keeps left-to-right layout and text order in both Sensor and Monitor applications under an RTL system language (`INT` left of `WDG`, row 2 reads `🔋...|🌡️...|A:...|AGE:...`). Automated by `HudLayoutAuditTest`.
*   **118.2 Real-Position Map Centering:** Verify that the Monitor map centers only on real device positions: the local device when disconnected, the sensor when connected, and the locked device after `SENSOR` / `LOCAL` is tapped, including `SENSOR` while the peer is inactive. Automated by `MapCenterResolverTest`.
*   **118.3 Compact HUD Line Spacing:** Verify that the Monitor HUD uses compact line spacing with no clipped text, and that compact height is under 60% of the standard height. Automated by `HudLayoutAuditTest`.
*   **118.4 No-Position Behavior:** Verify that with location permission denied or no fix available, the map shows the world view and never a hardcoded city, then moves to device zoom on the first real position.
*   **118.5 Viewer Presence Signaling (`VWR`):** Verify that `SocketioSignalingClient` consumes `viewer_status_relay`, so the Sensor `VWR` LED turns GREEN when a viewer shares the room and RED when it leaves. Automated by `SignalingBatchTest.testViewerStatusFollowsRelayPresence`.
*   **118.6 Telemetry Payload Integrity:** Verify that a pooled `LocationUpdate` released immediately after `sendTelemetry` still reaches the relay intact, online and through the offline queue, and that position, timestamp, sequence, battery, charging, temperature, accuracy, and speed all survive the round trip. Automated by `SignalingBatchTest.testRecycledUpdateIsSentIntactAndRoundTrips` and `testRecycledUpdateSurvivesOfflineQueue`. On hardware, confirm that the Monitor shows the Sensor's real battery and a live `AGE`, with `TRK` GREEN.
*   **118.7 No-Fix Trail Filtering:** Verify that `(0,0)` trail rows are never drawn, so the polyline, marker, and map center use real positions only, while points on the equator or prime meridian are kept. Automated by `MapCenterResolverTest`.
*   **118.8 Relay URL Hot Switch:** Verify that changing the relay URL while connected closes the old socket and connects to the new relay without an app restart, and that reconnecting to the same relay keeps the existing socket. Automated by `SignalingBatchTest.testRelayUrlChangeReplacesTheSocket`.

## Chapter 119 - Default Relay Address & Production Relay Verification (Nov5.1)
**Status: L** - Verified
*   **119.1 Single Default Relay Address:** Verify that both apps take the default relay address from `RelayConfig.DEFAULT_URL` (`https://gps-survival-relay.onrender.com`), keep a saved custom URL, and use the default when the saved URL is missing or blank. Automated by `RelayConfigTest`.
*   **119.2 Production Relay Link:** With Sensor on A15 and Monitor on S21FE using the default relay, verify that `SRV` turns GREEN on both devices, including recovery after a relay cold start longer than the 20s connection timeout.
*   **119.3 Production Telemetry:** Verify that the Monitor shows `TRK` GREEN, the Sensor's real battery, and a live `AGE`, and that the Sensor shows `VWR` active.

## Chapter 120 - Runtime Resilience & Display Limits (Nov5.2)
**Status: L / A** - See `ARCHIVE/test_results.md`
*   **120.1 Sequence Continuity:** Verify that the Sensor continues its sequence numbers after a crash or reboot instead of restarting at 0. Since Nov6.0 a restart can skip up to 100 numbers (see 121.3). Automated by `SequenceContinuityTest`; on hardware, crash the Sensor and compare the sequence before and after.
*   **120.2 Wake Lock Renewal:** Verify that the Sensor still holds its wake lock after the original 10 minutes, and that telemetry continues during forced Doze.
*   **120.3 Trail Cap:** Verify that the map receives at most the newest 1000 trail points. Automated by `TrailCapTest`.
*   **120.4 UI Update Rate:** Verify that a 10Hz telemetry stream updates the Monitor trail at no more than 2Hz. Automated by `UiRateTest`.
*   **120.5 Relay URL Validation:** Verify that malformed relay URLs cannot be saved in either app, and that a stored malformed URL falls back to the default without a crash. Automated by `RelayConfigTest`.
*   **120.6 Monitor Menu Visibility:** Verify that all eight Monitor menu actions stay visible with long IDs. Automated by `HudLayoutAuditTest.menuBarKeepsEveryActionVisibleWithLongIds`.
*   **120.7 Backfill Round Trip:** After a network outage, verify that a Monitor gap request reaches the Sensor through the relay and that a response returns (`Received request`, then `Received backfill chunk`). Payload routing is automated by `SignalingBatchTest.testBackfillResponseIsRoutableAndKeepsItsOwner`.
*   **120.8 Instrument Font Cap:** With the system font at its largest, verify that HUD speed and map button labels stay visible. Automated by `HudLayoutAuditTest.speedStaysVisibleAtTheLargestSystemFont`.
*   **120.9 Paired Device Isolation:** After re-pairing the Monitor to a different ID, verify that the sensor HUD line shows no values from the previous device. Automated by `PairedTelemetryTest`.

## Chapter 121 - Forensic Entry Integrity (Nov6.0)
**Status: L / A** - 121.1 to 121.6 automated; 121.5 and 121.7 verified on the A15. 121.6 was not run below API 35 (ISSUE-NOV6.0-O26)
*   **121.1 Interrupted Write:** Verify that an entry left half written or without its checksum is skipped, and that all other entries read correctly. Automated by `ForensicEntryIntegrityTest.interruptedWriteOverTheOldestEntryIsSkipped` and `checksumWrittenLastMeansAFullyCopiedButUncheckedEntryIsSkipped`.
*   **121.2 Power Loss:** Verify that a header claiming entries that never reached storage does not produce invented entries. Automated by `ForensicEntryIntegrityTest.headerClaimingEntriesThatNeverReachedStorageIsHandled`.
*   **121.3 No Sequence Reuse:** Verify that every sent number is below the reservation stored in the header, so a restart after power loss never reuses one. A restart can skip up to 100 numbers; the Monitor sends one backfill request for the gap and receives an empty reply. Automated by `sequenceNumbersAreNotReusedAfterPowerLoss` and `everyWrittenNumberIsBelowTheStoredReservation`.
*   **121.4 Damaged Header:** Verify that an out-of-range or partly updated header is rebuilt from the entries, in order, and that writing continues. A reset after an unknown version must be stored in the file. Automated by `outOfRangeWriteIndexIsRebuiltAndWritingContinues`, `headerTornBetweenIndexAndCountIsRebuilt`, `headerTornAtTheWrapPointIsRebuiltInOrder`, and `resetAfterUnknownVersionIsStoredInTheFile`.
*   **121.5 Upgrade From Version 2:** Install the new Sensor over an older one with `adb install -r`. Verify that the file reaches version 3, the entries remain, and numbering continues. Automated by `versionTwoFileKeepsItsEntriesAndSequenceAfterUpgrade` and `partlyFilledVersionTwoFileDoesNotAdoptUnusedSlots`.
*   **121.6 Older Android Compatibility:** Verify that `core-shared` (with `ForensicBuffer`) calls no method missing from the apps' minSdk 26. Automated since Nov25.5 (SIMP-NOV6.0-S1) by the `:core-shared:androidApiCheck` task (the animal-sniffer library, since Dec2.1) against the Android API 26 signature, run by every build and unit test run; `AndroidMinSdkSignatureTest` keeps that level equal to the minSdk. On a device with API 34 or lower, verify that the Sensor starts and writes telemetry.
*   **121.7 Process Kill:** While telemetry runs, kill the Sensor process with `kill -9`. Verify that it restarts by itself, logs no damaged entries, and that the stored reservation advances.

## Chapter 122 - Real HUD Values (Nov6.1)
**Status: L / A** - 122.1 to 122.4 automated; 122.1 verified on the A15 against `dumpsys`. 122.3 and 122.4 were not observed live
*   **122.1 Local HUD Line:** On the Monitor, verify that the local line shows the phone's own battery, charging state, temperature, fix accuracy, and fix age, and compare them with `dumpsys battery` and `dumpsys location`. Automated by `FixReadingTest.usesBatteryAndFixValues` (`MonitorHudValuesTest` until Nov7.1).
*   **122.2 Battery Reading:** Verify that a level or temperature the system does not report stays unknown instead of becoming 100% or 30°C, in both apps. Automated by `BatteryReadingTest`.
*   **122.3 Unknown Values:** With no fix, or before any telemetry, verify that the affected HUD values show `--` and no number, and that a real 0 still shows as a number. Automated by `HudStateTest` and `FixReadingTest.noFixShowsNoPositionValues`.
*   **122.4 Old Fix:** Stop moving with the Monitor. Verify that after 35 seconds without a new fix, speed and motion state show `--`, while accuracy and age stay. Automated by `FixReadingTest.oldFixKeepsItsAccuracyAndAgeButNotItsSpeed`.

## Chapter 123 - Monitor Trail Storage Bound (Nov6.2)
**Status: L / A** - 123.1 to 123.4 automated; 123.4 and 123.5 verified on the A15: 9,799 of 59,799 rows pruned by the installed app
*   **123.1 Row Cap:** Verify that each tracker keeps only its newest 100,000 trail rows (the safety cap above the thinning, Nov27.7), that one row over the limit removes only the oldest row, and that a tracker at or under the limit loses nothing, even when another tracker is over it. Automated by `TrailStorageBoundTest.workerKeepsTheNewestRowsOfEachTrackerAtTheRealLimit`, `rowCountAtTheLimitIsLeftAlone`, and `oneRowOverTheLimitRemovesOnlyTheOldest`.
*   **123.2 Sequence Safety:** Verify that pruning does not change the last sequence number, and that an idle tracker keeps old rows under the limit, so the next update requests no false backfill. Automated by `pruningDoesNotMoveTheLastSequence` and `oldRemoteRowsSurviveWhenUnderTheLimit`.
*   **123.3 Local Rows:** Verify that local user rows older than 31 days are deleted and older days are thinned like the Sensor's (Chapter 265). Automated by `localRowsOlderThan31DaysExpireAndOlderDaysAreThinned`.
*   **123.4 Scheduling:** Verify that starting the Monitor registers one periodic job, and that repeated starts do not add another. Automated by `schedulingTwiceKeepsOnePeriodicJob`. On hardware, confirm the job in `dumpsys jobscheduler` and `Worker result SUCCESS` in logcat, which also proves that `HiltWorkerFactory` creates the worker.
*   **123.5 Pruning On Hardware:** Load more than 50,000 rows into the installed Monitor through a private relay, never the production relay. Wait for the periodic run and verify `Trail cleanup finished. Rows removed: N` in logcat, then verify that live telemetry continues and requests no new backfill.

## Chapter 124 - Real Relay Status Text (Nov6.3)
**Status: N** - Retired in Nov23.7 (SIMP-NOV15.5-S1, user-confirmed): the Monitor Setup dialog has no relay line; the relay state is the Info screen's `Relay` line and the `SRV` LED. `relayStatusTextFollowsTheSrvState` and `RelayStatusDialogTest` removed. Was: 124.1 automated, 124.2 verified on the A15
*   **124.1 Status Follows The Relay:** Open the Monitor Setup dialog. Verify that it shows `Relay Status: Connected` while `SRV` is on and `Relay Status: Disconnected` while `SRV` is off, including a change while the dialog stays open. Automated by `HudStateTest.relayStatusTextFollowsTheSrvState` and `RelayStatusDialogTest`.
*   **124.2 Relay Lost On Hardware:** With the dialog open on the A15, cut the network. Verify that the status changes to `Disconnected` together with `SRV`, and returns to `Connected` after the network returns.

## Chapter 125 - Backfill Gap Recovery (Nov6.4)
**Status: L / A** - 125.1 to 125.6 automated; 125.7 verified on the A15 through a private relay, with one hole. In Nov10.7, with the Monitor on the S21FE (release build) through the production relay, a 64 s cut of the Sensor left no new hole in the Monitor log (no database pull)
*   **125.1 Holes Come From The Table:** Verify that every hole between stored rows is listed, newest first, ignoring other trackers and local rows, and that a scan of a full table stays under one second. Automated by `BackfillGapRecoveryTest.gapsAreListedNewestFirst`, `aContinuousTrailHasNoGaps`, `otherTrackersAndLocalRowsAreIgnored`, and `scanningTheFullTableStaysFast`.
*   **125.2 More Holes Than The Limit:** With more holes than the 10-request limit, verify that only 10 requests are in flight, and that every hole is refilled as slots free. Automated by `everyHoleIsRefilledWhenThereAreMoreThanTheLimit` and `BackfillLedgerTest.gapsOverTheLimitWaitAndAreRequestedWhenASlotFrees`.
*   **125.3 Failed And Unanswered Requests:** Verify that a request that could not be sent is made again by a later scan, and that an unanswered request is released after 30 seconds without a chunk and asked again. Automated by `aFailedRequestIsNotForgotten`, `BackfillLedgerTest.anUnansweredRequestIsReleasedAndAskedAgain`, and `eachChunkRestartsTheTimeout`.
*   **125.4 Unfillable Holes:** Verify that a hole the Sensor answers without rows is not requested again in the same process, while a new hole still is. Automated by `aHoleTheSensorCannotFillIsAskedOnce` and `BackfillLedgerTest.anAnsweredHoleIsNotAskedForever`.
*   **125.5 Reconnect Burst:** Verify that a flushed queue and a full backfill reach a busy collector with nothing dropped. Automated by `SignalingBatchTest.testReconnectBurstReachesABusyCollector` and `testBackfillBurstReachesABusyCollector`.
*   **125.6 Missing Start:** Verify that a fresh pairing requests the rows before its first update, and that a table pruned to its cap does not request its deleted rows, nor a hole that ends at its oldest row by time (after a Sensor counter reset, Nov16.6, ISSUE-NOV15.6-O100 part 6). Automated by `aMissingStartIsRequestedOnAFreshPairing`, `aPrunedStartIsNotRequested`, and `aHoleWidenedByPruningAfterACounterResetIsNotRequested`.
*   **125.7 Outage On Hardware:** Through a private relay, never the production relay, cut only the Sensor for 60 seconds while it sends one row a second (moving or alarmed). Pull the Monitor database after recovery and verify that no hole remains. Repeat with the Monitor on a second phone through the production relay when one is available.

## Chapter 126 - Real Version Strings (Nov7.0)
**Status: L / A** - 126.1 and 126.2 automated (126.2 failed on suffixed names from Nov8.100 until Nov9.3, ISSUE-NOV9.3-O63); 126.3 verified on the A15 through the production relay. The `--` case has automated proof only
*   **126.1 No Version In Code:** Verify that no string in the production Kotlin sources of any module holds a release version, and that comments may still name one. Automated by `VersionLiteralGuardTest`. Run it with `--rerun`, because Gradle does not track the scanned files as inputs of the test.
*   **126.2 Version From The Package:** Verify that the shown version is the installed `versionName`, and that a package that cannot be read shows `--` and no invented version. Automated by `AppVersionTest`.
*   **126.3 Version On Hardware:** Install both apps on the A15. Verify that the Sensor first screen, the Sensor Setup dialog, the Monitor pairing screen, and the Monitor Setup dialog all show the `versionName` from the build file, and that the Sensor logs `onCreate called. Version:` with that same version when its service starts.

## Chapter 127 - Unpair Confirmation (Nov7.1)
**Status: L / A** - 127.1 and 127.2 automated; 127.3 verified on the A15 through the production relay
*   **127.1 Every Unpair Control Asks First:** On the paired Monitor screen, tap `Setup` then `UNPAIR` (the gear until Nov18.7, ISSUE-NOV17.7-O109), the `Disconnect` X, and each of the three `MAINTENANCE` actions in turn. Verify that each shows `Unpair from tracker <id>?` and that the pairing is not cleared. Automated by `UnpairConfirmationTest.gearAsksBeforeUnpairing`, `disconnectAsksBeforeUnpairing`, and `cleanActionsAskBeforeUnpairing` (ISSUE-NOV5.2-O15).
*   **127.2 Cancel And Confirm:** Verify that `Cancel` closes the dialog and keeps the pairing, and that `Unpair` clears it exactly once and returns to the pairing screen. Automated by `cancelKeepsThePairing` and `confirmUnpairsOnce`.
*   **127.3 Unpair On Hardware:** On the A15, tap the gear and then `Cancel`, and verify that the map screen and telemetry stay. Tap `Disconnect` and then `Unpair`, and verify that the pairing screen opens and the session notification stops. Pair again with `T`.

## Chapter 128 - Real Sensor HUD Values (Nov7.2)
**Status: L / A** - 128.1 to 128.3 automated; 128.4 verified on the A15 through the production relay against `dumpsys location`. The return to `--` after the service stops has automated proof only, because nothing on the device can stop the service (ISSUE-NOV7.2-O36)
*   **128.1 One HUD Rule For Both Apps:** Verify that the Sensor HUD and the Monitor local line build their motion state, speed, accuracy, and age with the same function, `withLocalReadings`, and that a fix without accuracy shows `A:--`. Automated by `FixReadingTest` (ISSUE-NOV6.1-O27).
*   **128.2 The Service's Fix Reaches The HUD:** Verify that a fix published by the Sensor service shows its own motion state, speed, accuracy, and age on the Sensor HUD, and that a `Location` keeps its time, accuracy, and speed, or reports none when it has none. Automated by `SensorHudValuesTest.showsThePublishedFix`, `aLocationKeepsItsSpeedAccuracyAndTime`, and `aLocationWithoutSpeedOrAccuracyReportsNeither`.
*   **128.3 No Fix Shows No Values:** With the service stopped, or before its first fix, verify that the Sensor HUD shows `--` for motion state, speed, accuracy, and age, and no `STATIONARY`, `0.0 km/h`, `±5.0m`, or `0s`. Automated by `SensorHudValuesTest.noFixShowsNoPositionValues` and `clearingTheFixRemovesItsValues`.
*   **128.4 Sensor HUD On Hardware:** On the A15, before `START SENSOR SERVICE`, verify that the Sensor HUD shows `--` for motion state, speed, accuracy, and age. Start the service and verify that the accuracy and speed match the last fused fix in `dumpsys location`, and that the age counts up between fixes and stays under about 10 seconds. The app has no control that stops the service, and `am stopservice` is refused because the service is not exported, so the return to `--` after a stop has automated proof only.

## Chapter 129 - Monitor Alarms And Siren (Nov7.3)
**Status: L / A** - 129.1 to 129.6 automated; 129.7 verified on the A15 through the production relay at low volume. The full-screen start over a locked screen and the maximum-volume path on hardware were not run
*   **129.1 Alarm Conditions:** Verify that the Monitor raises `Tracker offline` when no update from the paired tracker arrived for 35 seconds, counted from the start of watching when none arrived yet; `Tracker power disconnected` when the tracker reports no charging; `Tracker battery low` below 20%, ending only at 22% or more; and `Tracker temperature high` above 46°C, ending only at 44°C or less. Verify that a late queued update cannot replace a newer one. Automated by `MonitorAlarmsTest` (ISSUE-NOV5.2-O11).
*   **129.2 Until Acknowledged:** Verify that an alarm is raised once; that an event alarm sounds until acknowledged and is shown as `(cleared)` once its row has passed, while a state alarm ends as soon as its condition clears (since Nov17.11, ISSUE-NOV17.10-O110, chapter 210); that an acknowledged alarm is raised again only after its condition has cleared; and that switching an alarm off in Alert Settings, or turning on Global Mute, drops it at once. The switches are `Peer Connection Offline`, `Power Disconnected / Unplugged`, `Low Battery Level (<20%)`, and `High Device Temperature (>46°C)`. Automated by `MonitorAlarmsTest`.
*   **129.3 Pairing And Settings:** Verify that only the paired tracker raises alarms, that a new pairing starts with no alarms, and that nothing is raised before the saved settings are loaded. Automated by `MonitorAlarmsTest`.
*   **129.4 Siren:** Verify that the siren loops until stopped on the alarm stream, or on the notification stream when `Override ... Silent Mode` is off; that `Force Maximum` sets the alarm volume to maximum and restores the earlier volume when the siren stops, and wins over the custom volume; that each wave type has its own sound; and that `TEST SIREN AUDIO` plays and stops the same siren. Automated by `SirenSoundTest` and `MonitorAlarmDeviceTest`, which plays at gain 0 and restores the phone's alarm volume.
*   **129.5 Sensor Stays Silent:** Verify that no Sensor, `core-shared`, or `core-network` source uses audio or vibration classes (Rule 14, R872). Automated by `SensorStealthGuardTest`; run it with `--rerun`.
*   **129.6 Alarm Screen And Notification:** Verify that the alarm notification uses the high-importance `monitor_alarm` channel, that the session notification uses the low-importance `monitor_session` channel, and that the shared `critical_violation_channel` that was lowered to low importance is removed. Verify that the alarm screen names each pending alarm and its start time and acknowledges with one tap. Automated by `MonitorAlarmDeviceTest`.
*   **129.7 Alarms On Hardware:** On the A15 with both apps paired through the production relay, and the siren at a low volume: simulate an unplugged charger with `dumpsys battery unplug` and `dumpsys battery set status 3`, and verify the full-screen alarm, the siren in `dumpsys audio`, and the alarm notification, then `ACKNOWLEDGE ALARM`. Restore with `dumpsys battery reset`, send the Monitor to the background, unplug again, and verify that the alarm returns and that tapping its notification opens `AlarmOverlayActivity`. Force-stop the Sensor and verify `Tracker offline` after about 35 seconds, then restart it and verify `(cleared)` with the siren still on. Simulate `level 15` and `temp 470` and verify both alarms. Always end with `dumpsys battery reset`.

## Chapter 130 - Communication Alarms (Nov7.5)
**Status: A** - 130.1 to 130.3 automated by `MonitorAlarmsTest`
*   **130.1 Communication Alarm Conditions:** Verify that the Monitor raises `Relay disconnected` when relay socket connection is disconnected (`signalingClient.isConnected` false), `Monitor internet lost` when local internet network capabilities report no internet, and `Tracker GPS signal loss` when telemetry from the paired tracker reports `(0,0)` coordinates, 0 accuracy, or a `NO_FIX` / `GPS_SIGNAL_LOSS` status while the tracker is online. Automated by `MonitorAlarmsTest` (ISSUE-NOV5.2-O11).
*   **130.2 Communication Alert Settings Controls:** Verify that each communication alarm follows its respective Alert Settings toggle (`Relay Connection Disconnected`, `Local Internet Offline`, `GNSS Signal Loss`) and Global Mute, dropping immediately when switched off. Automated by `MonitorAlarmsTest`.
*   **130.3 Communication Alarm Lifecycle:** Verify that communication alarms sound the siren and show on the full-screen alarm overlay until acknowledged even after conditions clear, and that an acknowledged communication alarm re-arms only after its condition clears. Automated by `MonitorAlarmsTest`.

## Chapter 131 - 30-Second Siren Auto-Stop (Nov7.6)
**Status: A** - 131.1 and 131.2 automated by `MonitorAlarmEngine`
*   **131.1 Siren Auto-Stop Timer:** Verify that when any monitor alarm raises the siren, it automatically stops after 30 seconds (`30s`) even if not acknowledged. Automated by `MonitorAlarmEngine` 30s timeout and `MonitorAlarmsTest` (ISSUE-NOV7.6-O40).
*   **131.2 First Event (Timer or Acknowledge):** Verify that the siren stops on whichever event occurs first: the 30-second timer expiring OR the user tapping Acknowledge. When the siren auto-stops via timer, verify that the visual alarm and notification remain pending until explicitly acknowledged. Automated by `MonitorAlarmEngine`.

## Chapter 132 - False MOVING & Sensor-Detected Violations (Nov7.7)
**Status: A** - 132.1 to 132.3 automated by `SentinelLogicTest` and `MonitorAlarmsTest`
*   **132.1 Accelerometer Motion Validation:** Verify that the Sensor runs `SentinelLogic.validateMovement` with accelerometer motion (`hasPhysicalMotion`) on each location fix, suppressing GPS drift and false MOVING while stationary. Automated by `SentinelLogicTest` and `SensorService` (ISSUE-NOV5.2-O13).
*   **132.2 Sensor-Detected Violation Transmission:** Verify that when a kinematic jump or outlier (`JUMP`, `OUTLIER`) is detected, the Sensor transmits the violation status in telemetry and dispatches a `ViolationEvent` through `signalingClient.sendViolation`. Automated by `SensorService`.
*   **132.3 Monitor GPS Jump Alarm:** Verify that the Monitor raises `Tracker GPS jump` when telemetry status is `JUMP` or `OUTLIER` or when a `ViolationEvent` is received, following `AlertSettings.jammerDetection`. Automated by `MonitorAlarmsTest`.

## Chapter 133 - HUD Flow 2Hz Rate Limiting (Nov7.9)
**Status: A** - 133.1 automated by `UiRateTest` and `HudRateTest`
*   **133.1 HUD Flow Rate Throttling:** Verify that Monitor `localHudState`, `remoteHudState`, and Sensor `hudState` apply `atUiRate()` (500ms sampling window) to incoming telemetry and fix streams, capping UI state recalculations and emissions to at most 2Hz. Automated by `UiRateTest` and `HudRateTest` (ISSUE-NOV6.0-O21).

## Chapter 134 - Screen State & Rotation Preservation (Nov7.10)
**Status: A** - 134.1 automated by UI state persistence tests
*   **134.1 Overlay and Follow Mode Preservation Across Rotation:** Verify that open overlays, dialog states, and map follow modes persist across screen rotation and configuration changes in `MonitorActivity` and `AdminActivity` by using `rememberSaveable` (ISSUE-NOV6.0-O22).

## Chapter 135 - Thread-Safe Signaling Queue & Order-Preserving Failed Flush (Nov7.11)
**Status: A** - 135.1 and 135.2 automated by `SignalingQueueTest`
*   **135.1 Thread Safety & ReentrantLock Conflation:** Verify that `SignalingQueue` operations (`offer`, `pollBatch`, `pushFront`, `clear`) are fully thread-safe under concurrent access protected by `ReentrantLock`. Automated by `SignalingQueueTest.testThreadSafetyConcurrentAccess` (ISSUE-NOV6.0-O24).
*   **135.2 PushFront Failed Flush Order Preservation:** Verify that when `SocketioSignalingClient` fails a batch flush, `pushFront` returns updates to the front of `SignalingQueue` in their exact original sequence order (`1, 2, 3 ...`), preventing reordering behind newer incoming updates. Automated by `SignalingQueueTest.testPushFrontPreservesOrder`.

## Chapter 136 - Coarse Network Fix Filtering (Nov7.12)
**Status: A** - 136.1 and 136.2 automated by `MonitorLocationSourceTest`
*   **136.1 Coarse Fix Rejection While GPS Fresh:** Verify that `MonitorLocationSource.isBetterLocation` rejects coarse Network location fixes (e.g., accuracy ±77.6m) when a recent, more accurate GPS fix (e.g., accuracy ±11m) is less than 2 minutes (120s) old, preventing location jitter on the Monitor UI and map. Automated by `MonitorLocationSourceTest.coarseNetworkFixRejectedWhenGpsFixIsFresh` (ISSUE-NOV6.1-O28).
*   **136.2 Stale GPS Fix Fallback:** Verify that a coarse Network fix is accepted when the GPS fix is older than 2 minutes (120s), providing fallback positioning when GPS signal is lost. Automated by `MonitorLocationSourceTest.coarseNetworkFixAcceptedWhenGpsFixIsStale`.

## Chapter 137 - Backfill Answer Stops On Send Failure (Nov7.15)
**Status: A / L** - 137.1 to 137.3 automated by `BackfillChunksTest` (core-network since Nov25.2, SIMP-NOV7.15-S1; was the Sensor's `BackfillResponderTest`); 137.4 passed in Nov10.7 (A15 Sensor, S21FE Monitor, production relay) with the cut 0.3 s after the request, before any chunk: the Monitor asked again 4 s after the Sensor reconnected, without a restart. A cut in the middle of an answer was not achieved
*   **137.1 Complete Answer:** Verify that a backfill range of 120 rows is sent as chunks of 50, 50, and 20 in sequence order, and that only the last chunk carries `isComplete`. Automated by `BackfillChunksTest.allChunksSent_onlyLastIsComplete`, `singleChunk_isComplete` and, on the wire, `client_sendsChunkedMessages_onlyLastDone` (ISSUE-NOV6.4-O33).
*   **137.2 Stop On Failed Chunk:** Verify that when a chunk of `SignalingClient.sendBackfill` cannot be sent, no later chunk of that request is sent and the completion chunk is never sent, so the Monitor does not count the range as answered. Automated by `BackfillChunksTest.failedMiddleChunk_stopsAndNeverSendsComplete`, `failedFirstChunk_sendsNothingElse`, `failedLastChunk_reportsFailure` and `client_notConnected_sendsNothing`.
*   **137.3 Empty Range:** Verify that a request for a range the Sensor no longer holds is answered with one empty completion chunk, and that a failed send of it is reported. Automated by `BackfillChunksTest.emptyRange_sendsOneCompleteResponse` and `emptyRange_failedSendReported`.
*   **137.4 Monitor Re-request (manual, A15 + Monitor):** With the Sensor connected, cut the Sensor's network while it answers a large backfill, then restore it. Within about 30 s of the last chunk received, the Monitor log MUST show `Requested <first> to <last>` again for the rows still missing, without a Monitor restart.

## Chapter 138 - Real Sensor Service Status In The Setup Dialog (Nov7.17)
**Status: A / N** - 138.1 automated by `SensorServiceStatusTest`. 138.2 and 138.3 retired in Nov23.7 (SIMP-NOV15.5-S1, user-confirmed): the Setup dialog shows only IDs, relay URL and version, with `INFO` and `SETTINGS`; the service and relay states are on the Info screen and the console's service card; the three 138.2 tests removed
*   **138.1 Service-Reported State:** Verify that `SensorServiceStatus` starts as not running, becomes running only when `SensorService` has started its components (`markRunning` at the end of `initializeServiceComponents`), and returns to not running in `onDestroy` (`markStopped`). Automated by `SensorServiceStatusTest.aNewStatusIsStopped` and `markRunningThenStoppedFollowsTheService` (ISSUE-NOV6.4-O34).
*   **138.2 Dialog Text:** Verify that the Setup dialog lines read `Sensor Service: Running` / `Stopped` and `Relay Connection: Connected` / `Disconnected`, and that no line claims a fixed `Active` or `Ready` state. Automated by `SensorServiceStatusTest.serviceLineShowsRunningOrStopped`, `relayLineShowsConnectedOrDisconnected`, and `noLineClaimsAnInventedReadyState`.
*   **138.3 Live Check (manual, A15):** With the Sensor service not running (after `adb install -r`, or with location permission revoked before launch), open the Sensor `Setup` dialog: it MUST show `Sensor Service: Stopped` and `Relay Connection: Disconnected`. Close it, tap `START SENSOR SERVICE`, reopen it: it MUST show `Sensor Service: Running` and, once connected, `Relay Connection: Connected`. The `Close` and `CHANGE RELAY URL` buttons MUST each show their full label (not squeezed into a vertical strip).

## Chapter 139 - No False Alarms While The Monitor And Tracker Start (Nov7.19)
**Status: L / A** - 139.1 to 139.3 automated by `MonitorAlarmsTest`, `MovementCheckTest`, and `SentinelLogicTest`; 139.4 verified on the A15 through the production relay (Monitor cold start and a start of both apps with no alarm, siren, or violation; a still phone with no violation for 2 minutes)
*   **139.1 Relay And GPS Loss At Start:** Verify that a relay that has not yet connected raises no `RELAY_DISCONNECTED` until `RELAY_FIRST_CONNECT_GRACE_MS` (30 s) after watching starts, that a relay lost after a connection raises it at once, and that `GPS_SIGNAL_LOSS` is raised only after the tracker has reported no position for `GPS_SIGNAL_LOSS_AFTER_MS` (30 s), a position in between restarting the count. Automated by `MonitorAlarmsTest.aRelayNotYetConnectedIsLostOnlyAfterTheGracePeriod`, `gpsSignalLossNeedsNoPositionForTheWholeLimit`, `aColdStartRaisesNoAlarmWhileTheRelayConnectsAndTheTrackerFindsItsFirstFix`, `aRelayThatNeverConnectsIsLostAfterTheGracePeriod`, `aTrackerWithoutAPositionForTheLimitRaisesGpsSignalLoss`, and `aPositionInBetweenRestartsTheGpsSignalLossLimit` (ISSUE-NOV7.17-O42).
*   **139.2 Movement Checked Once Per Fix:** Verify that the Sensor checks movement only when a new fix arrives, against the previous fix and timed by the fixes' monotonic clock, so a fix sent again on later loop ticks is not checked again and the A15's network-to-GPS correction (34.5 m) is valid. Automated by `MovementCheckTest` (6 tests).
*   **139.3 Drift Inside The GPS Error:** Verify that `SentinelLogic.validateMovement` returns `VALID` (`Within GPS error`) when the distance between two fixes is smaller than the larger of their accuracies (the A15 still: 23 m in 1.6 s at 68 m and 59 m accuracy), that a larger move is still judged, and that a `JUMP` reason carries its speed, distance, interval, and accuracies. Automated by `SentinelLogicTest` `Drift inside the GPS error radius of a still phone is valid` and `A move beyond the GPS error radius is still judged and reported with its measurements`.
*   **139.4 Live Cold Start (manual, A15):** Force-stop both apps, start the Sensor service, then start the Monitor within about 10 s, and leave the phone still for at least 60 s. The Monitor log MUST show `Connecting to relay` and `Connected to relay` with no `Pending alarms` line and no siren, and the Sensor log MUST show no `Violation detected`.

## Chapter 140 - The Sensor Reports A Real GPS Loss (Nov7.21)
**Status: L / A** - 140.1 to 140.3 automated by `SignalingQueueTest`, `SignalingBatchTest`, `FixFreshnessTest`, and `MovementCheckTest`; 140.4 verified on the A15 through the production relay (`NO_FIX` 15 s after the last fix, 126 contiguous `NO_FIX` rows stored by the Monitor, no violation after recovery). The Monitor's 30 s loss alarm on `NO_FIX` was not sounded live; it is covered by `MonitorAlarmsTest`
*   **140.1 Critical Delivery By Flag:** Verify that only `LocationUpdate.isCritical` makes an update bypass batching, survive a full queue, and escape sequence deduplication; that a `NO_FIX` update is batched, deduplicated, and dropped like any reading; that the flag is not sent on the wire; and that `reset()` clears it. Automated by `SignalingQueueTest.testOverflowDropsOrdinaryUpdatesAndKeepsCriticalOnes`, `testNoFixUpdatesAreDeduplicatedLikeOrdinaryOnes`, `testCriticalUpdatesAreNeverDeduplicated`, `testResetClearsTheCriticalFlag`, and `SignalingBatchTest.testCriticalEventFlushesBatch` and `testNoFixStatusIsBatchedNotSentAlone` (ISSUE-NOV7.19-O43, SIMP-NOV7.19-S1).
*   **140.2 Fix Freshness:** Verify that a fix counts as current for less than `FIX_STALE_AFTER_MS` (15 s) on the monotonic clock and as stale from then on. Automated by `FixFreshnessTest` (5 tests).
*   **140.3 No Movement Verdict On Coarse Fixes:** Verify that `MovementCheck` neither judges nor keeps as its reference a fix without accuracy or coarser than 100 m, so the A15's 700 m cell fix after a GPS loss and the GPS fix after it are not violations, while a real jump across a loss is still reported. Automated by `MovementCheckTest.theCellFixAfterAGpsLossSeenOnTheA15IsNotJudged`, `aFixWithoutAccuracyIsNotJudged`, and `aRealJumpAcrossAGpsLossIsStillReported`.
*   **140.4 Live GPS Loss (manual, A15):** With the Sensor service running and a fix found, run `adb shell cmd location set-location-enabled false`, then switch it back on (always check `cmd location is-location-enabled` afterwards). The Sensor log MUST show `No current GPS fix (none, or older than 15000ms): reporting NO_FIX` about 15 s after the last fix, `GPS fix current again` within a few seconds of switching back on, and no `Violation detected` after it. With the Monitor running and the loss kept under 30 s, the Monitor MUST store the `NO_FIX` rows with no position, with no gap in their sequence numbers, and MUST NOT raise an alarm; kept longer than about 45 s, it MUST raise `Tracker GPS signal loss`.

## Chapter 141 - Sensor Battery Seeding & Unknown Value Guarding (Nov7.24)
**Status: A** - 141.1 and 141.2 automated by SensorService and MonitorAlarms
*   **141.1 Initial Battery State Seeding:** Verify `SensorService.registerBatteryReceiver()` captures sticky `ACTION_BATTERY_CHANGED` broadcast intent returned by `registerReceiver` before `startSensingLoop()` starts, seeding initial charging state, battery level, and temperature, preventing false `POWER_DISCONNECTED` sirens when starting Sensor service while Monitor watches. Automated by `SensorService`.
*   **141.2 Unknown Battery and Temperature Guarding:** Verify unknown battery level (-1) and temperature (0f) are handled gracefully and that Monitor `LOW_BATTERY` and `HIGH_TEMPERATURE` checks guard against unknown/uninitialized values (`batteryLevel >= 0`, `tempCelsius > 0f`). Automated by `MonitorAlarms`.

## Chapter 142 - PermissionGuard Re-checks Sensor Permissions On Resume (Nov7.26)
**Status: A** - 142.1 and 142.2 automated by `PermissionGuardTest`
*   **142.1 Permission Guard Re-check On Resume:** Verify `PermissionGuard` in `AdminActivity` observes `Lifecycle.Event.ON_RESUME` using `LocalLifecycleOwner.current` and `DisposableEffect`, re-evaluating `checkSensorPermissions` so that returning to `AdminActivity` after granting permissions in system Settings or external permission flows immediately updates `allGranted` without requiring button re-clicks. Automated by `PermissionGuardTest` (5 tests) (ISSUE-NOV7.19-O44).
*   **142.2 Required Sensor Permissions By API Level:** Verify `getRequiredSensorPermissions` returns `ACCESS_FINE_LOCATION` and `ACCESS_NETWORK_STATE` on API 26+, adds `POST_NOTIFICATIONS` on API 33+ (TIRAMISU), and adds `FOREGROUND_SERVICE_LOCATION` on API 34+ (UPSIDE_DOWN_CAKE). Automated by `PermissionGuardTest`.

## Chapter 143 - Sensor Siren Test Button Disabled On Stealth Tracker (Nov7.28)
**Status: A** - 143.1 and 143.2 automated by `SensorStealthGuardTest`
*   **143.1 AlarmSoundOverlay Stealth Tracker Mode:** Verify `AlarmSoundOverlay` checks `isTracker`, rendering `Disabled (Stealth Tracker)` in place of the `TEST SIREN AUDIO` button when `isTracker` is true, ensuring the Sensor (tracker) never provides an interactive local audio test button in compliance with Rule 14 (Stealth Authority, R872). Automated by `SensorStealthGuardTest` and UI inspection (ISSUE-NOV7.3-O38).
*   **143.2 SensorViewModel Stealth Posture:** Verify `SensorViewModel` does not contain siren playback state or audio test triggers. Automated by unit tests and `SensorStealthGuardTest`.

## Chapter 144 - Real Telemetry Unknown Values Handling (Nov7.30)
**Status: A / T** - `UnknownTelemetryTest` checks that `LocationUpdate` starts and resets at unknown speed, battery, and temperature; the `hasSpeed()` check in `SensorService` has no test
*   **144.1 Unknown Speed Handling:** Verify that when a location fix has no speed (`!hasSpeed()`), `SensorService` transmits `-1f` as the speed, and the Monitor and Sensor HUDs display `--` instead of an invented `0.0 km/h` or `STATIONARY`. Automated by `UnknownTelemetryTest` and `FixReadingTest` (ISSUE-NOV7.2-O37).
*   **144.2 Unknown Battery and Temperature Handling:** Verify that before battery intents arrive, or when battery level and temperature are unavailable, `SensorService` uses `-1` for battery level and `-1f` for temperature, preventing false low-battery or high-temperature alarms and displaying `--` on HUDs. Automated by `UnknownTelemetryTest`.

## Chapter 145 - Alarm Reach Under Do Not Disturb & Locked Screen Setup (Nov7.32)
**Status: A** - `AlarmSetupPermissionTest`: DND Notification Policy Access and Full-Screen Intent permission intent helpers (ISSUE-NOV6.0-O23)
*   **145.1 Do Not Disturb (DND) Access Guide:** Verify that `PhoneSetupOverlay` provides dedicated guidance and a direct action button ("Grant DND Access") opening `Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS` so the user can grant notification policy access for critical alarm bypass. Automated by unit tests and UI inspection (ISSUE-NOV7.3-O39).
*   **145.2 Full-Screen Intent Permission Guide:** Verify that `PhoneSetupOverlay` on Android 14+ (API 34+) provides guidance and an action button ("Authorize Full-Screen Intent") opening `Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT` so the app can automatically display emergency alarm overlays over locked screens. Automated by unit tests and UI inspection.

## Chapter 146 - Sensor Automatic Service Startup, Live Uptime Timer & Protected Stop Control (Nov7.34)
**Status: A / T / N** - 146.2 automated by `SensorServiceStatusTest`; 146.3 retired in Nov23.7 (SIMP-NOV15.5-S1, `serviceStatusText` and its test removed; the console card still shows `Uptime: <serviceUptimeText>`); 146.1 automatic start and 146.4 protected stop have no test
*   **146.1 Automatic Service Startup On App Launch:** Verify that `AdminActivity` automatically launches `SensorService` on app start if the service is not already running and permissions are granted, ensuring continuous background sensing without manual user intervention. Automated by `AdminActivity` inspection and lifecycle handling (ISSUE-NOV7.2-O36).
*   **146.2 Service Uptime & Start Time Tracking:** Verify that `SensorServiceStatus` tracks service start time (`startTimeMillis`) when `markRunning` is called and resets it to 0 on `markStopped`, and that `formatUptime` formats elapsed time accurately as `HH:mm:ss`. Automated by `SensorServiceStatusTest.markRunningThenStoppedFollowsTheService` and `SensorServiceStatusTest.uptimeFormattingIsCorrect`.
*   **146.3 Service Status Display & Setup Dialog:** Verify that `serviceStatusText` formats the status line with live uptime (e.g. `Sensor Service: Running (00:01:04)`), and that `SensorViewModel` exposes live `serviceUptimeText` updating on a 1s ticker. Automated by `SensorServiceStatusTest.serviceLineShowsRunningOrStoppedWithUptime`.
*   **146.4 Protected Stop Control & Intent Stop Handling:** Verify that `AdminActivity` renders a protected `STOP SENSOR SERVICE` control when `isServiceRunning` is true, presenting a confirmation dialog before sending `SensorService.ACTION_STOP_SERVICE` intent, and that `SensorService.onStartCommand` cleanly handles `ACTION_STOP_SERVICE` by calling `stopSelf()`. Automated by `SensorServiceStatusTest` and service intent handling.

## Chapter 147 - Independent Clean Setup Actions (Nov7.36)
**Status: A** - 147.1 automated by `CleanSetupActionsTest.clearHomePointsRemovesOnlyThePoints` (Nov8.13: clears the points only, ISSUE-NOV8.13-O54). 147.2 and 147.3 tests rebuild the expected values by hand and do not call the ViewModel (ISSUE-NOV7.1-O35, ISSUE-NOV6.0-O23)
*   **147.1 Clear Home Points & Geofence Action:** Verify that clicking "Clear Home Points & Geofence" in `CleanSetupOverlay` removes every Home Point (`MonitorViewModel.clearHomePoints`, a cleared `GeofenceConfig` with a newer revision, which the tracker receives as an empty geofence), leaves every alarm setting as it is, and does not unpair the tracker. Automated by `CleanSetupActionsTest.clearHomePointsRemovesOnlyThePoints`. *Changed in Nov8.13 (ISSUE-NOV8.13-O54, user decision 2026-11-08): until Nov8.12 this action switched off `distance`, `jammerDetection`, `tiltAlert`, `liftAlert`, and `tamperAlert` and acknowledged alarms, so Home Points added later raised no breach alarm (ISSUE-NOV7.1-O35).*
*   **147.2 Reset Operational Statistics Action:** Verify that clicking "Reset Operational Statistics" in `CleanSetupOverlay` clears stored trail history from Room DB via `MonitorRepository.clearTrail()` (`TrailDao.deleteAll()`), clears latest telemetry in `MonitorViewModel`, acknowledges alarms on Monitor, and resets service uptime timer in `SensorServiceStatus` / `SensorViewModel` on Sensor. Automated by `CleanSetupActionsTest` and `SensorServiceStatusTest.resetUptimeResetsStartTimeWhenRunning`.
*   **147.3 Trigger Full System Re-Initialization Action:** Verify that clicking "Trigger Full System Re-Initialization" in `CleanSetupOverlay` clears target tracker pairing ID, resets `AlertSettings` to default defaults, resets `sirenType` to `"Siren"`, resets `relayUrl` to `RelayConfig.DEFAULT_URL`, clears stored trail history, and resets service status on both apps. Automated by `CleanSetupActionsTest.defaultAlertSettingsHasSirenTypeSiren` and `CleanSetupActionsTest.defaultRelayUrlMatchesSpecification`.

## Chapter 148 - Local Trail Storage & Pruning (Nov7.38)
**Status: A** - `OwnTrailRecordingTest` (instrumented, Nov27.4), `MapCenterResolverTest`, `TrailStorageBoundTest` (ISSUE-NOV6.2-O29, ISSUE-NOV6.0-O23). Nov27.4: `LocalTrailTest` removed (user decision 2026-11-27): it built rows and filtered its own lists, never ran the recording, and passed while the own trail barely grew (ISSUE-NOV27.2-O170); the background rate is chapter 264
*   **148.1 Local Trail Entity Ingestion:** Verify that the Monitor persists its own movement path (`isLocalUser = true`) in `TrailDao` via `MonitorRepository.insertLocalTrail` when receiving location fixes from `MonitorLocationSource`, storing local trail points with `isLocalUser = true`. Automated by `OwnTrailRecordingTest` (`OwnTrailRecorder` to Room: one own row per fix, a second start records once, a new Monitor ID takes the next fixes, nothing without permission).
*   **148.2 Dual Trail Map Rendering:** Verify that `MonitorActivity` renders independent polylines for remote tracker trail (green, blue up to Nov19.1) and local viewer trail (purple since Dec16.4, orange-brown Nov19.2 to Dec16.3, cyan up to Nov19.1) on the osmdroid map canvas. The pieces of both trails: `MapCenterResolverTest` (`monitorPhoneTrailDrawsNoSpikes`); the colours are not automated.
*   **148.3 Local Trail TTL Pruning:** Verify that `TrailDao.pruneLocalTrail` successfully prunes local user trail entries older than 48 hours without affecting remote tracker trail storage. Automated by `TrailStorageBoundTest.localRowsExpireAfter48Hours`.

## Chapter 149 - Unpaired Tracker Trail Retention (Nov8.0)
**Status: A** - `UnpairedTrailRetentionTest`: unpairing keeps the trail in Room (ISSUE-NOV6.2-O30, ISSUE-NOV6.0-O23)
*   **149.1 Unpaired Tracker Trail Persistence:** Verify that unpairing a tracker (clearing the target ID via `identityManager.clearTargetId()`) does not delete historical trail data stored in Room database (`TrailDao`), preserving historical telemetry and movement points for potential future re-pairing. **Not automated**: the `UnpairedTrackerTrailRetentionTest` named here in Nov8.0 asserted a local `false` and was removed in Nov8.5 (ISSUE-NOV8.2-O46); a real test must unpair and then read the trail table (ISSUE-NOV6.0-O23).

## Chapter 151 - Activity Rotation Session Command State Machine (Nov8.5)
**Status: A** - `SessionCommandTest` (ISSUE-NOV8.5-O50)
*   **151.1 Activity Rotation Command Handling:** Verify that `MonitorSession` processes `START`, `STOP`, and `NO_OP` Activity rotation lifecycle events via `SessionCommand` state machine, preventing activity recreation from re-launching service or resetting active sirens across screen rotation. Automated by `SessionCommandTest` (ISSUE-NOV8.5-O50).

## Chapter 152 - Async ForensicBuffer Initialization (Nov8.7)
**Status: A** - `SensorService` async init (ISSUE-NOV7.15-O41)
*   **152.1 Async Buffer Initialization:** Verify that `SensorService` initializes `ForensicBuffer` on `Dispatchers.IO` background coroutine (`initJob`), eliminating main-thread disk I/O stalls during startup and awaiting `initJob.join()` prior to trace writes or range reads. Automated by `SensorService` async init (ISSUE-NOV7.15-O41).

## Chapter 153 - Single Source Version Management (Nov8.10)
**Status: A** - `VersionSourceTest` (SIMP-NOV7.0-S1)
*   **153.1 Centralized Gradle Versioning:** Verify that `gradle.properties` defines `appVersionName` and `appVersionCode` as single source of truth, dynamically loaded by `app-monitor/build.gradle.kts` and `app-sensor/build.gradle.kts` via `providers.gradleProperty()`. Automated by `VersionSourceTest` (SIMP-NOV7.0-S1). *Nov8.13: the test checks the format (`Nov8.13`-like name, code of at least 64) instead of one fixed value, which had to be edited each release; Nov8.12 shipped without a bump (ISSUE-NOV8.13-O53).*

## Chapter 154 - Trail Persistence Integrity & Pending Identity Collection (Nov8.11)
**Status: A** - `TrailPersistenceIntegrityTest` (ISSUE-NOV4.3-O48, ISSUE-NOV4.3-O49)
*   **154.1 Equal Timestamp Room Retention:** Verify that `TrailEntity` primary key composite `["trackerId", "timestamp", "sequenceId"]` retains multiple telemetry points sharing the exact same millisecond timestamp with distinct sequence IDs without Room replacement overwrite. Automated by `TrailPersistenceIntegrityTest.verifyEqualTimestampRetentionWithDistinctSequenceIds` (ISSUE-NOV4.3-O48).
*   **154.2 Pending Identity Local Trail Collection:** Verify that `MonitorViewModel` local trail ingestion flow waits for valid `selfId` (`selfId.filter { it != "LOADING..." && it.isNotBlank() }`) and collects local fixes without dropping points during initial startup identity loading. Automated by `TrailPersistenceIntegrityTest` and `MonitorViewModel` (ISSUE-NOV4.3-O49).

## Chapter 155 - Geofence Breach Alarm (Nov8.12)
**Status: A** - 155.1 automated by `GeofenceBreachAlarmTest` (violation and telemetry status paths); 155.2 by `MonitorAlarmsTest` (ISSUE-NOV5.2-O11 Group 2)
*Nov8.12 cited this chapter but never wrote it; written in Nov8.13 (ISSUE-NOV8.13-O53).*
*   **155.1 Breach Raises The Alarm:** Verify that a `GEOFENCE_BREACH` from the tracker raises `AlarmType.GEOFENCE_BREACH` on the Monitor and sounds the siren, both as a `ViolationEvent` and as the status of a telemetry row (the path the relay client really uses). Automated by `GeofenceBreachAlarmTest` (ISSUE-NOV5.2-O11 Group 2, ISSUE-NOV8.13-O51).
*   **155.2 Distance Alert Controls It:** Verify that `AlertSettings.distance` allows or silences the breach alarm. Automated by `MonitorAlarmsTest`.

## Chapter 156 - Home Points Geofence, Monitor Defined, Sensor Enforced (Nov8.13)
**Status: L / A** - 156.1 to 156.5 automated by `HomeZoneTest`, `GeofenceWireTest`, `GeofenceSyncTest`, `CleanSetupActionsTest`; 156.6 verified on the A15 through the production relay. A real `EXIT` on a moving tracker was not run (ISSUE-NOV8.13-O51)
*The Nov8.12 Sensor anchored "home" to its own first fix (fixed 100 m, reset on each service start); the Monitor's Home Points were never wired (ISSUE-NOV8.13-O51). User decision 2026-11-08: the Sensor enforces the geofence, so the Monitor does no per-fix work (battery).*
*   **156.1 Home Zone Logic:** Verify that `SentinelLogic.evaluateHomeZone` treats the tracker as home within the radius of any Home Point; reports `OUTSIDE` only when the near edge of the GPS error circle is beyond the radius of every point (hysteresis); raises `EXIT` only from `INSIDE`; sets the state without a transition on the first fix after a start or a geofence change; and is inactive without points. Automated by `HomeZoneTest` (7 tests).
*   **156.2 Edits And Revisions:** Verify that `GeofenceConfig.withPoint`, `withoutPoint`, `withRadius` (kept within 50 to 500 m), and `cleared` change only what they name, and that `revisedAfter` always yields a newer revision, even after the clock went back. Automated by `HomeZoneTest.edits keep the radius in range and the revision always grows` and `CleanSetupActionsTest.clearHomePointsRemovesOnlyThePoints`.
*   **156.3 Wire Format:** Verify that the geofence travels in the relay's existing `settings_update` / `settings_relay` event (`type = geofence`, `rev`, `radius`, `points`), survives the round trip, sends a cleared geofence as an empty list, and ignores other settings types and malformed payloads. No relay change (v6.044). Automated by `GeofenceWireTest` (3 tests).
*   **156.4 Delivery:** Verify that the Monitor sends the stored geofence each time the tracker comes online (`viewerStatusFlow`) and each edit while it is online, and nothing while it is offline. Automated by `GeofenceSyncTest` (`geofenceDeliveries`). The Sensor stores a geofence only when its revision is newer (`SensorDataStore.saveGeofence`) and enforces the stored one after a restart.
*   **156.5 OUT Markers:** Verify that trail rows with status `GEOFENCE_BREACH` and a position are the OUT markers. Automated by `GeofenceSyncTest.out markers are the breach rows with a position`.
*   **156.6 On Device (A15, 2026-11-08, production relay):** With the A15 Sensor on a temporary ID and the A15 Monitor paired to it: `HOME` opens the editor; a map tap adds a Home Point (green square, radius circle) and the Sensor logs `REV_Geofence: Received 1 home points ... (stored: true)` within 0.4 s; the radius slider sends once on release (350 m); tapping a Home Point asks `Remove Home Point 1?` and removal arrives as 0 points; a restart re-sends the same revision, which the Sensor does not store again; no crash and no false breach. A real `EXIT` needs the tracker to move and is covered by 156.1 only.

## Chapter 157 - Baseline Index (Nov8.14)
**Status: A** - `BaselineIndexTest` (ISSUE-NOV8.5-O47)
*   **157.1 Complete Index:** Verify that every version in `RESOLUTION_ARCHIVE.md` and the dashboard has a row in `STATUS/BASELINE/INDEX.md`, rows are unique, and the newest comes first. Automated by `BaselineIndexTest` (ISSUE-NOV8.5-O47).
*   **157.2 Tags Match:** Verify that each tagged row's commit equals `git rev-parse --short=7 <tag>^{commit}` and that rows marked `No tag` have no tag. Automated by `BaselineIndexTest.everyTagPointsAtTheIndexedCommit` and `aMovedOrMissingTagIsDetected`; deliberate break: the old Nov8.11 hash failed.
*   **157.3 Pending Row:** Verify that only the newest row may say `pending`, and only until its tag exists. Automated by `BaselineIndexTest.onlyTheNewestRowMayBePendingAndOnlyUntilItIsTagged`.

## Chapter 159 - Debug Test Commands And One-Line Tooling (Nov8.101-Tooling)
**Status: A** - `DebugCommandTest`; commands verified live on the A15 with `device_check.ps1` (SIMP-NOV8.100-S1)
*   **159.1 Strict Parsing:** Verify that ids must be non-blank, coordinates in range (latitude -90 to 90, longitude -180 to 180), and that each app rejects the other app's and unknown actions. Automated by `DebugCommandTest` (SIMP-NOV8.100-S1).
*   **159.2 Debug Builds Only:** Verify that `DebugCommandReceiver` is in the merged debug manifest of both apps and absent from the release ones, and that it requires the `DUMP` permission.
*   **159.3 On Device (A15):** Verify with `TESTS/device_check.ps1` that `STATE`, `SET_ID`, `PAIR`, `UNPAIR`, `ADD_HOME`, and `CLEAR_HOME` answer `OK` with the new state in one `REV_DEBUG_CMD` line, that invalid input answers `REJECTED`, and that `-ScreenText` finds text in a `uiautomator` dump. Restore the Home Points printed by `STATE` afterwards.
*   **159.4 One-Line Scripts:** Verify that `run_tests.ps1` prints one `TESTS PASSED|FAILED` line (with `tests=up-to-date` when Gradle re-ran nothing) and `audit_line.ps1` reproduces the hand-checked Open, Ideas, Rules, and QA figures.

## Chapter 161 - Sensor Microphone Noise Alarm (Nov8.103-Microphone)
**Status: A / L / H** - 161.1 to 161.3 automated and on the A15; 161.4 run by a person on the A15 in Nov9.4, passed (ISSUE-NOV5.2-O11 Group 4, SOT 1.399). Since Nov23.7 (SIMP-NOV15.5-S1) the microphone state is read on the Info screen's `Microphone` line (`Audio Denied`, `Listening`)
*   **161.1 Detection:** Verify that a level 30 dB above the learned background (and at least -50 dBFS) alerts once, a smaller jump or one during the 3 s warm-up does not, a lasting noise becomes background without new alerts, and an all-zero frame is no sound. Automated by `AcousticDetectorTest`.
*   **161.2 Monitor Alarm:** Verify that an `ACOUSTIC_ALERT` telemetry status or violation raises `Tracker noise detected` (not a GPS jump), that it stays until acknowledged, that the `Acoustic / Microphone Noise Sensor` switch and Global Mute silence it, and that it and a geofence breach are raised together. Automated by `AcousticAlarmTest`.
*   **161.3 Only The Sensor Listens:** Verify that `app-monitor` has no microphone class or permission and the Sensor declares `RECORD_AUDIO` and the `microphone` service type (`MonitorMicrophoneGuardTest`), and on the A15 that a denied permission shows `Microphone: Audio Denied` and granting it through `GRANT MICROPHONE` shows `Microphone: Listening` with the service holding the microphone type (`dumpsys activity services com.jd.app.sensor`).
*   **161.4 Real Noise:** With the Sensor listening in a quiet room for 5 s, clap or knock next to the phone once. Verify `REV_SensorService: Acoustic alert` on the Sensor and `Tracker noise detected` with the siren on the paired Monitor.

## Chapter 162 - Sensor Tilt And Lift Alarms (Nov9.0-LiftTilt)
**Status: A / L / H** - 162.1 to 162.3 automated and on the A15; 162.4 run by a person on the A15 in Nov9.4, passed (a tip-over also knocks the table: vibration comes with the tilt) (ISSUE-NOV5.2-O11 Group 5, SOT 1.400)
*   **162.1 Detection:** Verify arming after 30 s of rest; a tilt over the slider's angle (15° at 0.5, 5° at 1.0) for 0.5 s alerts once and one under it does not; a 32 cm pickup is a lift and a 9.6 cm rise, a knock, or a sideways shove are not; one alert per disturbance, re-armed at the new place after the next rest; barometric 1 m alerts while weather drift and a door slam do not; the gravity estimate gives a real vibration value without a gravity sensor. Automated by `MotionSentinelTest`.
*   **162.2 Monitor Alarms:** Verify that `TILT_ALERT` and `LIFT_ALERT` raise `Tracker tilted` and `Tracker lifted` (not a GPS jump), that `Tilt Angle Detection Sensor`, `Lift / Height Change Sensor`, and Global Mute silence them, and that a lift violation event raises the alarm too. Automated by `MotionAlarmTest`.
*   **162.3 Arming On The A15:** Start the Sensor and leave the A15 lying still. Verify `REV_Motion` reports the sensors (A15: no gravity sensor, no barometer), `Tilt and lift armed` 30 s later, the screen line `Tilt & Lift: Armed (accelerometer)`, the debug `STATE` answer `motionArmed=true`, and no tilt or lift alert over 5 minutes at rest.
*   **162.4 Real Tilt And Pickup:** With the A15 armed, tip it on its side; verify `Tracker tilted` on the Monitor. Let it rest 30 s on the table again, then pick it up about 30 cm without turning it much; verify `Tracker lifted`.

## Chapter 163 - The Sensor Survives A Reboot (Nov9.1-MicOnStartup)
**Status: A / L** - 163.1 and 163.2 automated; 163.3 and 163.4 run on the A15 with three reboots (ISSUE-NOV8.103-O60, SOT 1.401); Nov25.21 (ISSUE-NOV9.1-O61): types without `dataSync` automated by `ForegroundTypeAttemptsTest`, the reboots on the A15 passed (`0x200` without, `0x208` with "Allow all the time", `0x288` after opening the app); the Monitor alarms not rechecked (relay down)
*   **163.1 States And Notification:** Verify that `NO_PERMISSION`, `NEEDS_APP_OPEN`, `SILENCED`, and `UNAVAILABLE` count as noise detection off and `OFF` and `LISTENING` do not; that refused location titles the notification `Tracking off - tap to enable` and a refused microphone alone `Noise detection off - tap to enable`; that a stopped service clears what was refused; and the `Location after a restart` line. Automated by `SensorServiceStatusTest`.
*   **163.2 Monitor Warning:** Verify that `noiseOff` crosses the wire and a row without it means on (`SignalingBatchTest`), and that a row with it raises `Tracker noise detection off`, which clears when the Sensor listens again, stays until acknowledged, and is silenced by `Acoustic / Microphone Noise Sensor` and Global Mute (`NoiseDetectionOffAlarmTest`).
*   **163.3 Reboot Without "Allow All The Time":** Reboot the A15 with the Sensor running. Verify (about 1.5 min after boot) that the service runs with types `0x200` (since Nov25.21, ISSUE-NOV9.1-O61: no `dataSync` on API 34+), the notification `Tracking off - tap to enable`, and, with the Monitor open, `Tracker noise detection off` at once and `Tracker GPS signal loss` after 30 s. Tap the notification (twice on a Samsung lock screen): verify types `0x288`, `Microphone: Listening`, a GPS fix, the notification gone, the Sensor app not opened, and both Monitor alarms `(cleared)`.
*   **163.4 Reboot With "Allow All The Time":** On the Sensor screen tap `ALLOW LOCATION ALL THE TIME`, choose "Allow all the time", and verify the line `Location after a restart: Automatic (allowed all the time)`. Reboot: verify types `0x208` (location kept, a fix within seconds), only `Noise detection off - tap to enable`, and a tap restoring `0x288`.

## Chapter 164 - Sensor Vibration Alarm (Nov9.2-Vibration)
**Status: A / L / H** - 164.1 to 164.3 automated and on the A15; 164.4 failed at the old 0.5 g default and passed with Nov9.4's 0.13 g on the A15 (ISSUE-NOV5.2-O11 Group 7, ISSUE-NOV9.2-O62, SOT 1.402, 1.404). Since Nov23.7 (SIMP-NOV15.5-S1) the motion text is the Info screen's `Motion` value, without the `Tilt, Lift & Vibration:` label
*   **164.1 Detection:** Verify the slider limits (0.82 g at 0.1, 0.13 g at 0.5, 0.1 g at 1.0, Nov9.4); a knock alerts once as vibration and leaves tilt and lift armed; a 0.115 g jolt alerts only at 1.0; resting noise never alerts at 1.0; vibration re-arms after the next 30 s rest; a phone bumped every 2 s never arms; a rough pickup gives vibration and lift; a tilt leaves vibration armed. Automated by `MotionSentinelTest`.
*   **164.2 Monitor Alarm:** Verify that `VIBRATION_ALERT` raises `Tracker vibration detected` (not a GPS jump), that `Tamper / Vibration Sensor` and Global Mute silence it and no other switch does, and that a vibration and a lift are raised together. Automated by `MotionAlarmTest`; the Setup line `Tilt, Lift & Vibration: ...` by `SensorServiceStatusTest`.
*   **164.3 Arming On The A15:** Start the Sensor and leave the A15 lying still. Verify `REV_Motion: Vibration armed` 30 s later, the debug `STATE` answer `vibrationArmed=true`, and no vibration alert over 5 minutes at rest.
*   **164.4 Real Knock:** With the A15 armed and the Monitor open, knock once firmly on the phone or the table next to it. Verify `REV_SensorService: Vibration alert` on the Sensor and `Tracker vibration detected` with the siren on the Monitor (Nov9.4: a hard table knock 0.46 g; a gentle one under 0.13 g gives noise only). Since Nov9.4 a pickup gives `Tracker lifted` and usually a vibration too.

## Chapter 165 - Startup Frames Audited On The Release Build (Nov9.3-MonitorStart)
**Status: A / L** - 165.1 automated; 165.2 and 165.3 run on the A15 (ISSUE-NOV8.13-O55, SOT 1.403)
*   **165.1 Audit Premises:** Verify that neither app makes a build debuggable or adds an application ID suffix, that `install_release.ps1` signs the `assembleRelease` output with the debug key and installs with `install -r`, and that Completion step 1 names the script and the `installDebug` restore. Automated by `ReleaseAuditBuildTest`.
*   **165.2 Release Cold Start (A15):** After `assembleRelease`, run `TESTS/install_release.ps1`; verify `RELEASE sensor INSTALLED` and `RELEASE monitor INSTALLED`, that each app keeps its ID, pairing, and Home Points, and that a cold start of each gives `device_audit.cmd` 0 Davey frames over 500 ms, 0 repeated StackLog stacks (`stacklog_repeated`), 0 fatal (Nov9.3: Sensor 388 ms, Monitor 457 ms).
*   **165.3 Restore:** Run `gradlew :app-sensor:installDebug :app-monitor:installDebug`; verify `dumpsys package` shows `DEBUGGABLE`, the debug `STATE` answers the saved state, and the Sensor service runs after one tap on `System Idle`.

## Chapter 166 - The Sensor Phone's Own Ringing Is No Knock (Nov9.4-OwnVibration)
**Status: A / L / H** - 166.1 and 166.2 automated; 166.3 run by a person on the A15 (ISSUE-NOV9.2-O62, SOT 1.404)
*   **166.1 What Counts As Own Ringing:** Verify that the audio mode `MODE_RINGTONE`, or a playing ringtone, notification, notification event, or alarm, counts as the phone's own ringing, and that a quiet phone, music, or a call in progress do not. Automated by `OwnVibrationWatchTest`.
*   **166.2 Vibration Ignored While Ringing:** Verify that while the phone's own ringing is reported, and 1 s after, no vibration alerts and vibration stays armed, so a knock after the call alerts at once; that a ringing reported up to 200 ms late still cancels the held alert; that without the report the 0.11 g motor alerts at 1.0 but not at the 0.13 g default, while a 0.15 g table knock alerts at the default. Automated by `MotionSentinelTest`.
*   **166.3 A Call On The A15:** With the Sensor armed (`Vibration armed`) and the slider at 0.5, call the A15 for about 10 s without touching it. Verify `REV_Motion: Phone ringing or notifying: vibration ignored`, then `Phone quiet: vibration detected again`, no `Vibration alert` and vibration still armed (the ringtone's noise alert is ISSUE-NOV9.4-O66). Nov9.4: ringing 19:49:32 to 19:49:47, no vibration alert.

## Chapter 167 - Default IDs Unless Assigned (Nov9.5-DefaultId)
**Status: A** - automated (ISSUE-NOV8.101-O59, ISSUE-NOV8.13-O56, SOT 1.405)
*   **167.1 ID Created Before Connecting:** Verify that `SensorService` and `MonitorSessionService` create their default ID before reading `selfId`, and that the default is written only when no ID is stored. Automated by `IdentityAtConnectTest`.

## Chapter 168 - Instrumented Tests Leave The Installed App As It Was (Nov9.6)
**Status: L / A** - `MapJitterAuditTest` passed on the A15 in Nov9.8, pairing and rows checked after it (ISSUE-NOV9.3-O64, SOT 1.406)
*   **168.1 Pairing And Rows Restored:** Note the Monitor's pairing (`T`), run `MapJitterAuditTest` with `am instrument` on the A15, then verify the Monitor is still paired to `T` and holds no rows of the test ID `0123...cdef`.

## Chapter 169 - The Sensor Phone's Own Sound Is No Noise Alarm (Nov9.7)
**Status: L** - 169.1 passed twice on the A15 in Nov10.2 (ISSUE-NOV9.4-O66, SOT 1.407)
*   **169.1 A Call On The A15:** With the Sensor listening, call the A15 for about 10 s without touching it. Verify `REV_Motion: Phone ringing or notifying: vibration and noise ignored`, then `Phone quiet: vibration and noise detected again`, and no `Acoustic alert` or `Tracker noise detected`, also in the seconds after the ringing stops.

## Chapter 170 - Sensitivity Sliders Show The Limit Itself (Nov9.8)
**Status: L / A** - `MotionSentinelTest.theSlidersShowTheLimitItself`; 170.1 passed on the A15 in Nov9.8 (ISSUE-NOV9.4-O67, SOT 1.408)
*   **170.1 Limit And Ends On The Sensor:** Open the Sensor's `ALERTS SETUP`. Verify the labels read `Vibration Sensitivity Threshold: alert above 0.13 g` and `Tilt Sensitivity Threshold: alert above 15°` at the defaults, that `Less sensitive` and `More sensitive` sit under the matching ends (mirrored on a right-to-left phone), and that moving the tilt slider to `More sensitive` shows `5°` with `REV_Motion: Tilt limit 5 deg`. Set it back to `15°`.

## Chapter 171 - A Slider Drag Saves Once (Nov10.0)
**Status: L** - 171.1 passed on the A15 in Nov10.0 (ISSUE-NOV9.4-O68, SOT 1.409)
*   **171.1 One Log Line Per Drag:** On the Sensor's `ALERTS SETUP`, clear logcat and drag the tilt slider across most of its track. Verify the label follows the finger and exactly one `REV_Motion: Tilt limit` line appears, after the finger lifts, with the angle the label shows. Set it back to `15°`.

## Chapter 172 - A Silent Notification Is The Phone's Own Vibration (Nov10.1)
**Status: L** - 172.1 passed on the A15 in Nov10.1, window 2.2 s instead of 3 s (ISSUE-NOV10.1-O71); 172.2 not run (ISSUE-NOV9.4-O65, SOT 1.410)
*   **172.1 Granted:** Grant access (`adb shell cmd notification allow_listener com.jd.app.sensor/com.jd.app.sensor.SilentNotificationListener`), start the Sensor service, and verify `REV_Motion: Notification access granted`. Post `adb shell cmd notification post -S bigtext o65test "test"` and verify `Phone ringing or notifying` then, about 3 s later, `Phone quiet`. Swipe the notification away.
*   **172.2 Not granted:** Revoke with `disallow_listener`, restart the service, and verify `Notification access not granted`; Phone Setup section 9 opens Android's Notification access page.

## Chapter 173 - An Empty Room Raises No Noise Alarm (Nov10.2)
**Status: L** - 173.1 passed on the A15 in Nov10.2: 13 min, zero alerts (ISSUE-NOV9.4-O69, SOT 1.411)
*   **173.1 Empty Room:** With the Sensor listening, the person types `go` and leaves; 30 s later clear logcat and stream `adb logcat -v time -s REV_SensorService:* REV_Motion:* Telecom:I` to a PC file (the A15's buffer rolls over in under 30 min). After about 15 min the person calls the A15 as the end mark. Verify no `Acoustic alert` before the ringing, and `Telemetry sent` lines without gaps.

## Chapter 174 - The Release Install Names Its Failure (Nov10.3)
**Status: A** - `ReleaseAuditBuildTest.installScriptReportsTheRealFailureReason` passed; 174.1 passed on the PC in Nov10.3 (ISSUE-NOV9.8-O70, SOT 1.412)
*   **174.1 Failure Reason:** After `assembleRelease`, run `powershell -File TESTS/install_release.ps1 -Serial NOSUCHDEVICE -Apps sensor`. Verify it prints `RELEASE sensor FAILED adb.exe: device 'NOSUCHDEVICE' not found` (not `RemoteException`) and exits 1. No phone is touched.

## Chapter 175 - The Build Mutates No Resolved Configuration (Nov10.4)
**Status: A** - 175.1 passed on the PC in Nov10.4: no "Mutating" line with AGP 8.5.2 (ISSUE-NOV8.13-O57, SOT 1.413)
*   **175.1 No Mutating Warning:** Run `powershell -File TESTS/run_tests.ps1 test assembleDebug assembleRelease` and search `build/run_tests.log` for `Mutating the dependencies of configuration`. Verify there is none; the only expected deprecation is `Configuration.fileCollection(Spec)` from kapt (ISSUE-NOV10.4-O72).

## Chapter 176 - The SOT Holds Its Rules (Nov10.5-Documentation)
**Status: A** - `TrackingDocumentIntegrityTest.sotRulesFormAnUnbrokenRunFromTheFirstRuleOfThisRepository` passed in Nov10.5-Documentation (ISSUE-NOV8.14-O58, SOT 1.414)
*   **176.1 Unbroken Rule Run:** Run `:core-shared:test`. Verify that the SOT's `1.x` rules run from 1.304 to the newest in ascending order with none missing or repeated, and that no `preserved)` placeholder stands for rules. Against the Nov10.4 SOT (rules 1.341 to 1.413 only) it fails.

## Chapter 177 - Retired SOT Rules Keep Their Numbers (Nov10.6-Documentation)
**Status: A** - `TrackingDocumentIntegrityTest.sotRulesFormAnUnbrokenRunFromTheFirstRuleOfThisRepository` passed with rules 1.318, 1.333, 1.336 and 1.339 marked retired (SIMP-NOV10.5-S1, SOT 1.415)
*   **177.1 Retired In Place:** Run `:core-shared:test`. Verify that a retired rule keeps its `*   **1.x` line, with a `*(Retired <Version>, <ID>: <reason>)*` note after its title, so the run from 1.304 stays unbroken.

## Chapter 178 - Back Climbs, Never Closes (Nov10.8)
**Status: A / D** - `SetupNavigationTest` 3/3 on the A15 in Nov10.8 (7/7 with chapter 228 in Nov19.1); 178.3 passed on the A15 (Sensor: Phone Setup to Settings to Admin to background, service kept; Monitor: map Back and Sound Back) (ISSUE-NOV10.8-O77, ISSUE-NOV10.8-O78, SOT 1.417)
*   **178.1 Back From Phone Setup:** Run `:app-monitor:connectedDebugAndroidTest` with `SetupNavigationTest` (it uninstalls the Monitor afterwards; restore as in the Operational Notes). Verify Back from Phone Setup shows the map and the activity is not finishing.
*   **178.2 Close Is Reachable:** Same test: the header `Close` X is displayed and closes Phone Setup; the bottom `Close` button closes it too.
*   **178.3 Top Level And Sensor (device):** On the A15, Back on the Monitor map leaves the Monitor task and process alive (`dumpsys activity activities`). In the Sensor, open Settings, then Phone Setup: Back returns to Settings, Back again to Sensor Admin, Back again sends the Sensor to the background with its service running.

## Chapter 179 - Each Viewer Measures Its Own Lag (Nov11.0)
**Status: A / D** - `ArrivalLagMeterTest` 3/3; 179.2 run in Nov11.0: A15 Monitor alerts 0.27 to 0.33 s, S21FE Monitor in the background up to 3.4 s (ISSUE-NOV10.7-O73, SOT 1.418)
*   **179.1 Lag Lines (unit):** `:core-network:testDebugUnitTest --tests "*ArrivalLagMeterTest"`: an alert row is reported at once with its lag; ordinary `VALID` and `NO_FIX` rows give one summary per window (rows, mean, max) and the next window starts empty; alert rows stay out of the summary.
*   **179.2 Two Viewers (device):** With the Sensor running and two Monitors paired, read `adb logcat -d -s REV_Signaling:*` on each and compare the same alert `seq`: each Monitor open on screen should report it within about 1 s; record the background and screen-off figures of any second phone.

## Chapter 180 - Alarms Also By Push (Nov11.1-push)
**Status: A / D** - `PushSignalingTest` 6/6, `PushedRowsTest` 5/5, `PushedAlarmTest` 4/4, relay `npm test` 9/9; 180.4 run in Nov11.1-push on the A15: push 469 to 1213 ms, relay about 300 ms, one raise per alarm; 180.5 partly run in Nov12.0-push on the S21FE: screen on, a noise row by push 120 ms after the relay; Nov12.2: screen off 3 min, a noise row reached the S21FE by relay as fast as the A15 (about 0.3 s) and by push 131 ms later, the session stayed alive (O73 closed); a push starting a dead session is not run (no dead session without a force-stop) (ISSUE-NOV10.8-O86, ISSUE-NOV11.0-O87, ISSUE-NOV10.7-O73, SOT 1.419)
*   **180.1 Wire And Token (unit):** `:core-network:testDebugUnitTest --tests "*PushSignalingTest"`: only a critical row carries `crit`; the push token follows every join, is sent at once when registered while connected, and is taken back only by leaving on purpose; a pushed row's text reads back as the sent row and unreadable text is rejected.
*   **180.2 Waiting Rows And One Raise (unit):** `:app-monitor:testDebugUnitTest --tests "*Push*"`: a pushed row waits for the alarm engine, a row that waited over 30 s is dropped, only the paired tracker's rows are taken; a pushed alarm row raises its alarm, and the late relay rows (older, the same, newer) do not raise an acknowledged alarm again.
*   **180.3 Relay (node):** `npm test` in `relay-server`: tokens per room, `crit` rows pushed, backfill replies only to the asking Monitor.
*   **180.4 Push Arrives (device):** The relay's page must say `push: on`. With the Monitor in the background make a noise at the Sensor; `adb logcat -d -s REV_Push:* REV_Signaling:* REV_Alarm:*` must show the same `seq` once by push (no `normal priority` note) and once by relay, and one `Pending alarms` line.
*   **180.5 Second Phone And Dead Session (device, S):** Repeat 180.4 with a second Monitor in the background or with its screen off and compare the push lag with the relay lag (ISSUE-NOV10.7-O73); if the session can be held dead without a force-stop, the push must start it and raise the alarm.

## Chapter 181 - The Relay Reports A Silent Sensor (Nov11.2-relay)
**Status: A / D** - relay `npm test` 15/15, `SensorSilenceWireTest` 2/2, `PushedRowsTest` 7/7, `PushedAlarmTest` 7/7; 181.3 run in Nov11.2-relay on the A15: notice 36.5 s after the cut, one raise (the Monitor's own count was 1.2 s earlier); 181.4 run in Nov12.0-push on the S21FE (background, screen off, session alive): notice 35.4 s after the cut, one `TRACKER_OFFLINE` raise 0.1 s before the push line, so push and own count were not told apart; a dead session was not reproduced (ISSUE-NOV10.8-O86, SOT 1.420)
*   **181.1 Relay Silence Watch (node):** `npm test` in `relay-server`: a Sensor is reported once when its last row is 35 s old, every row restarts the limit, a Sensor never heard is not watched, the next row ends the silence and the next silence is reported again, the report names the newest row even when an older queued row came later, and each Sensor is watched by itself; end to end (`SENSOR_SILENT_MS` 300 ms) the real relay logs one `[SILENT] ... sent nothing` line per silence and `is back` after the next row.
*   **181.2 Notice To Alarm (unit):** `:core-network:testDebugUnitTest --tests "*SensorSilenceWire*"` and `:app-monitor:testDebugUnitTest --tests "*Push*"`: the notice reads back as the relay writes it and anything else is rejected; it waits for the alarm engine under the 30 s rule and only the paired tracker's is taken; it raises `TRACKER_OFFLINE` at once, holds through the relay's replay of the last row, ends with a newer row, and a notice about rows the Monitor has outrun raises nothing.
*   **181.3 Silence Pushed (device):** The relay's page must say `push: on`; open the Monitor once (a relay restart forgets tokens), then send it to the background. Cut the Sensor's network (Operational Notes, not a force-stop) and after 40 s `adb logcat -d -v time | Select-String 'REV_Push|REV_Alarm'` must show `Relay notice by push: tracker 'T' sent nothing for 35 s` and exactly one `Pending alarms` line adding `TRACKER_OFFLINE`. Restore the network; the rows must flow again.
*   **181.4 Push Alone (device, S):** With the Monitor on a second phone whose connection is delayed or whose session is not running (ISSUE-NOV10.7-O73), repeat 181.3: the alarm must come with the push, before the Monitor's own count.

## Chapter 182 - The Relay's Dependencies Pinned (Nov12.1)
**Status: A** - `--frozen-lockfile` up to date, relay `npm test` 15/15 on Node 24.22.1; 182.2 passed in Dec1.0 (Render log `yarn install` `Already up-to-date`, `push: on`) (ISSUE-NOV11.2-O89, SOT 1.421)
*   **182.1 Lockfile Holds (node):** in `relay-server`, `node --version` must be the `package.json` engines major (24); `corepack yarn@1.22.22 install --frozen-lockfile` must end `Already up-to-date` (no `yarn.lock` change in `git status`), then `npm test` must pass.
*   **182.2 Render Build (deploy):** after a Manual Deploy, Render's build log must show `yarn install` using the lockfile with no `No lockfile found`, and the relay's page must say `push: on`.

## Chapter 183 - No Button That Does Nothing (Nov12.3)
**Status: A / L** - Nov25.22 (ISSUE-NOV25.22-O151): both menu bars lost the X (Back on the main screen does the same); `menuHasNoRedXAndNothingUnpairs` replaces the red X test; `UnpairConfirmationTest` and `HudLayoutAuditTest` passed by `am instrument` on the A15; the A15 Sensor bar shows Setup, Events, Info, Graphs. Earlier: 183.3 verified on the A15 (ISSUE-NOV10.8-O76, SOT 1.422)
*   **183.1 Menu Bars (instrumented):** `UnpairConfirmationTest` and `HudLayoutAuditTest`: the Monitor bar shows Setup, Map, Events, Info, Graphs and Close within 320 dp, and no Tools, Disconnect or `Settings / Re-pair` gear (removed in Nov18.7, ISSUE-NOV17.7-O109); the red X calls close once and never shows the unpair dialog; Setup's UNPAIR still asks before unpairing.
*   **183.2 Setup Pages (instrumented):** Monitor `Setup`, `PHONE`: no `Authorize Exact Alarms`, `Refresh Status` or `Diagnostics`; `Open Map` closes the page and shows the home point editor (`DONE`).
*   **183.3 Live (device):** on the A15 the Monitor bar holds Setup, Settings, Map, Info and X; X goes to the launcher, the Monitor stays paired and its session runs. The Sensor bar holds Setup, Settings, Info and X; X sends it to the background and the Sensor service keeps running.

## Chapter 184 - The Sensor Has No Siren Page (Nov12.4)
**Status: A / L** - `SirenTypeRemovalTest` 2/2; 184.2 verified on the A15 in Nov12.5 (ISSUE-NOV10.8-O82, SOT 1.423)
*   **184.1 Stored Siren Type Removed (unit):** `SirenTypeRemovalTest`: `RemoveSirenTypeMigration` removes a stored `siren_type` and keeps the other settings; settings without it are not migrated.
*   **184.2 Settings Page (device):** the Sensor's Settings shows `Alarming Setup` with only `ALERTS SETUP`; no `SIREN SETUP` button exists. The Monitor's `SIREN & AUDIO SETUP` keeps its `TEST SIREN AUDIO` button.

## Chapter 185 - The Sensor's Own Phone Setup (Nov12.5)
**Status: A / L** - `SensorPhoneSetupTest` 10/10; 185.2 and 185.3 verified on the A15 (ISSUE-NOV10.8-O81, SOT 1.424)
*   **185.1 Item List (unit):** `SensorPhoneSetupTest`: Samsung on Android 14 shows the 8 items in order; other makers have no Samsung item; 'all the time' only from Android 10, the unused-app pause only from Android 11; no overlay, DND, full-screen or exact-alarm item exists; the Samsung list reads as unknown; the missing count skips optional, unreadable and hidden items; the console line text.
*   **185.2 Live Status (device):** Sensor `Settings`, `PHONE SETUP` (or the console line): each item shows Done, Missing or Check yourself as the phone reports it (`dumpsys deviceidle whitelist`, `appops get com.jd.app.sensor AUTO_REVOKE_PERMISSIONS_IF_UNUSED`); a button shows only for a missing or unreadable item; after `Allow Unrestricted` and the system dialog, item 5 turns Done without reopening the page.
*   **185.3 Buttons and Console (device):** `Open Samsung Battery` opens Device Care's Battery page; the console's `PHONE SETUP: N MISSING` counts the missing items and opens the page.

## Chapter 186 - An Update Does Not Stop The Sensor (Nov12.7)
**Status: A / L** - `BootReceiverTest` 4/4; 186.2 (`0x209`) and 186.3 (`0x289`, no tap) verified on the A15 (ISSUE-NOV12.6-O92, SOT 1.425)
*   **186.1 Start Broadcasts (unit):** `BootReceiverTest`: the receiver starts the Sensor on `BOOT_COMPLETED` and `MY_PACKAGE_REPLACED` only (not on another app's `PACKAGE_REPLACED`); the manifest declares exactly those two actions on the unexported `BootReceiver`.
*   **186.2 Update Over A Running Sensor (device):** with the Sensor running and the Monitor paired, run `:app-sensor:installDebug` and do not touch the Sensor. Verify in logcat `BootReceiver: App update detected` and the service running again within seconds (`dumpsys activity services com.jd.app.sensor`), with types `0x201` when location is not allowed all the time (the notification `Tracking off - tap to enable`, chapter 163.3) or `0x209` when it is; the Monitor raises no `TRACKER_OFFLINE`, or clears it at once.
*   **186.3 Opening The App After A Force-Stop (device):** `adb shell am force-stop com.jd.app.sensor`, then open the Sensor app and leave it on `System Idle`: verify `AdminActivity: App opened: starting SensorService` and the service running with types `0x289`, without the unlock tap.

## Chapter 187 - Tests Use Their Own Identity Store (Nov15.0)
**Status: A / L** - `IdentityIsolationTest` passed in Monitor 54/54 and Sensor 43/43 on the A15; pairing `V` to `T` and Sensor `T` kept after both runs (ISSUE-NOV12.6-O93, SOT 1.426)
*   **187.1 Isolation (instrumented):** `IdentityIsolationTest` (Monitor and Sensor): writes and a reset through the injected `ForensicIdentityManager` change only the test file `forensic_identity_test.preferences_pb`; the installed app's store, read only, keeps its pairing and self ID.
*   **187.2 Full Run Keeps The Pairing (device):** record `device_check.ps1 -App monitor -Command STATE` and `-App sensor -Command STATE`, run both test APKs with `am instrument` (airplane mode, phone unlocked), and verify the same `self` and `target` afterwards.

## Chapter 188 - The Monitor Sets The Sensor's Detection (Nov15.2)
**Status: A / L** - `SensorBehaviourTest` 5/5, `SensorBehaviourWireTest` 3/3, `SensorBehaviourStoreTest` 5/5; 188.4 verified on the A15 (sent, stored, applied in 0.3 s; microphone closed and reopened) (ISSUE-NOV10.8-O83, SOT 1.427)
*   **188.1 Settings And Revision (unit):** `SensorBehaviourTest`: the Monitor's `AlertSettings` give the Sensor's switches and limits; only a change to them gets a new revision (at least previous+1, from the stored copy); a switched-off kind drops its alert status; the noise slider maps 0.1/0.5/1.0 to 45/30/15 dB and a listening detector takes a new limit at once.
*   **188.2 Wire (unit):** `SensorBehaviourWireTest`: the `sensor_behaviour` message survives the round trip, is not read as a geofence (or the reverse), and a malformed one is ignored.
*   **188.3 Sensor Store (unit):** `SensorBehaviourStoreTest`: an installed Sensor's old tilt and vibration limits become revision 0 and the old settings are removed; a received setting is kept; the read-only page text; `TURNED_OFF` is not reported as noise detection off.
*   **188.4 Live (device):** with both apps paired, switch `Acoustic / Microphone Noise Sensor` off on the Monitor: `REV_MonitorService: Sensor behaviour rev ... sent`, `REV_SensorBehaviour: Received ... (stored: true)` and `Applied ... Noise: Off`; `dumpsys audio` shows no live `VOICE_RECOGNITION` session of `com.jd.app.sensor`. Switch it on: `REV_Acoustic: Listening` again. The Sensor's Settings shows `DETECTION SETTINGS`, read-only.

## Chapter 189 - The Monitor Warns About The Sensor Phone (Nov15.3)
**Status: A / L** - `SensorSetupWireTest` 6/6, `SensorSetupReportTest` 8/8, `SensorSetupWarningsTest` 6/6; 189.4 verified on the A15 (report in 0.25 to 0.33 s, warning line 2 then 1 item) (ISSUE-NOV10.8-O83 part 2, ISSUE-NOV15.2-O97, SOT 1.428)
*   **189.1 Wire (unit):** `SensorSetupWireTest`: the `sensor_setup` message survives the round trip under the Sensor's own ID, is not read as a geofence or detection setting (or the reverse), skips names from a newer Sensor, is sent only while connected, and the Monitor's client keeps the newest report until it leaves on purpose.
*   **189.2 Sensor Report (unit):** `SensorSetupReportTest`: the missing items are those the console counts (no optional or unreadable item); a microphone needing a tap, silenced or unavailable and a location refused after a restart are faults; no permission, `TURNED_OFF`, `OFF` and `LISTENING` are not; every noise-detection-off state reaches the Monitor; a new detection revision is a new report.
*   **189.3 Monitor Warnings (unit):** `SensorSetupWarningsTest`: one line per missing item and fault, microphone ones dropped while noise detection is off; the warning line and the two Setup & Info lines (setup complete or to fix; detection settings applied, not applied yet, or newer from another Monitor).
*   **189.4 Live (device):** with both apps paired, open the Monitor: `REV_SensorSetup: Report sent` and `REV_MonitorService: Sensor setup report from T`; `device_check.ps1 -App monitor -Command STATE` shows `sensorSetup=`. Run `adb shell "dumpsys deviceidle whitelist -com.jd.app.sensor"`: within 30 s the report lists `BATTERY_UNRESTRICTED` and the Monitor shows `SENSOR PHONE: N ITEMS NEED ATTENTION` (acknowledge any alarm screen with `KEYCODE_TAB`, `KEYCODE_ENTER`). Restore with `+com.jd.app.sensor`: the count drops again.

## Chapter 190 - The Events Log (Nov15.4)
**Status: A / L** - `EventLogTest` 11/11, `SensorEventsWireTest` 4/4, `SensorEventsTest` 4/4, `MonitorEventsTest` 3/3, `UnpairConfirmationTest.eventsButtonOpensTheEventsList` and `HudLayoutAuditTest` passed on the A15; 190.5 verified on the A15 (ISSUE-NOV10.8-O84 part 1, SOT 1.429)
*   **190.1 Store (unit):** `EventLogTest`: an event survives a restart; the peer's events are merged once each, in time order; events older than 7 days are dropped, also from the file; a line cut short by a crash is skipped and the file repaired; at most 5,000 are kept, the newest; Clear deletes the list and the file; ids differ and name the phone; the list shows the chosen period newest first with DETAIL only on request; the Sensor sends its newest 50 without DETAIL; the export has one line per event; a link logs its changes only from its first connection on.
*   **190.2 Wire (unit):** `SensorEventsWireTest`: the `sensor_events` message survives the round trip under the Sensor's own ID, is not read as another settings type (or the reverse), reads an unknown level as INFO, ignores a malformed payload, is sent only while connected, and reaches the Monitor's `sensorEventsFlow`.
*   **190.3 What Is Recorded (unit):** `SensorEventsTest`: a phone setup change is recorded once, naming each problem, and a new detection revision alone records nothing; `MonitorEventsTest`: an alarm raised is recorded once, an ended condition and a new raise after acknowledgement are recorded, an acknowledgement names the alarms that waited.
*   **190.4 Menu (instrumented):** `UnpairConfirmationTest.eventsButtonOpensTheEventsList`: the Monitor's Events button opens the list with its periods and Close returns; `HudLayoutAuditTest`: Events stays visible with long IDs. Run the Monitor in airplane mode (O90).
*   **190.5 Live (device):** with both apps paired, open the Monitor's Events: the Sensor's events (`S`) appear once each beside the Monitor's (`M`), newest first, left to right also on a right-to-left phone; force-stop and reopen the Monitor: `REV_SensorEvents: N newest events sent` follows its connect within 1 s; Export opens the share sheet with a text file; Clear asks first. `adb shell run-as com.jd.app.monitor cat files/event_log.jsonl` shows one JSON line per event.

## Chapter 191 - The Detailed Info (Nov15.5)
**Status: A / L** - `InfoSectionsTest` 9/9, `MotionSentinelTest.infoValuesFollowTheMotion`, `SensorInfoWireTest` 7/7, `SensorInfoScreenTest` 3/3, `MonitorInfoScreenTest` 3/3, `HudLayoutAuditTest` and `RotationStateRestorationTest` passed on the A15; 191.5 verified on the A15 (ISSUE-NOV10.8-O84 part 2, SOT 1.430)
*   **191.1 Lines (unit):** `InfoSectionsTest`: a link drop counts at the disconnect and its length once back; the mean signal is over the satellites used; a healthy Sensor has five sections and no warning, with readable values; the Satellites line opens the list and warns below 4 used; each problem (stopped service, faulty microphone, no relay, rows held offline, no fix, low battery, heat, no network, power saving, rare bucket, optimization, low storage, outside home) is marked; the Monitor's copy is prefixed and grays when old; the Monitor's own section; the newest row stands in; durations, distances, buckets.
*   **191.2 Motion values (unit):** `MotionSentinelTest.infoValuesFollowTheMotion`: no tilt before arming, the tilt from the resting position after, the 1-minute vibration peak holds and then falls back, the pressure follows the barometer.
*   **191.3 Wire (unit):** `SensorInfoWireTest`: the `sensor_info` message survives the round trip and is not read as another settings type; a newer Sensor's field is skipped, a malformed one ignored; only the own `ping_relay` echo sets the latency, one ping at connect then every 30 s, none while disconnected; the Monitor's `info_request` reaches the Sensor's `infoRequestFlow` and the answer its `sensorInfoFlow`, forgotten on leaving; only rows held offline count; the four row fields cross the wire and a row without them means unknown.
*   **191.4 Screens (unit and instrumented):** `SensorInfoScreenTest`: a stopped service shows a note, a running one its sections and satellites; `MonitorInfoScreenTest`: a fresh Info (ages by the Monitor's receive time) then this phone, an old one grayed with its age, the newest row while none came, only this phone without either. `HudLayoutAuditTest`: Info stays visible with long IDs; `RotationStateRestorationTest`: the `Monitor Setup` dialog survives rotation. Run the Monitor in airplane mode (O90).
*   **191.5 Live (device):** with both apps paired, open the Sensor's Info (tap `System Idle`, then Info): five sections with live values, a latency in ms, the Satellites line opens the list (used first); open the Monitor's Info: within 10 s the `SENSOR - ` sections arrive with the Sensor's latency, and `THIS PHONE (MONITOR)` shows its own link, GPS and distance. Read the screens with `uiautomator dump`; acknowledge any alarm screen first.

## Chapter 192 - The Graphs (Nov15.6)
**Status: A / L** - `GraphHistoryTest` 10/10, `GraphsTest` 7/7, `GraphWireTest` 2/2, `SensorGraphsTest` 2/2, `MonitorGraphsTest` 1/1, `UnpairConfirmationTest.graphsButtonOpensTheGraphs` and `HudLayoutAuditTest` passed on the A15; 192.5 verified on the A15 (ISSUE-NOV10.8-O84 part 3, SOT 1.431)
*   **192.1 Sample store (unit):** `GraphHistoryTest`: a sample keeps the field order, rounds its values and leaves unknown and trailing values out; a newer phone's extra fields are ignored and a malformed sample skipped; 12 hours of busy samples stay under 100 KB; samples survive a restart, a minute is kept once and appended without a rewrite; an older sample is put in its place; expired samples go after the 1-hour slack, and all at once on loading; a line cut short is skipped; Clear deletes the file; a peak is taken once; the link's share of a minute up counts its drops; samples fall on the whole minute.
*   **192.2 Graphs (unit):** `GraphsTest`: one point a minute up to 360; peaks stay peaks, the rest is averaged, an empty point is null; a sample covers the minute before it and one a minute after the end still counts; a panel keeps its floor and ceiling, says its newest value and range, and shades charging; vibration and tilt carry their limit lines; the Sensor's four sections; the Monitor's `SENSOR - ` sections, its own connection, and the note on old Sensor samples.
*   **192.3 Wire and samples (unit):** `GraphWireTest`: `graph_request` and `graph_samples` survive the round trip, are not read as other settings types, travel only while connected and reach the peer's flows; `SensorGraphsTest`: the Sensor's minute sample (vibration in g, limits only while their kind is on, unknown readings stay unknown); `MonitorGraphsTest`: the Monitor's own sample.
*   **192.4 Menu (instrumented):** `UnpairConfirmationTest.graphsButtonOpensTheGraphs`: the Monitor's Graphs button opens the Graphs with their periods and Close returns; `HudLayoutAuditTest`: Graphs stays visible with long IDs. The test scrolls the lazy graph list to its `SENSOR - MOTION` heading (O234).
*   **192.5 Live (device):** install both debug apps over their data and wait 3 minutes; `adb shell run-as com.jd.app.sensor cat /data/user_de/0/com.jd.app.sensor/files/graph_history_sensor.jsonl` shows one array a minute; open the Sensor's Graphs: the four sections with points for the last minutes; open the Monitor's Graphs: `REV_SensorGraphs: Graph request after ...: N samples sent` in the Sensor's log and the `SENSOR - ` graphs filled within a minute, then `THIS MONITOR - CONNECTION`. Read the screens with `uiautomator dump`.

## Chapter 193 - The Home Point List (Nov16.0)
**Status: A / L** - `HomePointListTest` 3/3 passed on the A15; 193.2 verified on the A15 (ISSUE-NOV10.8-O85, SOT 1.432)
*   **193.1 List (instrumented):** `HomePointListTest`: the Monitor's `HOME` editor lists each point as `N.  lat, lng` (five decimals) with a `Remove Home Point N` button; the button opens `Remove Home Point N?`, `Cancel` keeps the point, `Remove` removes only that point. Run the Monitor in airplane mode (O90).
*   **193.2 Live (device):** with both apps paired, add two points (`device_check.ps1 -App monitor -Command ADD_HOME -Lat .. -Lng ..`, or a map tap in the editor); open `HOME`: two rows, read left to right also in Hebrew; tap a row's X (find it by `content-desc` in a `uiautomator dump`) and `Remove`: the list shows one point and the Sensor logs `REV_Geofence: Received 1 home points`. Tapping a point's marker still asks and removes it the same way. Clear the test points with `CLEAR_HOME` afterwards.

## Chapter 194 - The Settings File (Nov16.1)
**Status: A / L** - `MonitorSettingsFileTest` 7/7, `SensorSettingsFileTest` 6/6; 194.3 verified on the A15 (ISSUE-NOV10.8-O80 part 1, SOT 1.433)
*   **194.1 Monitor file (unit):** `MonitorSettingsFileTest`: every field (pairing, relay, DND bypass, alert settings, siren, geofence, local and Sensor trail rows) survives the file; an unpaired Monitor with the default relay too; the file names its format and version; a later version that only adds fields is read; a Sensor file, non-JSON, a file without `format` and a later version are refused with their messages; imported alert settings and geofence get a revision newer than the stored and the file's; the suggested name `M-MMMdd-HHmm.json` (`S-` for the Sensor's, Dec16.6).
*   **194.2 Sensor file (unit):** `SensorSettingsFileTest`: every field survives the file; the sequence floor is the exported number plus 1000 at once, plus one per 100 ms since the export, and nothing more for a clock behind the export; no floor without a number; a Monitor file or one without `format` is refused.
*   **194.3 Live (device):** both apps paired; Maintenance (Monitor: Setup, `MAINTENANCE`; Sensor: Settings, `MAINTENANCE`) > `Export Settings to File` > Save in Downloads; note the Monitor's trail rows and the Sensor's next sequence (`REV_SensorService: Telemetry sent. Seq:`). Uninstall and reinstall both apps, grant the permissions again (`pm grant`, `dumpsys deviceidle whitelist +`, `cmd notification allow_dnd`). Sensor: `Import Settings from File` > `Choose File` > its file: Events show `Sequence numbering continues at N` above the exported number and the telemetry continues there. Monitor pairing screen: `Import Settings from File` with the Sensor's file shows `Import failed: Not a GPS Monitor settings file`; with its own file the map opens paired, Events show `Settings imported: tracker T, ... trail rows`, and the Sensor logs the imported detection settings at a new revision.

## Chapter 195 - Auto Backup (Nov16.2)
**Status: A / L** - `BackupStoreFileTest` 5/5, `IdentityIsolationTest` both apps; 195.2 and 195.3 verified on the A15 (ISSUE-NOV10.8-O80 part 2, SOT 1.434)
*   **195.1 Store move (unit):** `BackupStoreFileTest`: an old store in `no_backup` moves to `files/datastore`; when both exist the `files/datastore` copy (a restored backup) wins and the old one is deleted; nothing is created when neither exists; a second call changes nothing.
*   **195.2 Move on update (device):** with Nov16.1 installed and paired, `run-as <package> ls /data/user_de/0/<package>/no_backup` lists the stores; install Nov16.2 over it and open both apps: `no_backup` is empty, `files/datastore` (device storage) holds `forensic_identity.preferences_pb` (and the Sensor's `sensor_settings.preferences_pb`) with the same IDs (`cat` shows `T`; `V` with target `T`).
*   **195.3 Backup and restore (device):** `bmgr transport com.android.localtransport/.LocalTransport`, `bmgr backupnow com.jd.app.sensor com.jd.app.monitor` (both `Success`), `pm clear` both apps, `bmgr list sets` (token 1), `bmgr restore 1 <package>` for each: the Sensor's settings and identity, the Monitor's `monitor_settings`, identity and `monitor_db` are back, and after granting the permissions again (Operational Notes) both apps start paired. The event logs, graph history and forensic buffer are not restored. Switch the transport back to `com.google.android.gms/.backup.BackupTransportService`.

## Chapter 196 - Unrecorded Sensor Stops (Nov16.3)
**Status: A / L** - `SensorEventsTest` 8/8, `EventLogTest` 12/12, `MonitorEventsTest` 4/4; 196.3 verified on the A15 (ISSUE-NOV15.4-O98 parts 1 and 3, SOT 1.435)
*   **196.1 Decision (unit):** `SensorEventsTest`: a log whose last start has a stop (also one recorded after the fact) or no start needs no event and asks Android nothing; otherwise the first Android exit record after that start gives the reason and time; without one the stop follows the last event, as `phone shut down or restarted` when that event came before boot, else `reason unknown`.
*   **196.2 Past event (unit):** `EventLogTest`: `recordFrom` decides from the loaded log before any later record, adds the event at its own time in order, and a null or failing decision adds nothing. `MonitorEventsTest`: an acknowledged alarm whose condition then clears records `Ended` (part 1).
*   **196.3 Live (device):** install the debug Sensor over the running one, then `am force-stop com.jd.app.sensor` and open the app; `run-as com.jd.app.sensor cat /data/user_de/0/com.jd.app.sensor/files/event_log.jsonl` shows `Sensor service stopped: app updated`, then `Sensor service stopped: force-stopped or app reinstalled`, each before the next `Sensor service started`.

## Chapter 197 - The Satellite List On Demand (Nov16.4)
**Status: A / L** - `SensorInfoWireTest` 9/9, `MonitorInfoScreenTest` 4/4; 197.3 verified on the A15 (ISSUE-NOV15.5-O99 part 1, SOT 1.436)
*   **197.1 Wire (unit):** `SensorInfoWireTest`: the Info request says whether the satellite list is wanted, and one without the flag (a Monitor before Nov16.4) wants it; an Info without the list keeps its summary across the wire and is under a third of the size with 55 satellites.
*   **197.2 Screen (unit):** `MonitorInfoScreenTest`: an Info without the list shows the summary (`9 used / 31 in view`) and marks the list pending; a received list, or no satellite in view, is not pending; an Info from a Sensor before Nov16.4 (list only) shows the counts from the list.
*   **197.3 Live (device):** both debug apps paired on the A15; open the Monitor's Info: the Satellites line shows the counts with the list closed; tap it: the list (or briefly `Waiting for the Sensor's satellite list...`) shows within a few seconds; Back closes only the list and the counts stay current. Read the screens with `uiautomator dump`.

## Chapter 198 - Missing Means Still To Come (Nov16.5)
**Status: A / L** - `BackfillLedgerTest` 12/12; 198.2 verified on the A15 (ISSUE-NOV15.6-O100 parts 2 and 5, SOT 1.437)
*   **198.1 Count (unit):** `BackfillLedgerTest`: `openRows` leaves out a hole inside a range the Sensor answered and counts a hole outside it, also for another tracker; a hole in flight or timed out stays counted.
*   **198.2 Live (device):** with a Monitor trail holding holes the Sensor's buffer cannot fill (after a Sensor reinstall), install the debug Monitor and open it; `run-as com.jd.app.monitor tail -n 3 files/graph_history_monitor.jsonl`: the last field (Missing) falls to 0 within a minute of the answers (`adb logcat -d -s REV_Backfill:*`), where it stayed in the hundreds of thousands before.

## Chapter 199 - Why A Gap, And The Graphs Of An Event (Nov16.8)
**Status: A / L** - `GraphsTest` 10/10; 199.3 verified on the A15 (ISSUE-NOV15.6-O100 parts 3 and 4, SOT 1.439)
*   **199.1 Stops (unit):** `GraphsTest`: a Sensor stop event lasts to the next start event, or to now while none came; a second stop before the start belongs to the first; a Monitor's own events and a start without a stop give none; only stops overlapping the period are kept; each is shaded in the Sensor's sections only, cut at the period's ends, and described as `<start> for <duration>: <reason>` or `until now`.
*   **199.2 Event time (unit):** `GraphsTest`: with an event time the period is centred on it but never ends past now, the event's position is its share of the width, and the event's minute is drawn.
*   **199.3 Live (device):** install the debug Sensor over the running one (a `app updated` stop); its Graphs list the stop; Events, 1 h, select the stop, `Graphs at this time`: `Now` chip, `Around the event of ...`, the stops listed; Back shows the Events list still at 1 h with the event selected; the same on the Monitor; `Now` returns to the period ending now. Read the screens with `uiautomator dump`.

## Chapter 200 - Scale And Version On The Map (Nov17.0)
**Status: A / L** - `UnpairConfirmationTest` 11/11 on the A15; 200.2 verified on the A15 and, in the Nov17.4 Two-phone test, on the S21FE (ISSUE-NOV17.0-O101, SOT 1.440)
*   **200.1 Version (instrumented):** `UnpairConfirmationTest.theMapShowsTheVersion`: the Monitor's map screen shows `Version: <installed versionName>`.
*   **200.2 Live (device):** open the paired Monitor's map on the Monitor phone (the S21FE in a Two-phone test, otherwise the A15; both right to left), after checking that the installed `versionName` is the current version: the version is at the bottom left and a metric scale bar (for example `199 m`) at the bottom right, neither covering the other nor the map buttons; zooming changes the scale's distance. Check with a screenshot.

## Chapter 201 - One Map Path (Nov17.1)
**Status: A / L** - 852 unit tests and both builds pass without the removed classes; 201.2 verified on the A15 (SIMP-NOV17.0-S1, SIMP-NOV5.0-S1, SOT 1.441)
*   **201.1 Build (automated):** `TESTS/run_tests.ps1 test assembleDebug assembleRelease`: passes, and no `app-monitor` source declares `OsmMap`, `MapController`, `MapOverlayManager` or `MapToolsOverlay`.
*   **201.2 Live (device):** open the paired Monitor's map on the A15: trail, position marker, `IN`/`OUT`/`SENSOR`/`LOCAL`/`HOME`, scale and version all show as before. Check with a screenshot.

## Chapter 202 - A Smaller Graph Sync, And Only The Paired Sensor's Stops (Nov17.2)
**Status: A / L** - `GraphWireTest`, `GraphHistoryTest`, `GraphsTest`, `SensorEventsWireTest` pass; 202.4 verified on the A15 (ISSUE-NOV15.6-O100 parts 1 and 7, SOT 1.442)
*   **202.1 Compressed answer (unit):** `GraphWireTest`: a Monitor's request asks for the compressed form; the compressed answer carries the same samples and no plain copy; a request without `gz` (a Monitor before Nov17.2) is answered plain, and a plain answer is still read; a malformed compressed text gives no samples.
*   **202.2 Week size (unit):** `GraphHistoryTest`: a week of samples in 14 messages compressed is under a third of the plain text and reads back the same.
*   **202.3 Stops (unit):** `GraphsTest`: with the paired Sensor's ID, stops marked with another Sensor are not shaded, unmarked ones are; the Sensor sends every start and stop on a first sync, those after the run going on at the newest sample held (with its stop dated before it) later, and none while that run goes on. `SensorEventsWireTest`: received events are marked with the Sensor's ID.
*   **202.4 Live (device):** install both debug apps over the running ones, open the Monitor's Graphs: `REV_SensorGraphs` logs `samples sent (compressed)` with a count of start and stop events; the Monitor lists the Sensor's stops. Read the screen with `uiautomator dump`.

## Chapter 203 - Backfilled Rows Keep Satellites, Signal And Noise (Nov17.3)
**Status: A / L** - `ForensicEntryIntegrityTest`, `LocationRowWireTest` pass; 203.3 verified on the A15 (ISSUE-NOV15.5-O99 part 2, SOT 1.443)
*   **203.1 Buffer (unit):** `ForensicEntryIntegrityTest`: satellites used and in view, mean signal and noise are read back as written, and not known stays not known; a version 3 file is upgraded to version 4 keeping its entries and sequence reservation, with the new fields not known; a version 3 entry that failed its checksum stays skipped after the upgrade; the version 2 upgrade ends at version 4.
*   **203.2 Wire (unit):** `LocationRowWireTest`: a backfilled row carries and reads back the four fields; only live rows carry `noiseOff` and `crit`; a value not known is left out and read back as not known.
*   **203.3 Upgrade (device):** install the debug Sensor over an older one: `REV_SensorService` logs `ForensicBuffer initialized ... Next seq:` continuing the old numbers, and no `Skipped ... damaged entries`.

## Chapter 204 - Since When The Dropouts Are Counted (Nov17.3)
**Status: A / L** - `InfoSectionsTest` passes; 204.2 verified on the A15 (ISSUE-NOV15.5-O99 parts 3 and 4, SOT 1.443)
*   **204.1 Lines (unit):** `InfoSectionsTest`: the link lines show `Counting since` with the clock time (with the date when not another day), and no such line when the start is not known (Sensors before Nov17.3).
*   **204.2 Live (device):** open the Monitor's Info: `Counting since` shows the apps' start time in the Sensor and Monitor sections; in a lit room `Light` is close to the newest value in `dumpsys sensorservice` (`Light: last 50 events`). Read the screen with `uiautomator dump`.

## Chapter 205 - Every Sensor Event, And The Sensor's Presence, In The Monitor's Log (Nov17.5)
**Status: A / L** - `EventLogTest`, `SensorEventsWireTest`, `MonitorAlarmsTest`, `MonitorEventsTest` pass; 205.4 verified in a Two-phone test (ISSUE-NOV15.4-O98 parts 2 and 4, SOT 1.444)
*   **205.1 Presence (unit):** `MonitorAlarmsTest`: with Global Mute on, the book tells the tracker unheard, then online, then offline after 35 s without a row, with no alarm; a new pairing starts unheard. `MonitorEventsTest`: `Sensor online` and `Sensor offline` are logged at each change, not before the tracker is first heard nor when a pairing starts over.
*   **205.2 Catch-up (unit):** `EventLogTest`: the newest 50 say the time of the newest event left out (0 when none); a request is answered with every peer event after its time, 50 a message, each complete after the previous one's newest; the Monitor moves on with contiguous batches, asks once for a hole, not again within 30 s, and again after; it starts from the newest event it keeps of its Sensor.
*   **205.3 Wire (unit):** `SensorEventsWireTest`: `after` and the `events_request` round trip; neither is read as the other nor as a graph request.
*   **205.4 Live (device, Two-phone):** with the Monitor phone in airplane mode, make the Sensor log over 50 events (toggle its airplane mode); the Monitor logs `Sensor offline`; after its network returns: `Sensor online`, `REV_MonitorService` `Sensor events missed: asked for those after`, and on the Sensor `REV_SensorEvents` `Events request after ...: N events` with N over 50. Restore both phones' airplane mode, Wi-Fi and Bluetooth.

## Chapter 206 - Icons That Tell The Apps And The Devices Apart (Nov17.6)
**Status: L** - verified by the user on the A15 (ISSUE-NOV17.6-O103, SOT 1.445)
*   **206.1 Launcher (device):** the launcher shows GPS Monitor as a white eye on purple (orange-brown Nov19.2 to Dec16.3, cyan up to Nov19.1) and GPS Sensor as a white pin on green.
*   **206.2 Map (device):** in the Monitor's map the Monitor's own position is a purple dot (orange-brown Nov19.2 to Dec16.3, cyan up to Nov19.1) and the Sensor's a green dot, each in a white ring; Home Points stay green squares, OUT points red dots.

## Chapter 207 - Backfill Keeps Battery And Temperature (Nov17.7)
**Status: A / L** - `ForensicEntryIntegrityTest`, `LocationRowWireTest` pass; 207.3 verified on the A15; 207.4 verified in the Nov17.15 Two-phone test (S21FE offline about 21:45:00 to 21:46:37, no gap in the 1 h graphs) (ISSUE-NOV17.3-O102, SOT 1.446)
*   **207.1 Buffer (unit):** `ForensicEntryIntegrityTest`: battery level, charging and temperature are read back as written, and not known (-1, not charging, -1) stays not known; a version 4 file is upgraded to version 5 keeping its entries and satellites, with the three fields not known; a version 4 entry that failed its checksum stays skipped; the version 2 and 3 upgrades end at version 5.
*   **207.2 Wire (unit):** `LocationRowWireTest`: a backfilled row carries and reads back battery, charging and temperature.
*   **207.3 Upgrade (device):** install the debug Sensor over a version 4 one: `REV_SensorService` logs `ForensicBuffer initialized ... Next seq:` continuing the old numbers, and no `Skipped ... damaged entries`.
*   **207.4 Live (device, Two-phone):** with the Monitor phone in airplane mode for a minute, then back online, the backfilled rows in the Monitor's graphs show battery and temperature with no gap for that minute.

## Chapter 208 - `run_tests.ps1` Counts Every Test (Nov17.8)
**Status: A** - verified on the PC (ISSUE-NOV12.6-O94, SOT 1.447)
*   **208.1 Repeat run (PC):** run `TESTS/run_tests.ps1` twice with no change in between: both print the same full count (878 in Nov17.8), not only the modules that changed.
*   **208.2 One module (PC):** `TESTS/run_tests.ps1 :core-shared:test` run twice prints the `core-shared` count both times (190 in Nov17.8).

## Chapter 209 - The Sensor Shows And Obeys The Monitor's Switches From The Start (Nov17.9)
**Status: A / L** - `SensorServiceStatusTest` passes; 209.2 and 209.3 verified on the A15 (ISSUE-NOV15.2-O97, SOT 1.448). Since Nov23.7 (SIMP-NOV15.5-S1) both texts are on the Info screen's `Motion` and `Microphone` lines only, without the console's label (unit-tested, not re-run on a device)
*   **209.1 Text (unit):** `SensorServiceStatusTest.motionLineNamesTheKindsSwitchedOffOnTheMonitor`: one or two kinds off add `; <kinds> off on the Monitor`, all three give `Off (switched off on the Monitor)`, a stopped service stays `Off`, noise does not change the line.
*   **209.2 Console (device):** with vibration switched off on the Monitor, the Sensor console (and its Setup dialog) shows `Tilt, Lift & Vibration: Armed (accelerometer); vibration off on the Monitor`.
*   **209.3 Microphone (device):** with noise switched off on the Monitor, force-stop and launch the Sensor: the service starts, `Detection settings applied` is logged, the console shows `Microphone: Off (noise detection switched off on the Monitor)`, and `logcat --pid` of the Sensor has no `AudioRecord` line.

## Chapter 210 - State Alarms End When Cleared (Nov17.11)
**Status: A** - `MonitorAlarmsTest`, `MonitorEventsTest`, `NoiseDetectionOffAlarmTest` pass; 210.3 verified in the Nov17.15 Two-phone test (Alarm 21:43:33, Ended 21:44:39 without acknowledgement) (ISSUE-NOV17.10-O110, SOT 1.449)
*   **210.1 Book (unit):** `MonitorAlarmsTest` (129.4 block): an unacknowledged state alarm (power disconnected) leaves the book when its condition clears and the siren stops; exactly the six event alarms (GPS jump, geofence breach, noise, tilt, lift, vibration) stay as `(cleared)` until acknowledged; a cleared state alarm leaves a latched event alarm sounding. `NoiseDetectionOffAlarmTest`: the noise-detection-off warning ends without acknowledgement once the Sensor listens again.
*   **210.2 Events log (unit):** `MonitorEventsTest`: a state alarm that ends unacknowledged records `Alarm: ...` then `Ended: ...`, and leaves nothing to acknowledge.
*   **210.3 Live (device):** unplug the Sensor phone's charger: the Monitor sounds `Tracker power disconnected`; plug it back in without acknowledging: within one row the siren, the red screen and the alarm notification end, and the Events log shows the alarm and its end.

## Chapter 211 - The Sensor Debounces Its Event Alerts (Nov17.12-debounce)
**Status: A** - `MotionSentinelTest`, `AcousticDetectorTest`, `AlertCoolDownTest`, `SensorBehaviourTest` pass; 211.2 on the A15 with the user, 2026-11-18 (Nov18.6), Monitor on the S21FE: gentle knocks nothing, 3 firm knocks one vibration alert (0.51 g), a 74 deg tilt one tilt alert, a pickup one lift alert, a shout one noise alert (-46 over -72 dBFS); each reached the S21FE within 1 s and started its siren. The second tilt gave no line: after an alert the motion kinds wait for rest (about 45 s) before they measure again; re-run on the A15 2026-11-25 (Nov25.9 docs, Sensor side, relay down): one knock nothing, 3 knocks, a tilt, a pickup (as a 93 deg tilt) and a steady 5 s sound (jump 47 dB) one alert each, 3 knocks 19 s after re-arming `not sent, the same kind alerted less than 60 s ago`; two short shouts peaked 25 dB over the background but were too short to alert (ISSUE-NOV17.10-O111, SOT 1.450)
*   **211.1 Detectors (unit):** `MotionSentinelTest`: fewer than 4 hits (3 before Nov25.25, ISSUE-NOV25.25-O162), hits spread wider than 10 s, the samples of one knock, and a steady buzz do not alert, 4 knocks within 10 s alert once (`4 hits in 3.6 s, strongest ...`); hits during the phone's own ringing do not count; a tilt set back within 2 s does not alert, one held longer does; a phone raised 32 cm and set straight back down is no lift, one held up is. `AcousticDetectorTest`: a bang shorter than 1 s does not alert, 1 s of loud frames (with gaps, within 2 s) alerts, a long noise alerts once, a new noise after quiet alerts again. `AlertCoolDownTest`: the same kind passes once per 60 s, a held-back alert does not extend the wait, other kinds are not held back.
*   **211.2 Live (device, H):** on the resting, armed A15 (vibration, tilt, lift, noise on): one knock on the table and a door slam raise nothing; three knocks within 10 s, a tilt held 3 s, a pickup held in the hand, and a 2 s shout each raise one alert; a second tilt within a minute gives only the Events line `... not sent, the same kind alerted less than 60 s ago` (the motion kinds measure again only after the phone has rested, so tilt it after the `Tilt and lift armed` line and within 60 s of the first alert).

## Chapter 212 - The STOP SERVICE Dialog Tells When Sensing Resumes (Nov17.13)
**Status: A** - text-only change, both builds and the A15 release Sensor audit pass; 212.1 failed on the A15 in Nov18.0 (reopening did not restart the service, O115) and passed after the Nov18.0 fix (ISSUE-NOV12.7-O96, SOT 1.451)
*   **212.1 Dialog (device):** in the Sensor console tap `STOP SERVICE`: the confirmation reads `... until the phone restarts, the app is updated, or the Sensor app is opened again.`; confirm, then reopen the Sensor app: the service runs again.

## Chapter 213 - Tapping an App in Android's Active Apps List Opens It (Nov17.14)
**Status: A** - `SessionNotificationDeviceTest` 2/2 on the A15; the Sensor's notification tap opened its console on the A15; 213.2: the shade tap on the paired S21FE Monitor brought it to the front (Nov17.15); the Active apps list tap on the A15 brought the Sensor back on the screen it had (Nov25.9 docs); the user's Active apps list tap on the S21FE brought the Monitor back with its map (Nov25.11) (ISSUE-NOV17.14-O113, SOT 1.452)
*   **213.1 Session notification (device):** `SessionNotificationDeviceTest`: `monitorOpenIntent` targets `MonitorActivity` with `ACTION_MAIN`, `CATEGORY_LAUNCHER`, `FLAG_ACTIVITY_NEW_TASK` and `FLAG_ACTIVITY_RESET_TASK_IF_NEEDED` and resolves to the launcher activity; the session notification has a tap action from the Monitor's package on the session channel.
*   **213.2 Live (device):** with the Monitor paired and in the background, tap the Monitor in the notification shade and in Android's Active apps list (quick settings): the Monitor comes to the front with the screen it had; the same taps on the Sensor open its console.

## Chapter 214 - A Plugged-In Phone That Is Not Charging Has Power (Nov17.15)
**Status: A** - `BatteryPowerTest` (4), `MonitorAlarmsTest`, `LocationRowWireTest` pass; 214.2 verified on the A15 and S21FE (ISSUE-NOV17.15-O114, SOT 1.453)
*   **214.1 Units:** `BatteryPowerTest`: battery status not charging with USB plugged is plugged in but not charging; charging and full are both; on battery is neither; charging without a plugged value counts as plugged in. `MonitorAlarmsTest`: plugged in and not charging raises no `POWER_DISCONNECTED`, not plugged in raises it, a row without the flag falls back to charging. `LocationRowWireTest`: `plg` travels and reads back; a row without it reads back as not known.
*   **214.2 Live (device, Two-phone):** with Global Mute off on the Monitor, the Sensor phone on USB but not charging (battery protection, status 4) raises no power alarm; `adb shell dumpsys battery unplug` (with a full battery also `dumpsys battery set status 3`: status full counts as plugged in) raises `Tracker power disconnected`; `dumpsys battery reset` ends it without acknowledgement, and the Events log shows `Alarm:` and `Ended:`.

## Chapter 215 - A Test Telemetry Update Is Not Lost Before The Repository Listens (Nov17.16)
**Status: A / S** - full Monitor `am instrument` on the A15 OK (63 tests); 215.1 passed on the S21FE in Nov18.9 (65 tests, airplane on) and Nov25.11 (77 tests, airplane off; the screen must be awake: dozing, 32 Compose tests failed with no hierarchy) (ISSUE-NOV12.6-O95, SOT 1.454)
*   **215.1 Full Monitor run (device):** `am instrument -w com.jd.app.monitor.test/com.jd.app.monitor.HiltTestRunner` on the S21FE (airplane mode on) and the A15: `BackfillGapRecoveryTest.aMissingStartIsRequestedOnAFreshPairing` passes in the full run, not only alone; a `FakeSignalingClient` value without a collector after 5 s fails at once instead of timing out later.

## Chapter 216 - Reopening The Sensor App Restarts A Stopped Service (Nov18.0)
**Status: A** - `ServiceStartOnOpenTest` 5/5; 216.2 passed on the A15 (debug) (ISSUE-NOV18.0-O115, SOT 1.455)
*   **216.1 Start on open (unit):** `ServiceStartOnOpenTest`: a fresh launch starts the service; each return of the console to the front starts it again; the first start after a rotation is skipped, a later return starts it; without the required permissions nothing starts.
*   **216.2 Live (device):** on the A15 Sensor console tap `STOP SERVICE` and confirm, press Home, tap the Sensor's launcher icon: `SensorService` runs again (`dumpsys activity services`); stop again and rotate the phone to landscape and back: the service stays stopped.

## Chapter 217 - Smaller Home Point Squares (Nov18.1)
**Status: A / S** - `HomeMarkerIconTest` 1/1 on the A15; 217.2 passed on the S21FE in Nov18.9 (ISSUE-NOV17.7-O104, SOT 1.456)
*   **217.1 Icon size (device):** `HomeMarkerIconTest`: the Home Point icon is a 10 dp square (`HOME_MARKER_SIZE_DP`), half the former 20 dp.
*   **217.2 Live (device):** on the Monitor map, a Home Point shows as a green square about half the width of the device dot (24 dp).

## Chapter 218 - The HUD Names The Phone It Describes (Nov18.2)
**Status: A / S** - `HudStateTest` passed; 218.2 in Nov18.9: `Sensor: T` on both phones passed; the Monitor's `This phone: V` is cut to `This phone:…` while its own telemetry is long (ISSUE-NOV18.9-O117) (ISSUE-NOV17.7-O105, SOT 1.457)
*   **218.1 Labels (unit):** `HudStateTest.testHudStatusBarFormattingConstraints`: a Monitor HUD reads `This phone: <ID>`, a Sensor HUD `Sensor: <ID>`.
*   **218.2 Live (device):** on a paired Monitor, the upper HUD reads `This phone: <Monitor ID>` and the lower one `Sensor: T`; the Sensor console reads `Sensor: T`.

## Chapter 219 - HUD Battery And Temperature Icons (Nov18.3)
**Status: L / A** - `HudStateTest` and `FixReadingTest` passed; 219.2 seen on the A15 debug Sensor: `🔋80%|🌡️26°|A:±12.6m|AGE:3s` on one line (ISSUE-NOV17.7-O106, SOT 1.458)
*   **219.1 Icons (unit):** `HudStateTest.batteryAndTemperatureAreMarkedByIconsNotLabels`: the telemetry line starts `🔋55%|🌡️31°`, with no `B:`, `T:` or `C`; `HudStateTest` and `FixReadingTest` check the full line.
*   **219.2 Live (device):** the Sensor console's HUD row 2 shows the battery and thermometer icons before their values, legible and on one line with `A:` and `AGE:`.

## Chapter 220 - A Noise Must Last Two Seconds (Nov18.4-noise)
**Status: L / A** - `AcousticDetectorTest` and `SensorBehaviourTest` passed; 220.2 on the A15 with the user, 2026-11-18: cough bursts of 1 to 1.9 s did not alert, a 2 s coughing fit did (accepted limit), loud talking and claps were detected (held back by the 60 s cool-down after the cough alert) (ISSUE-NOV17.12-O112, SOT 1.459)
*   **220.1 Units:** `AcousticDetectorTest.aCoughingFitDoesNotAlert` (0.3 s loud, 0.2 s pause for 10 s, 42 dB over -75 dBFS: no alert; it alerted under the old 1 s within 2 s); `aNoiseWithGapsAlertsWhenItsLoudFramesAddUpToTwoSeconds` (two loud frames to one quiet: the 20th loud frame alerts; one in two: none); the other tests follow `ACOUSTIC_CONFIRM_MS`.
*   **220.2 Live (device):** with noise detection on in the A15 Sensor, cough a few short bursts: no noise alert; after 60 s of quiet, talk loudly for 3 s: one noise alert (Monitor Events, or the Sensor's DETAIL `not sent` line within the cool-down).

## Chapter 221 - Save, Load And Clear Trails On The Map (Nov18.5)
**Status: L / A** - `MonitorTrailFileTest` (6) and `BackfillContentionTest` passed; 221.2 on the A15 with a debug Monitor paired to T: SAVE 10176 rows, CLEAR, after 80 s only 683 rows of T all newer than the clear, LOAD 10176 rows back (ISSUE-NOV17.7-O107, SOT 1.460)
*   **221.1 Units:** `MonitorTrailFileTest`: every row survives the trail file; a settings file, non-JSON, a file without `format` and a newer `formatVersion` are refused with a message; the name is `GPS-Monitor-trails-yyyyMMdd-HHmm.json`; a `TrailClear` keeps away only the cleared tracker's rows older than the clear, and only that tracker's missing start is no gap.
*   **221.2 Live (device):** on a paired Monitor LOAD, SAVE and CLEAR are in the map's bottom row with SPAN and DAYS (the layout: 295.2); SAVE writes the file (toast `Trails saved: N points`); CLEAR asks, then the trail is gone and stays gone over 60 s while the Sensor sends; LOAD of the saved file brings the rows back (toast `Trails loaded: N points`).

## Chapter 222 - The Map Shows The Version Name Alone (Nov18.6)
**Status: A / S** - `UnpairConfirmationTest.theMapShowsTheVersion` passed on the A15; 222.2 passed on the S21FE in Nov18.9 (ISSUE-NOV18.6-O116, SOT 1.461)
*   **222.1 Instrumented:** `UnpairConfirmationTest.theMapShowsTheVersion`: the map shows the installed version name and no `Version: <name>` text.
*   **222.2 Live (device):** the map's bottom-left label reads the version name only (for example `Nov18.6`); the pairing wizard keeps `Version: <name>`.

## Chapter 223 - Show Or Hide The Fence, One Setup Icon (Nov18.7)
**Status: A** - `UnpairConfirmationTest` (12) and `HudLayoutAuditTest` passed on the A15; 223.3 passed on the S21FE and the A15 in Nov18.9 (ISSUE-NOV17.7-O108, ISSUE-NOV17.7-O109, SOT 1.462)
*   **223.1 Fence (instrumented):** `UnpairConfirmationTest.theFenceButtonToggles`: the map has a FENCE button that can be tapped on and off.
*   **223.2 One setup icon (instrumented):** `UnpairConfirmationTest.gearAsksBeforeUnpairing`, `cancelKeepsThePairing`, `confirmUnpairsOnce`: no `Settings / Re-pair` gear; Setup, then UNPAIR, asks first.
*   **223.3 Live (device):** on a paired Monitor with Home Points, FENCE (green when on) hides and shows the circles, the Home squares stay; the circle is fainter than before; HOME editing shows the circles even when hidden. Both menus show one setup icon (wrench); the Sensor's Setup dialog has SETTINGS, which opens the Settings screen.

## Chapter 224 - An Acknowledgement Never Sounds The Siren (Nov18.8)
**Status: S** - 224.1 passed on the S21FE (release Monitor Nov18.8) with the A15 Sensor (ISSUE-NOV10.7-O75, SOT 1.463)
*   **224.1 Two-phone (device):** on the A15 run `adb shell dumpsys battery unplug` (with a full battery also `dumpsys battery set status 3`) to raise a power alarm on the paired Monitor; wait until the Monitor logs `Siren stopped` (30 s), then tap ACKNOWLEDGE ALARM. Verify the Monitor logs `Acknowledged: ...` and `Pending alarms:` (empty) and no `Siren started` after it. Restore with `adb shell dumpsys battery reset`.

## Chapter 225 - Texts Shown Whole, The Noise Jump Printed (Nov18.10)
**Status: L / A** - `AcousticDetectorTest` passed; `TextFitTest` (3) passed on the A15; 225.3 on the S21FE (release Monitor Nov18.10, Nov18.11): HUD ID, UNPAIR and HOME rows passed, the noise alert line waits for a noise alert (ISSUE-NOV18.9-O117, O118, O119, O120, SOT 1.464)
*   **225.1 Units:** `AcousticDetectorTest.theAlertReportsTheBackgroundItWasComparedAgainst` (the alert's background is the one at the first loud frame, not the risen live one; text `level -42 dBFS, background -73 dBFS, jump 31 dB`), `theAlertTextRoundsItsJumpFromTheUnroundedLevels`.
*   **225.2 Instrumented:** `TextFitTest`: in a 360 dp HUD `This phone: VIEWER` is whole beside a long telemetry line, which wraps uncut; at font scale 2 the Setup dialog scrolls to a whole UNPAIR; at 220 dp and font scale 1.5 a Home Point row shows both coordinates.
*   **225.3 Live (device):** on the S21FE Monitor, the upper HUD reads `This phone: <ID>` whole with a stale own fix; Setup's UNPAIR label is whole; HOME lists `1.  <lat>, <lng>` whole; a noise alert in Events prints a jump of at least the slider's limit.

## Chapter 226 - A Short Relay Drop Is Not An Alarm (Nov18.11)
**Status: L / A** - 226.1 passed (940 unit tests); 226.2 passed on the A15 with the S21FE's Events; 226.3 passed on the S21FE (Nov19.0: airplane mode 10 s, no alarm; 40 s, `Relay disconnected` 30.2 s after the loss; Dec1.4 again with relay v6.050, both apps on the A15: 10 s no alarm, 40 s the alarm after about 31 s) (ISSUE-NOV18.9-O121, SOT 1.465)
*   **226.1 Units:** `MonitorAlarmsTest.aRelayLostAfterConnectingCountsOnlyAfterTheReconnectGrace` (no alarm until 30 s after the drop), `aRelayThatReconnectsWithinTheGraceRaisesNoAlarm` (three 29 s drops raise nothing), `relayDisconnectEmitsRelayDisconnectedAlarm` (the alarm after the grace).
*   **226.2 Device:** restart the Sensor (install over it, then open it); its Events (or the paired Monitor's) show `Sensor service started` and no `Detection settings applied` line; changing a detection setting on the Monitor adds one line with the new revision.
*   **226.3 Live (two phones):** on the paired Monitor, a relay drop shorter than 30 s raises no `Alarm: Relay disconnected`; one of 30 s or more does (for example airplane mode on the Monitor for 10 s, then for 40 s; Local internet lost alarms too).

## Chapter 227 - The Sensor Phone Warnings By Push (Nov18.12)
**Status: L / A** - 227.1 passed (relay `npm test` 18; 956 unit tests); 227.2 passed on the A15; 227.3 passed on the A15 with both apps (session connected); 227.4 retired in Dec2.3 (user decision): its state cannot occur, as the Monitor's permanent foreground session (O122) kept its relay link through `kill -9` (restarted in 2 s) and 4 min of forced deep Doze without its battery exemption; the push road stays covered by 227.3 and the alarms' `arrived by push` (ISSUE-NOV10.8-O86, SOT 1.466)
*   **227.1 Units:** relay `registry.test.js` (a setup report is news only when its missing items or faults change, per Sensor, in any order), `relay.test.js` (every report reaches the room, only changed ones log `[SETUP]`); `RelayDeliveriesTest` (a change is sent while connected with no Monitor online; a Monitor coming online gets the report again; nothing without the relay link); `SensorSetupWireTest` (the send time travels and is stamped by the client, a report without it has time 0, the pushed text decodes); `SensorSetupNoticesTest` (the later sent report wins, another tracker's starts over; a warning not notified before shows the notification, the same or fewer keep it, none removes it).
*   **227.2 Instrumented:** `SensorSetupNoticeDeviceTest` (grant the Monitor `POST_NOTIFICATIONS` first): the `monitor_sensor_setup` channel is default importance; a new warning posts notification 2002 and stores it, the same report by the other road does not post again, a new warning lists it, an older copy is ignored, a fixed setup removes the notification; another tracker's report is ignored.
*   **227.3 Live:** with the Monitor paired and in the background, `adb shell "dumpsys deviceidle whitelist -com.jd.app.sensor"` on the Sensor phone: within 30 s `REV_SensorSetup` on the Monitor shows the report `by relay` and `by push` and one `Sensor phone needs attention` notification appears; `+com.jd.app.sensor` brings the fixed report and removes it. Debug `STATE` shows `sentAt=` and `notified=`.
*   **227.4 Live (two phones), retired in Dec2.3:** with the Monitor frozen in the background long enough for the relay to drop its socket (the Sensor logs `Monitor online: false`), the same change still shows the notification, by push only.

## Chapter 228 - The Close X Is Always On Screen (Nov19.1)
**Status: A / D** - Superseded in Nov25.22 (ISSUE-NOV25.22-O151): no overlay shows the X any more, Back is the only close; `SetupNavigationTest` 8/8 on the A15 checks no X and Back (new `backClosesEventDetailsBeforeTheList`); on the A15 Sensor, Back closed Events to the console. Earlier: 228.2 passed on the A15 for the Sensor's Configuration, Detection Settings and Events, and on the narrow S21FE for the Monitor's Events, Info, Graphs, Alerts, Siren, Phone Setup and Clean Setup (Nov25.11; opening an overlay closes the Setup dialog, so Back returns to the map) (ISSUE-NOV10.7-O74, SIMP-NOV10.8-S1, SOT 1.467)
*   **228.1 Instrumented:** `SetupNavigationTest.alertsHeaderAndBackClose`, `sirenHeaderAndBackClose`, `cleanSetupHeaderAndBackClose`: opened from the Setup dialog, the header's `Close` X is displayed and returns to the map; opened again, Back returns to the map with the activity not finishing; `backFromEventsReturnsToTheMap`.
*   **228.2 Device:** on each overlay of both apps (Alerts, Siren, Phone Setup, Clean Setup, Info, Graphs, Events; Sensor: Configuration, Detection Settings, Sensor Phone Setup) the X is on screen beside the whole title, also on the narrow S21FE; Back closes the overlay one level (Detection Settings to Configuration to Sensor Admin).

## Chapter 229 - The Monitor's Own Color: Orange-Brown (Nov19.2), Purple Since Dec16.4
**Status: L** - `DeviceColorsTest` 4/4 (964 unit tests); 229.2 not run: the A15 has no paired Monitor and the S21FE was disconnected; since Nov19.5 the LEDs are green, red or gray in both apps (chapter 232), so 229.2's LED colors no longer apply (ISSUE-NOV19.2-O123, SIMP-NOV17.6-S1, SOT 1.468)
*   **229.1 Unit:** `DeviceColorsTest`: the Monitor and Sensor colors are at least 90 degrees of hue apart, the Monitor's hue is purple (260 to 300 degrees; orange up to Dec16.3), the Graphs icon, the map tool buttons and the Monitor-off shading take the old orange-brown `#D2691E` and stay at least 90 degrees from the graphs' main line, the Event log marks `MONITOR` and `SENSOR` in the device colors, and the graph tones (main, second, limit) are at least 30 degrees apart.
*   **229.2 Device:** on the Monitor, the HUD's own LEDs, the map's own dot and trail, the `LOCAL` button, the Setup icon and the `MONITOR:` label are purple, the Sensor's dot, trail and `TRK` LED green; the launcher shows a white eye on purple; the Graphs icon, the map gear and the map buttons' outlines are orange-brown; on the Sensor, `SENSOR: <id>` is green, its Setup icon purple and its Graphs icon orange-brown; Satellites in Graphs shows Used and In view in different colors.

## Chapter 230 - Tractor Icon, GPS-Tracker Folder, Motion In The Menu Bar (Nov19.3)
**Status: L / D** - `HudStateTest` (bare ID) in 964 unit tests; 230.2 passed on the A15 for the Sensor (bar `STATIONARY`, HUD ID `T`); 230.3 passed on the S21FE Monitor (Nov25.11: SAVE and EXPORT wrote to `Download/GPS-Tracker` with no picker, the Events name the path, the EXPORT toast cuts it; IMPORT and LOAD opened the picker there), the Sensor's EXPORT in 231.3; the Monitor part of 230.2 not run (ISSUE-NOV19.3-O124 to O126, SIMP-NOV19.2-S1, SIMP-NOV18.11-S1, SOT 1.469)
*   **230.1 Unit / instrumented:** `HudStateTest`: `idText` is the ID alone (`VIEWER`, `T`); `HudLayoutAuditTest.menuBarKeepsEveryActionVisibleWithLongIds` with `MOVING` in the bar.
*   **230.2 Device:** the Monitor's menu bar shows the Sensor's STATIONARY or »MOVING« (gray when the Sensor is not heard) and no `MONITOR: ... -> TRK:` text; the Sensor's bar shows its own state, no `SENSOR:`; no HUD line shows `This phone:` or `Sensor:` or the motion word, the speed stays; the Monitor launcher shows the tractor, the Sensor the green pin.
*   **230.3 Device (Android 10+):** the settings EXPORT of both apps (into `Download/GPS-Tracker/Settings` since Dec16.6) and the Monitor map's SAVE write to `Download/GPS-Tracker` with no picker, the message names the path; IMPORT and LOAD open the picker in that folder.

## Chapter 231 - Test Runs Ignore Pushes, One Folder Saver (Nov19.4)
**Status: A / D** - `MessagingServiceOffDuringRunsTest` OK in a full Monitor `am instrument` on the A15 with airplane mode off and the Sensor running (76 tests; `SensorSetupNoticeDeviceTest` needed the notification permission of the fresh install, then OK); 231.2 and 231.3 passed on the A15; no push arrived during the run (the A15 Monitor is unpaired) (ISSUE-NOV12.3-O90, SIMP-NOV19.3-S1, SOT 1.470)
*   **231.1 Instrumented:** `MessagingServiceOffDuringRunsTest`: during a run `MonitorMessagingService` is `COMPONENT_ENABLED_STATE_DISABLED`.
*   **231.2 Device:** after a Monitor `am instrument` run, `adb shell dumpsys package com.jd.app.monitor` lists no `disabledComponents` (the service is on again).
*   **231.3 Device (Android 10+):** the Sensor's EXPORT writes `Download/GPS-Tracker/Settings/S-<day>-<time>.json` (since Dec16.6) with no picker through `rememberGpsTrackerSaver`; the Monitor's EXPORT and trail SAVE are checked in 230.3.

## Chapter 232 - Three-Color LEDs, GPS Means Satellites, Spread Menu Icons (Nov19.5)
**Status: L / A / D** - `HudLedsTest` 9/9, `SensorFixStoreTest` 1/1 (982 unit tests); `HudLayoutAuditTest` and `TextFitTest` 8/8 on the A15; 232.2 passed on the A15 Sensor and the S21FE Monitor except TRK red and gray (not cut live: the S21FE's siren); 232.3 passed on the S21FE (ISSUE-NOV19.5-O127, O128, SOT 1.471)
*   **232.1 Unit:** `HudLedsTest`: the colors green, red, gray; `isSatelliteFix` from 4 satellites; `gpsLed` green under 15 s, red to 2 min and with location off, gray from 2 min or never; `remoteGpsLed` gray when not heard or `sats` unknown; `peerLed` gray unpaired or with the relay down; `relayLinkUp` needs internet; `ownLeds` is INT, SRV, GPS and the peer; `motionLabelText` is 10 characters for every state. `SensorFixStoreTest`: the satellite fix time is kept and cleared on stop.
*   **232.2 Device:** the Sensor line shows INT, SRV, GPS, VWR; the Monitor's own line INT, SRV, GPS, TRK; its Sensor line GPS only; no DAT or WDG. Cutting the Sensor's network (Operational Notes) turns its INT and SRV red and VWR gray; location off turns GPS red; a still Monitor's GPS stays green with an old fix; with the Sensor silent for 35 s the Monitor's TRK is red and the Sensor line's GPS gray.
*   **232.3 Instrumented / device:** `TextFitTest.theMotionLabelStaysWholeInANarrowMenuBar` (320 dp, font scale 1.3), `HudLayoutAuditTest.menuBarKeepsEveryActionVisibleWithLongIds`; on the S21FE the bar shows `STATIONARY` whole with the icons spread over the bar.

## Chapter 233 - One HUD Line Per Phone (Nov19.6-HUD)
**Status: L / A / D** - `HudStateTest`, `FixReadingTest` (984 unit tests); `HudLayoutAuditTest` + `TextFitTest` 8/8 and `SensorHudValuesTest` 5/5 on the A15; 233.3 passed on the A15 (Sensor and Monitor) and on the S21FE Monitor (Nov25.11, both lines) (ISSUE-NOV19.6-O129, SOT 1.472)
*   **233.1 Unit:** `HudStateTest`: the data is `100%|30°|±5.0m|0s`, with no icon and no `B:`, `T:`, `A:`, `AGE:` or `C` (`valuesCarryOnlyTheirUnitSigns`); accuracy 9.94 m is `±9.9m`, 9.95 m `±10m`, 12.5 m `±13m` (`largeAccuracyDropsItsDecimal`); `speedNumberText` is the number alone.
*   **233.2 Instrumented:** `TextFitTest.theMonitorIdStaysWholeBesideLongTelemetry` (ID and data fit at 360 dp), `HudLayoutAuditTest` (speed on screen at font scale 2, INT left of TRK under RTL, compact shorter); `SensorHudValuesTest`: the data ends with `|±13m|<age>s`.
*   **233.3 Device:** each phone's HUD is one line: ID first, then the LEDs, the data and the speed with a tiny `km/h`; the data never wraps to a second line (it shrinks instead), on the Sensor and on both Monitor lines.

## Chapter 234 - One HUD Model (Nov22.0)
**Status: A** - `OneHudModelTest` passed (986 unit tests) (SIMP-NOV6.3-S1, SOT 1.473)
*   **234.1 Unit:** `OneHudModelTest.hudStateIsTheOnlyHudModel`: `com.jd.core.ui.HudState` loads and `com.jd.core.ui.HudViewState` does not (`ClassNotFoundException`), so the HUD has one model only.

## Chapter 235 - One Push Decoder (Nov22.1)
**Status: A** - `PushWireTest` 5/5, `PushedRowsTest` and `PushedAlarmTest` passed (996 unit tests) (SIMP-NOV18.12-S1, SOT 1.474)
*   **235.1 Unit:** `PushWireTest`: each relay key (`row`, `notice`, `setup`, as relay `index.js` writes them) reads as its `PushMessage` with the Sensor's ID; no data, an unknown key or unreadable text is no message; an unreadable setup report falls back to the row.
*   **235.2 Unit:** `PushWireTest.testOnlyThePairedTrackerIsTaken` and `PushedRowsTest`'s pairing tests: `isPairedTracker` takes the paired tracker only, and nothing on an unpaired Monitor.

## Chapter 236 - One Settings Decoder (Nov22.3)
**Status: A** - `SettingsWireTest` 3/3 and the existing settings wire tests passed (1002 unit tests) (SIMP-NOV15.3-S1, SOT 1.475)
*   **236.1 Unit:** `SettingsWireTest`: each of the nine settings kinds, encoded by its wire object and read back as relayed JSON text, reads as its own `SettingsMessage`; an unknown or missing type and a malformed geofence or Info read as nothing; the nine type names are distinct.
*   **236.2 Unit:** the existing wire tests (`GeofenceWireTest`, `SensorBehaviourWireTest`, `SensorSetupWireTest`, `SensorEventsWireTest`, `SensorInfoWireTest`, `GraphWireTest`) still pass through the client's `settings_relay` listener on the fake socket, so every flow still receives its message.

## Chapter 237 - Light Detection (Nov22.4)
**Status: A** - `LightDetectorTest` 15/15, `LightAlarmTest` 4/4 and the light cases passed (1031 unit tests); A15 `REV_Light: Measuring`; 237.3 passed on the A15 in a dark room (Nov25.9 docs: `Light alert: 965 lx, background 0 lx, 3200.4×`, a second light 15 s later not sent; Info `Light: 36 lx (background 31 lx)` in a lit room), its light-off-on-the-Monitor part no longer applies (every detector runs since Nov29.32, O140); 237.4 on the S21FE (Nov25.11): the Alerts page has `Ambient Light Sensor` with its slider (`4×`) and the Graphs the `Light (lx)` panel; Dec1.0: `Tracker light detected` reached the A15 Monitor through the relay (260 ms) and by push (424 ms); a torch now alerts while on (O182) (ISSUE-NOV22.4-O130, SOT 1.476)
*   **237.1 Unit:** `LightDetectorTest`: in a 2 lx room a 300 lx light alerts once, 2 s after it came on, against the dark background, and then becomes background; a rise under 20 lx or under 4 times the background, a 1.5 s flash, a darkening, a slow dawn and the 3 s warm-up do not alert; a new alert needs the light to fall below the limit first; a reading held between sparse sensor events still confirms; the slider gives 8x, 4x and 2x (`4×`, `3.2×`, `6×`), the alert line names light, background and factor; the light switch and slider are in `SensorBehaviour` and its revision.
*   **237.2 Unit:** `LightAlarmTest`: a `LIGHT_ALERT` row or violation raises `Tracker light detected` (an event alarm kept until acknowledged), switched by `lightAlert`; `SensorBehaviourWireTest`: light settings travel, and a Monitor before Nov22.4 leaves light on at the default; `SensorSetupReportTest` and `SensorSetupWarningsTest`: a phone without a light sensor is reported, and warned about only while light detection is on; `SensorGraphsTest` and `GraphsTest`: the `LIGHT_LUX` peak and the `Light` panel.
*   **237.3 Device:** on the A15 in a dark room, a torch or a lamp at the phone's top front edge for 3 s writes `Light alert: <lx> lx, background <lx> lx, <factor>×` in the Sensor's Events; the Info shows `Light: <lx> lx (background <lx> lx)`; with light switched off on the Monitor the Info shows `Not measuring` and no alert comes.
*   **237.4 Device (two phones):** the Monitor sounds `Tracker light detected` for that alert, the Alerts page has `Ambient Light Sensor` with its slider, and the Graphs show the `Light` panel.

## Chapter 238 - Map Centers Once, Draggable Home Panel, No Map Icon (Nov22.5)
**Status: A / L / H** - `MapCenterResolverTest` 13/13 with the four centering tests (1039 unit tests); 238.3 passed live on the A15; 238.2 passed in Dec1.0 on the A15 (user) (ISSUE-NOV22.5-O131, ISSUE-NOV22.5-O132, SOT 1.477)
*   **238.1 Unit:** `MapCenterResolverTest` (`pendingCentering`): the map centers on the `resolveMapCenter` position once per start or return to the foreground, and new trail or local positions after that do not move it; the first centering zooms to `DEVICE_ZOOM`, a later one keeps the user's zoom.
*   **238.2 Device:** on the Monitor, pan the map away from the dots and wait 30 s with the Sensor sending: the map stays; send the app to the background and reopen it: the map centers again; SENSOR and LOCAL still center on a tap.
*   **238.3 Device:** HOME opens the panel; dragging its header line moves it over the map, and the point list still scrolls and the radius slider still slides; the menu bar shows Setup, Events, Info, Graphs, the motion label and Close, with no Map icon (`TextFitTest`, `HudLayoutAuditTest` check the labels).

## Chapter 239 - Three Follow Modes (Nov22.6)
**Status: A** - `MapCenterResolverTest` 13/13 (1039 unit tests); A15 `ProductionReadinessAuditTest` 3/3; release cold starts clean (SIMP-NOV22.5-S1, SOT 1.478)
*   **239.1 Unit:** `MapCenterResolverTest`: TRACKER locks to the sensor, VIEWER to the local device, AUTO prefers the sensor while it is connected; with no known position every one of the three modes leaves the map uncentered; `MapFollowMode` has no NONE.

## Chapter 240 - The Monitor's Own ID (Nov22.7)
**Status: A / L** - 240.1 passed (1047 unit tests); 240.2 passed on the A15 (`MonitorIdTrailTest` 2/2); 240.3 passed in Dec1.0 on the A15 (`Monitor ID changed from V to M1`, Sensor `Heard from Monitor M1`, `Last Monitor ID: M1`; back to `V`) (ISSUE-NOV22.7-O135, SOT 1.479)
*   **240.1 Unit:** `MonitorIdWireTest`: the five Monitor-to-Sensor messages carry `from`, a Sensor's message and an older Monitor's name no Monitor, the relay still routes by the Sensor's ID; the Sensor keeps the ID heard last across reconnections and ignores its own echoes. `ForensicIdentityTest`: a blank Monitor ID or one equal to the Tracker ID is refused. `InfoSectionsTest`: the Sensor's Info shows `Last Monitor ID`. `SensorEventsTest`: `Heard from Monitor X`.
*   **240.2 Instrumented:** `MonitorIdTrailTest`: a new Monitor ID takes the Monitor's own trail, the Sensor's rows stay, a row at the same time is replaced.
*   **240.3 Device (relay up):** on the Monitor's Setup dialog, EDIT the Monitor ID to `M1` and save (the Tracker ID itself is refused): the Monitor reconnects, its own trail stays on the map, its Events show `Monitor ID changed from V to M1`; within a minute the Sensor's Setup dialog and Info show `Last Monitor ID: M1` and its Events `Heard from Monitor M1`. Set it back to `V`.

## Chapter 241 - One Row A Second, The Alarm Window (Nov22.8)
**Status: A / L** - 241.1 passed (relay 20/20, 1054 unit tests); 241.2 passed on the A15 (11/11; on USB 97 rows per 10 s before, 10 after; on simulated battery 10 s); 241.3 passed in Dec1.0 (one row per 10 s while still, no `location_relay`, both Monitors get them), the Render bandwidth still to read; 241.4 passed on the A15 (Nov25.9 docs: on simulated battery a vibration alert gave `1000ms ... Alarm window: true`, and `10000ms ... Alarm window: false` came 5 min 0 s after the last alarm) (ISSUE-NOV22.5-O133, ISSUE-NOV22.8-O136, SOT 1.480, 1.481)
*   **241.1 Unit:** `RowClockTest`: no condition gives a row faster than 1 s; moving 1 s, stationary 10 s on the charger or not (ISSUE-NOV27.1-O169, Nov27.6); critical battery or heat 10 s even moving or alarmed; an alarm gives a stationary Sensor on battery 1 s; the alarm window lasts 5 min after the last alarm and restarts with each one. `relay.test.js`: a batch reaches the Monitor as one message and never the Sensor, with no viewer status per row; the viewer status goes out when a Monitor comes and goes, and to each joining phone.
*   **241.2 Instrumented and device:** `AdaptiveSamplingTest`, `ThermalHysteresisTest`, `ThermalThrottlingTest`, `UnifiedPowerPolicyProfileTest`, `SensingEngineStressTest`, `ProductionReadinessAuditTest` on the A15; with the Sensor still on USB, `Telemetry sent` lines show `Interval: 10000ms` and about 1 sequence number per 10 s (Nov27.6; before, 1000ms on USB); a knock gives `Sampling Updated: 1000ms ... Alarm window: true`.
*   **241.3 Device (relay v6.048 deployed):** a paired Monitor gets the Sensor's rows (one in 10 s while still, one a second while moving or alarmed) and its HUD shows the Sensor online; the Sensor's logcat shows no `location_relay` handling of its own rows; after a few days the Render bandwidth graph grows by tens of MB a day, not GB.
*   **241.4 Device (a person at the A15):** with the battery simulated as in 241.2 and `Interval: 10000ms`, knock on the phone or lift it: `Sampling Updated: 1000ms ... Alarm window: true` at the alarm; with no new alarm, `10000ms` again 5 minutes later; restore with `dumpsys battery reset`.

## Chapter 242 - One Settings Sender (Nov22.9)
**Status: A** - 242.1 passed (`SettingsSenderTest` 2/2, 1058 unit tests); 242.2 passed on the A15 (`ProductionReadinessAuditTest` 3/3, release cold starts clean) (SIMP-NOV22.3-S1, SOT 1.482)
*   **242.1 Unit:** `SettingsSenderTest`: none of the nine settings messages is sent or counted before `connect()` or while disconnected; once connected each is exactly one `settings_update` of its wire type, counted once in `getMonthlyDataUsageBytes`; the five Monitor messages carry `from` = the Monitor's ID and `id` = the Sensor, the four Sensor messages the Sensor's own `id` and no `from`. `MonitorIdWireTest` and the wire tests pass unchanged.
*   **242.2 Device:** `ProductionReadinessAuditTest` on the A15, and both release apps cold start with `davey_over_500ms=0 stacklog=0 fatal=0`.

## Chapter 243 - One Rise Confirmation (Nov22.10)
**Status: A** - 243.1 passed (`RiseConfirmerTest` 4/4, `AcousticDetectorTest` 17/17, `LightDetectorTest` 15/15, 1062 unit tests); 243.2 passed on the A15 (`ProductionReadinessAuditTest` 3/3, release Sensor cold start clean; the Monitor not installed there) (SIMP-NOV22.4-S2, SOT 1.483)
*   **243.1 Unit:** `RiseConfirmerTest`: rising spans adding up to 2 s within 3 s of the first one's start alert once, against the background at the first span, not the risen one; spans that do not fit in the window start a new rise; after an alert a new rise counts only after a span below the limit; an empty span changes nothing. `AcousticDetectorTest` and `LightDetectorTest` pass unchanged on the shared confirmer.
*   **243.2 Device:** `ProductionReadinessAuditTest` on the A15, and the release apps installed there cold start with `davey_over_500ms=0 stacklog=0 fatal=0`. The live noise and light alerts stay in 220 and 237.3.

## Chapter 244 - Light On The Rows (Nov22.11)
**Status: A / L** - 244.1 passed (`ForensicEntryIntegrityTest` +2, `LocationRowWireTest`, `SensorInfoWireTest`, `InfoSectionsTest`, 1064 unit tests); 244.2 passed on the A15 (`ProductionReadinessAuditTest` 3/3, the version 5 buffer upgraded to 6 with its 10000 entries, release Sensor cold start clean); 244.3 passed in Dec1.0 on the A15 (the Monitor's Info `Light` followed 224, 0 covered, 207 lx), its backfilled row still to check (SIMP-NOV22.4-S1, SOT 1.484)
*   **244.1 Unit:** a row's `lightLux` travels as `lux` on live and backfilled rows and through the socket; a row without it (unknown, or an older Sensor) leaves `lux` out and reads back as null. The forensic buffer keeps the light (NaN stored for not known); a version 5 file is upgraded to 6 keeping its satellites, battery, charging and temperature, with the light not known and a torn entry still skipped; a version 4 file gets battery and light not known. The Monitor's `SENSOR'S NEWEST ROW` shows `Light: 413 lx` for 412.6 lx and `--` when not known.
*   **244.2 Device:** `ProductionReadinessAuditTest` on the A15; the installed Sensor's `forensic_trace.bin` header reads version 6 with its entries kept (`run-as com.jd.app.sensor od -A d -t d4 -N 16 /data/user_de/0/com.jd.app.sensor/files/forensic_trace.bin`); the release Sensor cold starts with `davey_over_500ms=0 stacklog=0 fatal=0`.
*   **244.3 Live:** with the relay up and a paired Monitor, the Monitor's Info of the Sensor, before the Sensor's Info answers, shows a Light line that follows a torch held over the Sensor's light sensor, and a backfilled row carries it too.

## Chapter 245 - One Counted Emit (Nov22.12)
**Status: A** - 245.1 passed (`CountedEmitTest` 1/1, `SettingsSenderTest` 2/2, 1066 unit tests); 245.2 passed on the A15 (`ProductionReadinessAuditTest` 3/3, release Sensor start clean; the Monitor not installed there) (SIMP-NOV22.9-S1, SOT 1.485)
*   **245.1 Unit:** `CountedEmitTest`: after a latency ping, a telemetry batch, a violation, a backfill request and response and a settings message, the data use equals the sum of those payloads exactly, with the `join` and `push_token` control messages sent but not counted. `SettingsSenderTest` and the batch and wire tests pass unchanged.
*   **245.2 Device:** `ProductionReadinessAuditTest` on the A15, and the release Sensor starts there with `davey_over_500ms=0 stacklog=0 fatal=0`.

## Chapter 246 - One Learned Background (Nov22.13)
**Status: A** - 246.1 passed (`LearnedBackgroundTest` 7/7, the noise and light detector tests unchanged, 1073 unit tests); 246.2 passed on the A15 (`ProductionReadinessAuditTest` 3/3, release Sensor start clean; the Monitor not installed there) (SIMP-NOV22.10-S1, SOT 1.486)
*   **246.1 Unit:** `LearnedBackgroundTest`: no background before the first value; a 3 s warm-up from it; a fall followed with a 1 s and a rise with a 10 s time constant, and 0.5 s in the warm-up; the same course in short or long spans learns the same background; an empty span changes nothing; the noise (100 ms frames) and the light (held readings every 250 ms) fed the same course learn the same background. `AcousticDetectorTest`, `LightDetectorTest`, `RiseConfirmerTest` and `SensorBehaviourTest` pass unchanged (only the warm-up constant's name).
*   **246.2 Device:** `ProductionReadinessAuditTest` on the A15, and the release Sensor starts there with `davey_over_500ms=0 stacklog=0 fatal=0`. The live noise and light alerts are 241.4 and 237.3.

## Chapter 249 - Unknown Battery And Temperature As Null (Nov23.1)
**Status: A / L** - 249.1 passed (1089 unit tests); 249.2 passed on the A15 (`ProductionReadinessAuditTest` 3/3, release Sensor start clean, buffer 6 -> 7 with the sequence kept); 249.3 passed on the A15 with both apps (Dec1.4: HUD `100%` and `27°`, Info `100 %, charging` and `27.2 °C`, no alarm) (SIMP-NOV17.7-S1, SOT 1.489)
*   **249.1 Unit:** `LocationRowWireTest`: an unknown battery and temperature are left out of the row and read back as null; -1 C, 0 C, -12.5 C and an empty battery travel as readings; an older Sensor's `batt` -1 reads as null. `ForensicEntryIntegrityTest`: unknown stays unknown and -1 C is kept; a version 6 file is upgraded to 7 with its -1 temperatures as unknown, its battery, charging and light kept, and a torn entry still skipped; a version 4 file reads battery and temperature as null. `MonitorAlarmsTest`: an unknown battery or temperature raises nothing, and a freezing tracker no high-temperature alarm. `RowClockTest`: an unknown battery or temperature is not critical. `UnknownTelemetryTest`, `SensorGraphsTest`: unknown is null, not -1.
*   **249.2 Device:** the A15's buffer is upgraded from version 6 to 7 by the new Sensor with its next sequence kept; `ProductionReadinessAuditTest` passes and the release Sensor starts with `davey_over_500ms=0 stacklog=0 fatal=0`.
*   **249.3 Two phones:** with the relay back, the Monitor's HUD and `SENSOR'S NEWEST ROW` show the Sensor's battery and temperature (no `--` while the A15 reports both), and no low-battery or high-temperature alarm at normal values.

## Chapter 247 - Vibration On The Row (Nov22.14)
**Status: A** - 247.1 passed (`LocationUpdateTest` 2/2, `LocationRowWireTest` 5/5, 1077 unit tests); 247.2 passed on the A15 (`ProductionReadinessAuditTest` 3/3, `ForensicPersistenceAuditTest` 3/3, release Sensor start clean; the Monitor not installed there) (SIMP-NOV22.11-S1, SOT 1.487)
*   **247.1 Unit:** `LocationUpdateTest`: a snapshot keeps its sequence, light and vibration after the pooled row it came from is reset; a reset row equals a new `LocationUpdate()`, with the vibration 0. `LocationRowWireTest`: the vibration travels as `vib` on live and backfilled rows and reads back. `ForensicBufferStressTest` and `AlarmStealthTest` pass with `vibrationG`.
*   **247.2 Device:** `ProductionReadinessAuditTest` and `ForensicPersistenceAuditTest` (the vibration written and read back through the buffer) on the A15, and the release Sensor starts there with `davey_over_500ms=0 stacklog=0 fatal=0`.

## Chapter 248 - One Rise Detector (Nov23.00)
**Status: A** - 248.1 passed (`RiseDetectorTest` 3/3, the noise, light, background and confirmer tests unchanged, 1080 unit tests); 248.2 passed on the A15 (`ProductionReadinessAuditTest` 3/3, release Sensor start clean; the Monitor not installed there) (SIMP-NOV22.13-S1, SOT 1.488)
*   **248.1 Unit:** `RiseDetectorTest`: the first value only starts the background, whatever its span; no alert while the background warms up, which follows the value fast; after it, a rise of 2 s within 3 s alerts once against the background before the rise, while the background follows every span. `AcousticDetectorTest`, `LightDetectorTest`, `LearnedBackgroundTest` and `RiseConfirmerTest` pass unchanged.
*   **248.2 Device:** `ProductionReadinessAuditTest` on the A15, and the release Sensor starts there with `davey_over_500ms=0 stacklog=0 fatal=0`. The live noise and light alerts are 241.4 and 237.3.

## Chapter 249 - Unknown Battery And Temperature As Null (Nov23.1)
**Status: A / L** - 249.1 passed (1089 unit tests); 249.2 passed on the A15 (`ProductionReadinessAuditTest` 3/3, release Sensor start clean, buffer 6 -> 7 with the sequence kept); 249.3 passed on the A15 with both apps (Dec1.4: HUD `100%` and `27°`, Info `100 %, charging` and `27.2 °C`, no alarm) (SIMP-NOV17.7-S1, SOT 1.489)
*   **249.1 Unit:** `LocationRowWireTest`: an unknown battery and temperature are left out of the row and read back as null; -1 C, 0 C, -12.5 C and an empty battery travel as readings; an older Sensor's `batt` -1 reads as null. `ForensicEntryIntegrityTest`: unknown stays unknown and -1 C is kept; a version 6 file is upgraded to 7 with its -1 temperatures as unknown, its battery, charging and light kept, and a torn entry still skipped; a version 4 file reads battery and temperature as null. `MonitorAlarmsTest`: an unknown battery or temperature raises nothing, and a freezing tracker no high-temperature alarm. `RowClockTest`: an unknown battery or temperature is not critical. `UnknownTelemetryTest`, `SensorGraphsTest`: unknown is null, not -1.
*   **249.2 Device:** the A15's buffer is upgraded from version 6 to 7 by the new Sensor with its next sequence kept; `ProductionReadinessAuditTest` passes and the release Sensor starts with `davey_over_500ms=0 stacklog=0 fatal=0`.
*   **249.3 Two phones:** with the relay back, the Monitor's HUD and `SENSOR'S NEWEST ROW` show the Sensor's battery and temperature (no `--` while the A15 reports both), and no low-battery or high-temperature alarm at normal values.

## Chapter 250 - The Forced-Disconnection Alarm (Nov23.2)
**Status: A / L** - 250.1 passed (1121 unit tests, relay 27/27); 250.2 passed on the A15 (airplane mode gave the last word, not sent without the relay; `ProductionReadinessAuditTest` 3/3, release Sensor start clean); 250.3 passed in Dec2.6 with relay v6.050 (A15 Sensor, S21FE Monitor; the force-stop step cannot run, Android restarts the Sensor for its notification listener); the Monitor's own outage needed ISSUE-DEC2.6-O192 (`MonitorLinkBackTest`: only the internet alarm while it is lost, the relay's grace from the internet's return, the tracker's silence from the link's return) (ISSUE-NOV22.10-O137, SOT 1.490)
*   **250.1 Unit:** `ForcedDisconnectionTest`: each forced cause raises `TRACKER_FORCED_OFFLINE` at once; a plain silence and the Monitor's own 35 s give the lost connection; the owner's STOP raises nothing, an empty battery only the battery alarm; a silence within 5 min after a Sensor alarm is forced, later not; with the Monitor's relay or internet down only that path's alarm; the forced alarm is first and follows the Peer Connection switch; in the book flow a forced notice raises it, a row sent before the word does not end it and a newer row does, the owner's STOP leaves the book empty with the tracker unheard, and a plain silence after an alarm row is forced. `LastWordsTest`: shutdown or empty battery, airplane mode only when on, a removed SIM only on mobile data, the three broadcasts. `SilenceCauseTest`, `SensorSilenceWireTest`: the cause on the wire, unknown or missing as a plain silence, the last word's fields. `PushedAlarmTest`, `PushedRowsTest` updated. Relay: `registry.test.js` (the word reported at once with its time, no silence after it, an older row does not end it; a closed socket after its grace, not after a rejoin or a row) and `relay.test.js` (a last word logged once and no silence; a transport closed by the phone reported `closed`, a Sensor leaving on purpose `silent`).
*   **250.2 Device:** on the A15 with the new Sensor, airplane mode switched on and off by adb logs `Going silent: airplane_mode` and, with no relay, `Last word airplane_mode not sent: not connected`; `ProductionReadinessAuditTest` passes and the release Sensor starts with `davey_over_500ms=0 stacklog=0 fatal=0`.
*   **250.3 Two phones:** with relay v6.049 deployed and a Monitor paired to `T`: the Sensor's STOP raises no alarm; airplane mode on the Sensor (with Wi-Fi off) raises "Tracker disconnected by force" at once or, if the word was lost, "Tracker no connection" after 35 s; a force stop of the Sensor app raises the forced alarm about 10 s later (relay log `closed`); each ends when rows return; turning the Monitor's own Wi-Fi off gives only "Monitor internet lost".

## Chapter 251 - A Quieter Events List (Nov23.4)
**Status: A / L** - 251.1 passed (1127 unit tests); 251.2 passed on the A15 (`ProductionReadinessAuditTest` 3/3, release Sensor start clean; the Monitor not installed there); 251.3 waits for the relay (O133) and a paired Monitor (ISSUE-NOV23.4-O139, SOT 1.491)
*   **251.1 Unit:** `MonitorEventsTest`: `Ended:` and `Acknowledged:` are DETAIL; a Sensor alarm whose kind raised the same Monitor alarm from 60 s before to 5 min after it is a detail, while one answered by another alarm, one with no kind, one outside the window, or any with no Monitor alarm stays listed; any other violation type matches the GPS jump. `EventLogTest`: the given detail ids are listed only with Details; the Home Points received go to the Monitor though DETAIL, other DETAIL events do not; a recorded kind is kept. `SensorEventsWireTest`: the kind travels as `k`, an event without one sends none and reads back null.
*   **251.2 Device:** `ProductionReadinessAuditTest` on the A15, and the release Sensor starts there with `davey_over_500ms=0 stacklog=0 fatal=0`.
*   **251.3 Two phones:** with the relay back and a Monitor paired to `T`, lift the resting Sensor and acknowledge the alarm: the Monitor's Events list shows `Alarm: Tracker lifted` only; under All (More before Nov25.25, Details before Nov25.12) also the Sensor's `Lift alert`, `Acknowledged:` and `Ended:`. Adding a Home Point lists `Home point added` and the Sensor's `Home points received` only under All.

## Chapter 252 - The Events List's Filters: Alarms, Main, All (Nov25.12, Nov25.25)
**Status: S** - 252.1 passed (unit tests, Nov25.25); 252.2 passed with Nov25.13 on the S21FE Monitor and the A15 Sensor with the two toggles Alarms and More (ISSUE-NOV25.12-O142); 252.3 passed 2026-11-26 with release Monitor Nov26.28 on the S21FE, large font (opens on `Main`, one highlight, rows touch, landscape column scrolls to `All`, details under the list, Back closes them first; portrait clipped `All` at the right edge, ISSUE-NOV26.29-O165: fixed in Nov27.1, the filters wrap to a second line, passed 2026-11-27 on the S21FE)
*   **252.1 Unit:** `EventLogTest`: Alarms lists only ALARM events, Main all but the details, All every event, an alarm the Monitor answered only under All; a saved file's event (`FILE_SAVED_LEVEL`) is listed only under All and not sent to the Monitor.
*   **252.2 Device:** in either app's Events list the filter row fits on one line (also on the narrow S21FE): `1 h 6 h 24 h 7 d`, a red-outlined `Alarms`, `Main` and `All`. Alarms lists only the red alarm rows (`No alarms in the last ...` when none); a new `Settings exported` (and on the Monitor `Trails saved`) appears only under All.
*   **252.3 Device (Nov25.25, ISSUE-NOV25.25-O156):** the list opens on `Main`, highlighted like the chosen period; tapping `Alarms` or `All` moves the highlight (one choice, never two). The rows touch, with no dark line between them. Turned to landscape: the title, the count, Export and Clear, the periods two a row and the three filters stand in a left column, the list beside it at full height; an event's details open under the list and Back closes them first.

## Chapter 253 - One Shared Set of Home Points (Nov25.19)
**Status: A / L** - 253.1 passed (unit tests); 253.2 waits for the relay (O133) and two Monitors paired to `T` (ISSUE-NOV22.7-O134)
*   **253.1 Unit:** `HomeZoneTest`: only a newer revision replaces a set, the same revision never (no reply loop). `SharedGeofenceTest`: the Sensor's shared set goes to its own room without a Monitor ID and reaches a Monitor's geofence flow, as does another Monitor's edit. `SettingsSenderTest`: the shared set is a Sensor message. `MonitorEventsTest`: the Monitor's `Home points updated to the shared set` event.
*   **253.2 Two Monitors:** with the relay back, the S21FE Monitor and a second Monitor (the A15 with a temporary debug Monitor, or a second phone) both paired to `T`. Edit the Home Points on one: the other shows the same points at once and lists `Home points updated to the shared set`. Then, with the second Monitor offline, edit on the first; bring the second back: the Sensor logs `sent back to the Monitors`, and the second Monitor takes the newer set instead of replacing it. An edit on either then keeps the other's points.

## Chapter 254 - Sit Detection (Nov25.23)
**Status: A / H / L** - 254.1 passed (unit tests); 254.2 passed on the A15 under a chair cushion with the final rule (3 of 3 sits alerted, 2 of 2 stand-ups, a bump, 2 knock series and a chair push not); 254.3 waits for a car seat, 254.4 for a phone with a barometer, 254.5 for the relay (O133) and a paired Monitor (ISSUE-NOV25.22-O150). Since Nov26.3 (chapter 258) a sit opens a sitting period: the alert reads `Sit alert (checking): ...`, it no longer disarms, and a second sit inside the period raises no alert
*   **254.1 Unit:** `MotionSentinelTest`: a cushion sit (0.5 g, down first) alerts with and without a tilt and with strong sideways shaking; standing up (up first) does not and does not disarm, and the next sit alerts; a second person sitting alerts; a sit tipping the phone over the tilt limit is a tilt; a pickup put back, a slow sink, a jolt under 0.25 g, a hard knock over 1.0 g moving down first, a sit before arming do not; a sideways jolt leaves a `Sit not confirmed (no clear first move)` note and a trace; with a barometer a 15 cm drop after a jolt alerts, a drop without one does not. `SensorBehaviourTest`, `SensorBehaviourWireTest` (no `sit` from an older Monitor: on), `MotionAlarmTest` (`Tracker sit detected`, its switch, above leaving range), `MonitorAlarmsTest`, `SensorServiceStatusTest`, `SensorBehaviourStoreTest`.
*   **254.2 Device (A15, a person):** the Sensor under a chair's seat cushion, armed with the chair empty (`Tilt, lift and sit armed`). Sit down: `Sit alert: first move down ...` within about 1 s; stay still 30 s (re-armed); stand up: `REV_Motion` `Sit not confirmed (up first: ...)`, no alert; knocks on the frame and a pushed chair raise no sit. Each check with a jolt logs a `Sit trace` line.
*   **254.3 Car seat (a person):** the same with the Sensor under or on a car's driver seat, the car parked: getting in and sitting alerts; getting out does not; doors closing do not.
*   **254.4 Barometer phone:** on a Sensor phone with a barometer, the Info shows its air pressure and 254.2 passes the same.
*   **254.5 Two phones:** with the relay back and a Monitor paired to `T`: a sit raises `Tracker sit detected` with the siren, listed above other Sensor events; `Sit / Seat Occupied Sensor` off stops it (the Sensor's settings page shows `Sit: Off`).

## Chapter 255 - Map Trail Pieces and Jump Markers (Nov25.24)
**Status: A / P** - 255.1 passed (unit tests, `MapCenterResolverTest`); 255.2 failed 2026-11-26 (two straight spikes from home, 1.4 km and 0.6 km) and passed 2026-11-27 on the S21FE after the fix: the spikes were the Monitor phone's own trail (1200 m cell fixes, a visit hours apart), drawn without `trailSegments` (ISSUE-NOV26.29-O164); the Sensor trail had no far row, so no jump square was due (ISSUE-NOV25.22-O153, ISSUE-NOV25.22-O149)
*   **255.1 Unit:** `trailSegments` leaves out (0,0), `JUMP`, `OUTLIER` and fixes over 100 m accuracy, and breaks the line only at a pause over 5 min that also moved over 200 m; `gpsJumps` lists the jump rows.
*   **255.2 Device (a Monitor with a trail holding jumps):** no straight trail lines to far points; each jump is a small magenta square with a faint magenta accuracy circle (tap: time and accuracy); OUT dots have a red circle; JUMPS and OUTS hide and show their markers and keep their state on rotation.

## Chapter 256 - Phone Setup Buttons Open the Right Screen (Nov25.25)
**Status: A / P** - 256.0 passed (Nov29.31, ISSUE-NOV25.25-O159); 256.1 passed on the S21FE (Nov29.34, all 7 buttons; again with the 6 buttons of the release Nov29.36: App info, no battery dialog as already Unrestricted, notification page, Do not disturb list, full-screen page, home point editing; Back returns each time); 256.3 passed (Nov29.36, ISSUE-NOV29.35-O175), replaced by 256.4 (passed Nov29.40: A15 automated, S21FE release Monitor)
*   **256.0 Automated:** `MonitorSetupScreenTest` (battery opens this app's Unrestricted dialog, never the all-apps list; notifications open this app's notification page; App info and full-screen name the app; no button opens the overlay list; Do not disturb is the system list), `SetupNavigationTest` (title `Phone Setup`, the steps shown, no siren test button).
*   **256.2 Exact steps (Nov29.35):** each item of the Monitor's and the Sensor's Phone Setup lists numbered steps written from the real pages on the A15 and the S21FE (One UI, Hebrew); `SetupNavigationTest.phoneSetupItemsListTheStepsOnTheOpenedPage`, `SensorPhoneSetupStepsTest.everyShownItemNamesItsSteps`. Confirmed on the A15 (Nov29, Hebrew One UI): the Sensor's microphone question lists `While using the app` first, the Do not disturb question has `Allow`, the `Notification categories` page is the last row of the notification page and lists switches (only once the app's notifications are on). Unverified on a phone: the Sleeping apps `Remove` selection (on the A15, ISSUE-NOV29.36-O178).
*   **256.3 Only what the Monitor declares (Nov29.36, ISSUE-NOV29.35-O175):** the Monitor declares neither background location nor `SYSTEM_ALERT_WINDOW`, so item 1 asks for `Allow only while using the app` (the A15's Location page offers only that, `Ask every time` and `Don't allow`) and there is no Appear on Top item; `MonitorSetupScreenTest.noButtonOpensTheOverlayList`, `SetupNavigationTest` (no `Allow all the time`, no `Open Appear on Top`; 10 tests passed on the A15).
*   **256.4 Allow all the time (Nov29.40, ISSUE-NOV29.36-O176):** item 1 `Allow All the Time` asks for background location after a first grant (the `Location permission` page opens), else opens App info; steps `2. Choose 'Allow all the time'.`, no `Allow only while using the app`; `MonitorSetupScreenTest.locationAsksForAllTheTimeAfterAFirstGrant`, `locationOpensAppInfoWithoutAFirstGrantOrOnceGranted`, `SetupNavigationTest` (10 passed on the A15). S21FE (release Nov29.40, 2026-11-29): the button opened the Location permission page, `Allow all the time` chosen; the update start before it logged `location type: false`, the next opening `true`.
*   **256.5 Keep when unused, Samsung sleeping apps (Nov29.45, ISSUE-NOV29.36-O177):** the Monitor's Phone Setup shows `Keep the Monitor When Unused` (Android 11+, opens App info) and `Samsung 'Never sleeping apps'` (Samsung only, opens the Samsung Battery page), after Battery Unrestricted, items numbered in order; `MonitorSetupItemsTest`, `SetupNavigationTest` (10 passed on the A15). Device: on the S21FE tap both buttons and check the pages match the steps.
*   **256.6 Unrestricted apps missing from Never sleeping apps (Nov29.46, ISSUE-NOV29.36-O178):** on the A15 the `+` picker of Never sleeping apps leaves an Unrestricted app out (GPS Sensor appeared once set to Optimized, then was restored); step 3 of both apps' Samsung item now says a missing app is already Unrestricted; step 4's path (Deep sleeping apps, three dots, `Remove`, a selection screen with `Remove` at the top) was read on the A15. `SensorPhoneSetupStepsTest` (1) and `SetupNavigationTest` (10) passed on the A15.
*   **256.1 Device (S21FE Monitor, check its foreground app first):** open Setup, PHONE (title `Phone Setup`, no red test button), and tap each button; check that the item's steps can be done on the screen it opens. Expected: 1 `Open App Info`: the Monitor's App info (Permissions > Location); 2 `Allow Unrestricted`: the dialog `Let app always run in background?` (none if already allowed; App info > Battery shows `Unrestricted` after Allow); 3 `Open Notification Settings`: the Monitor's notification page; 4 `Open Do Not Disturb Access`: the Do not disturb permission list with GPS Monitor; 5 `Open Full-Screen Setting` (Android 14+): the Monitor's `Full screen notifications` switch; 6 `Open Map`: the map in home point editing. Back returns to Phone Setup each time; note any step wording that differs on the S21FE's One UI.

## Chapter 257 - Knocks Are No Lift, Debounced MOVING (Nov25.25)
**Status: P** - 257.1 passed on the A15 with Nov25.25 after two failed runs during the work (a knock of 4.78 g gave 79 cm with the median alone, one of 2.46 g 48 cm with the speed rule; with the 1 g knock limit four knocks of 1.7 to 4.6 g gave no lift); 257.2 passed (picked up from the seat: `about 35 cm up`); 257.3 pending (ISSUE-NOV25.23-O154, ISSUE-NOV25.25-O162)
*   **257.1 Knocks (A15 Sensor under the chair cushion, armed):** firm knocks on the chair's frame, as in Nov25.23 (jolts 1.2 g and more), raise no `Lift alert`; `adb logcat -s REV_Motion:*` shows `Lift not confirmed: a knock of N g voided the integration` (or `up to N cm`), not `accelerometer, about N cm up`.
*   **257.2 Pickup:** the resting, armed A15 picked up and held 30 cm or more higher still raises `Lift alert: accelerometer, about N cm up`; a quick snatch too.
*   **257.3 MOVING:** the resting Sensor's menu bar keeps `STATIONARY` for 10 minutes (it often flipped to MOVING before); walking with it shows `MOVING` after about 8 to 10 s, `STATIONARY` again about 10 s after stopping, and the Sensor's `Sampling Updated` line shows `moving: true` while walking. With a Monitor paired, its menu bar follows within a few seconds.

## Chapter 258 - Sitting Period (Nov26.3)
**Status: A / H / L** - 258.1 passed (unit tests); 258.2 passed on the A15 under the chair cushion (sit 15:11:49 `Sit alert (checking)`, `Sit confirmed` 12 s later, stand-up 15:13:31, `Sit ended: seated 2 min (15:11 to 15:13)` at 15:15:31); 258.3 pending (a person); 258.4 waits for the relay (O133) (ISSUE-NOV25.23-O155)
*   **258.1 Unit:** `StillnessMeterTest`; `MotionSentinelTest`: a movement within 1 min confirms, none leaves it unconfirmed and the period open, a stand-up and 2 quiet minutes end it at the stand-up, a movement after the stand-up keeps it, 15 quiet minutes end it at the last movement, a sit's own vibration is dropped (not with sit off), only blows over 1 g count as vibration inside it, the accelerometer lift is only noted, a new resting position 5 degrees away alarms.
*   **258.2 Device (A15 under the chair cushion, a person):** sit, move naturally for 1.5 min, stand up and leave 2.5 min: `REV_Event` `Sit alert (checking): ...`, `Sit confirmed: ...` or `Sit unconfirmed: ...` within about 1 min, `REV_Motion` `Stand-up in the sitting period`, then `Sit ended: seated N min (HH:mm to HH:mm)` 2 min after the stand-up; the next sit alerts again.
*   **258.3 Inside the period (a person):** seated, shift, lean, stand up and sit again within a minute: no new `Sit alert` and no `Vibration alert` (`Sit inside the sitting period, no new alert` notes); a still sitter for 15 min ends it with `Sit ended: no movement for 15 min`.
*   **258.4 Two phones:** with the relay back and a Monitor paired to `T`: the Monitor's Events list the Sensor's `Sit confirmed` or `Sit unconfirmed` and `Sit ended` lines (INFO, no siren) after `Tracker sit detected`.

## Chapter 259 - Seat Placements (Nov26.4)
**Status: A / P** - 259.1 passed (unit tests); 259.2 passed 2026-11-27 on the S21FE with release Monitor Nov26.28, large font (`hidden with sit off` not checked; landscape cut the dialog's type list, ISSUE-NOV26.29-O165: fixed in Nov27.1, the dialog scrolls to Sofa and Car seat, passed 2026-11-27 on the S21FE); 259.3 waits for the relay (O133) (ISSUE-NOV26.0-O163 part 1)
*   **259.1 Unit:** `SeatPlacementTest` (one chair by default and from older settings, an added placement becomes active and is the Sensor's, a changed active placement is a new Sensor revision, names trimmed, at most 24 characters and unique, the last one stays, ids never reused); `SensorBehaviourWireTest` (no or an unknown placement from an older Monitor: the default chair); `SensorBehaviourStoreTest` (`Sit: On, placement Driver (car seat)`).
*   **259.2 Device (a Monitor, the S21FE's large font):** Setup, ALERTS: under `Sit / Seat Occupied Sensor` the gold `Placement: Chair ›` (hidden with sit off); it opens SEAT PLACEMENT; ADD PLACEMENT `Driver`, `Car seat`: it is listed, highlighted `in use`, and the link reads `Placement: Driver (car seat) ›`; tap Chair: active again; EDIT renames, a used name or an empty one keeps Save off; DELETE asks first and is not offered for the last placement; Back returns to ALERTS, and a rotation keeps an open dialog.
*   **259.3 Two phones:** with the relay back and the Monitor paired to `T`: after a placement change the Sensor's DETECTION SETTINGS show `Sit: On, placement Driver (car seat)` and its Events `Detection settings applied (rev ...)` with that line.

## Chapter 263 - After-Drive Question (Nov26.28)
**Status: A / P** - 263.1 passed (unit tests); 263.2 waits for the relay (O133) and a drive with the Sensor (ISSUE-NOV26.0-O163 part 1)
*   **263.1 Unit:** `DriveWatchTest` (2 min at 54 km/h then 5 min within 50 m ends a drive once; a 2-min red light does not; a lost GPS repeating the last fast fix still parks; a resting phone's speed spikes, 25 km/h and fixes without a speed are no drive; 4 fast fixes, or 5 with a 5-min pause, are not; an older fix is ignored; asked only without a car seat in use, and the texts); `DriveQuestionTest` (the paired Sensor's drive ends once; another tracker's rows, rows without a fix, a drive while unpaired or paired to another Sensor are not asked).
*   **263.2 Two phones (relay back, Sensor `T` in a car, the Monitor paired, Chair in use):** drive over 30 km/h for 1 km or more and park; about 5 min after parking the Monitor shows `Sensor seems to be in a car: switch placement?` with `parked since HH:mm` and `In use: Chair` (with the Monitor in the background too, shown on opening), and its Events `Sensor seems to be in a car: parked since ...`; `Use Driver` switches (the Sensor's DETECTION SETTINGS `Sit: On, placement Driver (car seat)`), SEAT PLACEMENT opens that screen and Back returns to the map, KEEP leaves Chair. With a car seat in use, a drive asks nothing; nothing ever switches by itself.

## Chapter 264 - Own Trail In The Background (Nov27.4)
**Status: P** - pending (ISSUE-NOV27.2-O170): no automated test can see Android's background location limit, which an instrumented run (a foreground process) never meets
*   **264.1 Device (the S21FE Monitor, paired, location `Allow all the time` or `While using`):** open the Monitor, then press Home and turn the screen off for 15 min, carrying the phone on a walk of 200 m or more (a resting phone gets few fixes: they wait for 10 m of movement). Pass: `adb shell dumpsys location` lists `com.jd.app.monitor` with an interval of 10 s while in the background (Nov27.2 saw `@+10m0s` before the fix), `dumpsys activity services com.jd.app.monitor` shows the session's `types=0x9` (dataSync and location), and the map's SAVE file holds own rows (`isLocalUser: true`) about every 10 s of walking across the 15 min, not one per 10 min; the map draws the walk. Run after any change to `MonitorSessionService`, `OwnTrailRecorder` or the location permissions, and after an Android update of the S21FE.

## Chapter 265 - Trail Thinning (Nov27.7)
**Status: A / P** - 265.1 passed (unit tests, 6 + 5 instrumented classes on the A15); 265.2 passed (Dec2.15 cleanup, Dec3.5 2-day map, Dec18.0 an outage of 32 h 50 min on the A15: the whole hole requested from the S21FE Monitor, its 24 h graphs continuous); without contact the Sensor's mark does not move (ISSUE-NOV27.1-O168); its 2-day map draws by time since Dec3.1 (ISSUE-DEC3.1-O196)
*   **265.1 Automated:** `TrailThinningTest` (last day whole; 1 to 7 days a row a minute or 20 m; 7 to 31 days 10 min or 50 m; older deleted but the newest row; alarm and jump rows and their minute, NO_FIX run ends and line-break ends kept; idempotent; same line pieces); `TrailThinMarkTest` (the mark, its guard, `isBackfilling`, the Monitor's `trailSegments` after thinning); `TrailThinningDeviceTest` (thinned holes not requested, a new hole is; an outage hole stops the mark; no contact, no mark; late backfill kept, then thinned; the gap query; the own trail).
*   **265.2 Two phones (relay back, the S21FE Monitor paired to `T` for 2 days or more):** `adb logcat -s REV_Pruning:* REV_Backfill:*` shows `Trail cleanup finished. Rows removed: N` every 15 min with N above 0 once rows are a day old, and no `Requested` line for rows older than a day after a Monitor restart; the map's trail of 2 days ago draws without new breaks. After a relay outage longer than a day, its hole is still requested (`Requested a to b`) before the mark moves on.

## Chapter 266 - Noise And Light Limit Lines (Nov27.8)
**Status: A / P** - 266.1 passed (unit tests); 266.2 on the A15 (Nov30.1, Sensor up 1 h 25 min): Light passed (dashed Limit about 4 times the background, three scale labels); Noise's dashed Limit lay near -40 dBFS with many peaks above it: to be checked against the expected 30 dB over the background peaks; the noise-off step waits for the relay; the S21FE's large font not seen (ISSUE-NOV25.22-O144)
*   **266.1 Unit tests:** `GraphsTest`, `AcousticDetectorTest`, `LightDetectorTest`, `SensorGraphsTest`.
*   **266.2 A15 (Sensor Nov27.8, noise and light on):** after an hour, the Sensor's Graphs (Hour) show a dashed `Limit` line in Noise (about 30 dB above the background peaks at the middle slider) and in Light (4 times the background, at least 20 lx more); switching noise off on the Monitor ends the Noise limit line from the next minute. Every panel's scale shows three values: top, middle (at the middle grid line) and bottom; with the S21FE's large font the three labels do not overlap.

## Chapter 267 - Connection Strip (Nov27.9)
**Status: A / P** - 267.1 passed (unit tests); 267.2 waits for the relay (O133) (ISSUE-NOV25.22-O146)
*   **267.1 Unit tests:** `GraphsTest` (connected only with both links up all the point and no rows missing; unknown without the Monitor's sample or after the newest Sensor sample; a missing Sensor sample before it is not connected; summary; none on the Sensor's screen).
*   **267.2 Two phones (relay back, both on Nov27.9):** the Monitor's Graphs (Hour) show `Monitor - Sensor connection` above the sections: green while both are online; the Sensor in airplane mode for 3 minutes turns those minutes red once it is back and its samples arrive; the newest minutes stay empty until the Sensor's sample of them arrives. The Sensor's own Graphs show no strip.

## Chapter 268 - Monitor Setup Identity Group (Nov27.30)
**Status: A / P** - 268.1 passed (3 instrumented classes on the A15); 268.2 passed on the S21FE (Nov29.34: layout and Back; Dec15.1: a tap on the strip beside the dialog closes it) (ISSUE-NOV25.25-O157)
*   **268.1 Automated:** `UnpairConfirmationTest` (no Close, Back closes; Monitor ID, Sensor ID and Relay URL each with one action, two EDIT and one UNPAIR; the relay URL edits in place, Cancel keeps it, Save hands it over; UNPAIR still asks), `SetupNavigationTest`, `TextFitTest` (UNPAIR reachable at font scale 2).
*   **268.2 S21FE (Monitor Nov27.30, its large font):** the Setup dialog shows no Close button; the three lines sit in one framed group with a background, each action button at the line's end; the Relay URL wraps beside its EDIT without pushing it out; a tap outside and Back both close the dialog.

## Chapter 269 - HUD Columns (Nov29.1)
**Status: A / P** - 269.1 passed (unit tests, 2 instrumented classes on the A15); 269.2 passed on the S21FE (Nov29.34, Sensor line `--`) (ISSUE-NOV25.25-O158)
*   **269.1 Automated:** `HudStateTest` (cell texts make the telemetry text; usual values fit their templates; LEDs in fixed slots), `HudLayoutAuditTest.monitorAndSensorFieldsStandInColumns` (333 dp, font scale 1.3: GPS, ID, battery, temperature, accuracy, age and speed at the same position in both lines, the Sensor's all `--`), `TextFitTest` (each cell whole).
*   **269.2 S21FE (Monitor Nov29.1, its large font):** the two HUD lines form columns: the Sensor's GPS under the Monitor's GPS, the battery `%`, `°`, `m`, `s` and the speeds under each other, also while the Sensor's line is gray or `--`; nothing cut; the telemetry font is not smaller than before.

## Chapter 270 - Sequence After A Fresh Install (Nov29.5)
**Status: A / P** - 270.1 passed; 270.2 passed by the logs (Dec15.8: release Sensor freshly installed on the A15 starts at `Next seq: 301412665` after the old Sensor's 301139356; the S21FE Monitor asks once `Requested 301139358 to 301412680`, no repeat, rows continue) (ISSUE-NOV5.2-O16)
*   **270.1 Automated:** `SequenceStartTest` (a fresh buffer starts at the clock floor, above any earlier install's numbers; a buffer with numbers continues them; an imported floor still wins). On the A15 an update kept `Next seq: 3095800`.
*   **270.2 A15 with a Monitor (user present):** uninstall the Sensor, install it, pair it again without a settings import; its log shows `Next seq:` near `(now - 2026-01-01) / 100 ms` (about 287 million at Nov29); the Monitor keeps its older rows, asks once for the skipped range and then shows no missing rows.

## Chapter 271 - Sit Alarm With Its End (Nov29.6)
**Status: A / P** - 271.1 passed; 271.2 passed on the A15 (Nov30.1: `Sit ended: seated 1 min (10:46 to 10:48)`, `seated 89240 ms, ended 121817 ms ago`); 271.3 waits for the relay (ISSUE-NOV29.4-O173)
*   **271.1 Automated:** `SeatedRowsTest`, `MotionSentinelTest.isSeatedFollowsThePeriodAndTurnsFalseOnlyAfterItsEnd`, `LocationRowWireTest.theSittingPeriodTravelsOnLiveRowsOnly`, `MotionAlarmTest` (the sit holds through the period), `MonitorEventsTest` (the end's length and time, the summary). On the A15 the debug Sensor Nov29.6 runs and sends rows.
*   **271.2 A15 under the cushion (user present):** stream `REV_Motion`; sit about 1 min, moving a little, stand up, leave the chair empty 2.5 min. The log shows `Sit ended: seated 1 min` and then `Sitting period end sent on row N: seated ~60000 ms, ended ~120000 ms ago`.
*   **271.3 With the S21FE Monitor and the relay:** the same sit raises `Tracker sit detected`; acknowledged while seated it stays quiet; after standing up the Events show under All `Ended: Tracker sit detected, for 1 min ...` dated to the stand-up, and under Alarms `ended hh:mm after 1 min ..., acknowledged hh:mm`.

## Chapter 272 - Alert Style Per Alarm Group (Nov29.8)
**Status: A / P** - 272.1 passed; 272.2 passed on the S21FE with the A15 and the relay (layout Nov29.34; Dec3.6: tilt `audible false`, power loss beside the unacknowledged tilt `audible true` in a fresh episode, TEST SIREN AUDIO `audible true`) (ISSUE-NOV22.10-O138, ISSUE-DEC3.6-O199)
*   **272.1 Automated:** `SirenSoundTest` (default styles sound as before; each group takes its own style; a quiet group never mutes a louder one pending with it; a group without sound or vibration raises no siren; styles survive the settings file, older files get the defaults). `SirenEpisodeTest` (O199: a newly raised or re-raised alarm starts a fresh 30 s episode, also beside unacknowledged ones; the episode ends when nothing is pending).
*   **272.2 S21FE Monitor (large font):** SIREN & AUDIO SETUP shows STATE ALARMS and EVENT ALARMS, each with Sound, Vibration and a volume share, nothing cut. With the shared vibration on, set EVENT ALARMS to Sound off: a tilt only vibrates (`Siren started: ... audible false`); a power disconnect while the tilt is still unacknowledged starts a fresh siren (`audible true`); TEST SIREN AUDIO still sounds.

## Chapter 273 - Fewer Rows While Nobody Watches (Nov29.9)
**Status: A / P** - 273.1 passed; 273.2 waits for the relay (SIMP-NOV22.8-S1)
*   **273.1 Automated:** `UnwatchedRowPacingTest` (every row while a Monitor watches or the relay is offline, one per 10 s otherwise, alarm rows always), `BackfillLedgerTest` (holes a few rows apart are requested as one; rows still missing after a merged answer are not counted open).
*   **273.2 A15 Sensor and S21FE Monitor with the relay:** with the Monitor's relay link down (airplane mode) for 3 min, the relay log shows the Sensor's rows about every 10 s; with the link back the rows come every second again, the Monitor's Backfill log shows one or a few requests (not one per hole), and the trail of those 3 min is complete.

## Chapter 274 - Monitor Restart After A Reboot (Nov29.30)
**Status: A / P** - 274.1 passed; 274.2 update part passed on the S21FE (Nov29.34: `App update while paired`, `remoteMessaging` type); the reboot part passed on the S21FE (Dec15.1: the session back 1 min after boot without opening the app, the reboot's rows backfilled by the relay) (ISSUE-NOV27.30-O172); 274.3 passed on the A15 (Nov29.40, ISSUE-NOV29.36-O176)
*   **274.1 Automated:** `MonitorBootReceiverTest` (a paired Monitor starts after a reboot or an update, an unpaired one does not, other broadcasts start nothing), `OwnTrailSessionTest` (on API 34+ the session's base type is `remoteMessaging`, never `dataSync`).
*   **274.2 S21FE Monitor, paired:** reboot the phone and do not open the app; within a minute of unlocking, the session notification is back and `adb logcat -s REV_BootReceiver:* REV_MonitorService:*` shows `System reboot while paired` and `Foreground, location type: ...`; the Sensor's rows arrive on the next opening without a gap. Reinstalling the Monitor (`adb -s R5CRC14PG4F install -r`) starts the session the same way (`App update`).
*   **274.3 Location after a reboot (Nov29.40, ISSUE-NOV29.36-O176):** `OwnTrailSessionTest` (a background start takes location only with `Allow all the time` on API 30+, a screen start with any grant). Device: a paired Monitor with `Allow all the time`, rebooted and never opened, logs `System reboot while paired` and `Foreground, location type: true` (A15, 2026-11-29: both, 1 min after boot); without it `Started in the background without 'Allow all the time'`.

## Chapter 275 - Tamper Suspicion (Nov29.32)
**Status: A / P** - 275.1 passed; 275.2 waits for the relay and both phones (ISSUE-NOV25.9-O140)
*   **275.1 Automated:** `TamperSuspicionTest` (one count per kind in 3 min, held-back repeats, offline only right after evidence, one finding per incident and again on growth, the slider's limits), `TamperAlarmTest` (two kinds raise `Tamper suspected` also with both alarms silent, one kind does not, an acknowledged one returns only on growth, its switch and Global Mute silence it, the evidence line), `TamperWireTest` (`mic` and `held`), and the updated `SensorBehaviourStoreTest`, `SensorServiceStatusTest`, `SensorSetupWarningsTest`, `MotionAlarmTest`.
*   **275.2 A15 Sensor and S21FE Monitor with the relay:** switch the sit and vibration alarms off; the Sensor's DETECTION SETTINGS read `Silent`. Sit on the seat, then knock: no sit or vibration siren, the Events show both as `(silent on the Monitor)` and the Monitor raises `Tamper suspected` with `Tamper evidence within 3 min: sit, vibration`. Acknowledge, knock again: no new siren; then switch the Sensor phone's network off: after about 35 s the forced disconnection and a second `Tamper suspected` (evidence grown). With `Use Microphone` off the Sensor's Microphone line reads `Off (not used by the Monitor)` and no microphone warning shows.

## Chapter 276 - Rows By The Monitor's Screen (Nov29.33)
**Status: A / P** - 276.1 passed; 276.2 waits for the relay and both phones (SIMP-NOV22.8-S2)
*   **276.1 Automated:** `UnwatchedRowPacingTest` (held-back alerts and state changes always go, rows left out with a Monitor in the room are named as paced, not those of an empty room), `MonitorViewersTest` (lease, background, two Monitors, an old Monitor counts as watching), `MonitorViewWireTest` (`monitor_view` with `from`, `pf` on live rows only, views at each change, connection and every 30 s), `PacedSpansTest`; on the A15 `BackfillContentionTest#pacedHolesAreNotRequestedButALostRowsHoleIs`.
*   **276.2 A15 Sensor and S21FE Monitor with the relay:** with the Monitor on screen the Sensor logs `Rows: every row, a Monitor is on screen` and the HUD's row age stays near 1 s; press Home: within a few seconds `Rows: one per 10 s, no Monitor on screen` (`adb logcat -s REV_SensorService:*`), and the Monitor's log shows no `Backfill` request for the paced holes; pull the Sensor's charger while the Monitor is in the background: its alarm comes at once, not after up to 10 s; reopen the Monitor: every row again within a second, the background spell's trail one point per 10 s. Kill the Monitor on screen (`am force-stop`): the Sensor returns to one row per 10 s within 75 s.

## Chapter 277 - A Light Sensor Stuck At 0 lx (Dec1.4)
**Status: PASSED** - 277.1 passed (`LightSaturationTest` 25/25, `CameraLightTest` 8/8, Dec10.1); 277.2 passed 2026-12-10 on the A15 (release Sensor Dec10.0 and Dec10.1, screen off): the camera tells darkness (0.0 lx under a cover, learned, a light alert at 313 lx when uncovered) from a dim room (4 lx: light held), at most one check a minute; a saturation stuck at 0 was not reproduced (full office light 320 lx measured) (ISSUE-DEC1.3-O187)
*   **277.1 Unit:** `LightSaturationTest`: a 0 while the second reading measures nothing (blank frames or none) holds the last light with no time limit and learns no darkness (the A15's 7 min at 19:02, the 0 with no frames at 20:09); a torch that blanks the second reading still alerts; a Sensor starting in the dark learns the dark; `allZeroSecondReadingsAreNoMeasurement` now expects the light held.
*   **277.2 A15 Sensor (debug), the office light:** `adb logcat -s REV_Light:*` shows `Measuring (... sensor range 60000 lx, second reading yes)`; full light, 15 s: `Sensor not measuring (0 lx, no second reading): N lx held`, then lowered: `Sensor measuring again` and no light alarm (passed 2026-12-01 20:51). The light switched off, 15 s: the A15 also gave 0 lx with blank frames, held as light (59 lx), so a light switched on in that dark room raised nothing: open in O187.

## Chapter 278 - Home Radius Panel And Home Area (Dec2.9, Dec2.10)
**Status: PASSED** - 278.1 unit passed; 278.2 passed Dec2.11 (A15 and S21FE, Dec2.10): radius 0 received, one breach at 62 m with accuracy 10 m; the Monitor's "(cleared)" text is ISSUE-DEC2.11-O194 (ISSUE-DEC2.9-O193)
*   **278.1 Unit:** `RadiusInputTest` (any whole metres from 0 up, non-numbers rejected), `HomeZoneTest` (boundary = radius + 6 x accuracy, 15 m when none; radius 0 alarms on leaving; home again 5 m inside).
*   **278.2 Phones (Dec2.10 Sensor on the A15, Monitor on the S21FE):** `am instrument -e class com.jd.app.monitor.HomePointListTest` and `com.jd.app.sensor.GeofenceForensicTest`; on the Monitor: RADIUS button, type 0, SET: the panel shows `RADIUS: 0 m` and the Sensor logs `radius 0 m`; HOME shows only the points. Walk the A15 out of the home area: a breach once beyond radius + 6 x accuracy.

## Chapter 279 - Home-Area Breach As A State Alarm (Dec2.12)
**Status: PENDING** - 279.1 unit passed; 279.2 the walk, on another day (ISSUE-DEC2.11-O194)
*   **279.1 Unit:** `HomeBreachTest` (leaving starts it, home again or no home area ends it, restored after a restart), `HomeBreachWireTest` (`breach` on live rows only), `GeofenceBreachAlarmTest` (held while out, a row without the flag keeps it, raised again 5 min after each acknowledgement with an Events line `, again: still outside the home area`, an older Sensor's breach held until acknowledged).
*   **279.2 Phones (Dec2.12 Sensor on the A15, Monitor on the S21FE):** walk the A15 out of the home area: the Monitor's alarm stays without "(cleared)"; acknowledge it and stay out over 5 min: the siren again, Events `Alarm: Geofence boundary breach, again: still outside the home area`; walk home: the alarm ends at once, Events `Ended: Geofence boundary breach, for N min`, the Sensor's Events `Home again: N m ...`. Optional: restart the Sensor service while out: the alarm goes on.

## Chapter 280 - Trail Span In Hours Or Days, Trails By Checkbox (Dec6.0)
**Status: PASSED** - 280.1 unit passed; 280.2 passed on the A15's Monitor (Dec13.5/Dec13.6), the drawn extent not seen (both phones still); an emptied field now draws All (ISSUE-DEC6.0-O202, ISSUE-DEC13.6-O238)
*   **280.1 Unit:** `MapTrailTest`: a typed 1 to 999 hours or days applies, anything else does not; the choice and both checkboxes survive a restart, the old stored names (`DAYS_7`, `SENSOR`) still load; the button reads `6 h`, `3 d`, `4 d 7 h`.
*   **280.2 Monitor on the S21FE:** SPAN: type 4, Days: the button reads `4 d` and the map draws 4 days; Hours, 103: `4 d 7 h`; the chips 1 h, 6 h, 1 d, 3 d, All apply in one tap; 0 shows `Enter 1 to 999` and keeps the last span; an emptied field selects All (Dec13.6). Uncheck one trail: only the other is drawn; both unchecked: `Nothing to draw`. Restart the Monitor: the choice is kept.

## Chapter 281 - Siren And Red Alert Screen Checkboxes, Switched-Off Alarms Inhibited (Dec6.1)
**Status: PASSED** - 281.1 unit passed; 281.2: the checkboxes and their `Settings:` Events passed on the A15's Monitor (Dec13.6); the rest on 2026-12-19 with release Sensor `A15` and release Monitor Dec19.0 on the S21FE: `Alarm: Tracker light detected (inhibited)` without a red alert, Light on a red alert without siren, screen off a tilt sounds the siren with only the notification, which opens the red screen (a tilt needs 2 s over the limit; the siren needs EVENT ALARMS Sound on) (ISSUE-DEC6.1-O204, O205)
*   **281.1 Unit:** `AlarmScreenStartTest` (Siren off, Red alert screen on, Light off: no red alert, Events `(inhibited)`; every type switched off: none pending; screen off: no pop-up, siren apart), `MonitorAlarmsTest.aSwitchedOffAlarmIsKeptButInhibited`, `MotionAlarmTest`, `TamperAlarmTest`, `LightAlarmTest`, `MonitorEventsTest`.
*   **281.2 Phones (Sensor on the A15, Monitor on the S21FE):** Alerts & Sensors shows the Siren and Red alert screen checkboxes. Siren off, screen on, Ambient Light off: a light on the A15 gives no red alert, Events `Alarm: Tracker light detected (inhibited)`. Light on: a red alert without siren. Screen off, Siren on: a tilt sounds the siren with only the notification; tapping it opens the red screen. Events show `Settings: Siren off` / `Red alert screen off`. Restore Siren on, screen on, Light on.

## Chapter 282 - Jumps By The GPS Speed, The Trail Outside Home In Red (Dec6.4)
**Status: PASSED** - 282.1 unit passed (A15 migration included); 282.2 passed on Dec25.6's drive (`RECORDINGS/drive282_dec25.log`: breach, Home again, the chips, the red trail) and Dec27.6's walk (release Dec27.0, A15 Sensor at 43 % unplugged, S21FE Monitor; `RECORDINGS/walk282_dec27.log`): chase mode on by itself at the breach, the Monitor's On, Off and Automatic taps taken, off at Home again; the trail red from the OUT marker; the header icons, the Graphs' cursor and compact view and the Monitor's own GNSS graphs seen on the S21FE. Open apart: false JUMP markers on the walk (O343); the 5-minute reminder ring not seen (outing under 5 min) (ISSUE-DEC6.4-O208, O209)
*   **282.1 Unit:** `SentinelLogicTest`, `SentinelHindsightTest`, `GeofenceIntegrityTest`, `MovementCheckTest` (the Dec4 drive replayed: no jump; a fake fix away from a still phone: JUMP), `OutsideHomeTrailTest`; on the A15 `TrailMigrationTest` (database 4 to 5 keeps the rows).
*   **282.2 Phones (release Sensor Dec6.4 on the A15, Monitor Dec6.4 on the S21FE):** update the S21FE Monitor: its stored trails are kept. Drive out of the home area with the A15: no JUMP markers along a normal drive; the trail red from the OUT marker until home again; a red ring at each 5-minute reminder (OUT hides them).

## Chapter 283 - Jamming Detector (Dec7.0)
**Status: PENDING** - 283.1 unit passed; 283.2 blocking tests with the user (ISSUE-DEC1.2-O184)
*   **283.1 Unit:** `JammingWatchTest`, `CellLevelTest`, `LocationRowWireTest`, `JammingAlarmTest`, `MonitorAlarmsTest`.
*   **283.2 Phones (Sensor Dec7.0 on the A15 with its SIM, Monitor on the S21FE):** the A15 resting still on Wi-Fi, then put into a shielding box (or a metal tin): within about 20 s a `Jamming suspected: satellites X -> Y dB-Hz, cellular ...` alarm and the `JAMMED?` chip; if Wi-Fi dies too, the Monitor's OFFLINE chip reads `JAMMED?`, and the Sensor's alarm arrives on reconnection. Carried into a garage or a lift: no jamming alarm. Note the dB levels in the events for the thresholds.

## Chapter 284 - Teach Mode On The Monitor (Dec9.1)
**Status: A / P** - 284.1 unit passed; 284.2 partly, 2026-12-10 (Sensor Dec10.2 on the A15 on the chair's frame, Monitor Dec10.2 on the S21FE, no model): sit, stand-up, knock taught (movements 1 to 2.5 s found), `no movement within 5 s`, still seated `10.0 s quiet`, Remove this example, Home logs `teach page closed`; Dec10.2 fixed a sit alarm raised from the rows' `seated` despite the hold (`SeatedRowsTest`). Left: alarms back 15 s after closing (the fixed rule's sitting period did not end after the stand-up: O173), the part with a model (after session 1) (ISSUE-DEC1.6-O188)
*   **284.1 Unit:** `SeatTeachTest` (Dec9.6: the hold's 30 min limit, the heartbeat only while seen), `LiveSeatDecoderTest` (a taught state), `SettingsWireTest`, `SettingsSenderTest`.
*   **284.2 Phones (Sensor Dec9.1 on the A15 on the chair's frame, Monitor Dec9.1):** SEAT PLACEMENT, TEACH on the chair's placement. Sit down and tap `Sit down` meanwhile: about 10 s later `Taught: sit, movement ... s, starting ... the tap` under the answers, and no sit or vibration alarm; stand up with `Stand up`; tap `Knock or bump` with no knock: `no movement within 5 s`; wait still and tap `Sitting still now`: `... s quiet before the tap`. With a model loaded (`push_seat_model.ps1 -Seat empty`): after a taught sit the answer ends `seat set occupied` unless the decoder found it, and `logcat -s REV_SeatTeach` shows each tap. Close the page: a sit after 15 s alarms again. `files/models/seat_teach.jsonl` holds one line per tap. Dec9.6: with the page open, turn the Monitor's screen off (or go Home): `logcat -s REV_SeatTeach` on the Sensor shows `teach page closed`, and a sit 15 s later alarms; screen on again: `teach page open`.

## Chapter 285 - Retraining On The Sensor (Dec9.2)
**Status: PENDING** - 285.1 unit passed; 285.2 on the phones (ISSUE-DEC1.6-O188)
*   **285.1 Unit:** `SeatRetrainingTest`, `SettingsWireTest`, `RecordingEvaluationTest`.
*   **285.2 Phones (Sensor Dec9.2 on the A15 on the chair's frame, Monitor Dec9.2):** after session 1, `push_seat_model.ps1 -Seat empty` (says `N takes pushed`); teach a few sits and knocks (chapter 284), then the teach page's `Retrain from the taught examples`: within a few seconds `Retrained with N taught examples: seat changes right in X/Y takes (Z/Y before)` under the answers (or `Retrain rejected: ...`), `logcat -s REV_SeatRetrain REV_SeatLive` shows it and `model loaded`; note how long the retrain took. `Undo the last retrain`: `Retrain undone`, the model before in use; a second undo redoes. `adb ... --es cmd retrain` answers `retraining` and the same event follows.

## Chapter 286 - Correcting Or Confirming A Span Event (Dec9.3)
**Status: PENDING** - 286.1 unit passed; 286.2 on the phones (ISSUE-DEC1.6-O188)
*   **286.1 Unit:** `SeatVerdictTest`, `SettingsWireTest`, `SettingsSenderTest`.
*   **286.2 Phones (Sensor Dec9.3 on the A15 with a model loaded, Monitor Dec9.3):** knock on the empty seat until a `Seat decoder: sit` event comes (or any span event under All); open its details: `Right` and `Wrong, it was...`. Choose `knock`: `Sensor: Corrected: sit at HH:mm:ss to knock; an example for the next retrain; seat set empty` (seat set only if no sit or stand-up came after it; `logcat -s REV_SeatVerdict REV_SeatLive`), then a real sit is found again. `Right` on another span: `Confirmed: ...`. On the answer's details `Remove this example`, confirm: `Example removed: ...` and the card shows `Example removed`; a second verdict on the same span marks the first answer `Replaced by a later verdict`. On the teach page a `Taught:` answer has `Remove this example` too. `files/models/seat_teach.jsonl` follows (one line per kept example). With a Dec9.2 Sensor nothing answers.

## Chapter 287 - The Seat Decoder In The Graphs (Dec9.4)
**Status: PENDING** - 287.1 unit passed; 287.2 on the phones (ISSUE-DEC1.6-O188)
*   **287.1 Unit:** `GraphsSittingTest`, `GraphHistoryTest`.
*   **287.2 Phones (Sensor Dec9.4 on the A15 with a model loaded, Monitor Dec9.4):** after some sits and stand-ups, Graphs, 1 h: the Sitting panel shows a second strip under the fixed rules' one, grey where the decoder saw an empty seat, green where occupied, red where the phone was moved (move it off its place over 10 s), yellow and orange marks at the decoder's sits and stand-ups; the summary ends `decoder: occupied N% · M sits`. Without a model (`cmd=unload`) the strip and its legend are gone for the new minutes.

## Chapter 288 - The Seat's Background Log (Dec9.7)
**Status: PASSED** - 288.1 unit passed; 288.2 passed 2026-12-10 on the A15 (Sensor Dec10.0 and Dec10.1): 33 minutes pulled across a reinstall, handling minutes the strongest, about 9 KB per 33 min, Sensor CPU 4.1 % (ISSUE-DEC9.7-O227)
*   **288.1 Unit:** `BackgroundLogTest`, `FeatureBufferTest`.
*   **288.2 A15 (Sensor Dec9.7, with or without a model):** after a few minutes `.\TESTS\pull_background.ps1` pulls `files/models/background.jsonl` (one line per minute, `seat` `none` without a model) and writes `RECORDINGS/background.txt` (per-hour table, strongest vibration minutes); a knock or a tap on the table near the phone shows as a strong vibration minute. A new take (`record_demo.ps1`) has the `vibration` column. Cost: the Sensor's CPU in `adb shell dumpsys cpuinfo` not above Dec9.6's; after a day the file is about 300 KB (about 2 MB at a week, older lines pruned).

## Chapter 289 - One Learning System (Dec10.0)
**Status: A / P** - 289.1 unit passed; 289.2 partly, 2026-12-10 on the A15 (Sensor and debug Monitor Dec10.1): SEAT PLACEMENT shows TEACH and EDIT, no LEARN or examples line, TEACH opens; a sit alerts by the fixed rule (`Sit alert (checking)`); the after-drive question's text left, seen with 282.2's drive; the older settings import dropped (user 2026-12-10: no backward compatibility at this stage) (ISSUE-DEC1.6-O188)
*   **289.1 Unit:** `MotionSentinelTest`, `SettingsWireTest`, `SettingsSenderTest`, `SensorSettingsFileTest`, `SensorBehaviourStoreTest`, `DriveWatchTest`.
*   **289.2 Phones (Sensor and Monitor Dec10.0):** SEAT PLACEMENT lists each placement with TEACH, EDIT, DELETE and no LEARN or examples line; a sit on the chair still alerts by the fixed rule (`Sit alert (checking): first move down ...`); the teach page still holds sit and vibration alerts while open. The after-drive question ends `The chosen placement tells the Sensor which seat it is in.`

## Chapter 290 - Teach Fixes, The Seat's Lean, Back-Dated Events (Dec10.3)
**Status: A / P** - 290.1 unit passed; 290.2 partly, 2026-12-14 (release Sensor Dec13.4 on the A15 on the chair, release Monitor Dec13.7 on the S21FE): (1), (3) and (5) passed (an answer taught while the Monitor was offline 3 min shown in its EVENTS after, dated at the tap). Left: (2) needs a seat that tilts the phone over 2.5 deg under a sit (the chair's frame and cushion stayed `5.0 deg, fixed` in three sits); (4) needs a model (after session 1) (ISSUE-DEC10.2-O228, O229, O230, ISSUE-DEC9.6-O219, O221, O223)
*   **290.1 Unit:** `SeatedRestTest`, `MotionSentinelTest`, `SeatTeachTest`, `SeatTeachLatestAnswerTest`, `SeatRetrainingTest`, `SeatVerdictTest`, `SeatPositionTest`, `EventLogTest`, `SensorEventsWireTest`.
*   **290.2 Phones (Sensor and Monitor Dec10.3, the A15 on the chair's frame):** (1) teach page: a tap's answer shows as `Latest answer: ...` under the buttons; two quick `Stand up` taps on one stand-up give one `Taught:` answer. (2) After a taught sit that leans the frame (`logcat -s REV_SeatTeach`: `seated tilt: N deg, learned from M taught examples`), sitting again raises no `new resting position` tilt alarm; the phone moved by hand further than the learned limit while seated still does. (3) `Clear all taught examples`, confirm: `Examples cleared: N deleted; ...`, the earlier answers show `Example cleared with all the others`, `seated tilt: 5.0 deg, fixed`; `cmd=unload` then Undo on the teach page: `Undo refused: no previous model`. (4) With a model whose position the phone has left (`phone moved` once), Retrain: no second `phone moved` event. (5) Monitor offline (airplane mode, Wi-Fi off) for a few minutes while a seat span or a taught answer is recorded on the Sensor, then online: the event appears in the Monitor's list (`REV_MonitorService` `Sensor events missed: asked for those after ...`).

## Chapter 291 - Phone Setup Live Status On Both Pages (Dec11.0)
**Status: PASSED** - 291.1 unit passed; 291.2 (2) passed on the A15 (read-only part with Sensor Dec11.0; refusal cases with Sensor Dec13.4: location refused for good shows the Permissions Required screen, whose button opens App info (O236); Allow All the Time opens the Location page; the microphone refused twice opens App info right after the second refusal); 291.2 (1) and (3) passed for the Monitor's page on the A15 (Dec13.5, O237 frame F2: every status as Android's setting, DND, full-screen and a notification category flipped and shown after Back; two Samsung names corrected: `Manage app if unused`, `Never auto sleeping apps`); 291.2 (1) and (3) passed for the Monitor's page on the S21FE (Dec14.1, frame F4, release Monitor Dec13.7, Android 16 in Hebrew, over adb with the user's consent: all nine statuses as Android's settings; DND, full-screen, appear on top, battery, keep when unused and a notification category each made Missing, its button opened the page its steps name, the steps made it Done; the Samsung button opens Samsung Battery with the three lists; location not revoked, which restarts the app); two texts corrected: Android 16's battery question `Stop optimizing battery usage?`, and appear on top opens a list (`Scroll to 'GPS Monitor'`) (ISSUE-DEC13.5-O237 frame F4, formerly O210)
*   **291.1 Unit:** `SetupStatusTest`, `MonitorSetupItemsTest`, `MonitorSetupScreenTest`, `SensorPhoneSetupTest`, `SensorSetupReportTest`.
*   **291.2 Phones (Monitor Dec11.0 on the S21FE, Sensor Dec11.0 on the A15):** (1) Monitor page: each item shows Done, Missing or Check yourself (Samsung lists), matching Android's own setting; a Done item has no button except Home Points; turn one notification category off: Notifications shows Missing, back on: Done after Back. (2) Sensor page: the same; with location set to `Don't allow`, `Allow All the Time` opens App info; the microphone refused twice in its question: the next tap opens App info. (3) Each item's steps match the page its button opens; texts corrected where they do not.

## Chapter 292 - The Seat Decoder Drives The Sit Alarm (Dec11.3)
**Status: PENDING** - 292.1 unit passed; 292.2 after session 1, with its model pushed (ISSUE-DEC1.6-O188, ISSUE-DEC11.3-O231)
*   **292.1 Unit:** `SeatAlarmJudgeTest`, `MotionSentinelTest`, `LiveSeatDecoderTest`.
*   **292.2 Phones (Sensor Dec11.3 on the A15 on the chair's frame with session 1's model, `-Seat empty`; the Monitor paired):** `adb logcat -s REV_SeatAlarm REV_SeatLive`. (1) A normal sit: `Sit alert waits for the seat decoder`, then the Monitor's sit alarm about 1 to 2 s after (`...; the seat decoder agrees`) or about 6 s after (`...; the seat decoder: sit`). (2) Three knocks on the empty chair: no sit alarm; a fixed sit among them shows `Sit not alarmed: the seat decoder found knock` in the Events. (3) The stand-up ends the sitting period (`Sit ended: seated ...` dated to it) with no 2 min wait. (4) A very gentle sit the fixed rule misses: `Sit alert (checking): seat decoder: sit ...`. (5) The phone moved off its place: a sit alarms by the fixed rule at once again.

## Chapter 293 - Disconnection Kept Through The Monitor's Own Blink, Repeated Like A Breach (Dec13.0)
**Status: PASSED** - 293.1 unit passed; 293.2 (1) to (4) passed with release Monitor Dec13.7 on the S21FE and Sensor Dec13.4 on the A15 (Dec14.0, over adb, the Siren box unchecked: every alarm line `(silent)`); a repeat comes 5 min after each acknowledgement, none while one is unacknowledged; the siren part passed in Dec14.1 (Siren box checked: the repeat sounded on the alarm stream for 30 s, none after the A15 came back); the earlier alarms only vibrated, by the S21FE's settings: the groups' Sound off, then the siren on the notification stream at volume 0 without `Override System Do Not Disturb / Silent Mode` (ISSUE-DEC13.0-O232)
*   **293.1 Unit:** `MonitorLinkBackTest`, `ForcedDisconnectionTest`.
*   **293.2 Phones (Monitor Dec13.0 on the S21FE, Siren box checked; Sensor on the A15):** (1) A15 airplane mode and Wi-Fi off: `Tracker disconnected by force` at once; acknowledge it. (2) Lock the S21FE for over 10 min, then wake it: no `ended` and no new alarm line at the wake. (3) 5 min after the acknowledgement, and every 5 min: `Alarm: Tracker disconnected by force, again: still disconnected` with the siren. (4) A15 back on: the alarm ends, no further repeat.

## Chapter 294 - Old Positions Gray On The Map, With When Last Seen (Dec13.1)
**Status: PASSED** (Dec13.3) - 294.1 unit and icon tests; 294.2 (1) to (5) on the A15 with Monitor Dec13.2 (the Sensor cut by chain3, the Monitor force-stopped for (3), location off for (5): its dot under the Sensor's, the label seen) (ISSUE-DEC13.1-O233)
*   **294.1 Unit and icon:** `MarkerFreshnessTest`; `DeviceMarkerIconTest` on the A15.
*   **294.2 Phones (Monitor Dec13.1, the Sensor paired):** (1) The Sensor running: its dot green, no label. (2) Stop the Sensor (or airplane mode on its phone): about 35 s later, when TRK turns gray, its dot gray with `Last seen 1 min ago` under it, counting up each minute; the dot still on its last position. (3) Close and reopen the Monitor while the Sensor is off: still gray, the label counts from the Sensor's last row. (4) The Sensor back: the dot green again, the label gone. (5) The Monitor indoors without satellites for 2 min (GPS LED gray): its own dot gray with `Last GPS fix N min ago`; outdoors again: back to its color.

## Chapter 295 - The Monitor Purple, The Map Buttons Regrouped (Dec16.4)
**Status: PASSED** (Dec16.6) - 295.1 unit; 295.2 passed on the S21FE with release Monitor Dec16.5 (the two button groups, the HOME editor above the rows, the version name level with the scale and below the buttons after Dec16.5's fix (`MapVersionLabelLayoutTest`), the purple on the map, Graphs and Events), and Dec16.6 (RADIUS' editor and DAYS' bar above the rows and back at the bottom with the gear closed, their words whole after Dec16.6's fix (`MapBottomPanelLayoutTest`)); the launcher icon stays the full tractor photo, its purple background hidden (user decision 2026-12-16)
*   **295.1 Unit:** `DeviceColorsTest` (the Monitor purple, the old purples orange-brown); `MapButtonLayoutTest`: zoom and centering in the upper rows; HOME, RADIUS, FENCE, JUMPS, OUTS in one row, just above SPAN, DAYS, LOAD, SAVE, CLEAR, the bottom row; no upper row wider than 2, no lower row wider than 5.
*   **295.2 Monitor on a phone:** open the map's gear: IN/OUT and SENSOR/LOCAL at the left middle; at the bottom left two rows of five, HOME RADIUS FENCE JUMPS OUTS above SPAN DAYS LOAD SAVE CLEAR, the lower row just above the version name and clear of the scale bar, all five fit the width; HOME and RADIUS open their editors above the two rows, and DAYS' bar shows above them too; with the gear closed the editors and the bar return to the bottom. The colors of 229.2.

## Chapter 296 - Short Graph Periods, Settings Folder, Each App's Wrench (Dec16.6)
**Status: PASSED** (Dec17.3) - 296.1 unit; 296.2 passed on the S21FE with release Monitor Dec17.2 (1 min and 6 min only Noise and Light, 1 h all back; EXPORT `M-Dec17-0938.json` with the whole toast `Settings saved in GPS-Tracker/Settings` (O141); IMPORT's picker opened in `Settings`); 296.3 passed on the Redmi as `Xi` with release Sensor Dec17.2 (the wrench green, EXPORT `S-Dec17-0941.json` with the same whole toast, 1 min only Noise and Light) (ISSUE-DEC16.6-O247, O248, O249)
*   **296.1 Unit:** `GraphsSittingTest` (a short period shows only the panels with a point a second); `MonitorSettingsFileTest` (the name `M-Dec15-1423.json`, the `Settings` folder).
*   **296.2 Monitor on a phone (release Dec16.6 on the S21FE):** (1) Graphs, 1 min and 6 min: only Noise and Light, no connection strip, Sitting, Distance from home or other panels; 1 h: all back. (2) Setup, EXPORT: the toast names `Download/GPS-Tracker/Settings/M-<day>-<time>.json`; IMPORT opens the picker in `Settings`.
*   **296.3 Sensor on a phone (release Dec16.6 on the A15):** the Setup wrench green; EXPORT writes `Download/GPS-Tracker/Settings/S-<day>-<time>.json`; the Graphs' 1 min as in 296.2 (1).

## Chapter 297 - The Sensor on the Redmi Note 9, MIUI's Phone Setup (Dec16.7)
**Status: PASSED** (Dec17.0) - 297.1 unit; 297.2 on the Redmi (Dec16.7); 297.3 the night of 2026-12-16 to 17: the same Sensor process from 23:35 to 07:24, 3 882 rows (one per 7.7 s), the battery exemption and Autostart kept; the S21FE Monitor: no silence notice, two relay reconnects of 2 to 3 s (ISSUE-NOV6.0-O26, ISSUE-DEC13.5-O237 F5)
*   **297.1 Unit:** `SensorPhoneSetupTest` (the Xiaomi item list, Autostart missing or unreadable, MIUI's steps, Samsung's unchanged); `SetupStatusTest` (Xiaomi names, the shared MIUI steps, the Autostart app-op modes, the status read again after each return).
*   **297.2 Redmi (release Sensor Dec16.7, `Xi`):** `SensorPhoneSetupStepsTest` by `am instrument`; each item's status against Android (`dumpsys package`, `deviceidle whitelist`, `cmd appops get`) and each button's page; Autostart off by App info, reboot: the Sensor stays off (with notification access on it starts).
*   **297.3 Overnight:** the Redmi with the screen off overnight, the S21FE Monitor on `Xi`: the same Sensor process in the morning, rows continuing, no silence notice.

## Chapter 298 - The Graphs' Lift Panel, The Hebrew Power Chip (Dec27.0)
**Status: A / L** - 298.1 passed (1701 unit tests); 298.2 partly: the A15's Monitor on `X` showed `Lift (cm) · Newest 0`, the 20 cm limit and the key; the release cold starts clean (ISSUE-DEC26.0-O326)
*   **298.1 Unit:** `MotionSentinelTest` (`liftHeightFollowsTheIntegration`), `GraphsTest`, `GraphHistoryTest` (`ExtremeTracker`), `SensorGraphsTest`, `GraphsSittingTest`, `GraphWindowTest`, `HebrewPowerChipWordingTest`.
*   **298.2 Two phones:** lift the resting Sensor 30 cm and hold it: the Monitor's Lift panel shows about +30 at that minute (and second in 1 min / 6 min) with the Lift alert band; set down lower: below 0. On the S21FE (Dec27.0, Hebrew): the panel titled הרמה and, with the Sensor's charger pulled, the chip חשמל מנותק.

---
**Active Testing Chapters: 281 of 298**
*Since Nov23.6-docs a new chapter is written only for a check that needs a person, a device or two phones and is still pending (Rule 15); unit tests are named in the commit message.*
*Chapters 10, 47, 71, 78, 80, 84, 89, 92, 94, 117, 150, 158, 160, 260, 261, 262 and items 2.1, 2.2, 8.3, 26.2, 26.3 are retired; see [RETIRED_CHAPTERS.md](RETIRED_CHAPTERS.md). Chapter numbers are not reused.*

*(Procedure exhaustive for all SOT Rules and Hardening Baselines)*




