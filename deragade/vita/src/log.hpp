// tiny startup log shared by main and the game objects (ux0:data/deragade/log.txt on vita)
#pragma once
#include <string>
namespace drg {
extern std::string logPath;
void dlog(const char* fmt, ...);
}
