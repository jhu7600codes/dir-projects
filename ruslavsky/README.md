# руславский

an offline android app (kotlin, jetpack compose) that teaches руславский, a made-up language: resurrected old slavic on a russian base, with some rusyn words. the app itself is in russian. no internet permission, no accounts, no ads.

**install:** [`dist/ruslavsky.apk`](dist/ruslavsky.apk) (android 8+)

![flag](docs/flag.svg)

| course | tip | build a sentence | story | dictionary | dark |
|---|---|---|---|---|---|
| ![](docs/screenshots/map.png) | ![](docs/screenshots/tip.png) | ![](docs/screenshots/build.png) | ![](docs/screenshots/story.png) | ![](docs/screenshots/word.png) | ![](docs/screenshots/dark.png) |

- **course**: 4 sections, 12 modules, 49 lessons, 186 words. every module ends with a story and a challenge (3 hearts), every section with a gold lesson. exercises: new words, pick the meaning, match pairs, build sentences both ways, type the answer
- typing today's letters (хлеб, рука) counts as right, and shows the real spelling (хлѣб, рѫка). there are keys for ѣ, ѫ and є
- **flashcards** with spaced repetition, a **quiz** (also picks the right form of a word), a **dictionary** with every form, **progress** with streak, xp and levels
- the colors are the flag's, never the phone's

the grammar, and everything in it that isn't decided yet: [`docs/grammar.md`](docs/grammar.md)

## the course

the texts are in [`course/`](course), the format is described at the top of `tools/make_course.py`.

- `python3 tools/make_course.py` checks the course and writes `course.json` and `dictionary.json`. it refuses a word or an ending that wasn't taught yet, a form the grammar doesn't define, and sentences where the words don't agree
- `python3 tools/check_checker.py` makes sure it really catches mistakes
- `python3 tools/make_flag.py <DejaVuSerif-Bold.ttf>` redraws the flag and the icon

## building

needs jdk 17+ and the android sdk. `./gradlew assembleRelease` builds the app, `./gradlew :app:testDebugUnitTest` runs the tests and saves pictures of the screens to `app/build/outputs/roborazzi/`.

there is no release key yet, so the apk is signed with the debug key of the machine that built it. an apk from another machine won't install over it until you uninstall the old one (that clears the progress).
