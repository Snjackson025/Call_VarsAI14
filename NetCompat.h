#pragma once
// Minimal socket portability layer (Winsock on Windows, BSD sockets elsewhere).
#ifdef _WIN32
#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif
#ifndef NOMINMAX
#define NOMINMAX
#endif
#include <winsock2.h>
#include <ws2tcpip.h>
#pragma comment(lib, "ws2_32.lib")
typedef SOCKET socket_t;
#define CV_INVALID_SOCKET INVALID_SOCKET
inline void cv_close_socket(socket_t s) { closesocket(s); }
#else
#include <sys/socket.h>
#include <netinet/in.h>
#include <netinet/tcp.h>
#include <arpa/inet.h>
#include <netdb.h>
#include <unistd.h>
typedef int socket_t;
#define CV_INVALID_SOCKET (-1)
inline void cv_close_socket(socket_t s) { ::close(s); }
#endif
