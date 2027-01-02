# gdfjk

turns geometry dash macros (.gdr from eclipse and other bots) into dfjk rhythm maps, with the level's song. native ubuntu app.

## install
```
sudo apt install ./gdfjk_0.1.0_amd64.deb
```
made for ubuntu 24.04. the deb is in `dist/`.

## how it works
- it finds your macros by itself in the gd folder (steam, flatpak and snap steam, other drives) and in downloads. you can also drop a macro or a folder into the window, or double click a .gdr
- every click is a note, long presses are hold notes, the timing comes from the macro
- **random**: every click gets a random key. **pattern**: keys swap hands in little patterns. **mixed**: 16 notes of each, repeating
- "watch it play itself" shows the map without playing

## the song, automatically
the macro stores the level id, not the song. so gdfjk looks here, in this order:
1. official levels: straight from your gd install
2. your gd save: it knows the song id of saved levels and your own levels, works offline
3. the gd servers: song id and song start
4. the song itself: your gd folder first (gd saves songs as `<song id>.mp3`), otherwise it downloads the same file gd would

if the macro has no level info, search inside the app by song, artist or id (gd levels + song file hub) and pick one, or use your own file.

newgrounds itself can't be searched from the app, it has a browser check now.

## keys
d f j k (change them in settings), esc pause, ` restart, - and = move the song while playing, f11 fullscreen. works on the russian layout too.

if you always hit early or late, the results screen shows by how much and fixes it with one button.

## build
```
sudo apt install g++ cmake ninja-build libsdl2-dev libsdl2-ttf-dev libsdl2-mixer-dev libcurl4-openssl-dev nlohmann-json3-dev zlib1g-dev fonts-inter
cmake -S . -B build -G Ninja && cmake --build build && ./build/tests
cd build && cpack
```
