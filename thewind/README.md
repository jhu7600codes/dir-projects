# theWIND

you are the wind. a plastic bag is your friend. native android version of theWIND, kotlin + jetpack compose, material you, min sdk 26.

current version: **2.2001** (see [changelog.md](changelog.md))

## how it plays
- swipe anywhere: up, down, left, right. no buttons, no touch zones. your swipe becomes wind, the wind keeps blowing softly after you let go and fades out
- drift into a light pole and the bag hooks on. swipe forward while hooked for a giant slingshot
- the sky is the real weather outside (open-meteo, coarse location, cached, falls back quietly if you're offline or say no). or flip on random weather in settings
- days are 36 hours long, there's a 36h clock in the hud

## modes
- **normal**: endless survival. don't touch the street, don't hit buildings or hotels, don't fly too wild (the humans get disturbed), don't go up where the planes are
- **free roam**: no buildings, no people, no planes, no game over. just fly
- **bird mode**: you're a bird, snatch plastic bags out of the air
- **human mode**: aim your phone, frame the bag, post the photo, get likes
- **story mode**: a set path home in three chapters, and the bag talks
- **multiplayer**: 2-4 players on one phone, each with a paper bag, every swipe feeds one shared wind
- **bag party**: one manager controls the wind, everyone else rides it and grabs stars
- **daily challenge**: one city a day with a twist, keep your streak

plus skins (bags, birds, humans, trails), achievements, ghost replay of your best run, local high scores, haptics, synthesized sound and music, swipe sensitivity and graphics quality settings.

## build
```
./gradlew :app:assembleDebug
```
the apk lands in `app/build/outputs/apk/debug/`. a ready debug build is in [dist/thewind.apk](dist/thewind.apk).

`./gradlew :app:testDebugUnitTest` runs every mode headless for a while (robolectric) and drops screenshots in `app/build/shots/`.

## for physics patches
every physics number lives in `app/src/main/java/app/thewind/game/Physics.kt`. adding a mode is one Session subclass plus one entry in `modes/Modes.kt`.
