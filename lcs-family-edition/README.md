# lcs family edition

a family friendly mod for gta liberty city stories (psp), made to run on a ps vita through adrenaline.
the goal: keep the fun (and the ultrakill-level violence), lose the heavy stuff.

## the plan

| thing | what we do | status |
|---|---|---|
| strong swearing (text) | plugin replaces it live in memory (SEAT / CHAIR / bleep) | v1.0, untested on real vita |
| mild swearing ("shit" etc) | keep it, rarely is fine | done (allowed list) |
| swearing in voice lines | can't really cut it, leave as is | won't fix |
| drugs | rename mentions in text | todo |
| strip club | retexture into a karaoke restaurant (yuzao style) | todo |
| everything else | chair | todo |
| hookers | remove from spawning or chair | todo |
| adult billboards | retexture (chairs) | todo |
| chair beach | rows of chairs on staunton island, no npcs, for no reason | todo |
| free roam | save file with everything unlocked, weapons, money | todo |
| radio | bitcrushed zemfira / splin, you add the songs yourselves (never upload them) | todo |
| voice line swears | whisper finds the swear + timestamp, replace it with "CHAIR" in a sam-style voice | todo (needs audio extract first) |

## what you need

- a modded vita (3.60 / 3.65) with adrenaline working
- lcs usa (ULUS-10041), from your own copy
- vitashell to move files around
- python 3 on your pc

## liberty family helper + plugin (no pc needed)

`dist/lfh.zip` has the helper app and the plugin. works with any lcs install, pkgj too.

1. unzip it, copy the `LFH` folder to `ux0:pspemu/PSP/GAME/` on the vita
2. open adrenaline, start **liberty family helper** from the xmb
3. pick **install plugin** (copies the plugin and adds it to `game.txt`)
4. pick a text mode and **save**:
   - chair: "fuck" -> "SEAT", longer swears like "fucking" -> "CHAIR"
   - bleep: "fuck" -> "f***"
5. make sure plugins are on in adrenaline's settings, then start lcs
6. after playing a bit, open the helper again, the plugin log at the bottom shows if it worked

if lcs crashes: set the line in `ux0:pspemu/seplugins/game.txt` to `... 1` -> `... 0`
and send claude `ux0:pspemu/LFH/log.txt`.

радио стул (`ms0:/LFH/radio`) and chair voice lines (`ms0:/LFH/chair`) have their folders
ready, but the plugin can't play them yet, that needs the lcs audio format figured out first.

source: `plugin/` (the prx) and `helper/` (the app). build with the pspdev toolchain, `make` in each.

## censoring the text on a pc (the other way)

1. copy the game's english gxt off the vita with vitashell
2. run:

```
python3 tools/gxt_censor.py ENGLISH.GXT ENGLISH_clean.GXT
```

3. it prints every change it made, check it looks right
4. put the clean file back in place of the original (keep a backup!)

the tool only swaps letters for `*`, it never changes the length of anything,
so the file layout stays exactly the same.
edit `tools/wordlist.txt` to choose what gets bleeped.

note: not tested on the real lcs file yet. if it says it found 0 strings,
send me the first few kb of the file in hex and we fix it.
