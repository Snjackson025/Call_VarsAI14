#include "AgentLink.h"
#include <cstring>
#include <iostream>

namespace {
#ifdef _WIN32
struct WinsockInit {
    WinsockInit() { WSADATA d; WSAStartup(MAKEWORD(2, 2), &d); }
    ~WinsockInit() { WSACleanup(); }
};
WinsockInit& Winsock() { static WinsockInit w; return w; }
#endif

// Frame: [type:1][nameLen:2 BE][payloadLen:4 BE][name][payload]
const uint32_t kMaxPayload = 16 * 1024 * 1024;
}

AgentLink::AgentLink(const std::string& agentName)
    : name(agentName), listenSock(CV_INVALID_SOCKET), running(true) {
#ifdef _WIN32
    Winsock();
#endif
}

AgentLink::~AgentLink() { Shutdown(); }

void AgentLink::OnMessage(Handler h) {
    std::lock_guard<std::mutex> g(handlerLock);
    handler = h;
}

bool AgentLink::Listen(uint16_t port) {
    listenSock = socket(AF_INET, SOCK_STREAM, IPPROTO_TCP);
    if (listenSock == CV_INVALID_SOCKET) return false;

    int yes = 1;
    setsockopt(listenSock, SOL_SOCKET, SO_REUSEADDR, (const char*)&yes, sizeof(yes));

    sockaddr_in addr;
    std::memset(&addr, 0, sizeof(addr));
    addr.sin_family = AF_INET;
    addr.sin_addr.s_addr = htonl(INADDR_ANY);
    addr.sin_port = htons(port);

    if (bind(listenSock, (sockaddr*)&addr, sizeof(addr)) != 0 || listen(listenSock, 8) != 0) {
        cv_close_socket(listenSock);
        listenSock = CV_INVALID_SOCKET;
        return false;
    }

    acceptThread = std::thread([this]() {
        while (running) {
            socket_t s = accept(listenSock, nullptr, nullptr);
            if (s == CV_INVALID_SOCKET) break;
            if (!running) { cv_close_socket(s); break; }
            AddPeer(s);
        }
    });
    return true;
}

bool AgentLink::Connect(const std::string& host, uint16_t port) {
    addrinfo hints;
    std::memset(&hints, 0, sizeof(hints));
    hints.ai_family = AF_INET;
    hints.ai_socktype = SOCK_STREAM;
    addrinfo* result = nullptr;
    std::string portStr = std::to_string(port);
    if (getaddrinfo(host.c_str(), portStr.c_str(), &hints, &result) != 0 || !result) return false;

    socket_t s = CV_INVALID_SOCKET;
    for (addrinfo* p = result; p; p = p->ai_next) {
        s = socket(p->ai_family, p->ai_socktype, p->ai_protocol);
        if (s == CV_INVALID_SOCKET) continue;
        if (connect(s, p->ai_addr, (int)p->ai_addrlen) == 0) break;
        cv_close_socket(s);
        s = CV_INVALID_SOCKET;
    }
    freeaddrinfo(result);
    if (s == CV_INVALID_SOCKET) return false;
    AddPeer(s);
    return true;
}

void AgentLink::AddPeer(socket_t s) {
    int yes = 1;
    setsockopt(s, IPPROTO_TCP, TCP_NODELAY, (const char*)&yes, sizeof(yes));

    std::shared_ptr<Peer> peer = std::make_shared<Peer>();
    peer->sock = s;
    SendFrame(*peer, AgentMessageType::Hello, name, nullptr, 0);
    {
        std::lock_guard<std::mutex> g(peersLock);
        peers.push_back(peer);
    }
    peer->reader = std::thread(&AgentLink::ReadLoop, this, peer);
}

void AgentLink::ReadLoop(std::shared_ptr<Peer> peer) {
    while (running && peer->alive) {
        uint8_t header[7];
        if (!RecvAll(peer->sock, header, sizeof(header))) break;

        AgentMessage msg;
        msg.type = (AgentMessageType)header[0];
        uint16_t nameLen = (uint16_t)((header[1] << 8) | header[2]);
        uint32_t payloadLen = ((uint32_t)header[3] << 24) | ((uint32_t)header[4] << 16) |
                              ((uint32_t)header[5] << 8) | (uint32_t)header[6];
        if (payloadLen > kMaxPayload) break;

        std::vector<uint8_t> nameBuf(nameLen);
        if (nameLen && !RecvAll(peer->sock, nameBuf.data(), nameLen)) break;
        msg.from.assign(nameBuf.begin(), nameBuf.end());
        msg.payload.resize(payloadLen);
        if (payloadLen && !RecvAll(peer->sock, msg.payload.data(), payloadLen)) break;

        if (msg.type == AgentMessageType::Hello) {
            peer->name = msg.from;
            std::cout << "[link] " << name << " connected to agent '" << peer->name << "'" << std::endl;
        }

        Handler h;
        {
            std::lock_guard<std::mutex> g(handlerLock);
            h = handler;
        }
        if (h) h(msg);
    }
    peer->alive = false;
}

bool AgentLink::SendFrame(Peer& peer, AgentMessageType type, const std::string& from,
                          const uint8_t* data, size_t size) {
    if (!peer.alive) return false;
    uint16_t nameLen = (uint16_t)from.size();
    uint32_t len = (uint32_t)size;
    uint8_t header[7] = {
        (uint8_t)type,
        (uint8_t)(nameLen >> 8), (uint8_t)(nameLen & 0xFF),
        (uint8_t)(len >> 24), (uint8_t)(len >> 16), (uint8_t)(len >> 8), (uint8_t)len
    };
    std::lock_guard<std::mutex> g(peer.writeLock);
    bool ok = SendAll(peer.sock, header, sizeof(header)) &&
              SendAll(peer.sock, (const uint8_t*)from.data(), from.size()) &&
              (size == 0 || SendAll(peer.sock, data, size));
    if (!ok) peer.alive = false;
    return ok;
}

void AgentLink::Broadcast(AgentMessageType type, const uint8_t* data, size_t size) {
    std::vector<std::shared_ptr<Peer>> snapshot;
    {
        std::lock_guard<std::mutex> g(peersLock);
        snapshot = peers;
    }
    for (auto& p : snapshot) SendFrame(*p, type, name, data, size);
}

void AgentLink::SendText(const std::string& text) {
    Broadcast(AgentMessageType::Text, (const uint8_t*)text.data(), text.size());
}

void AgentLink::SendAudio(const int16_t* samples, size_t count) {
    // PCM goes on the wire little-endian regardless of host order.
    std::vector<uint8_t> bytes(count * 2);
    for (size_t i = 0; i < count; ++i) {
        uint16_t v = (uint16_t)samples[i];
        bytes[i * 2] = (uint8_t)(v & 0xFF);
        bytes[i * 2 + 1] = (uint8_t)(v >> 8);
    }
    Broadcast(AgentMessageType::Audio, bytes.data(), bytes.size());
}

size_t AgentLink::PeerCount() {
    std::lock_guard<std::mutex> g(peersLock);
    size_t n = 0;
    for (auto& p : peers) if (p->alive) ++n;
    return n;
}

void AgentLink::Shutdown() {
    if (!running.exchange(false)) return;
    if (listenSock != CV_INVALID_SOCKET) {
#ifdef _WIN32
        shutdown(listenSock, SD_BOTH);
#else
        shutdown(listenSock, SHUT_RDWR);
#endif
        cv_close_socket(listenSock);
        listenSock = CV_INVALID_SOCKET;
    }
    if (acceptThread.joinable()) acceptThread.join();

    std::vector<std::shared_ptr<Peer>> snapshot;
    {
        std::lock_guard<std::mutex> g(peersLock);
        snapshot.swap(peers);
    }
    for (auto& p : snapshot) {
        p->alive = false;
#ifdef _WIN32
        shutdown(p->sock, SD_BOTH);
#else
        shutdown(p->sock, SHUT_RDWR);
#endif
        cv_close_socket(p->sock);
        if (p->reader.joinable()) p->reader.join();
    }
}

bool AgentLink::RecvAll(socket_t s, uint8_t* buf, size_t size) {
    size_t got = 0;
    while (got < size) {
        int n = recv(s, (char*)buf + got, (int)(size - got), 0);
        if (n <= 0) return false;
        got += (size_t)n;
    }
    return true;
}

bool AgentLink::SendAll(socket_t s, const uint8_t* buf, size_t size) {
    size_t sent = 0;
    while (sent < size) {
#ifdef _WIN32
        int n = send(s, (const char*)buf + sent, (int)(size - sent), 0);
#else
        int n = (int)send(s, (const char*)buf + sent, size - sent, MSG_NOSIGNAL);
#endif
        if (n <= 0) return false;
        sent += (size_t)n;
    }
    return true;
}
