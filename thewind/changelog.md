# theWIND changelog

versions go robtop style, x.yzab: x main, y bigger update, z big patch, a small patch, b hotfix.

## 2.320 (big patch)
- new mode: **endless fight**. the boss fights without a boss: every shape in random order, mode lines and gravity lines, it slowly speeds up. three hearts, checkpoints at every line, orbs of light give bonus points. unlocks after the first boss in The Story
- boss attacks are fair now: nothing spawns where it would block the only way through a gap or where a ball has to be
- bullets flash a red line at their height before they fly
- no more diagonal or aimed shots, pawns only fall in fan sections, the volley gets no attacks

## 2.312 (hotfix)
- new controls: an invisible joystick. touch anywhere, drag away from that spot and the wind goes that way, harder the further you drag. let go and it slowly fades
- the black mines inside the dart and leaf corridors are gone, the bosses leave you alone in there
- every boss is a bit easier: less hp, fewer and slower attacks, wider gaps, a little longer to recover after a hit

## 2.311 (small patch)
- a real logo in the hub: big glowing cyan WIND, a little "the" and theBAG flying over it
- normal (endless) mode now unlocks after the first boss in The Story, not the whole thing

## 2.310 (big patch)
- **The Story** is the main campaign now, with its own card right under the big play button
- normal (endless) mode is locked until you get far enough in The Story
- beat all four bosses to unlock chapter select
- new achievements: start The Story, beat a boss without getting knocked out, beat a boss without losing a heart, beat all four bosses
- every boss is way stronger and the fights last way longer: more hp, faster attacks, more of everything
- the bouncy ball is split in two: the **bouncy ball** walks and jumps (tap to jump, hold to jump higher), the **volley** rolls and flips (tap to flip to the other side)
- the dart flies real zigzag corridors now, exactly 45 degrees up and 45 down
- the leaf flies swing corridors: up, down, straight, up, down, straight
- shape changes are lines across the whole arena, with the shape's icon in the middle
- gravity: blue lines put you back to normal, yellow lines turn you upside down. a plain shape line keeps you upside down (yes, the fan too), a split line (half blue) resets gravity
- new shape colors: dart light blue, bouncy ball white, volley red, fan pink, leaf yellow
- inside corridors the bosses throw mines instead of lasers, so there's always a way through

## 2.3 (bigger update)
- a new story: god made theBAG, a plastic bag with a mind of its own, to find out how people really live in cities. it can't move by itself, so you, the god of wind, carry it. the devil doesn't want god to find out, so he sends his creatures
- four new bosses, none of them human: chronophage (a clock that eats time), the null (a hole of nothing), stalemate (a giant chess king) and society, the final and hardest one
- boss fights are geometry dash style now: the arena scrolls on its own, portals change theBAG's shape, and flying through god's light (the glowing orbs) hurts the boss
- four shapes: the dart (hold to go up, a tiny fan keeps it going), the bouncy ball (tap to jump, double tap to flip), the fan (theBAG tied to a desk fan, hold to fly) and the leaf (tap to flip which way you fall)
- every boss has its own attacks: lasers, gears, holes in the air, falling pawns, notifications aimed right at you
- a knockout sends you back to the last portal and the boss keeps its damage
- new cutscenes for everything, a new mentor scene and a new ending
- custom boss songs: one slot per boss now
- new boss achievements

## 2.230 (big patch)
- new controls: drag anywhere like a trackpad. the wind follows your finger the whole time it moves instead of dying after the first swipe, holds while you rest your finger, and fades slowly when you let go. tuned on the chill side
- story mode is way longer: six chapters from the shopping cart to the park, with a storm chapter, a mentor and an ending
- cutscenes with letterbox bars, a dialog box and typed text. tap to continue
- three boss fights: gary and his leaf blower, the big intake, and the sweeper. slingshot into their weak spots, you get three hearts, and bosses keep their damage if you get knocked out
- boss bar with hearts in the hud, a synth boss theme, and support for custom boss songs
- new achievements for each boss

## 2.2201 (hotfix)
- new in-game hud: a score card with the mode's badge and a "new best" hint, a clock pill with sun, moon and weather icons, cleaner meters, nicer achievement toasts
- reworded some menu text that read badly ("other modes", "resume", "let's fly")

## 2.220 (big patch)
- brand new hub: the menus live in the open sky now, with the hanging lamps and the sea of clouds drifting by
- a big play button for normal mode, glass tiles for the other modes (each with its own color), a gold daily card with a progress bar
- skins, achievements, high scores and settings float on the same sky, frosted glass everywhere
- pause, game over and tutorials got the glass look too, buttons squish a little when you press them

## 2.2101 (hotfix)
- oops, the sky went to the wrong mode. normal is back in the city, and free roam is now the open sky with the lamps hanging from heaven. nothing ends a free roam run, the clouds just bounce you up

## 2.210 (big patch)
- the open sky: no city, light poles hang from heaven on long chains, and a sea of clouds waits below
- buildings got way less absurd (shorter, thinner, more space between them) and they're solid now: you bump off them instead of losing the run
- the jitter meter is gone. the people are still around, they just don't care how you fly anymore
- ui refresh: glassy hud pills, centered banners, achievement toasts with a trophy, run stats on the game over card, colored mode icons and a progress bar on the daily card

## 2.2003 (hotfix)
- "no location fix" fixed: the game now listens on every location source at once (network, fused, gps) for up to 15 s and takes the first answer, and an older saved position still counts
- if the phone still can't find itself, the sky uses wttr.in's rough guess of your city instead of giving up

## 2.2002 (hotfix)
- mode cards, skins and achievements had black text on the dark theme, now everything follows the theme
- the weather chip says "checking..." while it looks outside, and never hangs: it gives up after 45 s and tells you why

## 2.2001 (hotfix)
- real weather actually loads now: asks for a fresh location when the phone has none saved, remembers the last place, refreshes when you come back to the app
- backup weather source (wttr.in) when open-meteo is down
- settings shows the weather status and has a refresh weather button. "use my location" opens app settings if android stopped asking
- menu text was black on the dark theme, now it follows the theme
- a little visual fix in the sky

## 2.200 (native android)
- theWIND is now a real android app (kotlin + jetpack compose), rebuilt from the web version
- swipe anywhere to blow: up, down, left, right. no touch zones. the wind keeps blowing softly and fades out
- light poles: drift into one to hook on, swipe forward while hooked for a giant slingshot
- mode hub with a card for every mode and your best score
- modes: normal, free roam, bird, human, story, multiplayer, bag party, plus a daily challenge
- real weather: the sky matches the weather outside (open-meteo, coarse location, cached, works offline). or random weather in settings
- 36 hour days with a 36h clock and smooth sky transitions
- skins for bags, birds and humans, trails, achievements
- ghost replay of your best run, local high scores, haptics, synthesized sound and music
- settings: swipe sensitivity, graphics quality, volumes, haptics, tutorials

## 2.201 (planned)
- physics fixes. all tunables live in game/Physics.kt
