#!/bin/sh
# needs ANDROID_HOME (platform 35, build-tools 35.0.0), java, and KEYSTORE + KEYPASS (alias robliz)
set -e; cd "$(dirname "$0")"; B=$ANDROID_HOME/build-tools/35.0.0; J=$ANDROID_HOME/platforms/android-35/android.jar; rm -rf build; mkdir -p build/c
$B/aapt2 compile --dir res -o build/res.zip; $B/aapt2 link -o build/a.apk -I $J --manifest AndroidManifest.xml -A assets build/res.zip
javac --release 11 -cp $J -d build/c $(find src -name '*.java'); $B/d8 --release --min-api 26 --lib $J --output build $(find build/c -name '*.class')
(cd build && zip -qj a.apk classes.dex); $B/zipalign -f 4 build/a.apk build/b.apk
$B/apksigner sign --ks "$KEYSTORE" --ks-pass env:KEYPASS --out build/hex-direct.apk build/b.apk; $B/apksigner verify build/hex-direct.apk && echo built
