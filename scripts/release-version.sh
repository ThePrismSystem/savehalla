#!/usr/bin/env bash
# Prints the version a release tag names, for the release workflow:
#
#   scripts/release-version.sh v0.1.0-alpha.1
#   name=0.1.0-alpha.1
#   code=100001
#
# Tags are vX.Y.Z, or vX.Y.Z-alpha.N, -beta.N or -rc.N, with numbers from 0 to 99. Android
# installs an update only when its version code is higher, so codes follow version order.
set -euo pipefail

tag="${1-}"
number='(0|[1-9][0-9]?)'

refuse() {
  echo "not a release tag: $tag" >&2
  exit 1
}

[[ "$tag" =~ ^v$number\.$number\.$number(-(alpha|beta|rc)\.$number)?$ ]] || refuse

major="${BASH_REMATCH[1]}"
minor="${BASH_REMATCH[2]}"
patch="${BASH_REMATCH[3]}"
build="${BASH_REMATCH[6]:-0}"
case "${BASH_REMATCH[5]}" in
  alpha) stage=0 ;;
  beta) stage=1 ;;
  rc) stage=2 ;;
  *) stage=9 ;;
esac

code=$((((major * 100 + minor) * 100 + patch) * 1000 + stage * 100 + build))
# Android needs a version code of at least 1.
((code > 0)) || refuse

echo "name=${tag#v}"
echo "code=$code"
