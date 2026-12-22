# MAX: voice assistant for Android 10+

## Build
1. Unzip and push the contents (including the hidden `.github` folder) to the root of your repo.
2. On GitHub open **Actions > Build APK**, wait for it to finish, and download **MAX-apk**.
3. Unzip it on the phone and install `app-debug.apk` (allow installs from unknown sources).

## Set up
Paste your Anthropic API key, tap buttons 1, 2 and 3, then say "Hey MAX".
The phone needs a speech recognition service (e.g. the Google app), a text-to-speech engine and internet.

Never commit your API key. A new build may require uninstalling the old app first.
