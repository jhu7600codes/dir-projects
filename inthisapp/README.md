# inthisapp

an android app that makes short 3d animated "in this world..." / "in this town..." story videos. godot 4.5 (gdscript, compatibility renderer) plus one small kotlin plugin for the things godot can't do on a phone. looks like a weird old storybook.

apk: `dist/inthisapp.apk` (arm64, android 10 or newer)

## what it does

- **surprise me**: one wax seal. it invents a rule, people, places, a twist and an ending, reads it out and shows it
- **my idea**: type a rule or paste a whole story (4 sentences or more, every word stays as you wrote it, `scripts/director.gd` works out places, people and cameras), pick world or town, change the pages in the editor, watch it
- **editor**: words, place, time, weather, camera, and up to 4 people per page (who, where, what they do, feel and hold), with a small live picture
- **video**: vertical mp4 with voice, music and subtitles, 720x1280 or 1080x1920, saved in movies / inthisapp
- **old tales**: every story is kept and can be opened again

## where stories come from

- **offline** (default): `scripts/offline_teller.gd` tells the stories in `data/tales.txt`: one narrator who says "i", one shot per sentence, a rule with its own reason (price, gift, law, joke, sad, secret, danger, mistake) and a last line that turns it around. told ones are remembered, so they don't come back until the others had their turn, and the same kind of reason never comes twice in a row. add your own at the bottom of that file, the top of it explains how
- **gemini**: paste a key from ai studio in settings. in russia the requests go through krala's proxy (same rules as krala: the country of your connection decides, or google saying "location not supported"; the krala site is the backup). the app logs in to krala's supabase as a guest for that
- **your own server**: anything openai compatible, with address, model and key

every source has to deliver the same json, and `scripts/story.gd` checks it: unknown keys, unknown ids or missing things are refused. a model gets its mistakes back and may try 3 times, then the offline teller takes over. keys are encrypted with an android keystore key and are never in the code.

## how the video is made

`scripts/stage.gd` acts the story out in a viewport and only moves when it is told to. preview tells it with real time, export tells it exactly 1/30 s per picture, so a slow phone makes the same video. the plugin copies each picture inside the gpu onto the surface of the h264 encoder (shared egl context; if the driver refuses, it falls back to sending pixels), mixes the voice wavs, music and page noises into one aac track, and writes the mp4.

```
scripts/            the app. catalog.gd holds every id a story may use
scripts/pages/      the ui
data/               tales.txt, the stories of the offline teller
android_plugin/     kotlin: tts to wav, mediacodec export, key storage
addons/storypress/  the built plugin
tools/              make the art, the sounds and the small character files again
tests/              godot --headless -s tests/run.gd -- check_stories.gd
```

## the voice

android text to speech, with the code of krala's `Speaker`: google's engine if the phone has it, otherwise the phone's own, and if the language is missing, any voice that works. a voice that fails gets a second try with another installed one, and an engine that says nothing is swapped for the next one on the phone. if it still can't be written to a file, the preview speaks it directly and says why. engine, voice and a test are in settings.

## when it crashes

`scripts/diary.gd` keeps a note of what the app is doing. if it died in the middle of something, the first page says so next time, and "show what happened" has the phone's own crash log with a copy button. a second crash in a row in the voice turns the voice off, a crash in the 3d picture switches to a simpler one (no shadows, no smooth edges), a crash in the video sends the pictures as pixels. all of it can be turned back on in settings.

## build

godot 4.5.1 with export templates, jdk 17+, android sdk 35 (set both paths in godot's editor settings, and `ANDROID_HOME`), then `./build.sh`. the apk is signed with `inthisapp.keystore` from this folder so updates install over each other.

## assets

| what | from | license |
|---|---|---|
| characters and animations | [KayKit Adventurers](https://github.com/KayKit-Game-Assets/KayKit-Character-Pack-Adventures-1.0), [KayKit Skeletons](https://github.com/KayKit-Game-Assets/KayKit-Character-Pack-Skeletons-1.0) by Kay Lousberg | cc0 |
| town, graveyard, rooms, kitchen | KayKit [City Builder](https://github.com/KayKit-Game-Assets/KayKit-City-Builder-Bits-1.0), [Halloween](https://github.com/KayKit-Game-Assets/KayKit-Halloween-Bits-1.0), [Furniture](https://github.com/KayKit-Game-Assets/KayKit-Furniture-Bits-1.0), [Restaurant](https://github.com/KayKit-Game-Assets/KayKit-Restaurant-Bits-1.0) Bits by Kay Lousberg | cc0 |
| fonts | Underdog, IM Fell English, Kurale | sil ofl 1.1 |
| paper, ink drawings, music, noises | made by `tools/` | part of this project |

full texts are in `assets/licenses` and in the app (settings, read the licenses).
