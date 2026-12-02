#pragma once
// Speech: turns text into spoken audio (text-to-speech) and the user's voice
// into text (speech-to-text). Windows uses the built-in Speech API (SAPI 5),
// so no extra install or key is needed. Other platforms print instead.

#include <string>

class Speech {
public:
    Speech();
    ~Speech();

    // Speak text out loud without blocking the caller (queued, in order).
    void Say(const std::string& utf8Text);

    // Listen on the default mic for one spoken phrase and return it as text.
    // Returns an empty string on timeout or when recognition isn't available.
    std::string ListenOnce(int timeoutSeconds = 10);

    bool Available() const;

private:
    struct Impl;
    Impl* impl;
};
