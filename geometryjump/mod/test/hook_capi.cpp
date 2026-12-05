// c wrappers so the python test can call the hook builder on a pc
#include "../src/hook.h"

static const uint8_t* g_image;
static uint32_t g_base;
static uint32_t read_image(uint32_t a) {
  uint32_t v;
  __builtin_memcpy(&v, g_image + (a - g_base), 4);
  return v;
}

extern "C" size_t build(const uint8_t* image, uint32_t image_base, uint32_t addr, uint8_t* out,
                        uint32_t out_addr, size_t* copied, uint8_t* patch, uint32_t dest, size_t* patch_len) {
  g_image = image;
  g_base = image_base;
  size_t n = thumb_build_trampoline(image + (addr - image_base), addr, read_image, out, out_addr, copied);
  if (n) *patch_len = thumb_build_patch(addr, dest, *copied, patch);
  return n;
}
