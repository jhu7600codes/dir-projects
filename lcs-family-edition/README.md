# lcs family edition

a family friendly mod for gta liberty city stories (psp), made to run on a ps vita through adrenaline.
the goal: keep the fun (and the ultrakill-level violence), lose the heavy stuff.

## the plan

| thing | what we do | status |
|---|---|---|
| strong swearing (text) | bleep it in the gxt, same length so nothing breaks | tool started |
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

## censoring the text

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
