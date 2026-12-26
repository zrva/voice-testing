# VoiceQuick (Strict Offline Alarm & Reminder)

Minimal, **strictly offline** Android voice overlay for **alarms** and **reminders** using Android's built-in on-device `SpeechRecognizer` (zero `INTERNET` permission, zero cloud fallback, zero LLM, zero bundled models).

## 1. Build the APK on GitHub (No Android Studio Needed)
1. Upload all files from this folder (including `.github`) to your GitHub repo.
2. Open the **Actions** tab — **Build Debug APK** runs automatically (~2 min).
3. Download **`voicequick-debug-apk`** from the finished run, unzip it, and install `app-debug.apk`.

## 2. Enable Long-Press Power Button
1. Open VoiceQuick once to grant Microphone & Notification permissions.
2. Go to **Settings → Apps → Default apps → Digital assistant app** and select **VoiceQuick**.

## Permissions Used (Only These)
- `RECORD_AUDIO` — listen when triggered
- `SET_ALARM` — create alarms in the system Clock app
- `POST_NOTIFICATIONS` — show reminder alerts
- `USE_EXACT_ALARM` / `SCHEDULE_EXACT_ALARM` (Android 12) — fire reminders on time
