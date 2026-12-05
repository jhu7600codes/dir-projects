#pragma once

#include <stddef.h>
#include <stdint.h>

// hooks a thumb function. returns a pointer to call the original, or null.
void* hook_thumb(void* target, void* replacement);

// the pure parts, split out so they can be checked on a pc (see mod/test)
size_t thumb_patch_size(uint32_t addr);
size_t thumb_build_trampoline(const uint8_t* src, uint32_t addr, uint32_t (*read32)(uint32_t),
                              uint8_t* out, uint32_t out_addr, size_t* copied_out);
size_t thumb_build_patch(uint32_t addr, uint32_t dest, size_t copied, uint8_t* out);
