#pragma once
// VoiceAgent: the interactive Call_Vars agent. It ties together
//   - AgentLink       chat with other agents over the network
//   - AudioIO         live two-way voice line with those agents
//   - Speech          spoken responses (text-to-speech) and voice commands (speech-to-text)
//   - AIServiceAgent  responses from an outside AI service
//   - AIEquationEngine the existing equation solver, so agents can ask it to solve
//
// Run:  Call_VarsAI14.exe --agent Alpha --listen 5050
//       Call_VarsAI14.exe --agent Beta  --connect 127.0.0.1:5050
// Then type /help.

#include "AgentLink.h"
#include "AudioIO.h"
#include "Speech.h"
#include "AIServiceAgent.h"
#include "AIEquationEngine.h"
#include <atomic>
#include <mutex>
#include <string>

class VoiceAgent {
public:
    explicit VoiceAgent(const std::string& name);

    bool Listen(uint16_t port) { return link.Listen(port); }
    bool Connect(const std::string& host, uint16_t port) { return link.Connect(host, port); }

    // Reads commands from the console until /quit.
    void RunConsole();

    // Produces this agent's response to a message: solves equations itself
    // ("solve perimeter a=3 b=4"), otherwise asks the AI service.
    std::string Respond(const std::string& text);

    // Parses "solve <goal> a=3 b=4". Returns false if the text isn't a solve request.
    static bool ParseSolve(const std::string& text, std::string& goal,
                           std::map<std::string, double>& vars);

private:
    AgentLink link;
    AudioIO audio;
    Speech speech;
    AIServiceAgent ai;
    AIEquationEngine equations;
    std::mutex respondLock;
    std::atomic<bool> speakIncoming;
    std::atomic<bool> autoReply;
    std::atomic<bool> voiceLine;

    void HandleIncoming(const AgentMessage& msg);
    void Reply(const std::string& text);
    void ToggleVoiceLine();
    void PrintHelp();
};
