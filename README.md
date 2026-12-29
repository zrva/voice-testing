<p align="center">
  <img src="assets/icon.png" width="96" alt="VoiceQuick" />
</p>

<h1 align="center">VoiceQuick</h1>

<p align="center">
  Offline Android voice shortcut for alarms, timers, reminders, calendar events, quick notes, math, and unit conversions.<br/>
  No internet permission. No external libraries. 3 Kotlin files.
</p>

<!-- Uncomment after adding your recording to assets/demo.gif
<p align="center">
  <img src="assets/demo.gif" width="260" alt="VoiceQuick demo in Airplane Mode" />
</p>
-->

## What it does

VoiceQuick replaces your default digital assistant (long-press power button) with a floating dark overlay that handles everyday voice commands strictly offline.

Instead of bundling a 100 MB+ Whisper or Vosk model, it calls Android's built-in on-device speech recognizer (`SpeechRecognizer.createOnDeviceSpeechRecognizer`), parses your speech locally in Kotlin, and routes it directly to native Android Intents (Clock, Calendar, or your Notes app) or computes the answer inline.

- **Eyes-free haptics:** Subtle haptic tick when listening starts, confirm feedback when set, and distinct reject feedback on errors (no `VIBRATE` permission needed).
- **2-second undo/retry window:** Before setting an alarm, timer, or reminder, a 2-second bar gives you a quick chance to tap **Retry** or tap outside to cancel if speech recognition misheard a number.

## Commands

| Type | Examples |
| :--- | :--- |
| **Alarm** | `set alarm for 6:45`, `wake me up at 7 am`, `alarm at quarter to 8`, `alarm in 20 minutes` |
| **Timer** | `timer 15 minutes`, `set a 90 second timer`, `5 minute timer for pasta` |
| **Reminder (<24h)** | `remind me in 15 minutes to check the stove`, `remind me at 6:30 pm to call Rahul` |
| **Calendar (>24h)** | `schedule dentist Friday at 4 pm`, `remind me in 2 days to pay rent`, `meeting tomorrow at 10 am` |
| **Quick Note** | `note buy milk and eggs`, `take a note check server logs` |
| **Math & Units** | `18 percent of 2400`, `45 times 12`, `72 fahrenheit in celsius`, `5 km to miles`, `70 kg in pounds` |

Short-term reminders (within 24 hours) route to the Clock app's Timers tab (`Reminder: ...`) so they ring through DND and survive reboots without cluttering wake-up alarms. Reminders beyond 24 hours or on specific weekdays automatically open your Calendar app pre-filled via `ACTION_INSERT` (no calendar permission needed).

## Install

Download `app-release.apk` from [Releases](../../releases), or add this repo URL to [Obtainium](https://github.com/ImranR98/Obtainium) for updates.

**Setup:**
1. Make sure an offline speech pack is installed (*Settings -> System -> Languages -> On-device recognition*, or *Google Voice Typing -> Offline speech recognition*).
2. Open VoiceQuick once to allow Microphone access.
3. Optional: bind to long-press power button under *Settings -> Apps -> Default apps -> Digital assistant app*.

## Permissions

Check [`AndroidManifest.xml`](app/src/main/AndroidManifest.xml) directly:
- `RECORD_AUDIO` (only active while the overlay is open)
- `SET_ALARM` (creates alarms and timers in the system Clock app)

`INTERNET` is not requested, `android:allowBackup` is set to `false`, and there are zero third-party dependencies (not even AndroidX).

## Limitations

- **Android 12+ (API 31) only**, since `createOnDeviceSpeechRecognizer()` requires API 31.
- **Needs a system on-device speech provider.** On stock Android this is Google Speech Services running offline. It won't work on de-Googled ROMs unless an on-device `RecognitionService` is installed.
- **No hotword detection.** Trigger it manually via the power button or app icon.
- **English only** for now.
- **No chat, web search, or smart home controls.**

## Build from source

Locally:
```bash
./gradlew assembleRelease --no-daemon
```

Or fork the repo and run the **Build Release APK** workflow under the **Actions** tab to get `app-release.apk` without installing Android Studio.
