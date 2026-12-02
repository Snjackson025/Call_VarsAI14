#include "AudioIO.h"
#include <iostream>

#ifdef _WIN32
#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif
#ifndef NOMINMAX
#define NOMINMAX
#endif
#include <windows.h>
#include <mmsystem.h>
#include <atomic>
#include <deque>
#include <mutex>
#include <thread>
#pragma comment(lib, "winmm.lib")

struct AudioIO::Impl {
    HWAVEIN waveIn = nullptr;
    HWAVEOUT waveOut = nullptr;
    HANDLE inEvent = nullptr;
    static const int kInBuffers = 4;
    WAVEHDR inHdr[kInBuffers];
    std::vector<int16_t> inData[kInBuffers];
    std::thread captureThread;
    std::atomic<bool> stop{false};
    CaptureHandler onCapture;

    std::mutex outLock;
    std::deque<WAVEHDR*> outPending;

    void ReapPlayed() {
        std::lock_guard<std::mutex> g(outLock);
        while (!outPending.empty() && (outPending.front()->dwFlags & WHDR_DONE)) {
            WAVEHDR* h = outPending.front();
            outPending.pop_front();
            waveOutUnprepareHeader(waveOut, h, sizeof(WAVEHDR));
            delete[] h->lpData;
            delete h;
        }
    }
};

static WAVEFORMATEX PcmFormat() {
    WAVEFORMATEX fmt = {};
    fmt.wFormatTag = WAVE_FORMAT_PCM;
    fmt.nChannels = 1;
    fmt.nSamplesPerSec = AudioIO::kSampleRate;
    fmt.wBitsPerSample = 16;
    fmt.nBlockAlign = 2;
    fmt.nAvgBytesPerSec = AudioIO::kSampleRate * 2;
    return fmt;
}

AudioIO::AudioIO() : running(false), impl(new Impl()) {}
AudioIO::~AudioIO() { Stop(); delete impl; }

bool AudioIO::Start(CaptureHandler onCapture) {
    if (running) return true;
    WAVEFORMATEX fmt = PcmFormat();
    impl->onCapture = onCapture;
    impl->stop = false;

    if (waveOutOpen(&impl->waveOut, WAVE_MAPPER, &fmt, 0, 0, CALLBACK_NULL) != MMSYSERR_NOERROR) {
        std::cout << "[audio] No speaker/output device available." << std::endl;
        impl->waveOut = nullptr;
        return false;
    }

    impl->inEvent = CreateEvent(nullptr, FALSE, FALSE, nullptr);
    if (waveInOpen(&impl->waveIn, WAVE_MAPPER, &fmt, (DWORD_PTR)impl->inEvent, 0, CALLBACK_EVENT) != MMSYSERR_NOERROR) {
        std::cout << "[audio] No microphone available; playback only." << std::endl;
        impl->waveIn = nullptr;
    }

    if (impl->waveIn) {
        for (int i = 0; i < Impl::kInBuffers; ++i) {
            impl->inData[i].assign(kFrameSamples, 0);
            WAVEHDR& h = impl->inHdr[i];
            ZeroMemory(&h, sizeof(h));
            h.lpData = (LPSTR)impl->inData[i].data();
            h.dwBufferLength = kFrameSamples * 2;
            waveInPrepareHeader(impl->waveIn, &h, sizeof(h));
            waveInAddBuffer(impl->waveIn, &h, sizeof(h));
        }
        waveInStart(impl->waveIn);
        Impl* p = impl;
        impl->captureThread = std::thread([p]() {
            while (!p->stop) {
                WaitForSingleObject(p->inEvent, 100);
                for (int i = 0; i < Impl::kInBuffers; ++i) {
                    WAVEHDR& h = p->inHdr[i];
                    if (!(h.dwFlags & WHDR_DONE) || p->stop) continue;
                    if (p->onCapture && h.dwBytesRecorded)
                        p->onCapture((const int16_t*)h.lpData, h.dwBytesRecorded / 2);
                    h.dwFlags &= ~WHDR_DONE;
                    waveInAddBuffer(p->waveIn, &h, sizeof(h));
                }
                p->ReapPlayed();
            }
        });
    }
    running = true;
    std::cout << "[audio] Live audio on (mic + speaker)." << std::endl;
    return true;
}

void AudioIO::Play(const int16_t* samples, size_t count) {
    if (!running || !impl->waveOut || count == 0) return;
    impl->ReapPlayed();
    WAVEHDR* h = new WAVEHDR();
    ZeroMemory(h, sizeof(WAVEHDR));
    char* data = new char[count * 2];
    memcpy(data, samples, count * 2);
    h->lpData = data;
    h->dwBufferLength = (DWORD)(count * 2);
    waveOutPrepareHeader(impl->waveOut, h, sizeof(WAVEHDR));
    {
        std::lock_guard<std::mutex> g(impl->outLock);
        impl->outPending.push_back(h);
    }
    waveOutWrite(impl->waveOut, h, sizeof(WAVEHDR));
}

void AudioIO::Stop() {
    if (!running) return;
    running = false;
    impl->stop = true;
    if (impl->waveIn) {
        waveInStop(impl->waveIn);
        waveInReset(impl->waveIn);
    }
    if (impl->captureThread.joinable()) impl->captureThread.join();
    if (impl->waveIn) {
        for (int i = 0; i < Impl::kInBuffers; ++i)
            waveInUnprepareHeader(impl->waveIn, &impl->inHdr[i], sizeof(WAVEHDR));
        waveInClose(impl->waveIn);
        impl->waveIn = nullptr;
    }
    if (impl->waveOut) {
        waveOutReset(impl->waveOut);
        impl->ReapPlayed();
        waveOutClose(impl->waveOut);
        impl->waveOut = nullptr;
    }
    if (impl->inEvent) { CloseHandle(impl->inEvent); impl->inEvent = nullptr; }
    std::cout << "[audio] Live audio off." << std::endl;
}

#else  // non-Windows stub

struct AudioIO::Impl {};
AudioIO::AudioIO() : running(false), impl(new Impl()) {}
AudioIO::~AudioIO() { Stop(); delete impl; }
bool AudioIO::Start(CaptureHandler) {
    std::cout << "[audio] Live audio is only implemented on Windows in this build." << std::endl;
    return false;
}
void AudioIO::Play(const int16_t*, size_t) {}
void AudioIO::Stop() { running = false; }

#endif
