# Call_Vars AI for iPhone (version 4.4)

A web app version of the Android app that runs in Safari on iPhone (iPhones can't install APKs).

Open: https://raw.githack.com/Snjackson025/Call_VarsAI14/iphone-4.4/iphone/index.html
(3.9 stays at https://raw.githack.com/Snjackson025/Call_VarsAI14/iphone-app/iphone/index.html).
Then in Safari tap Share, then Add to Home Screen (the new icon and name come from `apple-touch-icon.png` and
`manifest.webmanifest`). The version shows in Settings.

Files: `index.html` (the whole app), `avatar3d.jpg` (the built-in 3D character, same art as Android
`res/drawable-nodpi/avatar3d.jpg`), `apple-touch-icon.png`, `icon-192.png`, `icon-512.png` (from the Android 4.2 icon),
`manifest.webmanifest`.

## New in 4.4 (ported from Android 4.1-4.4.2 on master, as far as iPhone Safari allows)

- **3D character face** (default when you haven't added your own clips or photo): the same generated 3D-rendered face as
  Android, drawn on a canvas with the hand-placed landmarks from `FaceView.setPreset3D`: idle breathing and blinks, nods,
  3D head motion (CSS perspective rotateY / rotateX), lip-sync (her AI voice is decoded once with OfflineAudioContext into a
  60 Hz loudness envelope that drives the jaw; the phone voice uses word-boundary events and letter shapes), moods
  (listening / thinking / speaking) and VFX (mood-colored halo and rim light, light sweep, drifting particles, vignette).
  Settings: 3D character, Effects.
- **Live voice chat heard by OpenAI transcription** (Settings › How she hears you: Auto / OpenAI / Safari). Mic → 100 Hz
  high-pass → Whisper boost gain → limiter → 400 ms pre-roll, adaptive noise floor, 250 ms minimum utterance, end of turn from
  Response speed → resampled to 16 kHz mono, DC-blocked and gained to about -3 dBFS (+30 dB cap) → WAV →
  `gpt-4o-mini-transcribe` (language en, prompt "Call Vars, Call_VarsAI14.", temperature 0) with `whisper-1` as backup on
  error or empty → phantom filter (4.4.2 rules) → her turn. Mic meter and Heard line on the call screen.
- **Mic test**: level, what she heard, Play what she heard (the exact WAV sent), Copy diagnostics.
- **Whisper boost** (WebAudio GainNode driven by the measured level: up to +20 dB for quiet speech, little on silence, then a
  DynamicsCompressor as the limiter) and **Whisper back** (she answers in a whisper: gpt-4o-mini-tts instructions, or a quieter
  phone voice). Both start off, like Android 4.2.2.
- **Stay in the conversation** (on by default): no hang-up after a quiet spell; say "bye" / "goodbye" / "hang up" or tap End.
  Off: hangs up after 30 s of quiet. The screen stays awake during calls (Screen Wake Lock where iOS supports it).
- Optional **in-app "Hey Call Vars"** (Safari speech recognition) that only works while the app is open on screen.
- **Social videos** (4.1): add / record videos, save from a direct video link (when the site allows it), saved-video library
  in IndexedDB, Post: caption (AI can write one) copied to the clipboard and the video handed to TikTok, Instagram, Facebook, X,
  YouTube, Snapchat, Threads, WhatsApp or any app through the Web Share API (iOS Share sheet), plus Open-app buttons and
  "download your data" links. No scraping. Creative Studio cuts have "Save to Social videos & post". AI tool `post_video`.
- **Keys backup / restore**: encrypted `.cvkeys` file with a PIN (PBKDF2-HMAC-SHA256 150,000 rounds, AES-256-GCM, header as
  associated data), the same `CVKEYS1` format as Android 4.4.1, so backups move between Android and iPhone. Restore my keys
  button on the call screen when no key is set; KEY=VALUE import.
- Clearer reasons when the AI call fails (bad key, out of quota, rate limit, offline) from 4.2.1.
- Keeps the 4.0 `TOOL_LABEL` fix. New AI tools: `post_video`, `show_social_videos`, `mic_test`, `keys_backup`.

Not possible in an iPhone web app (also listed in the app's Help): always-listening wake word in the background or with the
screen off, call screening / answering calls, posting to an app without the Share sheet tap, choosing the mic source or phone
audio effects, a backup file that rewrites itself. Not ported in this build: Vosk offline transcription, the on-device offline
model, Live Studio RTMP streaming, OBD-II / Modbus machines, Gemini audio transcription, Fix-It barcode scanning.
Untested on a real iPhone.

## New in 4.0 (ported from the Android 4.0 build on branch v4.0-store, as far as iPhone Safari allows)

Still one self-contained HTML file. All 4.0 data lives on the phone in IndexedDB (`callvars4`).

- **Store agent** (More › Store agent). The default store is the built-in **Practice store, no real money or customers**:
  products, categories, inventory, suppliers with prices and lead times, 30 days of orders with payment states
  (paid / pending / failed / refunded / partially refunded), customer messages and expenses.
  Modules: store management (products, categories, AI or template descriptions), research (margin calculator with
  editable fee presets; AI product research labelled as an estimate), orders & payments, customer service (drafts,
  routine answers, escalation of refunds / damage / chargebacks / fraud / discounts / legal), marketing copy (drafts,
  share, "make the video" into Creative Studio), finance reports (7 / 30 days / all, by category, CSV export),
  inventory & restock (sales velocity, days of cover, supplier lead time).
- **Approval queue, same rules as Android**: the agent may update descriptions, organize categories, answer routine
  questions, write marketing, analyze sales and prepare restock plans. It must ask first for spending money, buying
  inventory, refunds, price changes over the owner's limit (10% by default, editable), supplier agreements, accessing
  or moving funds and legally binding commitments. Nothing is reported done unless it happened; every action is logged.
- **Daily check + owner report**: 9 steps (store status, orders, payments incl. a fraud-pattern check, inventory,
  customer inquiries, sales, problems, improvements, report). iPhone web apps can't run in the background, so it runs
  the first time the app is opened after the chosen time (9:00 AM by default) and says so in the app; "Add a daily
  calendar reminder" downloads an .ics with a daily alarm that links back to the app.
- **Real stores, honestly**: Shopify Admin, Amazon SP-API, eBay, Etsy, Walmart and Wix refuse browser calls and/or need
  secrets that can't safely live in a web page, so they're marked limited. WooCommerce (read-only REST key), Square and
  BigCommerce have a Test button and are marked limited if the service refuses (CORS). Instead: **Export products as
  CSV** for Shopify / Etsy / eBay / WooCommerce / generic, and **Open my store**, a spoken step-by-step walkthrough
  (Shopify, Etsy, eBay, WooCommerce, Amazon, Square, Walmart).
- **Voice guidance** on every 4.0 screen (🎙 Guide), spoken walkthroughs and reports, and voice input (🎙) for the store
  agent, history search, ideas, research and movie scripts.
- **App links**: editable list of apps with URL schemes (CapCut `capcut://`, TikTok, Instagram, YouTube, Shopify,
  Etsy Seller, eBay, Chime, Cash App, Venmo, PayPal, WhatsApp, Messages, Gmail, Outlook, Photos, Wyze, Ring...), an
  App Store fallback when an app doesn't open, and the Share sheet for text, pictures and videos. Payment apps only
  open. She can put an Open / Share button in the chat (`open_app`), since iOS only opens apps from a tap.
- **Full history**: every chat and call is saved; search (text + today / yesterday / 7 days), pin, tags, rename, resume
  (restores the conversation and her context), export one (Markdown) or all (JSON). **Ideas notebook** (type, talk, or
  "Find ideas" with AI) and **"What did we brainstorm yesterday?"** (button and voice tool `search_history`).
- **Creative Studio**: template library (8 built-in + AI-made templates), **Dimension lab** (3D scenes; 4D = 3D + time
  with gravity, collisions and sparks; 5D / 6D / 7D n-cube projections, labelled as visualizations), **movie mode**:
  script (AI or dictated) → storyboard → shot list → shots (on-phone renders, your photos and clips, AI pictures with
  your OpenAI key after a cost prompt) → assembled cut recorded with canvas capture + MediaRecorder (iOS 14.5+, app on
  screen), optional OpenAI voiceover, then Share to CapCut / Photos. Replicate AI video asks for cost approval and
  tries once; Replicate doesn't allow browser calls (CORS), so in Safari it reports "blocked" and you can copy the
  prompt and add the finished video file to the shot.
- **Report AI output**: "⚑ Report" under every AI message and the ⚑ button in Chat. Reports are saved on the phone
  (History › Reports), the message is hidden, she's told to avoid it, and you can share the report.
- Fix: tool calls in 3.9 referenced an undefined `TOOL_LABEL`, which made every tool call fail; 4.0 defines it.

Limited on iPhone in 4.0: background / scheduled daily check, most real store APIs, Replicate, recording the phone
voice into a video, opening apps without a tap. Untested on a real iPhone and real store accounts.

## New in 3.9 (ported from the Android 3.6-3.9 features, as far as iPhone Safari allows)

- **Response speed** (Settings, or the ⚡ button on the call screen): Fast / Balanced / Thorough presets,
  "wait after you stop talking" 0.30-2.00 s (Balanced 0.50 s), replies streamed and spoken sentence by sentence
  (each sentence's AI voice is fetched while the one before plays; falls back to the whole reply if the service
  doesn't stream), "interrupt her by talking" (off by default on iPhone because the speaker echoes; best with
  headphones or glasses), speaking speed 0.5x-2.0x, quick model for Fast (falls back to your main model).
- **Smart glasses** (⋯ > Smart glasses): AIXcore glasses pair to the iPhone as a Bluetooth headset and iOS routes call
  audio to them. "Look at glasses photo / video" picks one or more from Photos; videos become frames (video + canvas)
  plus the transcribed audio on OpenAI. "What am I looking at" uses the last glasses photo. Honest help: no live video,
  photos arrive after AIXcore syncs, save them to Photos and pick them here.
- **Security cameras** (⋯ > Security cameras): cameras kept on the phone; snapshot URL (refreshing JPEG), HLS (.m3u8,
  played natively by Safari) or WebRTC page; 4-up grid; "What do you see?" (one AI vision call) and opt-in AI watch every
  N seconds only while that camera is open (cost notice first, only when the picture changes, capped at 120 an hour).
  Ring opens the Ring app. Safari can't play RTSP: use go2rtc or docker-wyze-bridge, which serve HLS / WebRTC / snapshots.
- **Wyze** page: RTSP + go2rtc, docker-wyze-bridge (builds the HLS and snapshot addresses for you), or the Wyze app.
  No Wyze sign-in from the browser (Wyze blocks web pages with CORS).
- Also from 3.6-3.8: Watch my surroundings (back camera hazard hints, not a safety device), Game coach with the camera
  at the TV, Backup export / import (no keys), Check for updates, spoken help (`app_help`), voice tools
  (`glasses_look`, `look_at_camera`, `set_response_speed`, `open_app_link`...), and an in-app "iPhone vs Android" card.

Not possible in an iPhone web app (listed in the app): background wake word, voice lock, default assistant, the
glasses' touchpad button, Share from AIXcore, watching Photos, picking the Bluetooth device, RTSP / ONVIF directly,
Wyze sign-in, Chromecast / HDMI (use Screen Mirroring), screen sharing, SSH, Replicate video and music.
Left out for now: VR mode and self-change pull requests.

Camera tip: this page is https, so Safari blocks plain http:// cameras inside it. Give go2rtc https (tls_listen or
Tailscale HTTPS), or put the Package file in go2rtc's static_dir and open it from the bridge. For "what do you see",
let the bridge allow CORS (go2rtc `api: origin: "*"`).
