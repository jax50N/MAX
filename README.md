# MAX

Voice-first Android app built with Expo and React Native. The Android native project is checked in, so this app runs as a standalone Android app and does not require Expo Go.

## Run

1. Install Node.js LTS, Java 17, and Android Studio with the Android SDK.
2. From this folder run `npm ci`.
3. Run `./build-android.ps1` in PowerShell, or open the `android` folder in Android Studio and build the `app` module's `assembleRelease` task.

The standalone APK is written to `android/app/build/outputs/apk/release/app-release.apk` and can be installed directly on an Android phone. For a cloud build, push the extracted project to a GitHub repository; the included GitHub Actions workflow first verifies the JavaScript bundle exports, then creates a temporary signing key, builds the standalone APK, and uploads it as a run-numbered artifact. Download the artifact from the newest workflow run. This APK is suitable for installation/testing; store distribution requires your own release signing key. Since the workflow key is temporary, uninstall an earlier build before installing a later workflow build.

## What works in this first version

- Voice-led home screen with visible listening, thinking, speaking, and confirmation states, cancel control, and reduced-motion support.
- Native speech recognition through `expo-speech-recognition`, with microphone and speech permissions requested when the user starts speaking. If speech is unavailable, MAX gives a clear retry or settings path.
- Spoken mock responses through `expo-speech`.
- App-owned settings for voice, language, text size, reduced motion, privacy, and permission guidance.
- A deterministic mock assistant with a typed action schema; the app validates actions before showing a confirmation card. Recognition language can switch between English (UK) and English (US); spoken responses follow that locale.
- A phone capability layer that opens system settings or known app URL schemes when available. It never silently lists installed apps.

## Platform limits and permissions

Speech recognition depends on the device's native recognition service, language packs, network state, and user-granted microphone/speech permissions. The app explains failure states and leaves the microphone control available to retry. Android package visibility restricts broad app discovery; no package inventory permission is requested. A scheme may be unavailable or handled by another app, in which case MAX reports that and directs the user to choose the app manually.

Contacts, SMS, and calls are not wired in this mock build. This avoids requesting address-book access before a specific user request. A future implementation should use platform contact pickers and native call/message confirmation flows. Reminders are recognized by the mock service but are not saved or scheduled in this first version. Arbitrary settings changes are not supported; MAX can open system settings for the user to act.

## Assistant API configuration

`src/assistant/config.ts` is the marked integration point. The app currently uses `mockAssistant.ts`. When a real model is added, send requests through a backend you control; never embed a provider key in the mobile bundle. Keep phone actions as a strict allow-listed schema and validate every response before use.

## Privacy

No audio, transcript, contacts, app list, diagnostics, or assistant history is stored or sent by the mock. Speech recognition is provided by the device's native service, whose on-device/network behavior may vary by OS and device. Listening ends after one utterance; the microphone control remains visible and can cancel immediately.
