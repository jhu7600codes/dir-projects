# theWIND

you are the wind. a plastic bag is your friend. native android version of theWIND, kotlin + jetpack compose, material you, min sdk 26.

current version: **2.320** (see [changelog.md](changelog.md))

## how it plays
- an invisible joystick: touch anywhere, drag away from that spot and the wind goes that way, harder the further you drag. no buttons, no touch zones. let go and it fades out slowly
- drift into a light pole and the bag hooks on. swipe forward while hooked for a giant slingshot
- the sky is the real weather outside (open-meteo, coarse location, cached, falls back quietly if you're offline or say no). or flip on random weather in settings
- days are 36 hours long, there's a 36h clock in the hud

## modes
- **normal**: endless survival through the city. don't touch the street, buildings just bump you, don't go up where the planes are
- **free roam**: just the open sky, light poles hang from heaven on chains. nothing ends your run
- **bird mode**: you're a bird, snatch plastic bags out of the air
- **human mode**: aim your phone, frame the bag, post the photo, get likes
- **The Story** (the main campaign, under the play button; beating the first boss unlocks normal mode, beating every boss unlocks chapter select): god made theBAG to learn how people live in cities, and the devil wants it gone. six chapters, cutscenes and four boss fights in geometry dash style: lines across the arena turn theBAG into a dart (wave), a bouncy ball (robot), a volley (ball), a fan (ship) or a leaf (swing), blue/yellow lines flip gravity, and god's light hurts the bosses. custom boss songs: drop `boss1`..`boss4` (.mp3, .m4a or .ogg) into `app/src/main/assets/music/`. that folder is gitignored, so songs stay in local builds only
- **endless fight**: the story's boss fights without a boss, every shape forever, getting faster. unlocks after the first boss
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
