<p align="center">
  <img src="assets/icon.png" width="128" alt="VoiceQuick Icon" />
</p>

<h1 align="center">VoiceQuick</h1>

<p align="center">
  <strong>Ultra-lightweight, strictly offline Android voice assistant for alarms and reminders.</strong><br/>
  No LLMs · No cloud fallback · No internet permission · Sub-second execution
</p>

---

## Why VoiceQuick?

Most offline voice assistants bundle gigabytes of LLM/Whisper weights, drain battery, and struggle with background noise. VoiceQuick takes the opposite approach:

- **100% Offline by Design:** Uses Android's built-in on-device `SpeechRecognizer` (`createOnDeviceSpeechRecognizer`) with **zero `INTERNET` permission** and no cloud fallback.
- **Instant Overlay UX:** Pops up as a lightweight floating bottom sheet over your current app (triggered by long-pressing the power button), streams your speech live, confirms the action, and auto-closes.
- **Deterministic Time Parser:** Zero hallucinations—parses clock times, relative durations, and natural phrasing (*"quarter to 7"*, *"half past 6"*, *"tomorrow at 9"*) in milliseconds.
- **Native System Execution:** Delegates alarms directly to Android's Clock app (`AlarmClock.ACTION_SET_ALARM`) and schedules reminders via `AlarmManager`.

## Example Voice Commands

| Action | Example Phrases |
| :--- | :--- |
| **Alarms** | `"set alarm for 6:45"` · `"wake me up at 7 am"` · `"alarm at quarter to 8"` · `"alarm in 20 minutes"` |
| **Reminders** | `"remind me in 15 minutes to check the stove"` · `"remind me at 6:30 pm to call Rahul"` · `"remind me tomorrow at 9 to pack charger"` · `"call mom at 8"` |

## Setup & Usage

1. **Install the APK** from the **Releases** section on the right sidebar (requires **Android 12+** with an offline speech pack downloaded under *Settings → Languages & input → Google Voice Typing → Offline speech recognition*).
2. **Open VoiceQuick once** to grant Microphone and Notification permissions.
3. **Bind to Long-Press Power Button (Optional):** Go to **Settings → Apps → Default apps → Digital assistant app** and select **VoiceQuick**.

## Permissions & Privacy

VoiceQuick requests only the minimum permissions required to function—no audio is stored, logged, or transmitted.

| Permission | Purpose |
| :--- | :--- |
| `RECORD_AUDIO` | Listen when triggered |
| `SET_ALARM` | Create alarms in the system Clock app |
| `POST_NOTIFICATIONS` | Display reminder alerts (Android 13+) |
| `USE_EXACT_ALARM` / `SCHEDULE_EXACT_ALARM` | Fire reminders at the exact scheduled minute |

> **Zero network access:** `android.permission.INTERNET` is intentionally omitted from `AndroidManifest.xml`.

## Build From Source (No Android Studio Needed)

This repo includes a GitHub Actions workflow (`.github/workflows/build.yml`) that compiles the APK automatically on every push:

1. Fork or upload this repository to GitHub.
2. Open the **Actions** tab and wait for **Build Debug APK** to finish (~2 minutes).
3. Download the **`voicequick-debug-apk`** artifact and unzip `app-debug.apk`.

## Roadmap / Known v1 Limits

- Reminders currently live in `AlarmManager` and do not persist across phone reboots (alarms do, via the system Clock app).
- Recurring schedules (e.g., *every weekday*) planned for a future update.
