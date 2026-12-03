# Call_Vars AI14 for Android

A FaceTime-style live call with an Emma-style AI:

- **Live face**: record two 10-second clips of yourself in the app (Face > listening clip, talking clip). The app loops
  them and switches to the talking clip while the AI speaks. Or use a photo, which breathes, blinks, nods and lip-syncs.
- **Real conversation**: listens while it talks, says "mm-hm" at your pauses, stops when you cut in, bold live captions.
- **Skills** (needs an AI key in Settings): writes code (shown on screen and saved), weather (Open-Meteo, your
  location), your phone's calendars (synced Google Calendar included), email (IMAP/SMTP with an app password),
  GitHub (personal access token), and the Call_Vars equation engine (same C++ code, via JNI).
- **Brain**: knows you and your projects, learns your GitHub repos, remembers facts from every call (edit them under Brain).
- **Settings** (full screen): voice, speed, her volume, call and media volume, permission switches with Allow buttons, what she may do on her own, AI service, accounts, her workspace.
- **+**: share a photo, video (frames + transcribed audio), audio (transcribed), or file with her.
- **Code workspace**: she writes files, runs JavaScript to test them, and opens HTML she builds full screen.
- It asks before sending email, adding events, filing issues or committing files.

## New in 3.6

Everything here is Play-Store-safe: no Accessibility service, no QUERY_ALL_PACKAGES, no installing or running
downloaded code, no SMS or call-log access. Each new permission is asked for only the first time its feature is
used, and anything she does on other devices, other apps or the network asks you first.

1. **Self-upgrade**: Google Play In-App Updates checks on start and from **Settings > Check for updates** (copies not
   installed from Play open the GitHub releases page instead). She can also *propose* a change to her own code
   (`propose_self_change`): a new branch and a **draft** pull request on this repo, only after you say yes in the call and
   tap to approve on screen. **Settings > Review permissions** lists every permission, its state, and Allow / Open settings.
2. **Backup**: **Settings > Backup** exports her workspace, memory, face clips and settings to a .zip (never tokens,
   passwords, API keys or SSH credentials) to share or save anywhere, and imports one back. Also links the
   [source code zip](https://github.com/Snjackson025/Call_VarsAI14/archive/refs/heads/master.zip).
3. **Remote machines (SSH)**: add your own computers in **Settings > Remote machines** (host, port, user, password or
   RSA/ECDSA private key; stored with EncryptedSharedPreferences). She shows the exact command and runs it only when you
   tap **Run**, every time; output appears on screen and she sums it up. First connections show the host key to trust.
4. **Screen sharing**: **⋯ > Share my screen**. Android asks for consent each time; a foreground service with a
   notification (Stop button) and a red bar in the app show while it runs. She notes what's on screen every few seconds
   and can look closely with `look_at_screen`.
5. **Voice-guided setup**: a spoken first-run walkthrough (AI key, voice, permissions, face clips); say *next*,
   *repeat*, *skip* or *do it*. Restart it from **Settings > Setup walkthrough**. Say *help* in a call (or ⋯ > Help) to
   hear how any feature works.
6. **AI video & music**: add a Replicate token in **Settings > AI video & music**. Ask for a song (`meta/musicgen`),
   a short video (`minimax/video-01`; both models can be changed), or a music video that makes both and plays them
   together. She asks before every generation because it uses your Replicate credits. Results go to
   `media/generated/` in her workspace with Share buttons.
7. **Bluetooth**: list paired devices and move call audio to a Bluetooth headset (setCommunicationDevice on Android
   12+, SCO before), back to the speaker or earpiece; say *switch to my headset*, or use **Settings > Bluetooth**.
8. **HD projection**: **⋯ > Show on a TV / Cast** shows her live face full screen on an HDMI / USB-C / Miracast
   display with the Presentation API at the display's best mode (1080p and up when supported). Wireless displays come
   from androidx.mediarouter live-video routes; Chromecast uses Android's screen cast.
9. **Connect to apps**: she can open installed apps by name, send a video, song, image or text into apps such as
   CapCut (or the share sheet when it isn't installed), and open Play Store pages for missing apps. She asks first.
10. **Hazard alerts**: **⋯ > Watch my surroundings** looks through the back camera (CameraX) every few seconds and
    speaks and vibrates on dangers like traffic, fire, stairs and obstacles. A red bar with Stop shows while it runs.
    **It is not a safety device.**
11. **Game coach**: **⋯ > Game coach** watches a phone game through screen sharing, or a console game (PlayStation,
    Xbox, Switch) through the back camera pointed at the TV, and gives quick tips by voice. No input injection.
12. **VR / Meta Quest**: **⋯ > VR mode** shows her face side by side for a Cardboard-style headset, with the stereo eye
    offsets and the copper ring's rotation driven by the C++ `VREngine` (JNI, `libcallvarsvr`); the voice call keeps
    going. The app also installs on Meta Quest as a 2D panel app (no hardware feature is required).

New permissions in 3.6: `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PROJECTION`, `BLUETOOTH_CONNECT`
(and `BLUETOOTH` on Android 11 and older), `VIBRATE`. Play Console needs the foreground-service declaration for
*media projection* (screen sharing).

Setup you do once: a Replicate API token for video and music; your SSH machines under Remote machines.

Build: `gradle -p android assembleDebug`, or the **Android APK** workflow, which publishes `Call_VarsAI14.apk`
at the `android-latest` release.
