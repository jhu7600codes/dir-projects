#!/bin/sh
# tests the connection against three fake blocks. needs java, python and HTTPS_PROXY
cd "$(dirname "$0")/.."; T=$(mktemp -d); javac -d $T src/com/jhu7600codes/hexdirect/Direct.java src/com/jhu7600codes/hexdirect/Relay.java test/R.java test/T.java 2>/dev/null
J=/$(curl -s https://hxagon.xyz/login | grep -oE '_app/immutable/entry/app[^"]*\.js' | head -1); i=9921; A=/login$(curl -s https://hxagon.xyz/login | grep -oE 'action="[^"]*"' | grep -i login | head -1 | cut -d\" -f2)
for m in none packet record; do
  python3 test/block.py $i $m $T/$m & P="$P $!"; ( sleep 1; timeout 80 java -cp $T T $i $J "$A" > $T/$m.txt 2>&1 ) & W="$W $!"; i=$((i+1))
done
wait $W; for m in none packet record; do echo "== $m"; grep -vE "Picked|^.at" $T/$m.txt; cat $T/$m; echo; done; kill $P
