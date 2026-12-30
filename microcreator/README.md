# MicroCreator

make your own micronation on android: a full flag editor, coat of arms, real land, citizens, papers and a website. everything lives on your phone, going online is optional.

- **flag**: 45 layouts, 63 overlays to stack on top, free drawing, 143 symbols (29 of them from Deanara), text and your own pictures. drag, pinch, rotate, snap, ring and grid repeats, layers, undo, palettes, any ratio, 5 cuts. 51 real flags to remix. the flag stays still unless you turn on waving.
- **arms**: a coat of arms maker, ported from Deanara: 7 shields, 24 patterns, any symbol, crests, laurels, swords, wings, flags and a motto ribbon. it goes on the flag, the cards and the passport.
- **nation**: name, motto, capital, government and more, and a random filler.
- **map**: a made up one (island, archipelago, inland or your bedroom), or claim a real place: search the world and take its borders, draw your own, tap a building, or drop a circle. add towns. the real location is left out of everything you share unless you turn it on.
- **citizens**: people with a photo, role and number, and an id card, passport page and certificate for each. applications come in as codes, or by themselves if the nation is online.
- **website**: a whole static site as a zip, in 4 styles, with laws, news, map and a working citizenship form. put it on github pages or anywhere.
- **world**: optional account (just a name and password). publish nations, explore, apply, approve.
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
- `land.js`: the real map. `site.js`: website generator and zip writer. `people.js`: citizens, papers and the online world. `net.js`: server calls.
- `server/schema.sql`: the supabase side, already applied. everything is prefixed `mc_` because the database is shared with other apps, so never reset it. tables are locked and only the `mc_` functions can be called. `server/test.sql` checks it on a throwaway local postgres.
- to hide a reported nation: `update mc_nations set hidden = true where code = '...'` (reports are in `mc_reports`). to ban someone: `update mc_users set banned = true where name = '...'`.
- `tools/gen-icons.mjs` regenerates `icons.js`, `tools/gen-deanara.py` regenerates `deanara.js`.

## credits

symbols: [game-icons.net](https://game-icons.net) by lorc, delapouite and contributors, cc by 3.0. map: [openfreemap](https://openfreemap.org), © openmaptiles, data © [openstreetmap](https://www.openstreetmap.org/copyright) contributors, search by nominatim, drawn with [maplibre](https://maplibre.org) (bsd, in `vendor/`). ui icons: [lucide](https://lucide.dev), isc.
