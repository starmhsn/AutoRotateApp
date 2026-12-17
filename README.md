# Auto-Rotate Fix

An Android app that **fixes broken auto-rotate** — no factory reset / formatting required. It reads the accelerometer directly and controls screen rotation itself, so your phone keeps rotating correctly even when the system auto-rotate service is broken.

> ✅ Tested on **Samsung Galaxy S24 Ultra — One UI 9** (Android 17 / SDK 37). Works on other Android 7.0+ devices as well.

## The Problem

On some Samsung/One UI devices, the system auto-rotate stops working: the `auto_rotation` virtual sensor (type 27) never activates because no system service is requesting accelerometer data. The usual "fixes" suggest a factory reset — **this app fixes it without touching your data.**

## The Solution

The app:
1. Registers a listener for the physical accelerometer (`TYPE_ACCELEROMETER`)
2. Detects device orientation from the gravity vector (with hysteresis to prevent jitter)
3. Sets `Settings.System.USER_ROTATION` directly to rotate the screen
4. Runs as a foreground service with a wake lock, so it keeps working in the background

## Features

- **Two-mode toggle** — click cycles between:
  - 🟢 **AUTO-ROTATE** — screen follows how you hold the phone
  - 🔒 **LOCK** — freezes the screen in its current orientation (also disables system auto-rotate while locked)
- **Quick Settings tile** — toggle auto-rotate / lock straight from the notification shade, with mode-specific icons (green rotate = auto, orange padlock = locked)
- **Notification action** — "STOP Auto-Rotate" button right in the notification shade
- **Responsive UI** — works in portrait and landscape
- **Stable** — redundant mode requests are ignored, state stays in sync across tile / notification / app

## Installation

1. Download the latest APK from [Releases](../../releases) (or build it yourself — see below)
2. Install it: `adb install app-debug.apk` or transfer the APK to your phone and open it (allow install from unknown sources when prompted)

## Required Permissions

After installing, grant these on first launch:

1. **Body Sensors** — allow when prompted
2. **Notifications** — allow, so the service notification (with the STOP button) is visible
3. **Modify System Settings (WRITE_SETTINGS)** — tap "Grant Permission" in the app, then enable "Allow modify system settings"
4. **Battery optimization** — disable for the app: Settings → Battery → Battery optimization → Auto-Rotate Fix → *Don't optimize* (otherwise Android may kill the service in the background)

## Usage

- Open the app and tap **START Auto-Rotate**, or
- Add the **Auto-Rotate** tile to your Quick Settings panel (edit panel → drag tile in) and tap it:
  - 1st tap → AUTO-ROTATE on
  - 2nd tap → LOCK screen orientation
  - 3rd tap → back to AUTO-ROTATE
- Stop completely from the notification's **STOP** button

## How It Works

```
┌──────────────┐     ┌────────────────────┐     ┌──────────────────────┐
│ Accelerometer │────▶│ Orientation Logic  │────▶│ Settings.System      │
│    Sensor     │     │ (with hysteresis)  │     │ .USER_ROTATION       │
└──────────────┘     └────────────────────┘     └──────────────────────┘
```

Hysteresis (2 m/s²) prevents jitter near rotation boundaries. In LOCK mode the sensor input is ignored and the current `USER_ROTATION` is held while `ACCELEROMETER_ROTATION` is disabled.

## Building

### Android Studio (recommended)
1. Open the `AutoRotateApp` folder in Android Studio
2. Wait for Gradle sync
3. Connect a device with USB debugging enabled and click **Run** ▶️

### Command line
```bash
./gradlew assembleDebug
adb install app/build/outputs/apk/debug/app-debug.apk
```

## Configuration

Sensitivity can be tuned in `MainActivity.kt` and `RotationService.kt`:

```kotlin
private val THRESHOLD = 7.0f      // main threshold (m/s²)
private val HYSTERESIS = 2.0f     // hysteresis to prevent jitter
```

Lower THRESHOLD = more sensitive. Higher = more stable.

## Troubleshooting

| Issue | Fix |
|-------|-----|
| "WRITE_SETTINGS permission required" | Tap "Grant Permission" in the app |
| No notification / STOP button | Allow notifications for the app (Android 13+) |
| Rotation doesn't change | Check Body Sensors permission: Settings → Apps → Auto-Rotate Fix → Permissions |
| Service stops in background | Disable battery optimization for the app |
| Tile missing in Quick Settings | Edit panel → add "Auto-Rotate" tile |
| Jittery rotation | Increase `HYSTERESIS` and rebuild |

## License

MIT License — feel free to use, modify, and distribute.