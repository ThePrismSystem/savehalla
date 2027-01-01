#!/bin/bash -eu
# Builds SaveHalla's fuzz targets for ClusterFuzzLite, as OSS-Fuzz's JVM projects do. It makes one
# jar of the targets in core's tests and everything they run. It also makes a launcher for each
# target that starts Jazzer.

cd android
# The image has no Android SDK, so the build leaves out the app and the fake emulator.
SAVEHALLA_CORE_ONLY=1 ./gradlew --no-daemon :core:fuzzJar
cp core/build/libs/core-fuzz.jar "$OUT/"

for fuzzer in HelperFrameFuzzer SettingsFuzzer LibraryFuzzer FolderUnitFuzzer GameArchiveFuzzer; do
  # ClusterFuzzLite finds a JVM target by the libFuzzer entry point's name in its launcher, so the
  # comment below has to stay. The smaller heap for runs with -runs= is OSS-Fuzz's, which keeps its
  # build check under its memory limit.
  cat >"$OUT/$fuzzer" <<LAUNCHER
#!/bin/bash
# LLVMFuzzerTestOneInput for fuzzer detection.
here=\$(dirname "\$0")
if [[ "\$*" =~ (^| )-runs=[0-9]+($| ) ]]; then
  mem_settings='-Xmx1900m:-Xss900k'
else
  mem_settings='-Xmx2048m:-Xss1024k'
fi
LD_LIBRARY_PATH="$JVM_LD_LIBRARY_PATH":\$here \\
  \$here/jazzer_driver --agent_path=\$here/jazzer_agent_deploy.jar \\
  --cp=\$here/core-fuzz.jar \\
  --target_class=io.github.theprismsystem.savehalla.core.fuzz.$fuzzer \\
  --jvm_args="\$mem_settings" "\$@"
LAUNCHER
  chmod +x "$OUT/$fuzzer"
done
