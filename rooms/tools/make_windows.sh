#!/bin/sh
# builds the windows version: export/the-rooms-windows.zip with "The ROOMS.exe" in it.
# godot's own way to put the icon and name on the exe needs rcedit (a windows tool), so
# instead the icon + version info go onto the export template first, with go-winres
# (a plain linux tool: go install github.com/tc-hib/go-winres@v0.3.3). the preset has
# "modify resources" off for that reason.
# usage: sh tools/make_windows.sh <godot binary> <version, e.g. 1.44.0>
set -e
cd "$(dirname "$0")/.."
GODOT=${1:?godot binary}
VERSION=${2:?version}
TPL=${GODOT_TEMPLATES:-$HOME/.local/share/godot/export_templates/4.4.1.stable}/windows_release_x86_64.exe
WINRES=$(command -v go-winres || echo "$(go env GOPATH)/bin/go-winres")
[ -x "$WINRES" ] || go install github.com/tc-hib/go-winres@v0.3.3
W=$(mktemp -d)
cp assets/branding/icon.ico "$W/icon.ico"
cat > "$W/winres.json" <<JSON
{
  "RT_GROUP_ICON": { "APP": { "0000": "icon.ico" } },
  "RT_VERSION": { "#1": { "0000": {
    "fixed": { "file_version": "$VERSION.0", "product_version": "$VERSION.0" },
    "info": { "0409": {
      "FileDescription": "The ROOMS", "ProductName": "The ROOMS",
      "FileVersion": "$VERSION", "ProductVersion": "$VERSION",
      "OriginalFilename": "The ROOMS.exe", "LegalCopyright": "unofficial fan game"
    } }
  } } }
}
JSON
# patch a fresh copy of the template each time (keep the untouched one next to it)
[ -f "$TPL.orig" ] || cp "$TPL" "$TPL.orig"
cp "$TPL.orig" "$TPL"
(cd "$W" && "$WINRES" patch --in winres.json --no-backup "$TPL")
mkdir -p export/windows
"$GODOT" --headless --path . --export-release "Windows Desktop" export/windows/rooms-the-hallway.exe
cp export/windows/rooms-the-hallway.exe "$W/The ROOMS.exe"
rm -f export/the-rooms-windows.zip
(cd "$W" && zip -q -9 "$OLDPWD/export/the-rooms-windows.zip" "The ROOMS.exe")
rm -rf "$W"
echo "export/the-rooms-windows.zip"
