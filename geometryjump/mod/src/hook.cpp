// tiny thumb inline hook for the 32-bit game lib.
// only relocates what the hooked prologues actually use: plain 16/32-bit
// instructions, "ldr rX, [pc, #imm]" and "add rX, pc". anything else
// (branches, bl) makes the hook refuse instead of crashing the game.
#include "hook.h"

#include <stdint.h>
#include <string.h>

#ifdef __ANDROID__
#include <android/log.h>
#include <sys/mman.h>
#define LOG(...) __android_log_print(ANDROID_LOG_INFO, "endless", __VA_ARGS__)
#else
#include <stdio.h>
#define LOG(...) (fprintf(stderr, __VA_ARGS__), fputc('\n', stderr))
#endif

namespace {

struct Pool {
  uint32_t pos;    // byte offset of the ldr.w placeholder in the trampoline
  uint32_t value;  // value it has to load
};

inline bool is32(uint16_t hw) { return (hw & 0xF800) >= 0xE800; }

void put16(uint8_t* b, size_t& o, uint16_t v) { memcpy(b + o, &v, 2); o += 2; }

// ldr.w rt, [pc, #imm] placeholder, fixed up once the pool position is known
void put_ldr_lit(uint8_t* b, size_t& o, int rt, uint32_t value, Pool* pool, int& np) {
  pool[np++] = {static_cast<uint32_t>(o), value};
  put16(b, o, 0xF8DF);
  put16(b, o, static_cast<uint16_t>(rt << 12));
}

}  // namespace

size_t thumb_patch_size(uint32_t addr) { return (addr % 4 == 0) ? 8 : 10; }

size_t thumb_build_trampoline(const uint8_t* src, uint32_t addr, uint32_t (*read32)(uint32_t),
                              uint8_t* out, uint32_t out_addr, size_t* copied_out) {
  size_t need = thumb_patch_size(addr);
  size_t o = 0;
  Pool pool[8];
  int np = 0;

  size_t i = 0;
  while (i < need) {
    uint16_t hw;
    memcpy(&hw, src + i, 2);
    uint32_t pc = addr + i + 4;
    if (is32(hw)) {
      uint16_t hw2;
      memcpy(&hw2, src + i + 2, 2);
      // bl / blx / b.w and every other 32-bit branch, plus pc-relative loads
      if ((hw & 0xF800) == 0xF000 && (hw2 & 0x8000)) { LOG("hook: 32-bit branch at %x", addr); return 0; }
      if ((hw & 0xFF7F) == 0xF85F) { LOG("hook: ldr.w literal at %x", addr); return 0; }
      put16(out, o, hw);
      put16(out, o, hw2);
      i += 4;
      continue;
    }
    if ((hw & 0xF800) == 0x4800) {  // ldr rd, [pc, #imm8*4]
      int rd = (hw >> 8) & 7;
      uint32_t lit = (pc & ~3u) + (hw & 0xFF) * 4;
      put_ldr_lit(out, o, rd, read32(lit), pool, np);
    } else if ((hw & 0xFF78) == 0x4478) {  // add rd, pc
      int rd = (hw & 7) | ((hw >> 4) & 8);
      put_ldr_lit(out, o, 12, pc, pool, np);                                       // ip = old pc
      put16(out, o, static_cast<uint16_t>(0x4460 | ((rd & 8) << 4) | (rd & 7)));  // add rd, ip
    } else if ((hw & 0xF000) == 0xD000 || (hw & 0xF800) == 0xE000 || (hw & 0xF500) == 0xB100 ||
               (hw & 0xFF00) == 0x4700 || (hw & 0xF800) == 0xA000 ||
               ((hw & 0xFC00) == 0x4400 && (hw & 0x78) == 0x78)) {
      LOG("hook: pc-relative 16-bit insn %04x at %x", hw, addr);
      return 0;
    } else {
      put16(out, o, hw);
    }
    i += 2;
  }
  *copied_out = i;

  // jump back: ldr.w pc, [pc, #imm] -> (addr + copied) | 1
  put_ldr_lit(out, o, 15, (addr + i) | 1, pool, np);

  // literal pool, word aligned
  if ((out_addr + o) % 4) put16(out, o, 0xBF00);
  for (int k = 0; k < np; k++) {
    uint32_t litpos = static_cast<uint32_t>(o);
    memcpy(out + o, &pool[k].value, 4);
    o += 4;
    uint32_t base = (out_addr + pool[k].pos + 4) & ~3u;
    uint32_t imm = out_addr + litpos - base;
    uint16_t second;
    memcpy(&second, out + pool[k].pos + 2, 2);
    second = static_cast<uint16_t>((second & 0xF000) | (imm & 0xFFF));
    memcpy(out + pool[k].pos + 2, &second, 2);
  }
  return o;
}

size_t thumb_build_patch(uint32_t addr, uint32_t dest, size_t copied, uint8_t* out) {
  size_t p = 0;
  if (addr % 4 != 0) put16(out, p, 0xBF00);  // nop so the ldr.w sits word aligned
  put16(out, p, 0xF8DF);
  put16(out, p, 0xF000);  // ldr.w pc, [pc, #0]
  memcpy(out + p, &dest, 4);
  p += 4;
  // fill the rest of the copied region with nops so nothing half-decoded stays behind
  while (p < copied) put16(out, p, 0xBF00);
  return p;
}

#ifdef __ANDROID__
namespace {
uint8_t* g_page = nullptr;
size_t g_used = 0;
const size_t kPageSize = 4096;

uint8_t* alloc_tramp(size_t n) {
  if (!g_page || g_used + n > kPageSize) {
    void* p = mmap(nullptr, kPageSize, PROT_READ | PROT_WRITE | PROT_EXEC, MAP_PRIVATE | MAP_ANONYMOUS, -1, 0);
    if (p == MAP_FAILED) return nullptr;
    g_page = static_cast<uint8_t*>(p);
    g_used = 0;
  }
  uint8_t* r = g_page + g_used;
  g_used += (n + 7) & ~7u;
  return r;
}

uint32_t read_mem32(uint32_t a) {
  uint32_t v;
  memcpy(&v, reinterpret_cast<void*>(static_cast<uintptr_t>(a)), 4);
  return v;
}

bool protect(uintptr_t addr, size_t len, int prot) {
  uintptr_t start = addr & ~(kPageSize - 1);
  uintptr_t end = (addr + len + kPageSize - 1) & ~(kPageSize - 1);
  return mprotect(reinterpret_cast<void*>(start), end - start, prot) == 0;
}
}  // namespace

void* hook_thumb(void* target, void* replacement) {
  uint32_t addr = static_cast<uint32_t>(reinterpret_cast<uintptr_t>(target)) & ~1u;
  uint8_t* t = alloc_tramp(96);
  if (!t) return nullptr;
  size_t copied = 0;
  size_t n = thumb_build_trampoline(reinterpret_cast<const uint8_t*>(addr), addr, read_mem32, t,
                                    static_cast<uint32_t>(reinterpret_cast<uintptr_t>(t)), &copied);
  if (!n) return nullptr;
  __builtin___clear_cache(reinterpret_cast<char*>(t), reinterpret_cast<char*>(t + n));

  // keep the replacement's own mode bit (our lib is thumb, but don't assume)
  uint8_t patch[16];
  size_t p = thumb_build_patch(addr, static_cast<uint32_t>(reinterpret_cast<uintptr_t>(replacement)), copied, patch);
  if (!protect(addr, p, PROT_READ | PROT_WRITE | PROT_EXEC)) { LOG("hook: mprotect failed"); return nullptr; }
  memcpy(reinterpret_cast<void*>(addr), patch, p);
  protect(addr, p, PROT_READ | PROT_EXEC);
  __builtin___clear_cache(reinterpret_cast<char*>(addr), reinterpret_cast<char*>(addr + p));

  return reinterpret_cast<void*>(reinterpret_cast<uintptr_t>(t) | 1);
}
#endif
