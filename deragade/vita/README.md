# deragade for ps vita

a c++/sdl2 port of the whole game (all modes, levels, bosses, endless, daily, the level creator and online levels). it's a straight port of `../core`, so levels made on android/linux play the same here.

## install
1. grab `deragade.vpk` from the latest "deragade vita" github actions run (or `../dist/` once a build is committed there)
2. copy it to the vita and install it with vitashell (needs a hacked vita / henkaku)
3. launch "deragade" from the livearea

## how to hold it
the game is portrait, so it runs in tate mode: hold the vita sideways with the d-pad on top.
- touch works exactly like on a phone: drag to move, tap with a second finger (or double-tap) to dash
- left stick / d-pad steer, cross / square / L / R dash
- start pauses, circle goes back
- in the editor: triangle plays from the cursor, select undoes

saves live in `ux0:data/deragade/`. online levels need wifi.

## build
```
# linux test build + smoke tests (needs libsdl2-dev libsdl2-ttf-dev libcurl4-openssl-dev)
cmake -S . -B build && cmake --build build && ./build/smoke
./build/deragade-sdl            # play it in a window (--tate to see the vita orientation)
./build/deragade-sdl --shots out/   # render screenshots headless

# vita (vitasdk with sdl2, sdl2_ttf, curl, openssl from vdpm)
cmake -S . -B build-vita -DCMAKE_TOOLCHAIN_FILE=$VITASDK/share/vita.toolchain.cmake && cmake --build build-vita
```
`assets/cacert.pem` is the mozilla root bundle (the vita has no system store for curl). the font is chakra petch (ofl, `assets/OFL.txt`).
