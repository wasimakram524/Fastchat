# FastChat (Android)

Floating voice mic + smart calendar.

- **Floating mic (like Superflow)**: tap a text box in any app (WhatsApp, etc.) and a round 🎤 button appears. Tap it, speak in Hindi / Kannada / Telugu / Tamil / Marathi / Urdu / Bengali / Gujarati (or English), tap ✓. Pick a mode:
  **Neutral · Casual · Formal · Hinglish · हिंदी**, or the **📅 Calendar** tab (swipe the tabs sideways), then **Edit** (types it into the box so you can change it), **⧉** (copy), or **Insert ↵** (types it and presses Send).
- **Calendar tab on the floating card**: say "Meeting with Faraz Sir on 26 Jan 2027 at 8" from any app, open the 📅 Calendar tab, check the title, date, time and reminders, tap **Save to calendar**. Use **AM ⇄ PM** if the hour is wrong.
- **Calendar (in the app)**: say or type `Meeting with Faraz Sir on 26 Jan 2027 at 8` (Hindi works too). FastChat saves it, sets reminders, and adds it to your phone calendar (Google Calendar syncs it).
  - Later day: reminders at 6:00 AM, 6:00 PM, 7:00 PM on that day (only the ones before the event) + 10 min before.
  - Today: 10 minutes before (`tonight at 8 message Faraz hi` → 7:50 PM).
  - All times are editable in Settings.
- Translation is free and on-device (Google ML Kit). Language packs download once, then work offline.

## Get the APK (no Android Studio needed)

1. Create a free GitHub account and a new empty repository.
2. Upload everything in this folder (keep the `.github` folder).
3. Open the **Actions** tab → **Build FastChat APK** → wait ~5 minutes.
4. Open the finished run → download **FastChat-APK** → unzip → install `app-debug.apk` on your phone (allow "install unknown apps").

## First launch

1. Open FastChat → **Allow microphone**.
2. **Turn on FastChat mic button** → Android Accessibility list → FastChat → switch on.
   - If Android says "Restricted setting": Phone Settings → Apps → FastChat → ⋮ menu → **Allow restricted settings**, then try again.
3. Choose the language you speak.
4. Tap **Download offline language packs** once (needs internet).
5. Open a chat, tap the message box, tap the 🎤 button.
6. Calendar tab → tap the mic or type → check the card → **Save**. Allow notifications and calendar when asked.

## Why Accessibility?

Android only lets an app type into other apps and show a button over them through the Accessibility service. FastChat uses it for exactly two things: showing the mic button when a text box is focused, and typing your spoken text into that box. It does not read or store anything else on screen.

## Notes

- The microphone permission must be granted inside the FastChat app itself.
- Tone modes and Hinglish are rule based (offline) and approximate. A cloud AI can be plugged into `ToneStyler.kt` / `Converter.kt` later for smarter results.
- "Insert ↵" looks for the Send button next to the text box in any app (by its label or name, e.g. "Send", "Send message", "भेजें", "Post", "Reply"). If it cannot find one it presses Enter (Android 11+), otherwise it tells you to tap Send. Apps that draw their own buttons without labels may not work; Edit and ⧉ still do.
