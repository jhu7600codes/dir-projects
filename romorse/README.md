# romorse

morse, but it's roman numerals. an android app (kotlin, jetpack compose) for our own code, with a translator, a tap mode and a trainer. it does normal morse too, there's a switch on the home screen.

## the code

three symbols: `.` is I, `-` is V, `/` is X. a letter is its place in the alphabet written as a roman numeral, and the numbers carry on after z.

```
a .     b ..     c ...    d .-    e -
f -.    g -..    h -...   i ./    j /
k /.    l /..    m /...   n /.-   o /-
p /-.   q /-..   r /-...  s /./   t //
u //.   v //..   w //...  x //.-  y //-
z //-.

1 //-..   2 //-...  3 //./   4 ///    5 ///.
6 ///..   7 ///...  8 ///.-  9 ///-   0 ///-.
```

written down, letters get a space between them and words get ` | `, because `/` is already a symbol. "hi jhu" is `-... ./ | / -... //.`

for sound, a dot is 1 long, a dash 3 and a slash 6. symbols are 1 apart, letters 3 and words 7.

## the three paths

- **translate**: text to code and back. plays it with a tone and a lamp, and lights up the letter it's on.
- **tap**: hold the pad (or the spacebar on a keyboard). it shows which symbol you're on and ticks when it changes. a short stop ends the letter, a longer one adds a space.
- **trainer**: the code tree. you start in the middle and every symbol moves you one step along a branch, so where you stop is the letter. it lights up as you tap, and shows where you'd land before you let go. tap a letter on the tree to hear it and see the way there.

in romorse the slashes go down the trunk, dots branch off left and dashes branch off right. the normal morse tree is laid out after dave nathanson's (KG6ZJO) copyleft chart, with the numbers added.

the speed and the tone can be changed from the home screen. it works offline and asks for no permissions.

## building

```
./gradlew testDebugUnitTest assembleRelease
```

needs jdk 17+ and android sdk 35. runs on android 8 and up. a built apk is in `dist/romorse.apk`. it's signed with `app/romorse.keystore`, a plain debug key that's committed on purpose so updates install over the old app.

set `ROMORSE_SHOTS` to a folder and the tests save a picture of each screen there.
