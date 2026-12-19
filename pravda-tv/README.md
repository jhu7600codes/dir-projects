# правда тв

a fake linear tv channel made of other people's youtube channels, as an android tv app (phones
work too, held sideways). everyone watches the same thing at the same moment, like real tv.
the plan is in [plan.md](plan.md), the logos in [logos/](logos).

## channels

| # | channel | what |
|---|---|---|
| 1 | правда тв | michael mjd, channel ramble, kurzgesagt, jon bringus, durevvpn, calm music, bringus studios, kotiynet overnight |
| 2 | правда тв: дети | kotiynet, alex boyko, познавательно, michael mjd, смешарики; off the air 22:00 to 10:00 |
| 3 | ночные ужасы | 24/7: errordan on even hours, frish on odd hours |
| 4 | правда тв: новости | an hourly bulletin, a synth voice reading google news over a studio picture |
| 5 | плед | cozy gd showcases (nullscapes / flow by creo, acu, chill), hourly rotation |
| 6 | ритм | gd showcases by difficulty, no insane stuff, hourly rotation |
| 7 | ад | impossible levels in 3-hour blocks, each block opens with the human limit / the beast i worship |

the whole lineup is [app/src/main/assets/schedule.json](app/src/main/assets/schedule.json):
times, sources, length filters, block words, news words and the ads. changing a channel is an edit
there, not in code.

## how it works

- **the tv clock** is moscow time, corrected against google's server clock, so two tvs show the same frame.
- **the day plan**: each slot plays its source's videos back to back until the slot ends (the last one gets
  cut, like real tv), with an ad break after every 15–30 minutes. the picks are seeded by the date, channel
  and slot, so the same video lists give every device the same day. it's built once per tv day, kept on disk,
  and tomorrow's is built at 23:00 so midnight is seamless.
- **shared plan (supabase)**: the first tv to build and check a day puts its plan in the `pravda_plans`
  table (in the teamtag supabase project); every other tv downloads that one instead of building its own,
  and a tv that already planned on its own switches over within 10 minutes. so every tv plays exactly the
  same thing. first write wins, nothing can be changed or deleted with the app's key, only yesterday/today/
  tomorrow can be added, and a nightly job drops plans older than 3 days. a new schedule.json gets its own
  plans (they're keyed by its fingerprint). no supabase = each tv plans on its own, like before.
- **before the day starts** every picked video is checked (youtube oembed); gone ones are planned around.
  a slot with nothing left falls back to its backup channel, and with nothing at all shows "технический перерыв".
- **playback** is pipepipe-style: NewPipeExtractor gets the stream urls, exoplayer plays them, no youtube
  player and no youtube ads. if youtube refuses a link (bot checks, vpn, the slowdown), it goes through
  invidious / piped mirrors instead (the same community list stash uses).
- **sync**: joining plays from the moment that's on air now; after buffering it snaps back to now instead of
  running behind (more than 2.5 s off = jump).
- **new year's eve**: from 19:00 moscow on dec 31 a countdown runs on top of every channel, the last
  minute big in the middle, then "с новым годом!". the last 3 minutes and the first minute of the year
  play россия 1 live from smotrim.ru for the куранты (if it doesn't load, the big countdown instead).
- **ads** between videos are jhu's own products. each ad shows the app's icon (from `app/src/main/assets/ads/<name>/icon.png`), and
  screenshots (`shot1.png`, `shot2.png`, ...) flipping in a phone frame when there are any. a product can
  have its own narrator line (`voice`) and fast-talked small print (`fine`) in schedule.json.
- **news**: the voice reads the hourly bulletin (whatever russian voice the device's text-to-speech has).
  every 3 minutes the feed is checked; a fresh headline about drones, rockets or a new block cuts into any
  channel ("срочно"), at most every 20 minutes. on дети only if the parents allow news.
- **only news**: settings can add a second launcher icon, "правда тв: новости", that plays only the news.

## the remote / the phone

| | tv remote | phone |
|---|---|---|
| change channel | up / down, channel +/−, or type the number | swipe up / down, or ▲▼ on the bar |
| now playing bar | ok | tap |
| tv guide | left / right / guide | double tap, or "программа" |
| settings | menu | long press, or "настройки" |

## дети parental controls

in settings. the parents give the kid's birthdate. 14 or older: no controls. younger: the parents
decide, set a code, and the lock switches itself off when the kid turns 14. checking the age from a
photo is coming later (the rules for it are already in `core/Parental.kt`).

while locked: only дети (and the news, if allowed), and switching away, settings or the full app need the code.

## build

```
./gradlew :core:test            # schedule, planner, parental rules, news parsing
./gradlew :app:assembleDebug     # app/build/outputs/apk/debug/app-debug.apk
./gradlew :core:guide            # builds today's real plan from youtube and prints what's on
```

the apk is too big for the repo now (the built-in voice is about 70 mb): build it, or grab it from the
ci run's artifacts.

the voice is "denis" (piper, cc0) run by [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx)
(apache 2.0, `app/libs/`), with [piper-phonemize](https://github.com/csukuangfj/piper-phonemize)
(gpl 3.0, espeak-ng inside) for the phonemes. the gpl part means the app's source has to stay
available, which it is, here. without the built-in voice the app falls back to the device's own.

## known gaps

- pipepipe-style playback is against youtube's terms and breaks when youtube changes things; the
  creators also get no ad money from these plays (see the open questions in plan.md).
