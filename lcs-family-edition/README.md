# lcs family edition

a family friendly mod for gta liberty city stories (psp), made to run on a ps vita through adrenaline.
the goal: keep the fun (and the ultrakill-level violence), lose the heavy stuff.

## the plan

| thing | what we do | status |
|---|---|---|
| strong swearing (text) | plugin replaces it live in memory (SEAT / CHAIR / bleep) | v1.0, untested on real vita |
| mild swearing ("shit" etc) | keep it, rarely is fine | done (allowed list) |
| swearing in voice lines | can't really cut it, leave as is | won't fix |
| drugs | plugin renames them: drugs->candy, cocaine->sugar, dealer->baker... (edit `ms0:/LFH/words.txt`) | done, untested on real vita |
| strip club | retexture into a karaoke restaurant (yuzao style) | todo |
| everything else | chair | todo |
| hookers | remove from spawning or chair | todo |
| adult billboards | retexture (chairs) | todo |
| chair beach | rows of chairs on staunton island, no npcs, for no reason | todo |
| free roam | grab a 100% save, put it in `LFH/save/`, helper button "install save" copies it (backs up the old one) | done, untested on real vita |
| radio | bitcrushed zemfira / splin on lcs's own custom tracks station (`tools/radio_stul.py`) | tool done |
| voice line swears | whisper finds the swear + timestamp, replace it with "CHAIR" (`tools/chair_voice.py`) | tool done, needs voice files extracted on a pc |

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

## радио стул (zemfira radio)

lcs has its own custom soundtrack station, so no plugin needed for this one.

1. put your songs in a folder, run `python3 tools/radio_stul.py songs/ out/` (needs ffmpeg)
   - extra crunchy: `--bits 6 --rate 8000`
2. encode the wavs to atrac3+: if `atracdenc` is installed the script does it,
   otherwise use atracdenc (`-e atrac3plus`) or ATRACTool yourself
3. rename `.at3` -> `.gta` (the script does it when it encodes)
4. copy them to `ux0:pspemu/PSP/SAVEDATA/ULUS10041CUSTOMTRACKS/` (the helper makes this folder)
5. in game, flip through the radio until you hit the custom station

songs shorter than 5 seconds get ignored. never upload the converted songs anywhere.

## chair voice lines

`tools/chair_voice.py` listens to voice lines with whisper and swaps every swear for "CHAIR",
squeezed into the exact same gap so the file length never changes.

```
pip install faster-whisper
python3 tools/chair_voice.py voices/ out/ --chair chair.wav
```

full chaos mode: `--all` turns every voice line into "chair chair chair" (no whisper needed).

record `chair.wav` from a microsoft sam tts site for max funny. no file = espeak robot voice.

the catch: the voice lines have to come out of the game first. that needs the eboot
decrypted into an iso on a pc, then the audio extracted and put back. that part isn't done yet.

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

## LFVitaH (native vita helper)

`vita/` is a vita app that does everything the psp helper does, plus:
- turns each plugin in game.txt on/off
- **make lcs bubble**: a livearea bubble that boots lcs straight away, with your art from `ux0:ABM/ULUS10041/`
- on launch it offers to install the bubble booter into adrenaline 7 (stock adrenaline 7 can't boot bubbles),
  backs up the stock modules, and asks you to reboot. "restore stock adrenaline" undoes it

built by github actions (`.github/workflows/lfvitah.yml`). `vita/make_bubble.py` builds the bubble template.

credits / licenses (gpl-3): the bubble eboot, template and patched adrenaline 7 modules with the bubble booter come
from [Adrenaline Bubbles Manager](https://github.com/ONElua/AdrenalineBubbleManager) by ONElua, the head.bin and its
signing from [VitaShell](https://github.com/TheOfficialFloW/VitaShell) by TheFloW. cheat device remastered is by
Freakler, nativeres and remastered controls by TheFloW.
