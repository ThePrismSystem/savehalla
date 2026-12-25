# The image ClusterFuzzLite builds SaveHalla's fuzz targets in: OSS-Fuzz's JVM builder, with JDK 17
# and Jazzer. Pinned by digest; Renovate updates it.
FROM gcr.io/oss-fuzz-base/base-builder-jvm@sha256:8fb0c1b36d82a30c3449ad0cb5852dfa25b2953b1d74b73bc4956e5879ef727a
COPY . $SRC/savehalla
WORKDIR $SRC/savehalla
COPY .clusterfuzzlite/build.sh $SRC/
