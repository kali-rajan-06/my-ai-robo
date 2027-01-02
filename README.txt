=== v42.0 (Sweet Female Voice Persistence & Deep Bug-Fix Edition) ===
- FIXED Critical #1: getSettings() in index.html now preserves "device-female" instead of resetting to "device".
- FIXED Critical #2: getSettings() in index.html now whitelists all 5 Gemini voices (Aoede, Kore, Leda, Charon, Orus; default Aoede).
- FIXED Medium #3: toggleVoiceSaverTile() preserves last offline engine (device / device-female) and shows accurate Sweet Female / Male toast text.
- FIXED Medium #4: MainActivity.kt applyPreferredTtsVoice() resets tts.voice back to defaultVoice when switching from "female" to "auto".
- POLISH #5: Added female browser voice selection fallback in pickBestVoiceForLang() when using device-female outside APK.
- Bumped versionCode 42 / versionName 42.0, sw.js cache my-ai-robo-v42.0, GitHub workflow artifact My-AI-Robo-v42.0-APK.
- Clean ZIP without firestore.rules.

=== v41.0 (Free Sweet Female Voices Edition) ===
- Added 3 Free Gemini Sweet Female Voices: Aoede (Sweet & Melodic), Kore (Clear & Gentle), Leda (Soft & Friendly) alongside Charon & Orus (Male).
- Added 100% Free Offline "Android Sweet Female (0 API)" Voice Engine option with smart native female voice selection in MainActivity.kt (no robotic squeaky pitch shift).
- New @JavascriptInterface bridge: setPreferredVoiceGender(gender).
- Clean ZIP (no firestore.rules included).

=== v40.0 (Deep Bug-Fix Edition for Jarvis AI Call & Family Hub) ===
1. Fixed modal CSS classes (.modal / .modal-header) on #jarvisCallModal and #familyHubModal so both render as centered popups properly.
2. Fixed Hands-Free 2-Way Call loop variable mismatch (autoTalk -> autoListen) so the mic automatically re-opens after Jarvis speaks during an active call.
3. Prevented cold-start double-greeting between onNativeJarvisCallAccepted() and consumePendingJarvisCall() in both MainActivity.kt and index.html.
4. Added high-priority CATEGORY_CALL fullScreenIntent notification for incoming 3-Way Family call_alert on Android 10+ lock screens.
5. Moved activeJarvisCall declaration to top of module script for TDZ safety.
6. Clean ZIP (no firestore.rules included).

=== v39.0 (Jarvis Incoming AI Call Mode — 100% Free ₹0) ===
- New Native Lock-Screen Incoming Call Activity (`JarvisCallActivity.kt`): Rings like a real phone call with system Ringtone, Vibration, Accept, Decline & 5-Min Snooze even when phone is locked or app is closed.
- Scheduled AI Calls via Android Exact Alarm (`AlarmManager` + `BOOT_COMPLETED` persistence): Say "10 நிமிஷத்துல எனக்கு call பண்ணு" or pick a date/time inside ⚡ Apps -> 📞 Jarvis Call.
- Hands-Free 2-Way Active Call Overlay (`#activeCallOverlay`): Accept starts a live call timer, speaks your briefing/topic, and keeps the mic loop running until you tap End Call or say "கால் கட்".
- 3-Way Family Call Alert (`call_alert`): Primary, Life Partner & Parent can ring each other's phones like an incoming call (₹0 cost).
- Zero new dangerous permissions (100% Play Protect safe). `firestore.rules` intentionally excluded from ZIP.

=== v38.0 (Bug-Fix + Firebase Quota & Storage Saver + Security Hardening) ===
1. CRITICAL FIX: Added missing `updateDoc` Firestore import so Shared Family List tick/done sync works reliably.
2. Family Voice Note recorder fixed: timer cleanup on restart, `audio/mp4` fallback, `stopSpeaking()` before recording, `onerror` handling, and 400B/850KB size checks (prevents Firestore 1 MiB failures).
3. Firebase Storage & Quota Saver:
   - Auto-deletes stale `remote_commands` older than 24h (including "all" broadcasts with base64 voice notes) in both WebView & FamilyIntercomService.kt.
   - Omits empty `audio` field on text/control commands.
   - Auto-prunes old `chats` beyond latest 60 (throttled once per 24h) & bounds `memories` read with `limit(100)`.
   - `todos` toggle now uses `updateDoc` instead of `deleteDoc` + `addDoc` (50% fewer writes!).
   - Desk Robot heartbeat throttled from 60s -> 5 min (1,440 -> 288 writes/day, 80% fewer writes!) with 7-min online threshold.
   - Parallelized `clearDoneTodos` and `clearDoneFamilyList` with `Promise.allSettled`.
4. Android Native Fixes:
   - AlarmActivity.kt now uses `UtteranceProgressListener.onDone` so long Tamil reminders never get cut off mid-sentence.
   - FamilyIntercomService.kt now computes dynamic voice-note safety timeout (`duration + 5s`, capped 12s-45s).
   - MainActivity.kt TTS pitch clamp raised to `2.0f`.
5. Security Hardening:
   - WebView: `allowFileAccess = false`, origin-restricted mic/camera/geolocation grants (`kali-rajan-06.github.io` only), external HTTP/HTTPS links open in system browser.
   - Family Hub UI & logs now render via safe DOM APIs (`textContent` / `addEventListener`) instead of raw `innerHTML` interpolation (XSS-safe).
   - AndroidManifest: `android:allowBackup="false"`.
   - ReminderReceiver: verifies `ACTION_VOICE_REMINDER` and `ReminderStorage.contains(id)` to block spoofed intents.
6. Build/Docs Hygiene:
   - Updated versionCode 38 / versionName 38.0, `sw.js` cache `my-ai-robo-v38.0`, GitHub workflow artifact `My-AI-Robo-v38.0-APK`, README_APK.txt, and 4-in-1 face comment.
   - Note: For full protection of Firestore data, enable Anonymous/Email Firebase Auth and apply strict Firestore rules (`firestore.rules` included in zip).
   - APK reinstall recommended to get all native Android & security fixes.

=== v37.0 (Cute Mouse Eye + Pink Nose OLED Face Theme — 4-in-1 Face Cycle) ===
- Added 4th Face Theme: 🐭 Cute Mouse Face (#mouseBuddyFace) with glowing mouse ears, expressive glossy oval eyes + curved blinking arcs, twitching pink button nose, glowing whiskers, cute talking mouth, rosy cheeks, and Fullscreen Desk Robot scaling.
- 4-in-1 Face Cycle: 🦾 Jarvis Avatar -> 🥺 Cute Desk Buddy -> 🐭 Cute Mouse -> 🤖 Classic Eyes.
- Pure HTML/CSS/JS/SW update (no APK reinstall required if already on v36.0 APK).

=== v36.0 (Deep Bug-Fix Edition — 6 Critical/Medium Fixes) ===
1. Ordered Firestore REST polling (orderBy=createdMs desc) + auto-delete of 1-to-1 commands so new messages are never missed.
2. Zero Double-Speak on "Both (all)" broadcasts via markIntercomHandled() bridge between WebView and FamilyIntercomService.
3. Sequential Playback Queue + Automatic Volume Restoration (no cut-off Voice Notes, restores original phone volume after speaking).
4. Persistent SharedPreferences handledIds & lastSeenMs so Android service restarts never skip or replay messages.
5. Fixed Parent/Primary default target button highlight order in refreshHubTargetButtons().
6. Cleaned all remaining v14 Remote modal labels to use Parent / Primary / Life Partner consistently.

=== v35.0 (10-Min Eco Lock-Screen Sync + Firebase Quota Saver) ===
- App ON (Foreground): Instant (< 1 sec) 3-Way Voice Intercom via live Firestore listener.
- App OFF / Lock Screen (Background): Polls Firestore once every 10 minutes (600s) -> only ~432 reads/day across all 3 phones (0.86% of Firebase 50,000 daily free limit!) & near-zero battery drain.
- Chronological Playback: Multiple messages received during a 10-minute off window are sorted by timestamp and spoken in exact order.

=== My AI Robo v35.0 — 3-Way Family Intercom Hub & Lock-Screen Voice APK ===
- 3 Clean Device Roles: Primary Phone (Admin), Life Partner (Dedicated Split Family App), Parent (Home Desk Robot)
- Native Lock-Screen Voice Service (FamilyIntercomService.kt): Speaks incoming Text->Voice, Voice Notes & Family List alerts aloud even when the phone is locked (100% Play Protect Safe)
- 3-Way Intercom: Send Text->Voice or Voice Notes to Primary, Life Partner, Parent, or Both
- Live Shared Family List (Firestore family_lists): Add items, auto-announce to Primary, live Tick/Done sync across all 3 phones
- 0 Gemini API calls for all Family Intercom & Shared List actions

=== My AI Robo v33.0 — Clean Voice + Cute Desk Buddy Face Edition ===
- Removed Cartoon/Mice pitch voices completely (auto-migrates to Android System Voice)
- Kept ONLY 2 clean voice engines: Gemini API Male (Charon & Orus) + Android System Voice (0 API)
- Kept all 3 faces: Iron-Man Jarvis Avatar, Cute Desk Buddy OLED Face, and Classic Robot Eyes

=== My AI Robo v32.0 — Cute Desk Buddy Polish Edition ===
- Fix #1: Raised MainActivity.kt TTS pitch clamp (1.6f -> 2.0f) & separated 3 Cartoon Voice pitch/rate profiles so all 3 sound distinct even without APK reinstall
- Fix #2: Clean Ortomi OLED look in desk-buddy-mode (hid overlapping circular HUD rings & radial bars; kept ambient glow & floating particles outside the OLED screen)
- Fix #3: Fixed Settings Test button status so Android/Cartoon voice never shows Gemini 429 cooldown warnings

=== My AI Robo v31.0 — Cute Desk Buddy & Clean Voice Edition ===
- Cute Ortomi-style Desk Buddy Face (3-in-1 cycle: Jarvis Avatar -> Cute Desk Buddy -> Classic Robot Eyes)
- Adorable blinking crescent eyes (⌒ ⌒), pink/cyan glowing oval eyes, curious look-around & live sprout/heart emotions
- Clean Voice Picker:
  * 3 Cartoon / Cute Voices (0 API): Squeaky Mouse, Cute Desk Buddy, Mini Chibi Robo + cute chirp SFX
  * 2 Gemini API Male Voices ONLY: Charon & Orus (removed all 28 extra voices)
  * Android System Voice (0 API Offline)

=== My AI Robo v30.0 — Turbo Speed & Quota Saver Edition ===
- CRITICAL Fix: Added !isGeminiTtsInCooldown() guard inside speak() + clear cooldown message on Test button
- UI Sync Fix: toggleVoiceSaverTile() syncs deviceVoiceFields & Settings Save refreshes Voice Saver tile
- Dead Code Cleanup: Removed unused splitIntoTwoVoiceChunks()
- Turbo Speed #1: Smart Auto-Intent Live Search (only uses Google Search for live queries -> normal chat streams in ~350ms!)
- Turbo Speed #2: Slimmer prompt context (6 turns, 12 memories, 200 maxOutputTokens) for faster TTFT & shorter TTS
- Turbo Speed #3: Instant 0ms / 0-API Local Fast-Path for greetings, thanks, time & date
- Turbo Speed #4: Faster 10s Gemini TTS fallback timeout

=== My AI Robo v29.0 — API Quota Saver Edition ===
- Single Gemini TTS Mode: Removed 2-part split (50% fewer API calls per reply & zero parallel RPM 429 spikes)
- Smart 429 Cooldown Auto-Fallback: On HTTP 429/quota error, instantly falls back to Android Free Voice until next Midnight PT reset (1:30 PM IST) with 1-tap Reset Cooldown button
- 1-Tap Voice Saver Tile inside Apps Panel (Gemini 1-Call Saver <-> Android Free 0 API Calls)
- UI Polish: Increased caption-box max-height (92px -> 112px)

=== My AI Robo v28.0 — Iron-Man HUD Bug-Fix Edition ===
- Fix #1: Safe AudioContext unlock + never mute auto-play reminders/intercom when suspended
- Fix #2: classic-robo theme no longer hides #hudCore (Avatar & Eyes stay visible)
- Fix #3: Call detachAudioReactor() inside finishSpeaking()
- Fix #4: Universal WebView gradient for 6s Hologram Scan Line (removed color-mix())
- Fix #5: Fullscreen rounded-square corner clearance & viewport clamping for Radial Bars & Compass Ring

=== My AI Robo v27.0 — Iron-Man HUD Edition ===
- Real-Time Audio Reactor Visualizer (Web Audio API AnalyserNode + smooth fallback pulse)
- Sci-Fi Hologram Particles & Rotating HUD Compass/Degree Ring (60fps GPU-smooth canvas)
- 48 Radial Sound Bars (circular equalizer around the Avatar)
- Subtle Hologram Scan Line across Avatar every 6 seconds
- Theme-Synced Particles, Compass Ring, Sound Bars & Reactor Glow
- Pure HTML/CSS/JS/SW update (no APK reinstall needed if already on v23.0+)

MY AI ROBO v6.1 (Mobile Layout Fix + 2-Row HUD Header)
================================================================
சரிசெய்யப்பட்டவை (v6.1):
1. கீழே மறைந்திருந்த Text Box / Camera / Mic Bar சரிசெய்யப்பட்டது: Android 3-button navigation bar மற்றும் keyboard-க்கு மேலே எப்போதும் தெளிவாகத் தெரியும்படி fixed visualViewport layout + extra bottom clearance சேர்க்கப்பட்டது.
2. Top Bar 2-Row Header: அனைத்து 8 ஐகான்களும் (Wake, Notes, Auto, Theme, Contacts, Memory, Reminders, History) மற்றும் ⚙️ Settings பட்டனும் எந்த scroll-உம் இல்லாமல் திரையில் முழுதாகத் தெரியும்படி அமைக்கப்பட்டது.

Upload செய்யும் முறை:
1. இந்த ZIP ஃபைலை Extract செய்யவும்.
2. உள்ளே உள்ள 'index.html' மற்றும் 'sw.js' ஆகிய 2 ஃபைல்களையும் உங்கள் GitHub 'my-ai-robo' Repository-இல் Upload செய்து Commit changes கொடுக்கவும்.
3. 1 நிமிடம் கழித்து போனில் உள்ள ஆப்பைத் திறந்தால், அது தானாகவே v6.1-க்கு Auto-Update ஆகிவிடும்.


v6.4 Updates:
- Desk Robot Always-On Mode (Screen Wake Lock, Live Clock, Date, Battery %, idle eye blink)
- Free Live Weather via Open-Meteo (GPS or Kovilpatti fallback, zero API key)
- Offline Timer with HUD countdown & 3-beep alarm (zero API)
- Notes & Expenses Export (UTF-8 BOM CSV + WhatsApp Share)
- Instant Barge-in / Stop Speaking button


v7.0 Updates:
- Live Eye Tracking (on-device front camera motion tracking)
- Touch Face Reactions (double-tap / long-press 7 cute emotions)
- Live Voice Translator (Tamil <-> English)
- Ambient Focus Sound Generator (offline Rain, Space Drone, Gamma Focus)
- Tamil Quiz & Riddles Game Mode with Score Tracker
- Iron Man System Diagnostics Report
- Optional Local-Only Custom Avatar (privacy-safe localStorage)


v7.1 Ultra-Fast Voice Edition:
- Default Instant Device Voice + cleanTextForSpeech() (strips emojis/markdown, speaks INR naturally) + Android TTS keep-alive
- Gemini SSE Streaming (streamGenerateContent?alt=sse) + DNS preconnect + trimmed 8-turn context
- Live Interim STT (real-time voice preview + Android Chrome no-final text recovery + 160ms follow-up handoff)
- Zero-API Instant Offline Commands (Time, Date, Battery, Math)
