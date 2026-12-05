#!/bin/bash
# builds the geometry jump apk from the 1.0 gdps apk.
#
# usage: tools/patch_apk.sh <1.0GDPS.apk> <GJ_Assets_and_Inspirations folder> [out.apk]
#
# needs: java, python3 + pillow, and these env vars:
#   ANDROID_NDK   android ndk (r21+)
#   APKTOOL_JAR   apktool jar (2.9+)
#   BUILD_TOOLS   android build-tools folder (has zipalign + apksigner)
# the signing key is made once in ~/.geometryjump/release.jks (keep it, or
# updates won't install over the old apk).
set -euo pipefail

src_apk=$(realpath "$1")
art=$(realpath "$2")
out=$(realpath -m "${3:-geometryjump.apk}")
here=$(cd "$(dirname "$0")/.." && pwd)
: "${APKTOOL_JAR:?set APKTOOL_JAR}" "${BUILD_TOOLS:?set BUILD_TOOLS}"

work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

echo "== building the mod lib"
"$here/mod/build.sh"

echo "== decoding"
java -jar "$APKTOOL_JAR" d -r -f -o "$work/apk" "$src_apk" >/dev/null

echo "== adding the lib"
cp "$here/mod/out/libendless.so" "$work/apk/lib/armeabi/libendless.so"

echo "== loading it after the game lib"
smali=$(grep -rl 'const-string v0, "game"' "$work/apk/smali" | head -1)
python3 -I - "$smali" <<'EOF'
import sys
p = sys.argv[1]
s = open(p).read()
old = '''    const-string v0, "game"

    invoke-static {v0}, Ljava/lang/System;->loadLibrary(Ljava/lang/String;)V
'''
new = old + '''
    const-string v0, "endless"

    invoke-static {v0}, Ljava/lang/System;->loadLibrary(Ljava/lang/String;)V
'''
if '"endless"' not in s:
    assert old in s, "loadLibrary(\"game\") not found"
    s = s.replace(old, new, 1)
    open(p, "w").write(s)
EOF

echo "== art"
python3 -I "$here/tools/make_assets.py" "$art" "$work/apk"

echo "== rebuilding"
java -jar "$APKTOOL_JAR" b -o "$work/unsigned.apk" "$work/apk" >/dev/null
"$BUILD_TOOLS/zipalign" -f -p 4 "$work/unsigned.apk" "$work/aligned.apk"

mkdir -p "$(dirname "$out")"
key="$HOME/.geometryjump/release.jks"
if [ ! -f "$key" ]; then
  mkdir -p "$(dirname "$key")"
  keytool -genkeypair -keystore "$key" -alias gj -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass geometryjump -keypass geometryjump -dname "CN=Geometry Jump" >/dev/null 2>&1
fi
"$BUILD_TOOLS/apksigner" sign --ks "$key" --ks-pass pass:geometryjump --ks-key-alias gj \
  --out "$out" "$work/aligned.apk"
echo "done: $out"
