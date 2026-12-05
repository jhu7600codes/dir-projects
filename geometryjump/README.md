# geometry jump

a mod for the 1.0 gdps apk that brings back the geometry jump name and adds endless mode.
private project, the game files (apk + art) are not in this repo.

## endless mode

- an endless button in the top-right of the main menu opens a popup with your daily coins and progress
- **hourly**: 3 levels, new set every utc hour. each one you beat gives 1 daily coin that lasts 1 day
- **daily**: 5 levels, new set every utc day. beating all 5 (the daily run) gives 1 daily coin that lasts 1 week
- coins fade out when they expire, the popup shows when the next one goes
- only real beats count, practice mode doesn't

levels come from the gdps itself: the mod opens a seeded page of an online search
(dailies: most liked, hourlies: most downloaded) and picks levels from it with the same
seed, so everyone gets the same set without any server changes. once picked, a period's
levels are saved, so likes moving the page around won't reset your progress.

save file: `/data/data/com.onegdps.geometryolds/files/endless_mode.txt`

## how it works

`mod/` builds `libendless.so`. the apk's activity loads it right after `libgame.so`, then it:

- finds game functions by their exported names (`MenuLayer::init`, `LevelBrowserLayer::setupLevelBrowser`, `GJGameLevel::savePercentage`, ...)
- hooks them with a tiny thumb inline hook (`mod/src/hook.cpp`)
- builds the button and popups out of the game's own classes (`CCMenuItemSpriteExtra`, `FLAlertLayer`)

two struct offsets come from disassembly of this exact 1.0 build: `MenuLayer` alert protocol at `0x13C`
and `LevelBrowserLayer` search object at `0x150`. a different libgame.so needs them checked again.

settings like counts, search types, coin lifetimes and button position are at the top of `mod/src/endless.cpp`.

## building

needs java, python3 + pillow, the android ndk, apktool and android build-tools.

```sh
export ANDROID_NDK=~/android-ndk-r27c
export APKTOOL_JAR=~/apktool_2.10.0.jar
export BUILD_TOOLS=~/android-sdk/build-tools/34.0.0
tools/patch_apk.sh 1.0GDPS.apk GJ_Assets_and_Inspirations geometryjump.apk
```

the first run makes a signing key in `~/.geometryjump/release.jks`. keep it, updates need the same key.
the first install needs the old gdps app uninstalled, since that one has a different signature.

`mod/test/hook_test.py <libgame.so>` emulates every hooked function with and without the hook
(needs `pip install unicorn` and clang) to check the hook doesn't change what the game does.

## debugging

`adb logcat -s endless` shows the mod's log: missing symbols, failed hooks, new picks.
