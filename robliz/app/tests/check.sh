#!/bin/sh
# prints every script error in the project
cd "$(dirname "$0")/.." && timeout 100 "${GODOT:-godot}" --headless --import >/dev/null 2>&1; timeout 25 "${GODOT:-godot}" --headless --quit-after 60 2>&1 | grep -E "ERROR|Error" -A2 | head -${1:-60}
