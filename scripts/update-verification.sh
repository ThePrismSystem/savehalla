#!/usr/bin/env bash
# Rewrites android/gradle/verification-metadata.xml, the checksums Gradle checks every downloaded
# dependency against. Run it after a dependency changes, when the build stops with "Dependency
# verification failed", and commit the file.
#
# It runs each Gradle step CI runs, with the build cache off so every task resolves what it needs.
# Gradle adds the checksums of all it resolves to the file. The integration step starts and stops
# the RomM test server, so it needs Docker.
#
# It fetches every dependency's metadata again, because Gradle records only the files it reads. From
# its own cache it may read a .pom where CI, starting empty, reads the .module file.
set -euo pipefail

# shellcheck source=scripts/check-android.sh
source "$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)/check-android.sh"

gradle() {
  "$ANDROID_DIR/gradlew" -p "$ANDROID_DIR" --write-verification-metadata sha256 \
    --refresh-dependencies --no-build-cache --no-configuration-cache "$@"
}

step_lint
step_test
step_build
# What the device step installs, built without a device.
gradle assembleDebugAndroidTest :fake-emulator:assembleDebug
step_integration
