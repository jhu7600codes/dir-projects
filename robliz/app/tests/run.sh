#!/bin/sh
# usage: run.sh <drive function> [WxH]   env: NAME OUT ROBLIZ_URL
cd "$(dirname "$0")/.."; export ROBLIZ_USER="$NAME" ; s=${2:-540x1110}
xvfb-run -a -s "-screen 0 2400x1500x24" "${GODOT:-godot}" --audio-driver Dummy --rendering-method gl_compatibility --resolution $s ${3:-} -- --drive "$1" 2>&1 | grep --line-buffered -vE "^(Godot|OpenGL|$)|libdecor|WARNING: ObjectDB|at: cleanup"
