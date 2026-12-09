# MAX – personal voice assistant for Android

Floating orb on top of the screen. Say **"Max"**, wait for the beep, then speak. Or tap the orb.
Drag the orb anywhere. While MAX works it slides to the bottom-left corner, then returns.

## Features
- Silent offline wake word (Vosk), Google speech only after wake → no idle beeps
- Open apps, call contacts, WhatsApp messages
- Screen understanding via accessibility (text, buttons, switches) → tap, type, scroll, back, home
- Flashlight, volume, timer, alarm, web search, maps, settings pages
- Answers questions, remembers the last few turns for follow-ups
- Gemini brain (free key), retries, clear error messages, activity log, "Test AI" button

## Build
1. Create repo, upload all files. The hidden folder `.github/workflows/build.yml` must be created by hand:
   *Add file → Create new file → `.github/workflows/build.yml` → paste `WORKFLOW-build.yml`*.
2. Actions → *Build APK* → download artifact `MAX-apk` → install `app-debug.apk`.
3. Optional fixed signing key (updates install over the old app): secrets
   `KEYSTORE_B64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.

## First run
Open app → paste Gemini key (aistudio.google.com) → **Test AI** → tick every Setup row → **Start**.

## Try
"open YouTube" · "call Mom" · "WhatsApp Sam I'll be late" · "turn on the flashlight" ·
"set a timer for 10 minutes" · "what is on my screen" · "open Settings and turn on Bluetooth"

## Notes
- Screen reading is text/labels only, not pixels. Some apps hide content.
- MAX never types passwords or payment details. It only calls/messages when you ask.
- Some phones block background launches: allow "Display over other apps" and "Pop-up while in background".
