# RMC (Realistic Macro Clicks)

android app (kotlin, compose, material 3, dark) that plays fake mechanical click sounds synced to a
geometry dash `.gdr2` macro during botted showcases. needs root (magisk). while it runs there's no
overlay and nothing on screen, only a quiet foreground notification with start / stop.

## how it works

1. **macro**: `.gdr2` (GDReplayFormat v2) is parsed in `macro/Gdr2.kt`: leb128 ints, length-prefixed
   strings, big-endian float duration and double framerate, then deaths and per-player delta-encoded
   inputs (`delta << 1 | down`, platformer adds 2 button bits). tagged input extensions are skipped.
   click time = frame / fps.
2. **clicks**: soundpool on the game audio stream, separate down and up samples, several variants
   per slot picked at random with a tiny volume/pitch wobble. bundled cc0 packs from opengameart
   (real mouse press/release by 1j01, kenney's ui clicks, lfa's snap; see
   `app/src/main/assets/packs/CREDITS.txt`), trimmed so there's no silence before the click, plus a
   synthesized one. import your own (wav/ogg/mp3) per slot, they override the pack.
3. **timeline**: its own thread on `System.nanoTime`, park + short spin for ~sub-ms accuracy, events
   that are already late are skipped, never bunched.
4. **root files**: `su` reads geode's data folder (`Android/media/com.geode.launcher`, app data dirs,
   plus any extra folders you add for a gdps). if eclipse menu's mod folder exists its replays folder
   opens first. "all macros" lists every `.gdr2` found.
5. **start**: manual (big start button, notification action, or volume down through `getevent`) or
   auto detect (template match on screencap: start when the play button you cropped disappears).
   optional eclipse check: crop eclipse's playback label, if it isn't on screen in the first 3 s the
   run is cut.
6. **auto start offset**: calibration polls `screencap` (raw, through one open su shell) after the
   start signal until the level scrolls (1d shift search on a few luminance strips, so menu fades
   don't count) and stores that delay per device and per start mode. off = manual slider only;
   on = calibrated delay + the slider as fine tune.
7. **realistic mode**: per attempt roll the chance, pick the death point (fixed % or random range) of
   the macro length, and at that moment write a prebuilt touch down/up straight into the touchscreen
   node (`sendevent` fallback) at the screen center. clicks are cut, then the screen is watched: if the
   level keeps scrolling the tap didn't kill (clicks resume, no more taps this attempt); if it stops and
   scrolls again that's the respawn, and the timeline restarts from 0 at that moment. after max fake
   deaths, or when the roll says no, the attempt is clean and plays out.

8. **overlay**: a small panel only you see (start button, countdown to the first click, a dot that
   flashes on each click, +/- to nudge the fine tune live). nudging while listening is how you find
   the offset gd adds; the value is kept. the window is marked skip-screenshot (hidden api) so captures
   leave it out; on android 14+ pick "single app" -> gd when recording and it's never in the video.
9. **recording**: mediaprojection -> h.264 + aac mp4 in Movies/RMC. audio is rmc's own mix of two
   playback captures (the game, and rmc's clicks), each with its own level, so the clicks can be way
   louder than the game in the video. live loudness comes from the click boost (gain + soft limiter
   baked into the samples).
10. **auto detect** waits until the play button has been gone for 3 captures (gd's button pulses, a
   single miss means nothing) and then starts at the first real movement: the camera scrolling, or a
   small thing like the icon moving on a still screen.

11. **fully automatic (0.4)**: one loop watches the game until you stop it. the screen comes from a
   mediaprojection virtual display at display rate (gl copies each frame to a ~480 px luma image
   with its exact capture timestamp, and to the encoder when recording), root screencap is the
   fallback. still for ~150 ms (paused / dead) -> clicks mute at once. moving again in place
   (unpause) -> the timeline shifts by the pause. the picture jumped and moves again at the same spot
   as frame 0 (respawn, restart from the pause menu) -> clicks restart from 0 on that frame; it starts
   at once and is verified 150 ms later against a signature of the level start. play button back ->
   left the level, wait for the next start. overlay has realign + stop.

## build

```
./gradlew testDebugUnitTest assembleDebug
```

ci builds the debug apk on every push touching `rmc/` (see `.github/workflows/rmc.yml`).

## notes / unverified

- eclipse's replay folder name is found by searching for a `replays` dir inside its mod folder, not
  hardcoded, since i couldn't confirm the exact path.
- screen polling reads the raw capture row by row into a half-res luminance frame (~0.6 mb) instead
  of holding the full ~10 mb capture.
- skip-screenshot on the overlay is unverified on android 12/13 mirroring; 14+ single-app capture is
  the sure way.
- screencap on most phones takes 100-250 ms, so restart detection has that much jitter. calibrate on
  the device you record on.
- volume down still changes the volume (the key isn't swallowed).
