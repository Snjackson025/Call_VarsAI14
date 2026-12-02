# Call_Vars AI14 for Android

An Android version of Call_VarsAI14's live, Emma-style conversation:

- talks with you face to face: listens while it talks, says "mm-hm" at your pauses, stops when you cut in
- an animated face (pick any photo with **Face photo**): breathes, blinks, nods, lip-syncs
- the Call_Vars equation engine (the same C++ code): say or type `solve perimeter a=3 b=4`
- AI chat with any OpenAI-compatible service: add your key in **Settings**

Without an AI key it takes turns using Android's speech recognizer; with a key it runs full duplex
(Whisper speech-to-text, echo cancellation, barge-in). The VR engine stays Windows-only.

Build: `gradle -p android assembleDebug` (Android SDK + NDK), or run the **Android APK** workflow on GitHub.
