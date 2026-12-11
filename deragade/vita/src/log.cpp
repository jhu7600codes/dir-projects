#include "log.hpp"
#include <cstdarg>
#include <cstdio>
namespace drg {
std::string logPath;
void dlog(const char* fmt, ...) {
    char buf[512];
    va_list ap; va_start(ap, fmt); vsnprintf(buf, sizeof buf, fmt, ap); va_end(ap);
    fprintf(stderr, "%s\n", buf);
    if (logPath.empty()) return;
    if (FILE* f = fopen(logPath.c_str(), "a")) { fprintf(f, "%s\n", buf); fflush(f); fclose(f); }
}
}
