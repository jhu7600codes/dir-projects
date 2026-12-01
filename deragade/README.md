# deragade

a stupid fast android game. beat-synced hazards, lane dashing, and tag-style obstacle modes that rotate every 16 bars while the bpm keeps climbing.

## controls
- **drag** anywhere to move, like a trackpad
- **dash**: while dragging, tap with another finger. you burst about a lane's width the way you're heading, with a few frames of invincibility. a quick tap without dragging also dashes
- the ring around your shard closes on each beat. dash **on the beat** for a perfect, chain them for combo

## modes
- **slasher**: it locks onto your lane and winds up for 2 beats before slashing. two slashes close together and you're dead, full health or not. scars heal after 16 beats
- **crown**: a swarm hunts you. red beams fall on the beat, bait the swarm under them
- **infection**: lanes rot one by one. don't stand in the green, grab `+` orbs to cure a lane
- **freeze**: ice shots. get hit and you're frozen till you mash 4 taps
- **juggernaut**: a two-lane monster charges down every couple bars. the lanes flash orange first
- **hot potato**: you're holding a lit bomb. tag a decoy to pass it, then get clear of the blast
- **blackout**: lights out, the arena only flashes visible on the beat
- **mirror**: left/right drag is flipped, and every 2 bars up/down flips too
- **sniper**: laser sights lock where you stand and fire 2 beats later
- **chaos**: every 5th round in endless, two modes at once

## ways to play
- **tutorial**: guided first run, can't die
- **levels**: 8 hand-built levels with fixed modes and an ending, unlocked in order. beat one without a hit for flawless
- **endless**: random modes forever, bpm keeps climbing

## damage
it shows on the shard itself: a 4-segment ring around it is your health, every lost segment cracks it, slasher hits leave red scars, and it flashes on a hit.

## achievements + cheats
19 achievements. tap the title logo 7 times to unlock the cheat menu (invincible, slow world, free shield, all levels, endless start mode). any cheat on turns off saving, unlocks and achievements.

## power-ups
- `S` shield: eats one hit (not the second slash)
- `~` slow-mo: 4 beats at 60% speed
- `M` magnet: next 8 dashes count as perfect

## build
```
./gradlew assembleDebug
```
apk ends up in `app/build/outputs/apk/debug/`. ci builds it too, grab it from the actions artifacts.

music is synthesized on the fly, no audio files.
