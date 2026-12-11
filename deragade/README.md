# deragade

a fast android + linux game: beat-synced hazards from every direction, tag-style obstacle modes that rotate every 16 bars, bosses, and music that's synthesized live.

## controls
- **move**: drag anywhere. trackpad style by default, or "follow finger" in settings
- landscape everywhere (phone, pc, vita): the arena lies on its side and hazards come in from the right
- **dash**: tap with a second finger while moving, or double-tap (space / click on pc, a button on vita). like jsab: a quick burst where you shrink and can't be hurt, so you can dash straight **through** hazards. then a short cooldown, shown by the ring around your shard filling back up
- combo comes from near misses and dashing through things without getting hit
- the "M" pickup is overdrive: a few dashes with no cooldown

## modes
- **slasher**: it locks onto your lane and winds up for 2 beats. two slashes close together and you're dead. scars heal after 16 beats
- **crown**: a swarm hunts you. red beams and bands fall on the beat, bait the swarm into them
- **infection**: lanes rot one by one. don't stand in the green, grab `+` orbs to cure
- **freeze**: ice shots from every edge. get hit and mash 4 taps to break out
- **juggernaut**: a huge thing charges from the top or the side every couple bars. the stripe flashes orange first
- **hot potato**: you hold a lit bomb. tag a decoy to pass it, then get clear
- **blackout**: lights out. the arena flashes on the beat, big attacks always stay lit
- **mirror**: left/right drag is flipped, and every 2 bars up/down flips too
- **sniper**: laser sights lock where you stand and fire 2 beats later
- **chaos**: two modes at once at reduced intensity. pairs that were unfair in playtesting are banned

## level creator
build your own levels, geometry dash style but for dodging:
- place attacks on a beat timeline: beams, bands, lasers, slashes, blocks from any side, bars, rings, spokes, homing orbs, charges, pickups, screen shake and flashes
- drop in a whole premade mode (slasher, crown, …) for a number of bars
- pick bpm, music, color, background and length
- live arena preview at the cursor, undo/redo, copy/paste bars, play from the cursor
- "check" finds spots where there's nowhere safe to stand
- beat your level once from the start to verify it, then upload it

## online levels
browse recent / popular levels, search, play, like, delete your own uploads. no account, just a creator name. levels are stored in their own `deragade` schema on supabase and the app can only reach them through a few `deragade_*` functions.

## ps vita
a c++/sdl2 port in `vita/` (everything, editor and online included). see `vita/README.md`.

## linux
```
sudo apt install ./deragade_0.7.0_all.deb   # adds deragade to the app menu
# or, with any java 17+:
java -jar deragade.jar
```
mouse steers (just move it), click / space / shift dashes, wasd or arrows also move, esc pauses, f11 fullscreen. in the editor: arrows scrub, ctrl+z/y undo/redo, ctrl+c/v copy/paste a bar, delete removes, space previews, p plays from the cursor.
saves live in `~/.local/share/deragade/`.

## ways to play
- **story**: 3 chapters over the 12 levels, with short cutscenes before the bosses and an ending. it unlocks one level at a time
- **levels**: 12 hand-built levels, every 4th is a boss (the butcher, swarm queen, deragade)
- **endless**: random modes forever, bpm keeps climbing
- **daily**: same seed and modifier for everyone each day (overclocked, glass, no regen, crowded, guarded)
- **tutorial**: guided, can't die
- **difficulty**: chill (7 health, slower, fewer hazards), normal, hard. bests are tracked per difficulty

## extras
- damage shows on the shard: health ring, cracks, slasher scars, hit flash
- near misses give "close!" bonus points
- 26 awards, 12 shard skins unlocked by awards
- settings: drag sensitivity, control style, vibration, music and sfx volume
- tap the title logo 7 times for the cheat menu. any cheat on turns off saving and awards

## playtesting
`./gradlew testDebugUnitTest` runs a bot that plays like a human who never dashes (capped finger speed, reaction delay). it plays every mode, every allowed chaos pair and every level and checks survival rates, plus a fairness check that fails if there's ever a moment with no safe spot anywhere on screen.

## project layout
- `core/`: the whole game in plain kotlin (logic, drawing through a tiny `Gfx` api, the synth, editor, online client) + tests
- `app/`: android shell (canvas, AudioTrack, touch)
- `desktop/`: linux shell (java2d window, javax.sound, mouse/keyboard), jar + deb packaging

## build
```
./gradlew :core:test :app:assembleDebug :desktop:packageDeb
./gradlew :desktop:run          # play on the desktop from source
java -jar desktop/build/dist/deragade.jar --shots out/   # render screenshots headless
```
ci builds all of it. latest builds are kept in `dist/`.

the ui font is chakra petch (sil open font license, `desktop/src/main/resources/fonts/OFL.txt`).
