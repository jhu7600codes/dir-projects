# subhop

moving from youtube shorts to tiktok? subhop takes the channels you're subscribed to on youtube, finds those creators on tiktok, and lets you follow them all quickly. android, kotlin, jetpack compose, material 3. pink and cyan on black.

## how it works

1. **get your subscriptions.** google takeout → only youtube → "all youtube data included" → just subscriptions. google emails you a zip.
2. **pick the file.** the takeout zip or `subscriptions.csv`. it's read on the phone and never uploaded anywhere. translated takeouts work too (`подписки.csv` and so on), columns are found by what's in them, not by the header.
3. **subhop looks for each creator's tiktok**, 3 at a time:
   - **found:** their youtube channel links to a tiktok (header link, description, any `tiktok.com/@` or `vm.tiktok.com` link on the page)
   - **maybe:** they don't link one, but a tiktok with their youtube handle or name exists. shows "same name" when the tiktok name matches, otherwise "check it's them"
   - **not found:** a search button opens tiktok's user search for their name
4. **follow mode.** one creator at a time on a big card. swipe right (or tap the heart) and their profile opens in the tiktok app or tiktok lite (pick which in the menu, "open follows in…"; the browser is only used when neither is installed), you tap follow there. swipe left to skip them, "not them" to fix a wrong match, undo at the top. linked ones come first, maybes after.

tiktok has no api for following people, and bots that auto-follow get accounts flagged, so the last tap is always yours.

## floating bar over tiktok

turn it on in the menu ("floating bar over tiktok") or from the tip in follow mode. while you're in tiktok a small bar floats on top: `‹ subhop` takes you back, `next ›` opens the next creator right in tiktok, drag it by the middle, `×` hides it. it uses android's "display over other apps" permission (not accessibility), shows a quiet notification while it's up, and goes away when you're back in subhop. it never taps follow for you.

## other bits

- add channels by hand: a youtube link, `@handle` or `/channel/UC...` link
- tap anyone for: open their tiktok or youtube, type their tiktok yourself (it loads their picture and name), mark followed, skip, check again, remove (with undo)
- search your list, sort by import order, name, tiktok followers or status
- filters: all, found, maybe, not found, followed, skipped
- share your tiktok list as text, or save everything as a csv
- "check everyone again", import another file (only new channels get added), start over
- everything is stored in one json file in the app's private storage

## download

https://github.com/jhu7600codes/dir-projects/releases (the newest `subhop-v...` release, `subhop.apk`). github actions builds it on every push to `subhop/`.

## build

```
./gradlew assembleRelease
```

needs jdk 17 and the android sdk (platform 35). the apk is signed with the debug key; `dist/subhop.apk` is a prebuilt one. min android 8.0.

## later

- iphone / web version
- sign in with google instead of takeout
