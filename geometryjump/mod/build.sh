#!/bin/bash
# builds libendless.so for the game's 32-bit arm lib folder.
# needs the android ndk: export ANDROID_NDK=/path/to/android-ndk-r27c
set -euo pipefail
cd "$(dirname "$0")"
: "${ANDROID_NDK:?set ANDROID_NDK to your ndk folder}"
CXX="$ANDROID_NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/armv7a-linux-androideabi21-clang++"
mkdir -p out
"$CXX" -std=c++17 -O2 -mthumb -fPIC -shared -fvisibility=hidden \
  -static-libstdc++ -Wall -Wextra -Wno-unused-parameter \
  src/endless.cpp src/hook.cpp -llog -ldl \
  -Wl,--no-undefined -Wl,-z,max-page-size=4096 \
  -o out/libendless.so
"$ANDROID_NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-strip" out/libendless.so
echo "built mod/out/libendless.so"
