# third option

an android app that simulates the made up third options from the third option theory meme.
every pair has its two normal options, and then the third one, which always feels slightly wrong.

kotlin, jetpack compose, material you (dark only), min sdk 26. the only permission is internet, used by the sicnorping simulator and nothing else.

## tripl# world

the main thing. you are a human living in a house and a yard where every choice has a third option.
tap the map to walk, walk up to something and use it. you get hungry, tired and cold, you work for coins,
the phone rings (hold sicnorp), strangers in the yard ask you things. the clock runs on day / night / trian,
the week has 8 days and the year has wertember.

the third options change the world: a gran lamp makes the house darker than off, a kralked door never
finishes so you get through slowly, a gor cat moves whenever you get close to it, pleccative coins go sideways.

explain twelve third options by picking them, then find the dirf in the yard during trian. it runs from you
until then. the game saves on the phone.

## sicnorping simulator

hold sicnorp and it picks up a random line: the dirf, the gran lamp, a kralked door, centeday on alpha centauri, hip, and more.
you actually talk with them (ai). type something, then hold sicnorp. the reply only comes through while you hold, let go and the
line goes quiet (temporarily).

the lines run through krala free (no key needed). to use your own providers, make a krala key in krala and paste it in
(krala key button). only the providers are kept, encrypted with the phone's keystore. chats and memory in the key are ignored.

## the other simulations

- **time and calendar**: day / night / trian (live clock), the 8 day week with centeday, wertember
- **calls and phone**: sicnorp (plus cline, ac and mlyylps), kwenk, grien
- **physical stuff**: pord, spordge, morke, kralked, the cat that is gor the box, gran, crade, cksed, pleccative
- **tech and misc**: cerio, diord, tirak, ferix, trinadr, dirf
- **pick one**: twelve generic pairs on one screen where the third button does something different every time
- **add your own**: make your own card, saved on the phone with datastore
- between 04:00 and 12:00 a hidden card shows up. it is trian time.

## build

```
./gradlew assembleDebug
```

the apk ends up in `app/build/outputs/apk/debug/app-debug.apk`, signed with the debug key. a prebuilt copy lives in `dist/third-option-debug.apk`.

## layout

- `MainActivity.kt`: the one activity
- `ui/`: theme, navigation, home grid, shared bits
- `data/`: the cards and the custom card store
- `sims/`: one file per simulation
- `world/`: tripl# world (the world, its save, and the screen)
