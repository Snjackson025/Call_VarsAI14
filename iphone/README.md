# Call_Vars AI for iPhone (version 3.9)

A web app version of the Android app that runs in Safari on iPhone.

Open: https://raw.githack.com/Snjackson025/Call_VarsAI14/iphone-3.9/iphone/index.html
(the earlier 3.5 build stays at https://raw.githack.com/Snjackson025/Call_VarsAI14/iphone-app/iphone/index.html).
Then in Safari tap Share, then Add to Home Screen. The version shows in Settings.

Live call with voice (male or female AI voices), a chat screen with copy, code and pictures,
camera vision, GPS, weather, ask ChatGPT or Gemini, drawing (sketches, drafts, blueprints),
memory, and an app maker: she builds single-file apps you can open, publish as a link
(to apps/ on the branch set in Settings) or share as a file. Package sends the whole app as one file.
Keys stay on the phone (localStorage) and are never in backups.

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
