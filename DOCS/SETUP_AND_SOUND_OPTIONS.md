# Setup & Sound Options Specification (vNov12.3)

This document details the revived setup, maintenance, phone capability guides, and sound/audio configuration overlays available across the Sensor (`AdminActivity`) and Monitor (`MonitorActivity`) applications.

## 1. Maintenance & Clean Setup (`CleanSetupOverlay`)
Accessible via configuration settings in both applications, `CleanSetupOverlay` provides administrators and operators with tools to maintain device state and clean local storage:
- **Clear Home Points & Geofence**: Removes all defined geofence home points (Monitor only: shown only when the app passes the action, Nov12.3). The tracker receives the empty geofence; alarm settings stay unchanged (Nov8.13, ISSUE-NOV8.13-O54).
- **Reset Operational Statistics**: Resets telemetry counters, distance metrics, and packet transmission logs.
- **Trigger Full System Re-Initialization**: Resets internal database repositories and restarts foreground engine workers.

## 2. Phone Setup Guide
**Sensor** (`SensorPhoneSetupOverlay`, Nov12.5, ISSUE-NOV10.8-O81): its own page, opened from Settings or the console's `PHONE SETUP: N MISSING` line. Items, each with live status (Done, Missing, Check yourself) and a button only while missing: precise location; location 'Allow all the time' (Android 10+); microphone; notifications; battery 'Unrestricted' (one-tap system dialog); 'Pause app activity if unused' off (Android 11+); Samsung 'Never auto sleeping apps' (Samsung only, not readable by apps); notification access (optional).

**Monitor** (`PhoneSetupOverlay`) guides users through essential device-specific permissions, hardware hardening, and background execution requirements:
- **Device Identification**: Automatically detects and displays device manufacturer and model (e.g., Samsung A15 budget tier vs Samsung S21FE flagship).
- Title `Phone Setup`; each item names the exact steps on the screen its button opens (`MonitorSetupScreen`, ISSUE-NOV25.25-O159), and a phone without that screen gets the Monitor's App info.
- **Location**: App info > Permissions > Location > 'Allow only while using the app', and 'Use precise location'. The Monitor declares no background location (ISSUE-NOV29.35-O175).
- **Battery Unrestricted**: the system's one-tap dialog for this app (Allow = Unrestricted).
- **Do Not Disturb Access**: the system list (Android shows no per-app page); tap GPS Monitor. No Appear on Top item since Nov29.36: the Monitor does not declare `SYSTEM_ALERT_WINDOW`; its alarm screen opens by a full-screen notification.
- **Notifications**: the Monitor's own notification page. **Full-Screen Alarms** (Android 14+): its own switch.
- Home Points item (`Open Map` opens the home point editor). The siren test is on the SIREN screen only.
- Removed in Nov12.3 (ISSUE-NOV10.8-O76): Exact Alarms (none used), `Refresh Status` and `Diagnostics` (did nothing).

## 3. Alarming & Audio Setup (`AlarmSoundOverlay` & `AlertManagementOverlay`)
- **Alarm Sound Overlay**: Configure siren wave types (`Siren`, `Chimes`, `Pulse`), test audio output in real-time, configure haptic vibration, override Silent/Do Not Disturb, force maximum volume, and adjust custom app volume mode.
- **Alert Management Overlay**: Granular user controls for all active violation categories (communication, geofence, device health, storage, and sentinel motion sensors) with `ALL ON` and `RESET ALL` bulk actions and master Global Mute.
