# MAX – personal phone AI (Android)

Floating orb. Say "Max ..." (or tap the orb). Orb drags anywhere; slides to bottom-left while working.

**Can:** open apps · call · WhatsApp message · read screen (accessibility tree) · tap / type / scroll / back / home.

## Build
1. Push this folder to a new GitHub repo (branch `main`).
2. Actions → *Build APK* → download `MAX-apk` artifact → install `app-debug.apk`.
3. Optional fixed signing key (updates install over old app): add secrets
   `KEYSTORE_B64` (base64 of .jks), `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.

## Setup on phone
Get free key at aistudio.google.com → paste in app → do steps 1–3 → START MAX.

## Examples
- "Max open YouTube"
- "Max call Mom"
- "Max WhatsApp Sam saying I'll be late"
- "Max open Settings and turn on Wi-Fi"

## Limits
- Wake word uses Android speech recognition (needs internet, restarts in loop). For true offline wake word, swap in Picovoice Porcupine.
- Screen reading = text/labels only, no pixels. Some apps hide content.
- Some phones kill background mic: set battery to *Unrestricted* for MAX.
- Never calls/messages unless you ask. Check AI actions you care about.

## Hidden folder note
GitHub web upload skips hidden folders. Create the file `.github/workflows/build.yml` by hand
(Add file → Create new file → type `.github/workflows/build.yml` → paste content of `WORKFLOW-build.yml`).
