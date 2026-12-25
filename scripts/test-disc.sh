#!/usr/bin/env bash
# Writes the GameCube disc the tests play: 32 KiB with game ID GSHE01, the GameCube disc magic and
# the title "SaveHalla Disc", the rest zeros. RomM's test library (scripts/romm-test-server.sh) and
# the device tests' assets get it from here, and the end-to-end tests match it by its hash, so the
# bytes must not change.
set -euo pipefail

if [[ $# -ne 1 ]]; then
  echo "usage: $0 FILE" >&2
  exit 2
fi
out="$1"
mkdir -p "$(dirname "$out")"
head -c 32768 /dev/zero >"$out"
printf 'GSHE01' | dd of="$out" conv=notrunc status=none
printf '\xc2\x33\x9f\x3dSaveHalla Disc' | dd of="$out" bs=1 seek=28 conv=notrunc status=none
