# VoiceQuick (Offline Alarm & Reminder)

Minimal offline Android voice app for **alarms** and **reminders** using Android's built-in on-device `SpeechRecognizer` (no LLM, no bundled speech models).

## Build the APK on GitHub (No Android Studio Needed)
1. Create a new GitHub repository and upload all files from this folder (make sure the hidden `.github` folder is included).
2. Open the **Actions** tab in your repo — **Build Debug APK** runs automatically (~2 min).
3. Open the completed run, download **`voicequick-debug-apk`**, unzip it, and install `app-debug.apk` on your Android phone.

## Example Commands
- **Alarms:** "set alarm for 6:45", "wake me up at 7 am", "alarm at quarter to 8", "alarm in 20 minutes"
- **Reminders:** "remind me in 15 minutes to check the stove", "remind me at 6:30 pm to call Rahul", "remind me tomorrow at 9 to pack charger", "call mom at 8"
