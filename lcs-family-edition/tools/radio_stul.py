#!/usr/bin/env python3
"""radio_stul: turns your songs into bitcrushed tracks for lcs's custom radio.

lcs (psp) plays custom tracks from:
    ms0:/PSP/SAVEDATA/ULUS10041CUSTOMTRACKS/   (eur: ULES00151CUSTOMTRACKS)
as atrac3+ files renamed to .gta, at least 5 seconds long.

this script:
  1. bitcrushes every song with ffmpeg (lower bit depth + crunchy sample rate)
  2. saves a 44.1khz 16-bit wav
  3. if `atracdenc` is installed, encodes it to atrac3+ and names it .gta
     (otherwise convert the wavs with atracdenc or ATRACTool yourself)

usage:
  python3 radio_stul.py songs/ out/            # default crunch
  python3 radio_stul.py songs/ out/ --bits 6 --rate 8000   # extra crunchy

your songs stay yours: never upload the output anywhere.
"""
import argparse
import re
import shutil
import subprocess
import sys
from pathlib import Path

AUDIO = {".mp3", ".flac", ".wav", ".ogg", ".m4a", ".opus", ".aac", ".wma"}


def safe_name(name):
    # the psp is picky, keep names plain ascii
    ru = dict(zip("абвгдезийклмнопрстуфхцыэ", "abvgdeziiklmnoprstufhcye"))
    ru.update({"ё": "yo", "ж": "zh", "ч": "ch", "ш": "sh", "щ": "sch", "ю": "yu", "я": "ya", "ъ": "", "ь": ""})
    name = "".join(ru.get(c.lower(), c) if c.lower() in ru else c for c in name)
    name = re.sub(r"[^A-Za-z0-9_-]+", "_", name).strip("_")
    return (name or "track")[:40]


def crush(src, wav, bits, rate):
    # acrusher = bit depth crush, the double resample = sample rate crunch
    af = f"acrusher=bits={bits}:mode=lin:mix=1:aa=0,aresample={rate},aresample=44100"
    cmd = ["ffmpeg", "-y", "-loglevel", "error", "-i", str(src), "-vn",
           "-af", af, "-ar", "44100", "-ac", "2", "-c:a", "pcm_s16le", str(wav)]
    subprocess.run(cmd, check=True)


def main():
    ap = argparse.ArgumentParser(description="bitcrush songs for радио стул")
    ap.add_argument("songs", help="folder with your songs")
    ap.add_argument("out", help="output folder")
    ap.add_argument("--bits", type=int, default=8, help="bit depth, lower = crunchier (default 8)")
    ap.add_argument("--rate", type=int, default=11025, help="crunch sample rate (default 11025)")
    args = ap.parse_args()

    if not shutil.which("ffmpeg"):
        sys.exit("need ffmpeg: sudo apt install ffmpeg")
    enc = shutil.which("atracdenc")

    out = Path(args.out)
    out.mkdir(parents=True, exist_ok=True)
    songs = sorted(p for p in Path(args.songs).iterdir() if p.suffix.lower() in AUDIO)
    if not songs:
        sys.exit("no songs found in " + args.songs)

    for i, song in enumerate(songs, 1):
        name = f"{i:02d}_{safe_name(song.stem)}"
        wav = out / f"{name}.wav"
        print(f"crushing {song.name} -> {wav.name}")
        crush(song, wav, args.bits, args.rate)
        if enc:
            at3 = out / f"{name}.at3"
            subprocess.run([enc, "-e", "atrac3plus", "-i", str(wav), "-o", str(at3)], check=True)
            at3.rename(out / f"{name}.gta")
            print(f"  encoded -> {name}.gta")

    print("\ndone!")
    if enc:
        print("copy the .gta files to ux0:pspemu/PSP/SAVEDATA/ULUS10041CUSTOMTRACKS/")
    else:
        print("atracdenc not found, so you got wavs only.")
        print("encode them to atrac3+ (atracdenc or ATRACTool), rename .at3 -> .gta,")
        print("then copy to ux0:pspemu/PSP/SAVEDATA/ULUS10041CUSTOMTRACKS/")


if __name__ == "__main__":
    main()
