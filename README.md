# VoiceQuick (Offline Alarm & Reminder)

Minimal offline Android voice overlay for **alarms** and **reminders** using Android's built-in on-device `SpeechRecognizer` (zero LLM, zero bundled models, zero extra UI libraries).

## 1. Build the APK on GitHub (No Android Studio Needed)
1. Create a new GitHub repository and upload all files from this folder (include the hidden `.github` folder).
2. Open the **Actions** tab — **Build Debug APK** runs automatically (~2 min).
3. Download **`voicequick-debug-apk`** from the finished run, unzip it, and install `app-debug.apk`.

## 2. Enable Long-Press Power Button (Like Gemini)
1. Open the app once to grant Microphone & Notification permissions.
2. Go to **Settings → Apps → Default apps → Digital assistant app** and select **VoiceQuick**.
3. Long-press your power button from any screen, speak your command, see the confirmation card, and it auto-closes.

## Example Commands
- **Alarms:** "set alarm for 6:45", "wake me up at 7 am", "alarm at quarter to 8", "alarm in 20 minutes"
- **Reminders:** "remind me in 15 minutes to check the stove", "remind me at 6:30 pm to call Rahul", "remind me tomorrow at 9 to pack charger", "call mom at 8"
