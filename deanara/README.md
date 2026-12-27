# Deanara

android game: generate a world, make a country with its own flag and coat of arms, and be anyone in it. everything has a passport.

native kotlin, compose for menus, android canvas for the map, towns and fights. minSdk 26, no internet permission. bots only for now.

## what's in it

- worlds from a seed: continents, provinces, climates. start with countries or with empty land where they form by themselves
- flag maker (21 layouts, 34 symbols, free drawing) and coat of arms maker
- roles: resident, president, soldier, border controller, trader, nomad, or anything you type in. everyone walks around in 2d towns
- president: map, budget, taxes, laws, diplomacy, war. battles can be fought in person
- people, pets, houses, trees, towns and countries all have a passport. tap them

## build

    ./gradlew assembleRelease   # -> app/build/outputs/apk/release/app-release.apk
    ./gradlew testDebugUnitTest # sim checks, plus a walk through the screens. pictures in app/build/shots

## layout

- `core/` world and simulation, plain kotlin with no android in it
- `draw/` art, map, town and battle views
- `ui/` screens and game state

the keystore in `app/` is public on purpose, so every build installs over the last one. it proves nothing about who built it.

fonts: Oranienbaum, PT Mono, Golos (SIL OFL, see `app/src/main/assets/OFL.txt`)
