<p align="center">
  <img src="assets/icon.png" width="128" alt="VoiceQuick Icon" />
</p>

<h1 align="center">VoiceQuick</h1>

<p align="center">
  <strong>Ultra-lightweight, strictly offline Android voice assistant for alarms, timers, and reminders.</strong><br/>
  Only 2 permissions · Zero external dependencies · No LLMs · No internet permission
</p>

---

## Why VoiceQuick?

Most offline voice assistants bundle gigabytes of LLM/Whisper weights and reinvent unreliable background ringers. VoiceQuick delegates directly to Android's native system Clock app:

- **100% Offline by Design:** Uses Android's built-in on-device `SpeechRecognizer` (`createOnDeviceSpeechRecognizer`) with **zero `INTERNET` permission** and no cloud fallback.
- **Only 2 Permissions:** `RECORD_AUDIO` and `SET_ALARM`—nothing else.
- **Tiny Footprint:** Zero third-party libraries (not even AndroidX), R8 code + resource shrinking, and WebP launcher icons.
- **Instant Overlay UX:** Pops up as a floating bottom sheet over your current app (via long-press power button), streams your speech live, confirms the action, and auto-closes.
- **System Clock Reliability:** Alarms go to your Clock app's **Alarms** tab; timers and reminders (within 24 hours) go to your Clock app's **Timers** tab—so they ring through Silent/DND and survive reboots without cluttering your wake-up alarms.

## Example Voice Commands

| Type | Routed To | Example Phrases |
| :--- | :--- | :--- |
| **Alarm** | System Clock Alarm | `"set alarm for 6:45"` · `"wake me up at 7 am"` · `"alarm at quarter to 8"` · `"alarm in 20 minutes"` |
| **Timer** | System Clock Timer | `"timer 15 minutes"` · `"set a 90 second timer"` · `"5 minute timer for pasta"` |
| **Reminder** | System Clock Timer (`Reminder: ...`) | `"remind me in 15 minutes to check the stove"` · `"remind me at 6:30 pm to call Rahul"` · `"call mom at 8"` |

## Setup & Usage

1. **Install the APK** from the **Releases** section on the right sidebar (requires **Android 12+** with an offline speech pack downloaded under *Settings → Languages & input → Google Voice Typing → Offline speech recognition*).
2. **Open VoiceQuick once** to grant Microphone permission.
3. **Bind to Long-Press Power Button (Optional):** Go to **Settings → Apps → Default apps → Digital assistant app** and select **VoiceQuick**.

## Permissions & Privacy

| Permission | Purpose |
| :--- | :--- |
| `RECORD_AUDIO` | Listen when triggered |
| `SET_ALARM` | Create alarms and timers in the system Clock app |

> **Zero network access:** `android.permission.INTERNET` is intentionally omitted from `AndroidManifest.xml`.

## Build From Source (No Android Studio Needed)

1. Fork or upload this repository to GitHub.
2. Open the **Actions** tab and wait for **Build Release APK** to finish (~2 minutes).
3. Download the **`voicequick-release-apk`** artifact and unzip `app-release.apk`.

## Known v1 Limits

- Reminders use the system Clock timer under the hood, so reminders must be within **24 hours** (multi-day scheduling planned for a future version).
