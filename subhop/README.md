# subhop

moving from youtube shorts to tiktok? subhop takes the channels you're subscribed to on youtube, finds those creators on tiktok, and lets you follow them all quickly. android, kotlin, jetpack compose, material 3. pink and cyan on black.

## how it works

1. **get your subscriptions.** google takeout → only youtube → "all youtube data included" → just subscriptions. google emails you a zip.
2. **pick the file.** the takeout zip or `subscriptions.csv`. it's read on the phone and never uploaded anywhere. translated takeouts work too (`подписки.csv` and so on), columns are found by what's in them, not by the header.
3. **subhop looks for each creator's tiktok**, 3 at a time:
   - **found:** their youtube channel links to a tiktok (header link, description, any `tiktok.com/@` or `vm.tiktok.com` link on the page)
   - **maybe:** they don't link one, but a tiktok with their youtube handle or name exists. shows "same name" when the tiktok name matches, otherwise "check it's them"
   - **not found:** a search button opens tiktok's user search for their name
4. **follow.** tap follow (or the big "follow next" button) and their profile opens in the tiktok app, you tap follow there. subhop marks them as moved, with undo.

tiktok has no api for following people, and bots that auto-follow get accounts flagged, so the last tap is always yours.

## other bits

- add channels by hand: a youtube link, `@handle` or `/channel/UC...` link
- tap anyone for: type their tiktok yourself, mark followed / not followed, open their youtube, check again, remove (with undo)
- filters: all, found, maybe, not found, followed
- "check everyone again", import another file (only new channels get added), start over
- everything is stored in one json file in the app's private storage

## build

```
./gradlew assembleRelease
```

needs jdk 17 and the android sdk (platform 35). the apk is signed with the debug key; `dist/subhop.apk` is a prebuilt one. min android 8.0.

## later

- iphone / web version
- sign in with google instead of takeout
