#include "VoiceAgent.h"
#include <cstdlib>
#include <iostream>
#include <sstream>

VoiceAgent::VoiceAgent(const std::string& name)
    : link(name),
      ai("You are " + name + ", a Call_Vars AI agent talking with other agents and a person. "
         "Keep replies short and conversational; they may be spoken aloud."),
      speakIncoming(true), autoReply(false), voiceLine(false) {
    equations.Initialize();
    link.OnMessage([this](const AgentMessage& m) { HandleIncoming(m); });
}

bool VoiceAgent::ParseSolve(const std::string& text, std::string& goal,
                            std::map<std::string, double>& vars) {
    std::istringstream in(text);
    std::string word;
    if (!(in >> word)) return false;
    for (auto& c : word) c = (char)tolower((unsigned char)c);
    if (word != "solve" && word != "/solve") return false;
    if (!(in >> goal)) return false;
    std::string token;
    while (in >> token) {
        size_t eq = token.find('=');
        if (eq == std::string::npos || eq == 0) return false;
        char* end = nullptr;
        double v = strtod(token.c_str() + eq + 1, &end);
        if (end == token.c_str() + eq + 1) return false;
        vars[token.substr(0, eq)] = v;
    }
    return true;
}

std::string VoiceAgent::Respond(const std::string& text) {
    std::lock_guard<std::mutex> g(respondLock);
    std::string goal;
    std::map<std::string, double> vars;
    if (ParseSolve(text, goal, vars)) {
        std::map<std::string, double> work = vars;
        double result = equations.Solve(goal, work);
        std::ostringstream out;
        out << goal << " = " << result;
        return out.str();
    }
    if (ai.Configured()) return ai.Ask(text);
    return "I can solve triangle equations, like: solve perimeter a=3 b=4. "
           "Set CALLVARS_AI_KEY to chat about anything else.";
}

void VoiceAgent::Reply(const std::string& text) {
    std::cout << "[" << link.Name() << "] " << text << std::endl;
    if (speakIncoming) speech.Say(text);
    link.SendText(text);
}

void VoiceAgent::HandleIncoming(const AgentMessage& msg) {
    if (msg.type == AgentMessageType::Audio) {
        if (!voiceLine) return;
        std::vector<int16_t> pcm(msg.payload.size() / 2);
        for (size_t i = 0; i < pcm.size(); ++i)
            pcm[i] = (int16_t)(msg.payload[i * 2] | (msg.payload[i * 2 + 1] << 8));
        audio.Play(pcm.data(), pcm.size());
        return;
    }
    if (msg.type != AgentMessageType::Text) return;

    std::string text = msg.Text();
    std::cout << "[" << msg.from << "] " << text << std::endl;
    if (speakIncoming) speech.Say(msg.from + " says: " + text);

    // Answer only messages addressed to this agent ("@Name ...") so two
    // auto-replying agents never loop forever.
    std::string tag = "@" + link.Name();
    if (autoReply && text.compare(0, tag.size(), tag) == 0) {
        std::string question = text.substr(tag.size());
        size_t start = question.find_first_not_of(" ,:");
        question = start == std::string::npos ? "" : question.substr(start);
        Reply("@" + msg.from + " " + Respond(question));
    }
}

void VoiceAgent::ToggleVoiceLine() {
    if (voiceLine) {
        voiceLine = false;
        audio.Stop();
        return;
    }
    bool started = audio.Start([this](const int16_t* s, size_t n) {
        if (voiceLine) link.SendAudio(s, n);
    });
    voiceLine = started;
}

void VoiceAgent::PrintHelp() {
    std::cout <<
        "  <text>            send a chat message to every connected agent\n"
        "  @Name <text>      address one agent (it answers when /auto is on)\n"
        "  /ai <text>        ask the AI service; the answer is spoken and shared\n"
        "  /talk             speak one phrase; it's sent as a message\n"
        "  /ask              speak a question; you hear this agent's answer\n"
        "  /voice            start or stop the live two-way voice line\n"
        "  /solve perimeter a=3 b=4   solve with the equation engine\n"
        "  /auto on|off      answer messages addressed to this agent\n"
        "  /speak on|off     read incoming messages out loud\n"
        "  /connect host:port  join another agent\n"
        "  /peers            how many agents are connected\n"
        "  /quit" << std::endl;
}

void VoiceAgent::RunConsole() {
    std::cout << "Agent '" << link.Name() << "' ready. AI service: "
              << (ai.Configured() ? "on" : "off (set CALLVARS_AI_KEY)")
              << ". Type /help." << std::endl;
    std::string line;
    while (std::getline(std::cin, line)) {
        if (line.empty()) continue;
        if (line == "/quit" || line == "/exit") break;
        else if (line == "/help") PrintHelp();
        else if (line == "/peers") std::cout << link.PeerCount() << " agent(s) connected" << std::endl;
        else if (line == "/voice") ToggleVoiceLine();
        else if (line == "/auto on" || line == "/auto off") {
            autoReply = (line == "/auto on");
            std::cout << "Auto-reply " << (autoReply ? "on" : "off") << std::endl;
        } else if (line == "/speak on" || line == "/speak off") {
            speakIncoming = (line == "/speak on");
            std::cout << "Speaking " << (speakIncoming ? "on" : "off") << std::endl;
        } else if (line.compare(0, 9, "/connect ") == 0) {
            std::string target = line.substr(9);
            size_t colon = target.rfind(':');
            if (colon == std::string::npos) { std::cout << "Use /connect host:port" << std::endl; continue; }
            bool ok = link.Connect(target.substr(0, colon), (uint16_t)atoi(target.c_str() + colon + 1));
            std::cout << (ok ? "Connected to " : "Could not reach ") << target << std::endl;
        } else if (line.compare(0, 4, "/ai ") == 0) {
            Reply(Respond(line.substr(4)));
        } else if (line.compare(0, 7, "/solve ") == 0) {
            Reply(Respond(line.substr(1)));
        } else if (line == "/talk") {
            std::string heard = speech.ListenOnce();
            if (heard.empty()) { std::cout << "Didn't catch that." << std::endl; continue; }
            std::cout << "[you said] " << heard << std::endl;
            link.SendText(heard);
        } else if (line == "/ask") {
            std::string heard = speech.ListenOnce();
            if (heard.empty()) { std::cout << "Didn't catch that." << std::endl; continue; }
            std::cout << "[you asked] " << heard << std::endl;
            std::string answer = Respond(heard);
            std::cout << "[" << link.Name() << "] " << answer << std::endl;
            speech.Say(answer);
        } else if (line[0] == '/') {
            std::cout << "Unknown command. Type /help." << std::endl;
        } else {
            link.SendText(line);
        }
    }
    if (voiceLine) ToggleVoiceLine();
    link.Shutdown();
}
