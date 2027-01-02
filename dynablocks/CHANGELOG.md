# changelog

version = 1.features.fixes (removed features are listed but don't lower the count).
versionCode = number of releases (commits) so far.

## 1.14.12-EXP (25)
- added (experimental, off by default): native ui toggle in settings. home, games (popular/newest/search),
  game pages with servers and play, catalog, friends, more menu as native screens fed by the site's api;
  the game itself and the remaining pages still open in the webview. login is shared both ways with the site.

## 1.14.12 (24)
- fixed: hide the site's new full screen button (the app is already fullscreen)

## 1.14.11 (23)
- added: app version shown in settings, this changelog

## 1.13.11 (22)
- fixed: settings dialog broke after removing the shadows tip
## 1.13.10 (21)
- added: shadows off by default (forced from outside the game; setting to turn back on)
## 1.12.10 (20)
- removed: upscaler (looked worse than plain scaling at low res). debug log kept
## 1.12.10 (19)
- changed: upscaler smooths edges (fxaa-style) instead of sharpening
## 1.12.10 (18)
- fixed: sharpening pass was black (sharpness value never sent, shader got NaN)
## 1.12.9 (17)
- fixed: rewrote the sharpening shader, extra fallback steps, remembers the working one
## 1.12.8 (16)
- fixed: upscaler tries fallbacks when the frame samples black (adreno)
## 1.12.7 (15)
- added: debug log (settings -> show log)
## 1.11.7 (14)
- fixed: upscaler pass unbinds its target and uses a real vertex buffer
## 1.11.6 (13)
- fixed: upscaler black screen (self-check with automatic fallback)
## 1.11.5 (12)
- added: fsr-like sharp upscaler
## 1.10.5 (11)
- fixed: page stayed zoomed/too wide after leaving a game
## 1.10.4 (10)
- added: builder studio is landscape too
## 1.9.4 (9)
- added: portrait everywhere except the game page
## 1.8.4 (8)
- fixed: random white flashes on resolution changes
## 1.8.3 (7)
- fixed: multitouch (look around while moving)
- added: 35% floor, auto resolution that learns the phone
## 1.7.2 (6)
- fixed: game squashed into a strip at the top
## 1.7.1 (5)
- fixed: page scrolled during the game
## 1.7.0 (4)
- added: 30 fps lock, game speed overlay, pixel ratio cap, msaa off, ad blocking
## 1.2.0 (3)
- added: themed (monochrome) icons. package renamed to org.dynablocks
## 1.1.0 (2)
- added: seasonal launcher icons
## 1.0.0 (1)
- first build: fast webview client, dynamic resolution, fps counter, settings
