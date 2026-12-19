# правда тв — plan

a fake linear tv channel made of other people's youtube channels, as an android tv app. everyone watches the same thing at the same moment, like real tv. private project, free for now.

## channels

1. правда тв (main)
2. правда тв: дети
3. ночные ужасы
4. правда тв: новости
5. плед
6. ритм
7. ад

плед, ритм and ад live inside the main правда тв group.

## schedule (tv clock)

### правда тв
- 07:00 michael mjd
- 10:00 channel ramble
- 12:00 kurzgesagt
- 15:00 jon bringus
- 16:00 durevvpn
- 19:00 спокойная инструментальная музыка (calm instrumentals)
- 21:00 bringus studios
- 00:00 kotiynet, until 07:00

### правда тв: дети
- 10:00 kotiynet
- 12:00 alex boyko
- 14:00 познавательно
- 16:00 michael mjd
- 19:00 смешарики
- 21:00 kotiynet
- 22:00 передачи окончены, until 10:00
- no cocomelon, nothing with serious real-world content

### ночные ужасы
- 24/7, every hour switches: errordan on even hours, frish on odd hours
- for people who fall asleep with the tv on

### правда тв: новости
- every hour a new выпуск новостей: synth voice reading google news over a picture
- when something major happens (drone strikes, a new block), it cuts into any channel
- "только новости" mode plays only this channel, same icon as the rest
- дети: news only cuts in if the parents allow it

### плед
- cozy chill gd showcases, hourly rotation over 3 hours: nullscapes (flow by creo), acu, чиллые gd шоукейсы
- each level 1.5 to 3 minutes

### ритм
- chill gd showcases by difficulty, no insane stuff, hourly rotation over 4 hours: лёгкие, средние, сложные, старая классика
- each level 1 to 3 minutes

### ад
- practically impossible levels, every 3 hours: импосибл-уровни, экстремальные демоны, старые импосибл-уровни, практически невозможные, топ демонлиста, экстремальные демоны, старые импосибл-уровни, топ демонлиста
- music: the human limit, the beast i worship
- example levels: exasperation, grief, old slaughterhouse, carmine bullet, artemis 13, ton 618, open window, kocmoc unleashed

## playback

- pipepipe-style playback (no youtube player). reason: if everyone watches the same video at the same moment, one creator would get a crowd all at once
- each slot plays more videos from that channel until the slot ends, one after another
- the day's videos are picked once per day, and the app checks the videos still exist before the day starts
- sync: tv clock gives the moment the video should be at. joining plays from that point, and if it buffers it snaps back to the moment happening right now
- ads: youtube ads are removed. in their place, ad breaks between videos for jhu's own products ("baby yeeeaahh" style)
- sponsorblock is not added for now

## app ui

- now playing bar: title, channel, video number, progress, what's next and when
- full tv guide inside the app, a timeline of all channels with a red "now" line, click a row to switch
- remote friendly: up and down change channel
- channel logo bug: the logo stays in the top right corner of the screen the whole time, like on every real tv channel. on дети it's the дети version of the logo
- ui test page already built (pravda-tv-ui-test.html)

## parental controls (дети)

- parents set a code, so the kid can't switch to the full version, watch the news or change what content is allowed
- to start, parents show a photo of the kid. detection is fully local, the photo is never uploaded or stored
- age estimated 14 or older: no parental controls
- estimated younger than 14: parental controls are the parents' choice
- the photo must have real camera metadata and be from this year. no metadata, or only "downloaded" metadata, gets rejected
- parents also set a birthdate. if it doesn't match the photo, it's rejected. use a wide tolerance (a couple of years), and allow a few retakes
- controls auto-expire: if the birthdate is way off, use the estimated age or average the two (the 21-year-old-with-family-link problem)

## logos

- jhu's own logo files go with this plan (the ones he made himself), not the first drafts

- main: big blue rectangle with ПРАВДА, small ТВ in the top right corner
- дети: same logo, with "дети" in russian cursive, rainbow, hanging off the bottom of the rectangle

## open questions and risks

- pipepipe-style playback is against youtube's terms and can break when youtube changes things. creators also get no ad revenue from those plays
- some videos will vanish or get blocked, so every slot needs a backup channel
- durevvpn: confirm the channel and that it's ok content
- ад and ритм overnight: decide if the quiet hours should be different
- плед и ритм overlap a little, make sure they stay distinct
- paid parental features maybe later, once jhu is 18 and has an ИП
