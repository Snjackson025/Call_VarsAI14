#define VOICE_AGENT_IMPLEMENTATION
#include "VoiceAgent/VoiceAgent.h"
#include "AIEquationEngine.h"
#include "SelfTest.h"
#include "VoiceAgent.h"
#include <cstdlib>
#include <iostream>
#include <map>
#include <string>
#include <vector>

static int RunEquationDemo() {
    AIEquationEngine engine;

    engine.Initialize();

    std::map<std::string, double> vars;
    vars["a"] = 3;
    vars["b"] = 4;

    engine.Solve("perimeter", vars);

    return 0;
}

static void Usage() {
    std::cout <<
        "Call_VarsAI14\n"
        "  (no arguments)                 run the equation demo\n"
        "  --selftest                     run the equation demo and the agent self-test\n"
        "  --agent NAME [--listen PORT] [--connect HOST:PORT ...]\n"
        "  --agent NAME --live            face-to-face conversation with an animated face\n"
        "                                 start an interactive voice/chat agent\n";
}

int main(int argc, char** argv) {
    {   // Live face-to-face conversation (VoiceAgent/README.md): --agent NAME --live
        bool live = false;
        for (int i = 1; i < argc; ++i) if (std::string(argv[i]) == "--live") live = true;
        if (live || (argc > 1 && std::string(argv[1]) == "--agent-selftest")) {
            int va = voice_agent::Main(argc, argv);
            if (va >= 0) return va;
        }
    }
    std::vector<std::string> args(argv + 1, argv + argc);
    if (args.empty()) return RunEquationDemo();

    if (args[0] == "--selftest") {
        RunEquationDemo();
        return RunAgentSelfTest();
    }

    if (args[0] == "--agent" && args.size() >= 2) {
        VoiceAgent agent(args[1]);
        for (size_t i = 2; i + 1 < args.size(); i += 2) {
            if (args[i] == "--listen") {
                int port = atoi(args[i + 1].c_str());
                if (!agent.Listen((uint16_t)port)) { std::cout << "Could not listen on port " << port << std::endl; return 1; }
                std::cout << "Listening for agents on port " << port << std::endl;
            } else if (args[i] == "--connect") {
                const std::string& t = args[i + 1];
                size_t colon = t.rfind(':');
                if (colon == std::string::npos ||
                    !agent.Connect(t.substr(0, colon), (uint16_t)atoi(t.c_str() + colon + 1))) {
                    std::cout << "Could not connect to " << t << std::endl;
                    return 1;
                }
            }
        }
        agent.RunConsole();
        return 0;
    }

    Usage();
    return args[0] == "--help" ? 0 : 1;
}
