#include "SelfTest.h"
#include "AgentLink.h"
#include "AIServiceAgent.h"
#include "VoiceAgent.h"
#include <chrono>
#include <functional>
#include <condition_variable>
#include <iostream>
#include <mutex>
#include <thread>

namespace {
int failures = 0;
void Check(bool ok, const std::string& what) {
    std::cout << (ok ? "  PASS  " : "  FAIL  ") << what << std::endl;
    if (!ok) ++failures;
}
}

int RunAgentSelfTest() {
    std::cout << "\n--- Agent self-test ---" << std::endl;
    failures = 0;

    // 1. Request parsing and the equation engine as a responder.
    std::string goal;
    std::map<std::string, double> vars;
    Check(VoiceAgent::ParseSolve("solve perimeter a=3 b=4", goal, vars) && goal == "perimeter" &&
          vars["a"] == 3 && vars["b"] == 4, "parse solve request");
    std::map<std::string, double> v2;
    Check(!VoiceAgent::ParseSolve("hello there", goal, v2), "ignore plain chat");

    // 2. AI service request/response handling (no network).
    Check(AIServiceAgent::JsonEscape("say \"hi\"\n") == "say \\\"hi\\\"\\n", "JSON escape");
    Check(AIServiceAgent::ExtractReply(
              "{\"choices\":[{\"index\":0,\"message\":{\"role\":\"assistant\",\"content\":\"Hi \\\"Beta\\\" \\u00e9\"}}]}")
              == "Hi \"Beta\" \xC3\xA9", "parse AI reply");
    Check(AIServiceAgent::ExtractReply("{\"error\":{\"message\":\"bad key\"}}").compare(0, 10, "[ai error]") == 0,
          "report AI error");

    // 3. Two agents talking over a real TCP connection.
    std::mutex m;
    std::condition_variable cv;
    std::string textAtA, helloAtA;
    std::vector<uint8_t> audioAtB;

    AgentLink a("Alpha"), b("Beta");
    a.OnMessage([&](const AgentMessage& msg) {
        std::lock_guard<std::mutex> g(m);
        if (msg.type == AgentMessageType::Hello) helloAtA = msg.from;
        if (msg.type == AgentMessageType::Text) textAtA = msg.Text();
        cv.notify_all();
    });
    b.OnMessage([&](const AgentMessage& msg) {
        std::lock_guard<std::mutex> g(m);
        if (msg.type == AgentMessageType::Audio) audioAtB = msg.payload;
        cv.notify_all();
    });

    uint16_t port = 0;
    for (uint16_t p = 47123; p < 47143 && !port; ++p) if (a.Listen(p)) port = p;
    Check(port != 0, "agent listens");
    Check(port != 0 && b.Connect("127.0.0.1", port), "second agent connects");

    auto waitFor = [&](std::function<bool()> done) {
        std::unique_lock<std::mutex> g(m);
        return cv.wait_for(g, std::chrono::seconds(5), done);
    };
    Check(waitFor([&] { return helloAtA == "Beta"; }), "agents exchange names");

    b.SendText("@Alpha solve perimeter a=3 b=4");
    Check(waitFor([&] { return textAtA == "@Alpha solve perimeter a=3 b=4"; }), "text message delivered");

    std::vector<int16_t> tone(AudioIO::kFrameSamples);
    for (size_t i = 0; i < tone.size(); ++i) tone[i] = (int16_t)((i % 40) * 800 - 16000);
    // Wait until Alpha has registered Beta as a peer before sending audio back.
    for (int i = 0; i < 50 && a.PeerCount() == 0; ++i) std::this_thread::sleep_for(std::chrono::milliseconds(20));
    a.SendAudio(tone.data(), tone.size());
    bool gotAudio = waitFor([&] { return audioAtB.size() == tone.size() * 2; });
    bool same = gotAudio;
    for (size_t i = 0; same && i < tone.size(); ++i)
        same = (int16_t)(audioAtB[i * 2] | (audioAtB[i * 2 + 1] << 8)) == tone[i];
    Check(same, "audio frame delivered intact");

    b.Shutdown();
    a.Shutdown();

    std::cout << "Agent self-test: " << (failures == 0 ? "PASS" : "FAIL") << std::endl;
    return failures == 0 ? 0 : 1;
}
