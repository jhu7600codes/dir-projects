#!/usr/bin/env python3
"""chair_voice: finds swears in voice lines and replaces them with "CHAIR".

  "oh my CHAIR god why is this so CHAIR bad"

1. whisper (speech to text) listens to every voice line, with word timestamps
2. any word on the wordlist gets cut out
3. a "CHAIR" clip (microsoft sam style) is squeezed into exactly that gap,
   so every file keeps its exact length and the game doesn't get confused

needs: ffmpeg, and `pip install faster-whisper` (or openai-whisper)
chair sound: record "chair" from a microsoft sam tts site and pass it with
--chair chair.wav. without it, espeak-ng makes a robot "chair" instead.

usage:
  python3 chair_voice.py voices/ out/ --chair chair.wav
  python3 chair_voice.py voices/ out/ --model small      # better ears, slower

the voice files have to be extracted from the game first (needs the
decrypted iso on a pc), then put back after. see the readme.
"""
import argparse
import array
import json
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

HERE = Path(__file__).resolve().parent


def load_pattern(path):
    parts = []
    for line in Path(path).read_text(encoding="utf-8").splitlines():
        w = line.strip().lower()
        if not w or w.startswith("#"):
            continue
        parts.append(re.escape(w[:-1]) + "[a-z]*" if w.endswith("*") else re.escape(w))
    return re.compile("^(?:" + "|".join(parts) + ")$")


def probe(path):
    out = subprocess.run(["ffprobe", "-v", "error", "-select_streams", "a:0",
                          "-show_entries", "stream=sample_rate,channels", "-of", "json", str(path)],
                         capture_output=True, text=True, check=True).stdout
    s = json.loads(out)["streams"][0]
    return int(s["sample_rate"]), int(s["channels"])


def to_pcm(path, rate, ch, af=None):
    cmd = ["ffmpeg", "-v", "error", "-i", str(path)]
    if af:
        cmd += ["-af", af]
    cmd += ["-f", "s16le", "-ar", str(rate), "-ac", str(ch), "-"]
    a = array.array("h")
    a.frombytes(subprocess.run(cmd, capture_output=True, check=True).stdout)
    return a


def write_wav(path, pcm, rate, ch):
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "s16le", "-ar", str(rate), "-ac", str(ch),
                    "-i", "-", "-c:a", "pcm_s16le", str(path)], input=pcm.tobytes(), check=True)


def atempo_chain(speed):
    # ffmpeg atempo only takes 0.5..2.0 per step, so chain them
    steps = []
    while speed > 2.0:
        steps.append(2.0); speed /= 2.0
    while speed < 0.5:
        steps.append(0.5); speed /= 0.5
    steps.append(speed)
    return ",".join(f"atempo={s:.4f}" for s in steps)


def chair_fitted(chair, dur, rate, ch):
    """the chair clip, sped up or slowed down to last exactly `dur` seconds."""
    clip_dur = len(to_pcm(chair, rate, 1)) / rate
    speed = max(0.6, clip_dur / dur) if dur > 0 else 1.0  # don't slow it down too much
    pcm = to_pcm(chair, rate, ch, atempo_chain(speed))
    want = int(round(dur * rate)) * ch
    if len(pcm) > want:
        del pcm[want:]
    else:
        pcm.extend([0] * (want - len(pcm)))  # pad with silence
    return pcm


def splice(pcm, spans, chair, rate, ch):
    """replaces every (start, end) span in seconds with a fitted chair."""
    for start, end in spans:
        a = max(0, int(start * rate)) * ch
        b = min(len(pcm) // ch, int(end * rate)) * ch
        if b <= a:
            continue
        fit = chair_fitted(chair, (b - a) / ch / rate, rate, ch)
        pcm[a:b] = fit[: b - a]
    return pcm


def all_chair(path, chair, rate, ch, gap=0.25):
    """the whole line becomes "chair. chair. chair." until it runs out of time."""
    n = len(to_pcm(path, rate, ch))
    one = to_pcm(chair, rate, ch)
    one.extend([0] * (int(gap * rate) * ch))
    out = array.array("h")
    while len(out) < n:
        out.extend(one)
    del out[n:]
    return out


def make_robot_chair(path):
    if not shutil.which("espeak-ng"):
        sys.exit("no --chair file and no espeak-ng. sudo apt install espeak-ng, or record a chair.wav")
    subprocess.run(["espeak-ng", "-v", "en-us", "-p", "30", "-s", "140", "-w", str(path), "chair"], check=True)


def load_whisper(model):
    try:
        from faster_whisper import WhisperModel
        m = WhisperModel(model, compute_type="int8")
        def words(path):
            segs, _ = m.transcribe(str(path), word_timestamps=True, language="en")
            return [(w.word, w.start, w.end) for s in segs for w in (s.words or [])]
        return words
    except ImportError:
        pass
    try:
        import whisper
        m = whisper.load_model(model)
        def words(path):
            r = m.transcribe(str(path), word_timestamps=True, language="en")
            return [(w["word"], w["start"], w["end"]) for s in r["segments"] for w in s.get("words", [])]
        return words
    except ImportError:
        sys.exit("need whisper: pip install faster-whisper")


def main():
    ap = argparse.ArgumentParser(description="replace swears in voice lines with CHAIR")
    ap.add_argument("voices", help="folder with extracted voice lines (wav)")
    ap.add_argument("out", help="output folder")
    ap.add_argument("--chair", help="your 'chair' sound (microsoft sam!)")
    ap.add_argument("--words", default=HERE / "wordlist.txt")
    ap.add_argument("--model", default="base.en", help="whisper model (tiny.en, base.en, small.en...)")
    ap.add_argument("--all", action="store_true", help="every voice line becomes only CHAIR. no whisper needed")
    ap.add_argument("--pad", type=float, default=0.04, help="extra seconds cut around each swear")
    args = ap.parse_args()

    pattern = load_pattern(args.words)
    out = Path(args.out)
    out.mkdir(parents=True, exist_ok=True)

    chair = args.chair
    if not chair:
        chair = Path(tempfile.mkdtemp()) / "chair.wav"
        make_robot_chair(chair)

    if args.all:
        files = sorted(Path(args.voices).glob("*.wav"))
        for f in files:
            rate, ch = probe(f)
            write_wav(out / f.name, all_chair(f, chair, rate, ch), rate, ch)
        print(f"done, {len(files)} voice lines are now chair. god help us")
        return

    transcribe = load_whisper(args.model)
    total = 0
    for f in sorted(Path(args.voices).glob("*.wav")):
        spans = []
        for word, start, end in transcribe(f):
            clean = re.sub(r"[^a-z]", "", word.lower())
            if clean and pattern.match(clean):
                spans.append((start - args.pad, end + args.pad))
        if not spans:
            continue
        rate, ch = probe(f)
        pcm = splice(to_pcm(f, rate, ch), spans, chair, rate, ch)
        write_wav(out / f.name, pcm, rate, ch)
        total += len(spans)
        print(f"{f.name}: {len(spans)} chair(s)")

    print(f"\ndone, {total} swears turned into chairs. only changed files are in {out}")


if __name__ == "__main__":
    main()
