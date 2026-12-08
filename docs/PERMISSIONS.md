# Permissions, Privacy & Backup Manifest Audit

Melodrift is engineered to play only audio stored locally on the device and makes zero network requests.

## 1. Android Permissions (`app/src/main/AndroidManifest.xml`)

| Permission / Feature | Scope / Condition | Purpose in Melodrift |
|---|---|---|
| `android.permission.READ_MEDIA_AUDIO` | Android 13+ (API 33+) | Discover and play local audio files from MediaStore. |
| `android.permission.READ_EXTERNAL_STORAGE` | `maxSdkVersion="32"` | Discover and play local audio files on Android 8.0–12L. |
| `android.permission.WRITE_EXTERNAL_STORAGE` | `maxSdkVersion="28"` | Legacy storage compatibility on Android 8.0–9 (writing local playlists / exported files). |
| `android.permission.FOREGROUND_SERVICE` | All supported APIs | Keep music playback alive when the app moves to the background. |
| `android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK` | Android 14+ (API 34+) | Required foreground service type for continuous audio playback. |
| `android.permission.POST_NOTIFICATIONS` | Android 13+ (API 33+) | Show the persistent lock-screen / shade media notification and playback controls. |
| `android.permission.WAKE_LOCK` | All supported APIs | Prevent CPU sleep interruptions during active playback and local analysis. |
| `android.permission.MODIFY_AUDIO_SETTINGS` | All supported APIs | Bind Android audio session effects and configure equalizer/output routing. |
| `android.permission.VIBRATE` | All supported APIs | Subtle tactile haptic feedback for player scrubber / hold menus. |
| `android.permission.BLUETOOTH_CONNECT` | Android 12+ (API 31+) | Read connected Bluetooth headset/speaker metadata and codec status for output badges & routing. No location permission or `neverForLocation` scan is used. |
| `android.permission.BLUETOOTH` | `maxSdkVersion="30"` | Legacy Bluetooth audio device name lookup on Android 8.0–11. |
| `<uses-feature android:name="android.hardware.usb.host" android:required="false" />` | Optional hardware feature | Optional USB host access when a user enables direct USB DAC mode (`UsbManager.requestPermission` on plug-in). Devices without USB host support remain compatible. |

### Explicitly Absent or Removed Permissions

- `android.permission.INTERNET`: **Not declared** in Melodrift and verified absent from all merged manifests by `:verifyOffline`.
- `android.permission.ACCESS_NETWORK_STATE`: **Explicitly removed** via `<uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" tools:node="remove" />` in case any transitive AndroidX library manifest declares it.
- No camera, microphone, location, contacts, or `QUERY_ALL_PACKAGES` permissions are declared.

## 2. Transport Security & Backup Rules

- **`android:usesCleartextTraffic="false"`**: Cleartext HTTP traffic is disabled at the application manifest level.
- **Scoped `FileProvider` (`${applicationId}.fileprovider`)**: Non-exported provider granting temporary single-URI read access strictly within `<cache-path name="shared" path="shared/" />` (`app/src/main/res/xml/file_paths.xml`) when the user shares a Replay poster or lyric video clip.
- **Auto Backup (`backup_rules.xml` & `data_extraction_rules.xml`)**: Only local continuity preferences (`melodrift_last_played.xml`, `melodrift_bounded_context.xml`) are configured; Room databases, SAF folder grants, and manual SAF JSON backups remain user-controlled on-device.
- **Unexported widget & action receivers**: Widget providers (`MediaWidgetSquare`, `MediaWidgetWide`, `MediaWidgetPill`) and `MediaWidgetActions` set `android:exported="false"` so third-party apps cannot forge widget transport broadcasts.
