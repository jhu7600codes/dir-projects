# deragade

a stupid fast android game. beat-synced hazards, lane dashing, and tag-style obstacle modes that rotate every 16 bars while the bpm keeps climbing.

## controls
- **top of the screen**: drag anywhere to move, like a trackpad
- **bottom pads**: tap one of the 4 pads to dash into that lane. dashes give a few frames of invincibility
- dash **on the beat** for a perfect, chain them for combo

## modes
- **slasher**: it locks onto your lane and slashes a beat later. two slashes and you're dead, full health or not
- **crown**: a swarm hunts you. red beams fall on the beat, bait the swarm under them
- **infection**: lanes rot one by one. don't stand in the green, grab `+` orbs to cure a lane
- **freeze**: ice shots. get hit and you're frozen till you mash 4 taps
- **juggernaut**: a two-lane monster charges down every couple bars. the lanes flash orange first
- **chaos**: every 5th round, two modes at once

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
