# Call_Vars AI for iPhone (version 4.0)

A web app version of the Android app that runs in Safari on iPhone.

Open: https://raw.githack.com/Snjackson025/Call_VarsAI14/iphone-4.0/iphone/index.html
(3.9 stays at https://raw.githack.com/Snjackson025/Call_VarsAI14/iphone-app/iphone/index.html).
Then in Safari tap Share, then Add to Home Screen. The version shows in Settings.

Live call with voice (male or female AI voices), a chat screen with copy, code and pictures,
camera vision, GPS, weather, ask ChatGPT or Gemini, drawing (sketches, drafts, blueprints),
memory, and an app maker: she builds single-file apps you can open, publish as a link
(to apps/ on the branch set in Settings) or share as a file. Package sends the whole app as one file.
Keys stay on the phone (localStorage) and are never in backups.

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
