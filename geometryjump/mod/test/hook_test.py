"""emulates every hooked game function's prologue twice, once untouched and once
through the inline hook + trampoline, and checks the cpu ends up in the same
state. usage: python3 hook_test.py path/to/libgame.so"""
import ctypes, os, re, subprocess, sys
from unicorn import Uc, UC_ARCH_ARM, UC_MODE_THUMB
from unicorn.arm_const import *

HOOKS = [
    "_ZN9MenuLayer4initEv",
    "_ZN9MenuLayer15FLAlert_ClickedEP12FLAlertLayerb",
    "_ZN17LevelBrowserLayer17setupLevelBrowserEPN7cocos2d7CCArrayE",
    "_ZN17LevelBrowserLayer10onNextPageEv",
    "_ZN17LevelBrowserLayer10onPrevPageEv",
    "_ZN11GJGameLevel14savePercentageEib",
]
here = os.path.dirname(os.path.abspath(__file__))
lib_path = sys.argv[1]
so = os.path.join(here, "hook_capi.so")
subprocess.check_call(["clang++", "-shared", "-fPIC", "-O1", "-o", so,
                       os.path.join(here, "hook_capi.cpp"), os.path.join(here, "../src/hook.cpp")])
capi = ctypes.CDLL(so)
capi.build.restype = ctypes.c_size_t

# flat image of the lib's load segments
data = open(lib_path, "rb").read()
ph = subprocess.check_output(["readelf", "-lW", lib_path]).decode()
segs = [tuple(int(x, 16) for x in m) for m in
        re.findall(r"LOAD\s+(0x[0-9a-f]+)\s+(0x[0-9a-f]+)\s+\S+\s+(0x[0-9a-f]+)\s+(0x[0-9a-f]+)", ph)]
size = max(va + msz for _, va, _, msz in segs)
size = (size + 0xFFFF) & ~0xFFFF
image = bytearray(size)
for off, va, fsz, _ in segs:
    image[va:va + fsz] = data[off:off + fsz]
syms = {}
for line in subprocess.check_output(["nm", "-D", lib_path]).decode().splitlines():
    p = line.split()
    if len(p) == 3: syms[p[2]] = int(p[0], 16)

TRAMP = 0x40000000 + 2  # deliberately not word aligned
STACK = 0x50000000
REGS = [UC_ARM_REG_R0 + i for i in range(12)] + [UC_ARM_REG_SP, UC_ARM_REG_LR]

def run(img, start, stop, extra=None):
    uc = Uc(UC_ARCH_ARM, UC_MODE_THUMB)
    uc.mem_map(0, size)
    uc.mem_write(0, bytes(img))
    uc.mem_map(0x40000000, 0x1000)
    if extra: uc.mem_write(0x40000000, extra)
    uc.mem_map(STACK - 0x10000, 0x20000)
    for i, r in enumerate(REGS[:12]): uc.reg_write(r, 0x1000 + i * 0x111)
    uc.reg_write(UC_ARM_REG_SP, STACK)
    uc.reg_write(UC_ARM_REG_LR, 0xDEAD0001)
    uc.emu_start(start | 1, stop, count=64)
    regs = [uc.reg_read(r) for r in REGS if r != UC_ARM_REG_R12]
    stack = uc.mem_read(STACK - 64, 64)
    return regs, bytes(stack), uc.reg_read(UC_ARM_REG_PC)

# also run functions whose prologue loads pc-relative literals, to cover that path
def has_pc_literal(a):
    hws = [int.from_bytes(image[a + i:a + i + 2], "little") for i in range(0, 10, 2)]
    return any((h & 0xF800) == 0x4800 for h in hws) and any((h & 0xFF78) == 0x4478 for h in hws)
EXTRA = sorted(n for n, a in syms.items() if a & 1 and a < size and has_pc_literal(a & ~1))[:12]
# and some functions that start half-word aligned, which need the 10-byte patch
EXTRA += sorted(n for n, a in syms.items() if a & 1 and a < size and (a & ~1) % 4 == 2
                and n.startswith("_ZN7cocos2d"))[:8]

fails = 0
for name in HOOKS + EXTRA:
    addr = syms[name] & ~1
    out = (ctypes.c_uint8 * 128)(); patch = (ctypes.c_uint8 * 16)()
    copied = ctypes.c_size_t(); plen = ctypes.c_size_t()
    n = capi.build((ctypes.c_uint8 * len(image)).from_buffer(image), 0, addr, out, TRAMP,
                   ctypes.byref(copied), patch, TRAMP | 1, ctypes.byref(plen))
    if not n:
        if name in HOOKS: print(f"FAIL {name}: hook refused"); fails += 1
        else: print(f"skip {name}: hook refused (branch in prologue)")
        continue
    stop = addr + copied.value
    want = run(image, addr, stop)
    hooked = bytearray(image)
    hooked[addr:addr + plen.value] = bytes(patch)[:plen.value]
    got = run(hooked, addr, stop, b"\0\0" + bytes(out)[:n])
    ok = want[:2] == got[:2] and got[2] == stop
    fails += not ok
    print(f"{'ok  ' if ok else 'FAIL'} {name}: copied {copied.value} bytes, trampoline {n} bytes")
print("all hooks behave the same as the original" if not fails else f"{fails} failed")
sys.exit(1 if fails else 0)
