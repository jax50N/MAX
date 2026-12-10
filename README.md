# MAX

Voice-first personal AI for Android. Say **"Max"**, talk, he answers out loud and does things on your phone.

- Wake word: "Max". Say it, feel a small buzz, then speak. Offline detection (Vosk), no mic beeps.
- Talks back (Android TTS), has a personality you can edit
- Brain: Google Gemini (free key)
- Actions: open apps, call, SMS, WhatsApp (auto-presses send), flashlight, alarms, timers, volume, links, maps, settings, camera
- Screen control via Accessibility: reads screen, taps, types, scrolls, back/home. Multi-step tasks inside apps.
- Floating glowing orb. Colour shows mood: cyan idle, green listening, purple thinking, amber working
- Calls and messages go out instantly. Optional switch in the app to ask first.
- Can hang up and answer calls ("Max, end the call")
- Refuses to touch banking / payment / password apps
- Sees your whole contact book and app list. Similar names? Max asks "Which one: Rahul Kumar or Rahul Nair?" and you answer.
- Remembers notes ("Max, remember my locker code is...")
- Android 8.0+ (API 26+)

## Get the APK (no Android Studio needed)

1. Create a GitHub repo, upload everything from this zip to the repo root (the files, not the folder).
2. Open the **Actions** tab. The "Build Max APK" workflow runs on every push (about 5 min).
3. Download `Max.apk` from **Releases > Max (latest build)**.
4. Optional download page: Settings > Pages > Deploy from branch > `/docs`.

The APK is signed with `max.keystore` in this repo, so each new build installs over the old one.
Public repo? Replace the keystore with your own and move passwords into GitHub Secrets.

## First run

1. Install the APK, open **Max**.
2. Tap steps 1 to 4 in order.
   - Step 3 greyed out? App info > top-right menu > **Allow restricted settings**, then retry.
3. Get a free key at https://aistudio.google.com/apikey and paste it in.
4. Save, then **START MAX**. Say "Max, flashlight on."

## Try saying

- "Max, text Mom on WhatsApp I'll be late"
- "Max, set an alarm for 6:30"
- "Max, open YouTube and search lo-fi"
- "Max, call Dad"
- "Max, remember my Linz door code is 4821"
- "Max, how do I do the Meldezettel?"

## How it works

```
mic -> WakeListener ("Max") -> Gemini (JSON reply) -> Speaker (TTS)
                                      |
                                      +-> Actions (intents, SMS, torch...)
                                      +-> AccessibilityService (read/tap/type)
                                      +-> loop: send screen text back, up to 6 steps
```

| File | Job |
|---|---|
| `MaxService` | foreground service, state machine, agent loop |
| `WakeListener` | speech recognizer loop, wake word and command mode |
| `Brain` / `Persona` | Gemini call, system prompt, personality |
| `Actions` | everything Max can do, with a banking-app blocklist |
| `MaxAccessibilityService` | screen reading and tapping |
| `OrbView` / `OrbOverlay` | face and floating window |
| `Speaker` | text to speech |

## Make Max yours

- Personality: edit in the app (it is just a prompt).
- Voice: Android Settings > Text-to-speech output.
- Model: change the model name in the app if Google renames it.
- New action: add a case in `Actions.exec` and describe it in `Persona.RULES`.
- Before making the repo public, clear the "About you" text in the app defaults (`Persona.DEFAULT_ABOUT`).

## Privacy note

Contact **names** and app names go to Gemini with every request so Max can pick the right one. Phone numbers never leave the phone. Turn this off with the switch in the app (Max then matches names on-device only).

## Honest limits

- First start downloads a 40 MB offline model for the wake word (once). If that fails, Max falls back to the beeping Google recognizer.
- The mic indicator stays on while Max listens. Command listening mutes media for a few seconds to hide the Google beep.
- WhatsApp has no official send API. Max opens the chat with your text, then presses Send through Accessibility. A big WhatsApp update can break it.
- Android 14+ stops apps from starting from the background. Start Max from the app, keep the orb allowed.
- Play Store rejects most Accessibility AI apps. This is a sideload project.
- Some apps block Accessibility. Banking apps are blocked on purpose.
- Gemini free tier has rate limits.
- Not tested on a real device when generated. If the build fails, paste the error log to Claude and it gets fixed fast.
