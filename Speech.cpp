#include "Speech.h"
#include <iostream>

#ifdef _WIN32
#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif
#ifndef NOMINMAX
#define NOMINMAX
#endif
#include <windows.h>
#include <sapi.h>
#include <atomic>
#include <condition_variable>
#include <deque>
#include <mutex>
#include <thread>
#pragma comment(lib, "sapi.lib")
#pragma comment(lib, "ole32.lib")

namespace {
std::wstring Widen(const std::string& s) {
    if (s.empty()) return std::wstring();
    int n = MultiByteToWideChar(CP_UTF8, 0, s.c_str(), (int)s.size(), nullptr, 0);
    std::wstring w(n, L'\0');
    MultiByteToWideChar(CP_UTF8, 0, s.c_str(), (int)s.size(), &w[0], n);
    return w;
}
std::string Narrow(const wchar_t* w) {
    if (!w || !*w) return std::string();
    int n = WideCharToMultiByte(CP_UTF8, 0, w, -1, nullptr, 0, nullptr, nullptr);
    std::string s(n > 0 ? n - 1 : 0, '\0');
    if (n > 1) WideCharToMultiByte(CP_UTF8, 0, w, -1, &s[0], n, nullptr, nullptr);
    return s;
}
void FreeEvent(SPEVENT& e) {
    if (e.elParamType == SPET_LPARAM_IS_OBJECT && e.lParam) ((IUnknown*)e.lParam)->Release();
    else if ((e.elParamType == SPET_LPARAM_IS_POINTER || e.elParamType == SPET_LPARAM_IS_STRING) && e.lParam)
        CoTaskMemFree((void*)e.lParam);
}
}

struct Speech::Impl {
    std::thread worker;
    std::mutex lock;
    std::condition_variable cv;
    std::deque<std::wstring> queue;
    bool stop = false;
    std::atomic<bool> ttsOk{false};

    void Run() {
        CoInitializeEx(nullptr, COINIT_MULTITHREADED);
        ISpVoice* voice = nullptr;
        if (SUCCEEDED(CoCreateInstance(CLSID_SpVoice, nullptr, CLSCTX_ALL, IID_ISpVoice, (void**)&voice)))
            ttsOk = true;
        for (;;) {
            std::wstring text;
            {
                std::unique_lock<std::mutex> g(lock);
                cv.wait(g, [this] { return stop || !queue.empty(); });
                if (stop && queue.empty()) break;
                text = queue.front();
                queue.pop_front();
            }
            if (voice) voice->Speak(text.c_str(), SPF_DEFAULT, nullptr);
        }
        if (voice) voice->Release();
        CoUninitialize();
    }
};

Speech::Speech() : impl(new Impl()) {
    impl->worker = std::thread([this] { impl->Run(); });
}

Speech::~Speech() {
    {
        std::lock_guard<std::mutex> g(impl->lock);
        impl->stop = true;
    }
    impl->cv.notify_all();
    if (impl->worker.joinable()) impl->worker.join();
    delete impl;
}

bool Speech::Available() const { return impl->ttsOk; }

void Speech::Say(const std::string& utf8Text) {
    {
        std::lock_guard<std::mutex> g(impl->lock);
        impl->queue.push_back(Widen(utf8Text));
    }
    impl->cv.notify_one();
}

std::string Speech::ListenOnce(int timeoutSeconds) {
    std::string heard;
    HRESULT init = CoInitializeEx(nullptr, COINIT_MULTITHREADED);
    ISpRecognizer* rec = nullptr;
    ISpRecoContext* ctx = nullptr;
    ISpRecoGrammar* grammar = nullptr;

    bool ok = SUCCEEDED(CoCreateInstance(CLSID_SpSharedRecognizer, nullptr, CLSCTX_ALL,
                                         IID_ISpRecognizer, (void**)&rec)) &&
              SUCCEEDED(rec->CreateRecoContext(&ctx)) &&
              SUCCEEDED(ctx->SetNotifyWin32Event()) &&
              SUCCEEDED(ctx->SetInterest(SPFEI(SPEI_RECOGNITION), SPFEI(SPEI_RECOGNITION))) &&
              SUCCEEDED(ctx->CreateGrammar(0, &grammar)) &&
              SUCCEEDED(grammar->LoadDictation(nullptr, SPLO_STATIC)) &&
              SUCCEEDED(grammar->SetDictationState(SPRS_ACTIVE));

    if (!ok) {
        std::cout << "[speech] Speech recognition isn't available on this PC." << std::endl;
    } else {
        std::cout << "[speech] Listening..." << std::endl;
        DWORD deadline = GetTickCount() + (DWORD)timeoutSeconds * 1000;
        while (heard.empty() && GetTickCount() < deadline) {
            if (ctx->WaitForNotifyEvent(250) != S_OK) continue;
            SPEVENT evt;
            ULONG fetched = 0;
            while (SUCCEEDED(ctx->GetEvents(1, &evt, &fetched)) && fetched == 1) {
                if (evt.eEventId == SPEI_RECOGNITION && evt.elParamType == SPET_LPARAM_IS_OBJECT) {
                    ISpRecoResult* result = (ISpRecoResult*)evt.lParam;
                    LPWSTR text = nullptr;
                    if (SUCCEEDED(result->GetText(SP_GETWHOLEPHRASE, SP_GETWHOLEPHRASE, TRUE, &text, nullptr))) {
                        heard = Narrow(text);
                        CoTaskMemFree(text);
                    }
                }
                FreeEvent(evt);
                fetched = 0;
            }
        }
        grammar->SetDictationState(SPRS_INACTIVE);
    }
    if (grammar) grammar->Release();
    if (ctx) ctx->Release();
    if (rec) rec->Release();
    if (SUCCEEDED(init)) CoUninitialize();
    return heard;
}

#else  // non-Windows stub

struct Speech::Impl {};
Speech::Speech() : impl(new Impl()) {}
Speech::~Speech() { delete impl; }
bool Speech::Available() const { return false; }
void Speech::Say(const std::string& text) { std::cout << "[say] " << text << std::endl; }
std::string Speech::ListenOnce(int) {
    std::cout << "[speech] Speech recognition is only implemented on Windows in this build." << std::endl;
    return std::string();
}

#endif
