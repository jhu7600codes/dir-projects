"""makes the music box loops and the little book noises. usage: make_sounds.py <output folder>
everything here is generated from maths, so there is no license to worry about."""
import sys, wave
import numpy as np

R = 22050
out = sys.argv[1]


def save(name, x, peak=0.7):
    x = x / (np.abs(x).max() + 1e-9) * peak
    with wave.open(f"{out}/{name}.wav", "wb") as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(R)
        w.writeframes((x * 32767).astype("<i2").tobytes())


def hz(note):
    return 440 * 2 ** ((note - 69) / 12)


def add(track, at, sound):
    """wraps past the end, so the loop has no seam"""
    i = (int(at * R) + np.arange(len(sound))) % len(track)
    np.add.at(track, i, sound)


def pling(note, length=1.8, detune=0.0):
    t = np.arange(int(length * R)) / R
    f = hz(note + detune)
    s = sum(a * np.sin(2 * np.pi * f * k * t) * np.exp(-t * d)
            for k, a, d in ((1, 1, 3), (2.01, .35, 5), (5.4, .18, 14), (8.9, .08, 26)))
    return s * np.minimum(1, t * 400) * np.minimum(1, (length - t) * 20)


def pad(notes, length, wobble=0.003):
    t = np.arange(int(length * R)) / R
    env = np.minimum(1, t / 1.2) * np.minimum(1, (length - t) / 1.2)
    s = 0
    for n in notes:
        f = hz(n)
        phase = 2 * np.pi * f * t + 4 * np.sin(2 * np.pi * 0.23 * t + n) * wobble * f / 3
        s = s + np.sin(phase) + .3 * np.sin(2 * phase) + .12 * np.sin(3 * phase)
    return s * env


def tune(name, bpm, chords, scale, density, detune, low, seed, waltz=False):
    rng = np.random.default_rng(seed)
    beats = 3 if waltz else 4
    beat = 60 / bpm
    bars = len(chords) * 2
    track = np.zeros(int(bars * beats * beat * R))
    phrase = [(rng.random(beats * 2) < density, rng.integers(-2, 3, beats * 2)) for _ in range(2)]
    pos = 4
    for bar in range(bars):
        chord = chords[(bar // 2) % len(chords)]
        start = bar * beats * beat
        if low and bar % 2 == 0:
            add(track, start, .16 * pad([n - 12 for n in chord], beats * beat * 2 + 1.0))
        for b in range(beats):
            n = chord[0] - 12 if b == 0 else chord[1 + (b - 1) % (len(chord) - 1)]
            add(track, start + b * beat, .28 * pling(n, 1.4, rng.normal(0, detune)))
        hits, steps = phrase[bar % 2] if bar % 4 != 3 else (rng.random(beats * 2) < density * .6, rng.integers(-2, 3, beats * 2))
        for i in range(beats * 2):
            if hits[i]:
                pos = int(np.clip(pos + steps[i], 0, 10))
                note = scale[pos % len(scale)] + 12 * (pos // len(scale))
                add(track, start + i * beat / 2 + rng.normal(0, .008) % .02, .5 * pling(note, 2.0, rng.normal(0, detune)))
    save("music_" + name, track, .5)


minor = [69, 71, 72, 74, 76, 77, 80]
major = [72, 74, 76, 79, 81]
tune("eerie", 84, [[57, 60, 64], [53, 57, 60], [56, 59, 62], [57, 60, 63]], minor, .42, .09, True, 3, True)
tune("tense", 112, [[52, 55, 58], [53, 56, 59], [52, 55, 59], [51, 54, 57]], [64, 65, 68, 70, 71, 74, 76], .5, .05, True, 9)
tune("sad", 66, [[57, 60, 64], [53, 57, 60], [60, 64, 67], [55, 59, 62]], [69, 71, 72, 74, 76, 79, 81], .4, .02, True, 5)
tune("cozy", 92, [[60, 64, 67], [57, 60, 64], [53, 57, 60], [55, 59, 62]], major, .5, .02, True, 7, True)
tune("silly", 138, [[60, 64, 67], [53, 57, 60], [60, 64, 67], [55, 59, 65]], [72, 74, 75, 76, 79, 81, 82], .62, .03, False, 11)
tune("hopeful", 100, [[60, 64, 67], [55, 59, 62], [57, 60, 64], [53, 57, 60]], [72, 74, 76, 77, 79, 81, 83], .55, .01, True, 13)

rng = np.random.default_rng(1)
n = int(.42 * R); t = np.arange(n) / R
noise = np.convolve(rng.normal(size=n), np.ones(3) / 3, "same")
flutter = .6 + .4 * np.sin(2 * np.pi * (18 + 40 * t) * t)
save("page", noise * np.sin(np.pi * t / t[-1]) ** 2 * flutter, .35)
t = np.arange(int(.09 * R)) / R
save("tap", np.sin(2 * np.pi * (520 - 1800 * t) * t) * np.exp(-t * 55) + .2 * rng.normal(size=len(t)) * np.exp(-t * 160), .4)
save("ding", pling(84, 1.6) + .6 * pling(91, 1.6), .5)
t = np.arange(int(1.4 * R)) / R
save("sting", (pling(45, 1.4) + pling(46, 1.4) + pling(51, 1.4)) * 1 + .5 * np.sin(2 * np.pi * (70 - 14 * t) * t) * np.exp(-t * 2), .6)
