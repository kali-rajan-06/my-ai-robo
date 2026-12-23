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
