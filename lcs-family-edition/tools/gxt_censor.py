#!/usr/bin/env python3
"""gxt_censor: bleeps words in a gta gxt text file without changing its size.

it works on the raw bytes, so it doesn't need to fully understand the gxt
layout. every letter after the first of a bad word becomes '*'
(fuck -> f***), and because nothing gets longer or shorter, all the offsets
inside the file stay valid.

text in lcs gxt files is usually 16-bit (utf-16le). use --8bit if the
default finds nothing.
"""
import argparse
import re
import struct
import sys
from pathlib import Path

PRINTABLE = re.compile(r"[ -~]")


def load_words(path):
    parts = []
    for line in Path(path).read_text(encoding="utf-8").splitlines():
        w = line.strip().lower()
        if not w or w.startswith("#"):
            continue
        if w.endswith("*"):
            parts.append(re.escape(w[:-1]) + r"[a-z]*")
        else:
            parts.append(re.escape(w))
    if not parts:
        sys.exit("wordlist is empty")
    # whole words only, so "dick" won't hit "dickens"... and "cock" won't hit "cockpit"
    return re.compile(r"(?<![a-z])(?:" + "|".join(parts) + r")(?![a-z])", re.IGNORECASE)


def in_text(s, start, end, need=6):
    """true if the match sits inside a run of printable text, not random binary."""
    a = start
    while a > 0 and PRINTABLE.match(s[a - 1]):
        a -= 1
    b = end
    while b < len(s) and PRINTABLE.match(s[b]):
        b += 1
    return b - a >= need


def bleep(word):
    return word[0] + "*" * (len(word) - 1)


def censor_16bit(data, pattern, log):
    hits = 0
    for parity in (0, 1):
        n = (len(data) - parity) // 2
        units = struct.unpack_from("<%dH" % n, data, parity)
        s = "".join(map(chr, units))  # one char per 16-bit unit, so indexes line up
        for m in pattern.finditer(s):
            if not in_text(s, m.start(), m.end()):
                continue
            new = bleep(m.group())
            for i, ch in enumerate(new):
                off = parity + (m.start() + i) * 2
                struct.pack_into("<H", data, off, ord(ch))
            log(m.start() * 2 + parity, m.group(), new, s, m)
            hits += 1
    return hits


def censor_8bit(data, pattern, log):
    hits = 0
    s = data.decode("latin-1")
    for m in pattern.finditer(s):
        if not in_text(s, m.start(), m.end()):
            continue
        new = bleep(m.group())
        data[m.start():m.end()] = new.encode("latin-1")
        log(m.start(), m.group(), new, s, m)
        hits += 1
    return hits


def main():
    here = Path(__file__).resolve().parent
    ap = argparse.ArgumentParser(description="bleep swears in a gta gxt file")
    ap.add_argument("input")
    ap.add_argument("output")
    ap.add_argument("--words", default=here / "wordlist.txt", help="wordlist file")
    ap.add_argument("--8bit", dest="eight", action="store_true", help="text is 8-bit, not utf-16")
    ap.add_argument("-q", "--quiet", action="store_true", help="don't list every change")
    args = ap.parse_args()

    pattern = load_words(args.words)
    data = bytearray(Path(args.input).read_bytes())
    size = len(data)

    def log(off, old, new, s, m):
        if args.quiet:
            return
        ctx = s[max(0, m.start() - 20):m.end() + 20]
        ctx = "".join(c if PRINTABLE.match(c) else "." for c in ctx)
        print(f"  0x{off:08x}  {old} -> {new}   [{ctx}]")

    hits = (censor_8bit if args.eight else censor_16bit)(data, pattern, log)
    assert len(data) == size, "size changed, this should never happen"
    Path(args.output).write_bytes(data)
    print(f"done: {hits} word(s) bleeped, wrote {args.output} ({size} bytes, same as before)")
    if hits == 0 and not args.eight:
        print("found nothing. if you know there's swearing in there, try again with --8bit")


if __name__ == "__main__":
    main()
