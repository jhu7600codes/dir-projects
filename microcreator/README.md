# MicroCreator

make your own micronation on android: a full flag editor, the nation around it, and cards to show it off. works fully offline, no permissions.

- **flag**: 45 layouts, 63 overlays to stack on top, free drawing, 143 symbols (29 of them from Deanara), text and your own pictures. drag, pinch, rotate, snap, ring and grid repeats, layers, undo, palettes, any ratio, 5 cuts. 51 real flags to remix. the flag stays still unless you turn on waving.
- **arms**: a coat of arms maker, ported from Deanara: 7 shields, 24 patterns, any symbol, crests, laurels, swords, wings, flags and a motto ribbon. it goes on the flag, the cards and the passport.
- **nation**: name, motto, capital, government and more, a random filler, and a generated map (island, archipelago, inland or your bedroom).
- **card**: poster, passport or stamp, in 3 looks.
- save as png or svg, share with a code or a file, back up everything.

## build

    ./gradlew assembleDebug   # -> app/build/outputs/apk/debug/app-debug.apk
    node --test test/*.test.mjs

kotlin, minSdk 29, targetSdk 35.

## how it works

- `MainActivity.kt`: webview shell for the bundled editor. gives it save, share, copy, file picking and the back button.
- `assets/www/core.js`: nation model, flag to svg, templates, random stuff, share codes. no dom, so node tests it. `clean()` rebuilds every imported nation value by value, because codes come from strangers.
- `assets/www/arms.js`: coat of arms. `cards.js`: maps and cards. `app.js`: the ui.
- `tools/gen-icons.mjs` regenerates `icons.js`, `tools/gen-deanara.py` regenerates `deanara.js`.

## credits

symbols: [game-icons.net](https://game-icons.net) by lorc, delapouite and contributors, cc by 3.0. ui icons: [lucide](https://lucide.dev), isc.
