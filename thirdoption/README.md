# third option

an android app that simulates the made up third options from the third option theory meme.
every pair has its two normal options, and then the third one, which always feels slightly wrong.

kotlin, jetpack compose, material you (dark only), min sdk 26. no network, no permissions.

## what is inside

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
