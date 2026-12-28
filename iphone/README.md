# CallVarsAI214 for iPhone (version 4.9.37)

A web app version of the Android app that runs in Safari on iPhone.

Open: https://snjackson025.github.io/Call_VarsAI14/iphone/ (iPhone v4.9.37, served as a web page)

Older link: https://raw.githack.com/Snjackson025/Call_VarsAI14/iphone-3.9/iphone/index.html (version 3.9)
(the earlier 3.5 build stays at https://raw.githack.com/Snjackson025/Call_VarsAI14/iphone-app/iphone/index.html).
Then in Safari tap Share, then Add to Home Screen. The version shows in Settings.

Live call with voice (male or female AI voices), a chat screen with copy, code and pictures,
camera vision, GPS, weather, ask ChatGPT or Gemini, drawing (sketches, drafts, blueprints),
memory, and an app maker: she builds single-file apps you can open, publish as a link
(to apps/ on the branch set in Settings) or share as a file. Package sends the whole app as one file.
Keys stay on the phone (localStorage) and are never in backups.

## New in iPhone v4.9.37 (OpenAI billing test)

- **Test** on the OpenAI key in My Keys & Health now sends a tiny real paid request, not only the free model list. It shows, in large high-contrast text: **WORKING**, **NO CREDIT ON THIS ACCOUNT** (with "This key belongs to an OpenAI account with $0. Add credit to THAT account, or paste a key from the account you funded."), **RATE LIMITED, try again in a minute**, **KEY REJECTED**, or the specific error.
- It always shows **Key ending …abcd** so you can match the key at https://platform.openai.com/api-keys in each account. **Bills to organization** and **Project** are shown only when the browser can read those OpenAI response headers; Safari may hide them, and then only the key ending and status are shown.

## New in iPhone v4.9.29 (Pack 3)

- **Pro Suite (Docs, Grants, SpaceX & Lab)** (More menu, Settings, and the Orchestrator panel; or say "open pro suite", "open paystub", "open grants", "open astrology", "open spacex", "open public cams", "open protocols", "open drone link"). Seven tabs:
- **Docs, Spreadsheets & Paystubs**: real OOXML Word `.docx` and Excel `.xlsx` files (ZIP packages built in Safari) plus `.csv`, saved to Workspace `docs/`. Paystub Generator calculates regular + overtime (x1.5) or salary, federal/state/FICA/other deductions (dollars or %), automatic FICA (6.2% + 1.45%), net pay and YTD totals, and saves a printable HTML paystub plus a Word copy.
- **Grant Finder & Application Writer**: live Grants.gov search (public API, no key) with title, agency, opportunity number, open/close dates and links; drafts a structured application (AI model when connected, otherwise a structured offline template) saved as `.docx` + `.txt` in Workspace `grants/`, with Open Grants.gov Portal. You sign in and submit yourself.
- **Full Astrology Reader**: Julian Day, Sun, Moon, Mercury, Venus, Mars, Jupiter, Saturn, Rising sign, whole-sign and equal houses, major aspects, today's transits, city presets, optional AI reading.
- **SpaceX Public Data Hub**: latest launch, upcoming launches and rockets from the free SpaceX public data API (no key exists or is needed). If that API is down, live SpaceX launches from The Space Devs Launch Library 2 are shown and labeled as the fallback.
- **Public Live Cams**: Windy public webcams by city (optional Windy Webcams API key, tracked in My Keys & Health) and your own legal public camera URLs. Public feeds only.
- **Internet Protocols Toolkit**: HTTP/HTTPS inspector (limited by Safari CORS when a site does not allow cross-site reading), DNS-over-HTTPS, RDAP/WHOIS, WebSocket tester. TLS certificate details and TCP port checks need raw sockets, which Safari does not allow; the backend HTTPS health check is offered instead.
- **Camera Drone Link**: Wi-Fi camera drone stream viewer and saved drone profiles. DJI Tello UDP control runs in the Android app, because Safari cannot send UDP.

## New in iPhone v4.9.28 (Pack 2)

- **Media Machine & Meme Studio** (More menu and Settings; or say "open media machine", "open meme maker", "open free video").
- **Creditless Local Video Maker**: real videos made in Safari with canvas animation (photos from the iPhone or Workspace, or styled text scene cards), Ken Burns zoom/pan, wrapped cinema titles, 16:9 / 9:16 / 1:1, 4 themes, and a free Web Audio ambient music bed. Recorded with MediaRecorder as `video/mp4` when Safari supports it, otherwise `video/webm`. Saved to Workspace `media/creditless-<timestamp>.mp4` (or `.webm`) with Play, Download, Share and Send to Deploy. No API keys or credits. Recording runs in real time, so keep the screen open while it records.
- **Meme Maker**: photo from the iPhone or Workspace, or 6 built-in backdrops (Classic Dark, Viral Yellow, Gold Luxury, Cyber Neon, Comic Split, Breaking News Bar); top text, bottom text, watermark/tag; Classic Impact or Modern Top Caption Bar; 4 text sizes; live preview; full-resolution PNG (1080x1080 or the photo's shape) saved to Workspace `memes/meme-<timestamp>.png`.
- **Media Machine**: shelf of Workspace media (media, memes, studio, interviews, images) with Play/View, Download and Share. Tick items and use **Deploy to GitHub Pages** (uploads the media plus a responsive HTML5 showcase page with your saved GitHub token, then shows the live URL and QR code), **Deploy to Cloudinary** (real unsigned upload with the saved cloud name and preset, returns the live CDN URL with Copy), or **Share Everywhere** (iOS share sheet).

## New in iPhone v4.9.27 (Pack 1)

- **Skills, n8n & Dev Lab** (More menu and Settings; or say "open skills lab", "open n8n", "open GitHub repos", "open key generator").
- **Teachable Skills**: create, edit, delete, search, export/import JSON, and Run skills (name, goal, trigger phrase, ordered steps, linked repos). Running a skill sends its ordered steps to CallVars in chat and logs the run. Saying a skill's trigger phrase or "run skill <name>" runs it. Ships with 3 starter templates: n8n Webhook Automator, GitHub Tool Evaluator, Client Intake Checklist.
- **n8n**: save `n8n_url` and `n8n_api_key` (also in My Keys & Health, kept on this iPhone and out of backups). Test & List Workflows calls `GET <n8n_url>/api/v1/workflows` with `X-N8N-API-KEY`. Trigger Webhook POSTs real JSON and shows the live HTTP status and body. Generate Importable n8n Workflow JSON builds a real workflow (Webhook or Schedule trigger, HTTP Request or AI node, Respond to Webhook), saves it to Workspace as `<slug>.n8n.json`, and shares it for import into n8n.
- **GitHub Repo Recommender & Downloader**: live GitHub repository search (sorted by stars, your GitHub token used if saved), ranked by quality (stars, recent updates, license, query match, archived penalty). Each result has Open on GitHub, Download Repo Snapshot / README (README, file tree and repo.json saved to Workspace `repos/<owner>-<repo>/`), Open ZIP Download Link, and Attach to Skill.
- **Own Key Generator**: prefixed API keys (base64url or hex), 256-bit bearer tokens (64 hex, same format as the CallVars backend token, with Save as CallVars Backend Token), UUID v4, and HMAC-SHA256 signing secrets with a signature preview. Uses `crypto.getRandomValues`. It makes real keys for your own servers and apps, not for other companies' services.

## New in iPhone v4.9.26

- **Interview Mode** (More menu and Settings): set up the client, purpose and ordered questions before the call (Saul's 5 intake questions by default, or draft questions with AI before the call). During the call CallVars stays on script and reads each question in her male voice. Answers come from the Mic or typing. Every answer is saved instantly in localStorage (`cv_interview_<client>`), so closing or reloading resumes with "Welcome back. We left off at question N. Nothing was lost." Only the last 3 exchanges are kept as context. A System watch log records answer latency, slow responses over 15 seconds, repeated answers and repeated questions, with timestamps. At the end the timestamped report is saved to Workspace and shown for review: "Report ready. Nothing sends until you say yes." It is shared or downloaded only when you tap Approve & Share or Download Report.

## New in iPhone v4.9.25

- **Compute & Infrastructure Control Plane** (UAI-EOS Hub > 1 Hosting): save your CallVars Backend URL (load balancer / CDN) and backend Bearer token, then tap **Probe Live Cluster** to read live `/health`, `/metrics` and shard routing. Shows the load balancer and CDN headers, the server that answered with its real CPU, RAM and uptime, and the database topology. With no URL saved it says "Not Connected — deploy infra/ stack on your host and paste your Load Balancer / CDN URL". You can also run real SHA-256 and domain-check jobs on your backend. The backend is the `infra/` folder in this repo.
- **Autonomous General Orchestrator** (UAI-EOS Hub > General Orchestrator): plans a goal into steps, runs each step with your connected AI models (or your backend when connected), verifies each result and retries a failed step once, saves the result to 007 Memory & Knowledge, and posts and speaks What's Next. It is a planning and verification orchestrator, not sentient AGI.
- My Keys & Health now tracks `callvars_backend_url` and `callvars_backend_token`.

## New in iPhone v4.9.24 (full upgrade to match Android v4.9.24)

Open the **⋯ More** menu or **Settings**. Both list these hubs:

- **🔑 My Keys & Health / API Hub**: 28 keys, each with a large cyan-underlined box, a Paste button, Save, a live Test with a status badge, an explanation and a Get key link. Keys are stored only on this iPhone and are never put in backups. ElevenLabs scoped keys are tested by making a short speech clip.
- **🎨 Creative Studio**: a CREATE gallery with 19 templates in 2 columns (Featured, Cinema, Comics, Ads, Music, Character, Remake) and 14 animation styles, an AI Character Generator, and Watch & Remake (pulls frames from a video, describes them with Vision AI, and draws remake frames). Pictures use gpt-image-2.5-flare, then gpt-image-2. Creative Studio makes pictures and storyboard frames, not rendered video.
- **🎬 Screenplay Studio**: an ElevenLabs key box at the top, a screenplay parser (scenes, speakers, delivery notes), automatic casting across the built-in voices (Adam, Callum, Arnold, Antoni, Brian, Sarah) that you can change per character, and Play / Download for each line's audio. Audio is saved to Workspace.
- **💳 Payment QR Hub**: Square, PayPal, Cash App, Venmo and Chime links, each with a QR code and Share. It can also scan a payment QR from a photo when the browser supports BarcodeDetector.
- **🌐 UAI-EOS Hosting & Domain Hub**: Command Center plus all 7 engines (Hosting on GitHub Pages, Digital Lifeline, Domain Switchboard with Get a Domain and live RDAP/DNS availability checks, Data Architect, Nson, Omni Weaver, Knowledge).
- **🏢 Business Automation & Agent Swarm**: CRM leads and customers saved on the phone, with HubSpot and Salesforce sync when keys are set; Campaign Manager; real Resend / SendGrid email sends; Twilio calls and SMS and Vapi calls; Stripe, Mercury and Plaid balances. Every result is the real API response or the real error. Some services may refuse calls made directly from a browser.
- **📡 Live Studio**: front/back camera and mic preview, recording with MediaRecorder, and saved stream setups for RTMP / Restream / YouTube / Twitch / Facebook / TikTok Live with one-tap links. Safari cannot send RTMP itself, so the stream is started from the platform's app or Restream.
- **📁 Workspace**: every saved picture, audio clip, recording, script, app, import and backup, with Play / View, Edit (text and apps), Download, Share (iOS share sheet, or download if sharing isn't available) and Delete.
- **Chat & call polish**: links in chat are clickable; a "What's next" hint is posted and spoken when a workflow finishes; one consistent male voice (ElevenLabs Adam when an ElevenLabs key is set, otherwise OpenAI tts-1-hd onyx); movable, minimizable floating Orchestrator and Call panels.

All earlier 3.9 features still work.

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
