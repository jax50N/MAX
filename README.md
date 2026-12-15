# MAX

Push-to-talk Android voice assistant (Kotlin, Compose). **Not yet compiled or device-tested.**

## Build
- Android Studio: open the folder (JDK 17, SDK 36), then Run.
- CLI: `./gradlew :app:assembleRelease`, then `adb install app/build/outputs/apk/release/app-release.apk`
- GitHub: push to main, open Actions > APK > the latest run, download `MAX-standalone-release-apk-<run>` and unzip it.

The APK is signed with a temporary debug key. A new CI run may use a different key, so uninstall the old build first. Play publishing needs your own release key.

## Say
"Open YouTube", "Call Amma", "Message Amma saying I am late", "Alarm at 6:30 AM", "Play <song>".
Malayalam: "YouTube തുറക്കൂ", "അമ്മയെ വിളിക്കൂ", "രാവിലെ 6:30 അലാറം".

## Permissions and privacy
Microphone (asked on first use) and set-alarm. Contacts are chosen in the system picker, so no contacts permission. Installed app names are checked on the phone only when you ask to open one. MAX stores only the language choice. Your phone's speech service may send audio online under its own policy. There is no AI backend.

## Wake word
Run `bash fetch-model.sh` before a local build (CI does it). Turn it on in Settings. It runs offline as a microphone foreground service with a notification and Stop button, and uses battery. Android does not let it open the app from the background, so there you tap the "I heard you" notification. It stops on reboot or force stop. "Max" is a short word, so expect false or missed triggers. Some phones need battery restrictions lifted.

## Limits
- Auto language needs Android 14+ and a speech service that supports switching.
- Alarms: clock times, relative times under 24 hours, weekly repeats, and "tomorrow" only when that is the next occurrence. No other dates.
- The assistant is a mock (offline rules), with no AI backend.
- Calls open the dialer; WhatsApp messages and calls are finished by you.
- Diagnostics are off by default and record action types and error codes only.
- Google Play policy for this use has not been reviewed.
