#!/bin/bash
# builds deragade_<version>_all.deb from the fat jar: launcher, menu entry, icon.
# usage: build-deb.sh <version> <path/to/deragade.jar> <out dir>
set -euo pipefail
VERSION="$1"; JAR="$2"; OUT="$3"
ROOT="$(mktemp -d)"
trap 'rm -rf "$ROOT"' EXIT

install -D -m644 "$JAR" "$ROOT/usr/share/deragade/deragade.jar"

install -d "$ROOT/usr/bin"
cat > "$ROOT/usr/bin/deragade" <<'SH'
#!/bin/sh
# kde wayland runs java apps through xwayland; this keeps scaling sane on hidpi
exec java -Dsun.java2d.uiScale.enabled=true -jar /usr/share/deragade/deragade.jar "$@"
SH
chmod 755 "$ROOT/usr/bin/deragade"

# icon: rendered by the game itself so it matches the in-game logo
java -Djava.awt.headless=true -cp "$JAR" com.deragade.desktop.IconExportKt "$ROOT/usr/share/icons/hicolor/256x256/apps/deragade.png" 256
java -Djava.awt.headless=true -cp "$JAR" com.deragade.desktop.IconExportKt "$ROOT/usr/share/icons/hicolor/128x128/apps/deragade.png" 128
java -Djava.awt.headless=true -cp "$JAR" com.deragade.desktop.IconExportKt "$ROOT/usr/share/icons/hicolor/64x64/apps/deragade.png" 64

install -d "$ROOT/usr/share/applications"
cat > "$ROOT/usr/share/applications/deragade.desktop" <<DESK
[Desktop Entry]
Type=Application
Name=deragade
Comment=fast beat-synced dodge game with a level creator
Exec=deragade
Icon=deragade
Terminal=false
Categories=Game;ActionGame;
StartupWMClass=com-deragade-desktop-MainKt
DESK

install -d "$ROOT/DEBIAN"
SIZE=$(du -sk "$ROOT/usr" | cut -f1)
cat > "$ROOT/DEBIAN/control" <<CTRL
Package: deragade
Version: $VERSION
Section: games
Priority: optional
Architecture: all
Depends: default-jre (>= 2:1.17) | java17-runtime | java21-runtime
Installed-Size: $SIZE
Maintainer: jhu7600codes <noreply@github.com>
Description: fast beat-synced dodge game
 dash and dodge through beat-synced hazards, tag-style obstacle modes,
 bosses, a level creator and online levels.
CTRL

mkdir -p "$OUT"
dpkg-deb --root-owner-group --build "$ROOT" "$OUT/deragade_${VERSION}_all.deb"
echo "built $OUT/deragade_${VERSION}_all.deb"
