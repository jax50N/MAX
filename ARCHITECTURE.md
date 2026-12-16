# MAX architecture

Flow: mic (16 kHz PCM) -> Gemini Live WebSocket (gemini-4-live) -> 24 kHz audio out.
Phone actions: model function calls -> Kotlin handlers -> Android APIs.

Modules: ui / voice (audio, socket, barge-in) / tools (volume, torch, apps, alarm, call, WhatsApp)
/ wake (on-device detector + foreground service) / memory (Room) / settings (key in Android Keystore).

Choices
- Native Kotlin views: light on a Snapdragon 439 / 3 GB phone.
- Gemini Live: speech to speech, barge-in, function calling, free tier. Google may use free-tier data.
  Malayalam/Manglish quality must be tested on device.
- Key: for personal use, typed into the app, stored encrypted, never in the repo.
  Sharing the app needs a backend issuing ephemeral tokens.
- Wake word: local engine (candidates: openWakeWord, Porcupine). Not verified on M01.

Limits
- No hardware hotword for third-party apps expected; always-on mic costs battery.
- Mic service must be started while the app is visible; Samsung battery saver may kill it.
- Android 10+ blocks most background app launches; default-assistant role or overlay may be needed.
- WhatsApp: opens a chat with prefilled text; no official silent send or call.
- Calls need CALL_PHONE and confirmation. Wi-Fi/Bluetooth: open settings panels.
