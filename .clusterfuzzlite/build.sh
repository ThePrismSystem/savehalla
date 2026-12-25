#!/bin/bash -eu
# Builds SaveHalla's fuzz targets for ClusterFuzzLite, as OSS-Fuzz's JVM projects do: one jar of the
# targets in core's tests and everything they run, and a launcher for each target that starts Jazzer.

cd android
# The image has no Android SDK, so the build leaves out the app and the fake emulator.
SAVEHALLA_CORE_ONLY=1 ./gradlew --no-daemon :core:fuzzJar
cp core/build/libs/core-fuzz.jar "$OUT/"

for fuzzer in HelperFrameFuzzer SettingsFuzzer; do
  cat >"$OUT/$fuzzer" <<LAUNCHER
#!/bin/bash
here=\$(dirname "\$0")
LD_LIBRARY_PATH="$JVM_LD_LIBRARY_PATH":\$here \\
  \$here/jazzer_driver --agent_path=\$here/jazzer_agent_deploy.jar \\
  --cp=\$here/core-fuzz.jar \\
  --target_class=io.github.theprismsystem.savehalla.core.fuzz.$fuzzer \\
  --jvm_args="-Xmx2048m" "\$@"
LAUNCHER
  chmod +x "$OUT/$fuzzer"
done
