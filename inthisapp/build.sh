#!/bin/sh
# builds dist/inthisapp.apk
# needs: godot 4.5.1 with its export templates, jdk 17 or newer, android sdk 35
# (set both sdk paths once in the godot editor: editor settings -> export -> android)
set -e
cd "$(dirname "$0")"
GODOT="${GODOT:-godot}"

# the android plugin only when its code changed, or with ./build.sh plugin
if [ "$1" = plugin ] || [ -n "$(find android_plugin/src -newer addons/storypress/bin/storypress-release.aar -type f 2>/dev/null)" ] || [ ! -f addons/storypress/bin/storypress-release.aar ]; then
    (cd android_plugin && ./gradlew press)
fi

export GODOT_ANDROID_KEYSTORE_RELEASE_PATH="$PWD/inthisapp.keystore"
export GODOT_ANDROID_KEYSTORE_RELEASE_USER=inthisapp
export GODOT_ANDROID_KEYSTORE_RELEASE_PASSWORD=inthisapp
mkdir -p dist
# always from a fresh template: leftovers of the last build make the apk fatter
rm -rf android dist/inthisapp.apk
"$GODOT" --headless --import
"$GODOT" --headless --install-android-build-template --export-release android dist/inthisapp.apk
ls -lh dist/inthisapp.apk
