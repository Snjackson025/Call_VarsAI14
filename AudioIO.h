#pragma once
// AudioIO: full-duplex (bidirectional) audio. Captures the microphone and plays
// to the speakers at the same time, 16 kHz mono 16-bit PCM.
// Windows uses the waveIn/waveOut API (winmm). Other platforms get a silent stub
// so the project still builds and its self-test still runs.

#include <cstdint>
#include <functional>
#include <vector>

class AudioIO {
public:
    static const int kSampleRate = 16000;
    static const int kFrameSamples = 320;  // 20 ms per captured frame

    typedef std::function<void(const int16_t* samples, size_t count)> CaptureHandler;

    AudioIO();
    ~AudioIO();

    // Opens the default mic and speaker. Returns false when no device is available.
    bool Start(CaptureHandler onCapture);
    void Stop();
    bool IsRunning() const { return running; }

    // Queue samples for playback (non-blocking).
    void Play(const int16_t* samples, size_t count);

private:
    bool running;
    struct Impl;
    Impl* impl;
};
