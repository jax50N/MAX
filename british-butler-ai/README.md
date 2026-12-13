# MAX
Summon with the assistant gesture (after making MAX the default assistant) or the notification button. No wake word.
Voice-first Android assistant (Malayalam and English). No chat UI.

## Build
- GitHub: push, open **Actions > Build APK**, download the `butler-debug` artifact.
- Locally: open in Android Studio (JDK 17, SDK 35, Gradle 8.9). The Gradle wrapper is not included.

## Setup
1. Enter your API key (stored in EncryptedSharedPreferences), URL and model, then Save. Any OpenAI-compatible endpoint works (Gemini by default, or a Llama host).
2. Permissions: microphone, contacts, phone, notifications, overlay.
3. Optional: notification access (missed calls) and accessibility (WhatsApp auto-send).
4. Start Butler and tap the orb. Install a Malayalam voice in Android's text-to-speech settings.

Android 13+ may block accessibility/notification access for sideloaded apps: App info > menu > Allow restricted settings.

## Architecture
Orb > SilentVoiceManager > PrivacyGuard > ButlerLlmClient > ActionExecutor > ButlerTtsManager.
WorkManager (hourly) and the notification listener raise events, which can speak but never act.

## Privacy and limits
- Sent to the LLM: your request, contact **names** (no numbers), app names, and event text.
- PrivacyGuard is keyword-based and cannot catch everything. Review it for your bank apps.
- The recognizer itself may send audio to its provider (usually Google).
- No wake word. Proactive events work only while the service runs.
- Beep muting and WhatsApp view IDs vary between devices and versions.
- `+91` is assumed for 10-digit WhatsApp numbers.
