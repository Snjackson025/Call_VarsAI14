#pragma once
// AIServiceAgent: chats with an outside AI service (any OpenAI-compatible
// chat-completions API: OpenAI, Azure OpenAI, OpenRouter, a local Ollama, ...).
//
// Configure with environment variables, so no key ever lives in the code:
//   CALLVARS_AI_KEY    API key (required)
//   CALLVARS_AI_URL    endpoint, default https://api.openai.com/v1/chat/completions
//   CALLVARS_AI_MODEL  model name, default gpt-4o-mini
// Requests go through curl, which ships with Windows 10 and later.

#include <string>
#include <utility>
#include <vector>

class AIServiceAgent {
public:
    explicit AIServiceAgent(const std::string& systemPrompt = "");

    bool Configured() const;
    // Sends the message (with the conversation so far) and returns the reply,
    // or a line starting with "[ai error]".
    std::string Ask(const std::string& userText);
    void Reset();

    // Exposed for the self-test.
    static std::string JsonEscape(const std::string& s);
    static std::string ExtractReply(const std::string& responseJson);

private:
    std::string url, model;
    std::vector<std::pair<std::string, std::string>> history;  // role, content
    std::string BuildRequest() const;
};
