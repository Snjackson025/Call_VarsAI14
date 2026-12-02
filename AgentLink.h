#pragma once
// AgentLink: lets one Call_Vars agent chat with other agents over TCP.
// Every agent can listen for peers and connect out to peers at the same time,
// so any number of copies of the program form a small chat network.
// Messages carry text (chat) or raw 16-bit PCM audio (live voice line).

#include "NetCompat.h"
#include <atomic>
#include <cstdint>
#include <functional>
#include <memory>
#include <mutex>
#include <string>
#include <thread>
#include <vector>

enum class AgentMessageType : uint8_t {
    Hello = 'H',  // first message on a connection: payload is empty, "from" is the agent name
    Text  = 'T',  // UTF-8 chat text
    Audio = 'A'   // 16 kHz mono signed 16-bit little-endian PCM
};

struct AgentMessage {
    AgentMessageType type;
    std::string from;               // sending agent's name
    std::vector<uint8_t> payload;   // text bytes or PCM bytes

    std::string Text() const { return std::string(payload.begin(), payload.end()); }
};

class AgentLink {
public:
    typedef std::function<void(const AgentMessage&)> Handler;

    explicit AgentLink(const std::string& agentName);
    ~AgentLink();

    // Accept peers on this port (0.0.0.0). Returns false if the port can't be bound.
    bool Listen(uint16_t port);
    // Connect to a peer at host:port. Returns false on failure.
    bool Connect(const std::string& host, uint16_t port);

    // Called on a background thread for every message from any peer.
    void OnMessage(Handler handler);

    // Broadcast to every connected peer.
    void SendText(const std::string& text);
    void SendAudio(const int16_t* samples, size_t count);

    size_t PeerCount();
    const std::string& Name() const { return name; }
    void Shutdown();

private:
    struct Peer {
        socket_t sock;
        std::string name;
        std::thread reader;
        std::mutex writeLock;
        std::atomic<bool> alive;
        Peer() : sock(CV_INVALID_SOCKET), alive(true) {}
    };

    std::string name;
    socket_t listenSock;
    std::thread acceptThread;
    std::atomic<bool> running;
    std::mutex peersLock;
    std::vector<std::shared_ptr<Peer>> peers;
    std::mutex handlerLock;
    Handler handler;

    void AddPeer(socket_t s);
    void ReadLoop(std::shared_ptr<Peer> peer);
    void Broadcast(AgentMessageType type, const uint8_t* data, size_t size);
    static bool SendFrame(Peer& peer, AgentMessageType type, const std::string& from,
                          const uint8_t* data, size_t size);
    static bool RecvAll(socket_t s, uint8_t* buf, size_t size);
    static bool SendAll(socket_t s, const uint8_t* buf, size_t size);
};
