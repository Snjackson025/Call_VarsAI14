#include "AIServiceAgent.h"
#include <cstdio>
#include <cstdlib>
#include <fstream>
#include <sstream>

#ifdef _WIN32
#define CV_POPEN _popen
#define CV_PCLOSE _pclose
#else
#define CV_POPEN popen
#define CV_PCLOSE pclose
#endif

namespace {
std::string Env(const char* name, const char* fallback) {
#ifdef _WIN32
    char* value = nullptr;
    size_t len = 0;
    std::string out = fallback;
    if (_dupenv_s(&value, &len, name) == 0 && value) { if (*value) out = value; free(value); }
    return out;
#else
    const char* v = std::getenv(name);
    return (v && *v) ? std::string(v) : std::string(fallback);
#endif
}
}

AIServiceAgent::AIServiceAgent(const std::string& systemPrompt) {
    url = Env("CALLVARS_AI_URL", "https://api.openai.com/v1/chat/completions");
    model = Env("CALLVARS_AI_MODEL", "gpt-4o-mini");
    if (!systemPrompt.empty()) history.push_back(std::make_pair(std::string("system"), systemPrompt));
}

bool AIServiceAgent::Configured() const { return !Env("CALLVARS_AI_KEY", "").empty(); }

void AIServiceAgent::Reset() {
    if (!history.empty() && history.front().first == "system") history.resize(1);
    else history.clear();
}

std::string AIServiceAgent::JsonEscape(const std::string& s) {
    std::string out;
    for (unsigned char c : s) {
        switch (c) {
        case '"': out += "\\\""; break;
        case '\\': out += "\\\\"; break;
        case '\n': out += "\\n"; break;
        case '\r': out += "\\r"; break;
        case '\t': out += "\\t"; break;
        default:
            if (c < 0x20) { char buf[8]; snprintf(buf, sizeof(buf), "\\u%04x", c); out += buf; }
            else out += (char)c;
        }
    }
    return out;
}

std::string AIServiceAgent::BuildRequest() const {
    std::ostringstream j;
    j << "{\"model\":\"" << JsonEscape(model) << "\",\"messages\":[";
    for (size_t i = 0; i < history.size(); ++i) {
        if (i) j << ",";
        j << "{\"role\":\"" << history[i].first << "\",\"content\":\"" << JsonEscape(history[i].second) << "\"}";
    }
    j << "]}";
    return j.str();
}

static void AppendUtf8(std::string& out, unsigned cp) {
    if (cp < 0x80) out += (char)cp;
    else if (cp < 0x800) { out += (char)(0xC0 | (cp >> 6)); out += (char)(0x80 | (cp & 0x3F)); }
    else if (cp < 0x10000) { out += (char)(0xE0 | (cp >> 12)); out += (char)(0x80 | ((cp >> 6) & 0x3F)); out += (char)(0x80 | (cp & 0x3F)); }
    else { out += (char)(0xF0 | (cp >> 18)); out += (char)(0x80 | ((cp >> 12) & 0x3F)); out += (char)(0x80 | ((cp >> 6) & 0x3F)); out += (char)(0x80 | (cp & 0x3F)); }
}

// Pulls choices[0].message.content out of a chat-completions response.
std::string AIServiceAgent::ExtractReply(const std::string& json) {
    size_t msg = json.find("\"message\"");
    size_t key = json.find("\"content\"", msg == std::string::npos ? 0 : msg);
    if (key == std::string::npos) {
        size_t err = json.find("\"message\"");
        return "[ai error] " + (err == std::string::npos ? std::string("no reply in response") : json.substr(0, 300));
    }
    size_t p = json.find(':', key);
    if (p == std::string::npos) return "[ai error] malformed response";
    ++p;
    while (p < json.size() && (json[p] == ' ' || json[p] == '\n' || json[p] == '\r' || json[p] == '\t')) ++p;
    if (p >= json.size() || json[p] != '"') return "[ai error] empty reply";
    std::string out;
    for (size_t i = p + 1; i < json.size(); ++i) {
        char c = json[i];
        if (c == '"') break;
        if (c != '\\' || i + 1 >= json.size()) { out += c; continue; }
        char e = json[++i];
        switch (e) {
        case 'n': out += '\n'; break;
        case 't': out += '\t'; break;
        case 'r': break;
        case 'b': case 'f': break;
        case 'u': {
            if (i + 4 >= json.size()) break;
            unsigned cp = (unsigned)strtoul(json.substr(i + 1, 4).c_str(), nullptr, 16);
            i += 4;
            if (cp >= 0xD800 && cp <= 0xDBFF && i + 6 < json.size() && json[i + 1] == '\\' && json[i + 2] == 'u') {
                unsigned lo = (unsigned)strtoul(json.substr(i + 3, 4).c_str(), nullptr, 16);
                cp = 0x10000 + ((cp - 0xD800) << 10) + (lo - 0xDC00);
                i += 6;
            }
            AppendUtf8(out, cp);
            break;
        }
        default: out += e;
        }
    }
    return out;
}

std::string AIServiceAgent::Ask(const std::string& userText) {
    if (!Configured()) return "[ai error] Set CALLVARS_AI_KEY to talk to an AI service.";
    history.push_back(std::make_pair(std::string("user"), userText));

    const char* bodyPath = "callvars_ai_request.json";
    {
        std::ofstream f(bodyPath, std::ios::binary);
        f << BuildRequest();
    }
    // The key is expanded by the shell from the environment, never written to disk.
#ifdef _WIN32
    std::string cmd = "curl -s -S -X POST \"" + url + "\" -H \"Content-Type: application/json\" "
                      "-H \"Authorization: Bearer %CALLVARS_AI_KEY%\" --data-binary @" + bodyPath + " 2>&1";
#else
    std::string cmd = "curl -s -S -X POST '" + url + "' -H 'Content-Type: application/json' "
                      "-H \"Authorization: Bearer $CALLVARS_AI_KEY\" --data-binary @" + bodyPath + " 2>&1";
#endif
    std::string response;
    FILE* pipe = CV_POPEN(cmd.c_str(), "r");
    if (pipe) {
        char buf[4096];
        size_t n;
        while ((n = fread(buf, 1, sizeof(buf), pipe)) > 0) response.append(buf, n);
        CV_PCLOSE(pipe);
    }
    std::remove(bodyPath);

    if (response.empty()) { history.pop_back(); return "[ai error] no response (is curl installed?)"; }
    std::string reply = ExtractReply(response);
    if (reply.compare(0, 10, "[ai error]") == 0) history.pop_back();
    else history.push_back(std::make_pair(std::string("assistant"), reply));
    return reply;
}
