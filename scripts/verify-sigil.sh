#!/usr/bin/env bash
# Checks that the sigil library in android/app/libs is the release the app was built against.
set -euo pipefail

AAR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)/android/app/libs/sigil-v2.0.0-android.aar"
EXPECTED="b84640ac915fed1ddf648c93a24aed238fd9b6a292013718b1dde6e504357195"

actual="$(sha256sum "$AAR" | cut -d' ' -f1)"
if [[ "$actual" != "$EXPECTED" ]]; then
  echo "sigil library hash is $actual, expected $EXPECTED" >&2
  exit 1
fi
echo "sigil library hash matches"
