# forever beats

a minimalist one-button rhythm platformer for android. 8 modes (hop, stomp, glide, roll,
bounce, zig, snap, swing), 4 main levels, 5 daily + 3 hourly generated levels with local
rewards, practice mode with auto checkpoints, colour unlocks.

the songs are not in git: put them in `app/src/main/assets/music/` as
`romashki.mp3`, `polkovniku.mp3`, `apoplexy.mp3`, `society.m4a` before building.

custom textures: drop pngs named `hop`, `stomp`, `glide`, `roll`, `bounce`, `zig`, `snap`,
`swing`, `block`, `spike`, `orb`, `pad` into `Android/data/app.foreverbeats/files/skins/`.

```
./gradlew testDebugUnitTest   # a bot plays every level to check it's beatable
./gradlew assembleRelease
```
