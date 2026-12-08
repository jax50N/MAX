# MAX

Personal AI assistant for Android with a floating crimson orb.

- Tap the orb: HUD opens and the current screen is snapshotted (needs Accessibility).
- Long-press the orb: talk. Drag it anywhere; it snaps to the nearest edge.
- Simple commands (flashlight, volume, alarms, timers, open app, call) run locally and instantly.
- Everything else goes to your cloud model with tool-calling (see `app/src/main/assets/tools.json`).

## Build
Push to `main`. GitHub Actions builds the APK and publishes it under Releases as **MAX (latest)**.
Install it, open MAX, and follow section 01 (permissions), then add an API key in section 03.
