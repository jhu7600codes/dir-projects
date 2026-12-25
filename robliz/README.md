# robliz

an online brick game with a 2016 style app around it. godot 4.5.1, android + linux, supabase for accounts.

- `app/` the game. open it in godot 4.5.1. everything is built in code, start at `src/main.gd`
- `supabase/` the database, run the files in order. the app can only call the `robliz_*` functions, never the tables

players connect to each other directly (webrtc). when that is blocked, it goes through supabase realtime.

## build

make a keystore and set `GODOT_ANDROID_KEYSTORE_RELEASE_PATH`, `_USER` and `_PASSWORD`, then in `app/`:

```
mkdir -p build/linux
godot --headless --export-release Android build/robliz.apk
godot --headless --export-release Linux build/linux/robliz.x86_64
```

always use the same keystore, or android won't install the update.

## test

`tests/run.sh <function in tests/drive.gd>` plays the app by itself, with `NAME` as the account and `OUT` as the screenshot folder. `tests/obby.sh` lets a bot play every obby stage.

all art and code is original. font: source sans 3 (license in `app/fonts`). robliz is not connected to roblox.
