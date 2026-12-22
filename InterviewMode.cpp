// CallVars Interview Mode - smooth client interviews on calls.
// Born 2026-12-22: micro1's interview system crashed mid-interview on Saul;
// he diagnosed the bottleneck on record and filed the report.
// Saul's rules baked in:
//   - Broad package thinks BEFORE the call; during it, narrow. No straying.
//   - No looping context: only the last few exchanges ride along.
//   - Every answer saved the second it is spoken, local first.
//     Crash = resume from the last saved line, never from zero.
//   - Offline-safe core; sync when the line is clean, never mid-sentence.
//   - Evaluate while interviewing: watch latency/freezes/repeats, log them,
//     report writes itself, timestamped.
//   - Nothing sends until the human says yes.
//
// v4.9.26 additions (file format unchanged): tab/newline characters inside a
// question or answer are escaped as \t \n \\ so one exchange stays one line,
// and save() writes interview-<client>.save.tmp then renames it, so a crash
// mid-write never corrupts the saved session.

#include <iostream>
#include <fstream>
#include <string>
#include <vector>
#include <chrono>
#include <ctime>
#include <algorithm>
#include <cctype>
#include <cstdio>

static std::string nowStamp() {
    auto t = std::chrono::system_clock::to_time_t(std::chrono::system_clock::now());
    char buf[32];
    std::strftime(buf, sizeof buf, "%Y-%m-%d %H:%M:%S", std::localtime(&t));
    return buf;
}
static std::string lower(std::string s) {
    std::transform(s.begin(), s.end(), s.begin(),
                   [](unsigned char c) { return std::tolower(c); });
    return s;
}
static std::string esc(const std::string& s) {
    std::string o;
    for (char c : s) {
        if (c == '\\') o += "\\\\";
        else if (c == '\t') o += "\\t";
        else if (c == '\n') o += "\\n";
        else if (c == '\r') o += "\\r";
        else o += c;
    }
    return o;
}
static std::string unesc(const std::string& s) {
    std::string o;
    for (size_t i = 0; i < s.size(); ++i) {
        if (s[i] == '\\' && i + 1 < s.size()) {
            char n = s[++i];
            o += n == 't' ? '\t' : n == 'n' ? '\n' : n == 'r' ? '\r' : n;
        } else o += s[i];
    }
    return o;
}

struct Exchange { std::string question, answer, at; };
struct WatchLog { std::string event, at; };   // latency, freeze, repeat...

struct Interview {
    std::string client, purpose;
    std::vector<std::string> script;          // questions, in order
    std::vector<Exchange> done;               // saved answers
    std::vector<WatchLog> watch;              // system health during the call
    size_t next = 0;
    std::string file;                         // local-first save file

    // Context that rides along: last 3 exchanges only. No looping library.
    std::string context() const {
        std::string c;
        size_t start = done.size() > 3 ? done.size() - 3 : 0;
        for (size_t i = start; i < done.size(); ++i)
            c += "Q: " + done[i].question + "\nA: " + done[i].answer + "\n";
        return c;
    }
    void save() const {                       // after EVERY answer
        std::string tmp = file + ".tmp";
        {
            std::ofstream f(tmp, std::ios::trunc);
            f << esc(client) << "\n" << esc(purpose) << "\n" << next << "\n";
            for (auto& e : done) f << e.at << "\t" << esc(e.question) << "\t" << esc(e.answer) << "\n";
            f << "--watch--\n";
            for (auto& w : watch) f << w.at << "\t" << esc(w.event) << "\n";
            f.flush();
        }
        std::rename(tmp.c_str(), file.c_str());
    }
    bool resume() {                           // crash? pick up where it froze
        std::ifstream f(file);
        if (!f) return false;
        std::getline(f, client); client = unesc(client);
        std::getline(f, purpose); purpose = unesc(purpose);
        std::string n; std::getline(f, n);
        try { next = std::stoul(n); } catch (...) { next = 0; }
        done.clear(); watch.clear();
        std::string line; bool inWatch = false;
        while (std::getline(f, line)) {
            if (line == "--watch--") { inWatch = true; continue; }
            size_t a = line.find('\t'); if (a == std::string::npos) continue;
            if (inWatch) watch.push_back({unesc(line.substr(a + 1)), line.substr(0, a)});
            else {
                size_t b = line.find('\t', a + 1);
                if (b == std::string::npos) continue;
                done.push_back({unesc(line.substr(a + 1, b - a - 1)),
                                unesc(line.substr(b + 1)), line.substr(0, a)});
            }
        }
        return !done.empty() || next > 0;
    }
    void note(const std::string& event) {     // evaluate while interviewing
        watch.push_back({event, nowStamp()});
        save();
    }
    std::string report() const {              // writes itself, timestamped
        std::string r = "Interview report - " + client + " - " + purpose + "\n";
        for (auto& e : done)
            r += "[" + e.at + "] Q: " + e.question + "\n           A: " + e.answer + "\n";
        if (!watch.empty()) {
            r += "System watch:\n";
            for (auto& w : watch) r += "[" + w.at + "] " + w.event + "\n";
        }
        return r;
    }
};

struct CallVars {
    Interview iv;
    void say(const std::string& s) const {    // <-- voice-out on the call
        std::cout << "CallVars: " << s << "\n";
    }
    void run() {
        if (iv.resume())
            say("Welcome back. We left off at question " +
                std::to_string(iv.next + 1) + ". Nothing was lost.");
        else
            say("Hello " + iv.client + ". I will ask " +
                std::to_string(iv.script.size()) + " questions. Take your time.");
        std::string line;
        std::string lastAnswer;
        if (!iv.done.empty()) lastAnswer = iv.done.back().answer;
        while (iv.next < iv.script.size()) {
            say(iv.script[iv.next]);
            std::cout << iv.client << ": ";   // <-- voice-in on the call
            auto t0 = std::chrono::steady_clock::now();
            if (!std::getline(std::cin, line)) { iv.note("line dropped"); return; }
            auto ms = std::chrono::duration_cast<std::chrono::milliseconds>(std::chrono::steady_clock::now() - t0).count();
            if (lower(line) == "crash") {     // simulate today's freeze
                iv.note("system freeze simulated - session saved");
                say("..."); return;
            }
            iv.done.push_back({iv.script[iv.next], line, nowStamp()});
            ++iv.next;
            iv.save();                        // saved the second it is spoken
            iv.note("answer latency " + std::to_string(ms) + " ms" + (ms > 15000 ? " - slow response / freeze" : ""));
            if (!lastAnswer.empty() && lower(lastAnswer) == lower(line)) iv.note("repeated answer");
            lastAnswer = line;
        }
        say("That is everything. Thank you, " + iv.client + ".");
        std::cout << "\n" << iv.report();
        say("Report ready. Nothing sends until you say yes.");
    }
};

int main(int argc, char** argv) {
    CallVars cv;
    cv.iv.client = argc > 1 ? argv[1] : "Client";
    cv.iv.purpose = "intake interview";
    cv.iv.file = "interview-" + lower(cv.iv.client) + ".save";
    cv.iv.script = {
        "What is your name, and what do you need help with?",
        "When did this start?",
        "What have you tried so far?",
        "What does a good outcome look like for you?",
        "Is there anything else I should know?",
    };
    cv.run();
    return 0;
}
