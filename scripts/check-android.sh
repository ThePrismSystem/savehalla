#!/usr/bin/env bash
# The Android checks. Each job in .github/workflows/android.yml runs one step;
# run `all` locally before pushing. Needs JDK 17 and the Android SDK
# (ANDROID_HOME); Gradle comes from the wrapper in android/.

SCRIPTS_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ANDROID_DIR="$(cd "$SCRIPTS_DIR/../android" && pwd)"

usage() {
  cat <<USAGE
Usage: $0 <step>

Steps:
  lint    The sigil library's hash, then ktlint, detekt and Android Lint, failing on any warning
  test    Unit tests of both modules, then Kover failing under 80% of lines
  build   Debug and release (minified) APKs
  all     Every step above
  device  The root helper's tests on an attached google_apis emulator (scripts/device-test.sh)
USAGE
}

gradle() {
  "$ANDROID_DIR/gradlew" -p "$ANDROID_DIR" "$@"
}

step_lint() {
  "$SCRIPTS_DIR/verify-sigil.sh"
  gradle ktlintCheck detekt lintDebug
}

step_test() {
  gradle :core:test testDebugUnitTest :app:koverVerifyDebug :app:koverXmlReportDebug
}

step_build() {
  gradle assembleDebug assembleRelease
}

step_device() {
  "$SCRIPTS_DIR/device-test.sh"
}

main() {
  set -euo pipefail
  local step="${1:-}"
  case "$step" in
    lint | test | build | device)
      "step_$step"
      ;;
    all)
      local name
      for name in lint test build; do
        echo "-- $name"
        "step_$name"
      done
      ;;
    -h | --help)
      usage
      ;;
    *)
      usage >&2
      exit 2
      ;;
  esac
}

if [[ "${BASH_SOURCE[0]}" == "${0}" ]]; then
  main "$@"
fi
