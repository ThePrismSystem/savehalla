#!/usr/bin/env bash
# Checks that the sigil library in android/app/libs is the release the app was built against.
set -euo pipefail

# renovate: datasource=github-releases depName=rommapp/argosy-sigil
AAR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)/android/app/libs/sigil-v2.3.0-android.aar"
EXPECTED="14b2c98f880716b06040341c3cfe18ba76c3a823f7a4a97ccb2b4a8197f3f1df"

actual="$(sha256sum "$AAR" | cut -d' ' -f1)"
if [[ "$actual" != "$EXPECTED" ]]; then
  echo "sigil library hash is $actual, expected $EXPECTED" >&2
  exit 1
fi
echo "sigil library hash matches"
