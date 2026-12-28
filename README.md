<p align="center"> <img src="assets/icon.png" width="96" alt="VoiceQuick" /> </p>

<h1 align="center">VoiceQuick</h1>

<p align="center"> Offline Android voice shortcut for alarms, timers, and reminders.<br/> No internet permission. No external libraries. 3 Kotlin files. </p>

<!-- Uncomment after adding your recording to assets/demo.gif <p align="center"> <img src="assets/demo.gif" width="260" alt="VoiceQuick demo in Airplane Mode" /> </p> -->

## What it does

VoiceQuick replaces your default digital assistant (long-press power button) with a small bottom sheet that sets alarms, timers, and reminders offline.

Instead of bundling a 100 MB+ Whisper or Vosk model, it calls Android's built-in on-device speech recognizer (`SpeechRecognizer.createOnDeviceSpeechRecognizer`), parses the text locally in Kotlin, and passes it directly to your system Clock app. That keeps the APK tiny while letting your Clock app handle ringing through DND and reboots.

## Commands

| Type | Examples |
| :--- | :--- |
| **Alarm** | `set alarm for 6:45`, `wake me up at 7 am`, `alarm at quarter to 8`, `alarm in 20 minutes` |
| **Timer** | `timer 15 minutes`, `set a 90 second timer`, `5 minute timer for pasta` |
| **Reminder** | `remind me in 15 minutes to check the stove`, `remind me at 6:30 pm to call Rahul`, `call mom at 8` |

Alarms go to the Clock app's Alarms tab. Timers and reminders go to the Timers tab (reminders are prefixed with `Reminder:`) so they don't clutter your wake-up alarms.

## Install

Download `app-release.apk` from [Releases](https://www.google.com/search?q=..%2F..%2Freleases), or add this repo URL to [Obtainium](https://www.google.com/search?q=https%3A%2F%2Fgithub.com%2FImranR98%2FObtainium) for updates.

**Setup:**

1. Make sure an offline speech pack is installed on your phone (*Settings -> System -> Languages -> On-device recognition*, or *Google Voice Typing -> Offline speech recognition*).
2. Open VoiceQuick once to allow Microphone access.
3. Optional: set it as your power-button assistant under *Settings -> Apps -> Default apps -> Digital assistant app*.

## Permissions

Check [AndroidManifest.xml](https://www.google.com/search?q=app%2Fsrc%2Fmain%2FAndroidManifest.xml) directly:

* `RECORD_AUDIO` (only active while the overlay is open)
* `SET_ALARM` (creates alarms and timers in the system Clock app)

`INTERNET` is not requested, `android:allowBackup` is set to `false`, and there are no third-party dependencies (not even AndroidX).

## Limitations

* **Android 12+ (API 31) only**, since `createOnDeviceSpeechRecognizer()` requires API 31.
* **Needs a system on-device speech provider.** On stock Android this is Google Speech Services running offline. It won't work on de-Googled ROMs unless an on-device `RecognitionService` is installed.
* **Reminders are limited to 24 hours** because they use system Clock timers under the hood.
* **No hotword detection.** Trigger it manually via the power button or app icon.
* **English only** for now.
* **No chat, web search, or smart home controls.**

## Build from source

Locally:

```bash
./gradlew assembleRelease --no-daemon
```

Or fork the repo and run the **Build Release APK** workflow under the **Actions** tab to get `app-release.apk` without installing Android Studio.