# fluffball sim

a virtual version of my robotic pompom pet, with gemini vision. android, kotlin, jetpack compose, material 3, camerax, minSdk 26.

download: [`dist/fluffball-sim-debug.apk`](dist/fluffball-sim-debug.apk)

## the pet

- a round fluffy pompom drawn entirely in compose canvas (hundreds of fur strands, eyes, mouth, blush, tears, zzz). no image assets
- idle breathing, blinking, glancing around, fur sway, wobble, squish when you press it
- moods: **happy, curious, sleepy, scared, grumpy, lonely**. each one changes the face, eyes, breathing speed and body motion
- stats (happy, energy, social + hidden fear, grump, curiosity) decay over time and are saved with datastore. when you come back after a while the pet catches up on the time you were gone (it naps, but gets lonely)

### what it reacts to

| input | how | reaction |
| --- | --- | --- |
| tap | tap the pompom | bounce + a line. poke it too much and it gets grumpy. waking it up makes it grumpy too |
| petting | swipe across it | fur leans with your finger, wiggle, happier, less scared/grumpy |
| shake | accelerometer | scared + shiver |
| loud noise | mic level (turn on "ears") | scared + shiver. sensitivity is in settings |
| darkness | light sensor | falls asleep if tired, otherwise gets scared. wakes up when the light comes back |
| camera | "look" button or auto look timer | gemini reaction (or offline eyes) |

## vision

- small camera preview, **look** button, optional **auto look** timer (10–300 s, set in settings), flip between front/back camera
- the frame is scaled to max 768 px and sent to `<base url>/models/<model>:generateContent` with a json schema, gemini answers `{mood, reaction, saw}`
- the reaction appears as a speech bubble, the mood changes the animation for ~20 s and nudges the stats
- **offline eyes:** without an api key, without internet or when gemini fails, a small on-device analyzer looks at brightness, colors and motion between looks and reacts locally. the bubble says "offline eyes" when that happens

### settings

- api key (hidden by default, stored only on the phone, app backups are disabled so it never leaves the device)
- model name (default `gemini-2.5-flash`, quick picks for others)
- api base url (default `https://generativelanguage.googleapis.com/v1beta`)
- "test connection" button
- auto look interval, noise sensitivity, fur color (7 colors), reset pet

get a key at https://aistudio.google.com/apikey. the key is never hardcoded anywhere.

## errors that are handled

no internet, bad/rejected key, wrong model (404), bad base url, rate limit/quota (auto look pauses itself), timeouts, server errors, blocked/empty/garbled answers, no camera, camera in use, denied permissions (with a shortcut to app settings when the permission is blocked for good), mic busy or revoked. in every vision failure case the pet still reacts with offline eyes.

## permissions

camera and microphone are only requested when you turn on eyes / ears. nothing else. no ads, no analytics, no trackers. the mic is only read for the sound level, nothing is recorded.

## build

needs jdk 17+ and the android sdk (platform 35).

```
./gradlew assembleDebug
```

the apk lands in `app/build/outputs/apk/debug/app-debug.apk`.

## code map

- `pet/Pet.kt` – moods, stats, decay rules, mood logic
- `pet/Reactions.kt` – all offline speech lines
- `pet/PetViewModel.kt` – the brain: ticks, sensors, interactions, vision flow, errors
- `data/Repositories.kt` – datastore for pet stats and settings
- `vision/GeminiClient.kt` – gemini rest call + error mapping + json parsing
- `vision/Vision.kt` – offline eyes, jpeg scaling, error types
- `sensors/Sensors.kt` – shake, light, mic level
- `ui/PetView.kt` – the canvas pompom and its animations
- `ui/PetScreen.kt`, `ui/SettingsScreen.kt`, `ui/Camera.kt`, `ui/Theme.kt`
