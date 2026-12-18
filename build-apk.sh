#!/usr/bin/env bash
# AndroidX Tiles and ProtoLayout require Gradle's dependency and resource merging.
set -euo pipefail
cd "$(dirname "$0")"

if [[ -f gradle/wrapper/gradle-wrapper.jar ]]; then
  sh ./gradlew :app:assembleDebug "$@"
elif command -v gradle >/dev/null; then
  gradle :app:assembleDebug "$@"
else
  echo "Gradle 8.7 is required. Generate the wrapper with: gradle wrapper --gradle-version 8.7" >&2
  exit 1
fi

mkdir -p app/build-output
cp app/build/outputs/apk/debug/app-debug.apk app/build-output/ticmouse-proto.apk
echo "DONE: app/build-output/ticmouse-proto.apk"
