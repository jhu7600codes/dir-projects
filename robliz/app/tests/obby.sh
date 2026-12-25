#!/bin/sh
# every obby stage on its own, a few at a time
cd "$(dirname "$0")"; seq 0 9 | xargs -P 4 -I{} sh -c 'FROM={} timeout 45 ./run.sh obby 400x200 > "$OUT/stage{}.log"'; grep -hE "stage.*passed" "$OUT"/stage?.log; grep -hE "fell" "$OUT"/stage?.log | cut -c1-330 | sort | uniq -c | sort -rn | head -${1:-8}
