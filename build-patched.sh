#!/usr/bin/env bash
# Repeatable low-memory build for the patched Unexpected Keyboard.
# Usage: ./build-patched.sh [assembleDebug|assembleRelease]  (default: assembleDebug)
set -euo pipefail

cd "$(dirname "$0")"

TASK="${1:-assembleDebug}"

export ANDROID_HOME="${ANDROID_HOME:-/opt/android-sdk}"
export ANDROID_SDK_ROOT="${ANDROID_SDK_ROOT:-$ANDROID_HOME}"
export JAVA_HOME="${JAVA_HOME:-}"

# Keep Gradle and any spawned JVM single-job and memory-capped.
export GRADLE_OPTS="${GRADLE_OPTS:-} -Xmx1g -XX:MaxMetaspaceSize=384m"

./gradlew --no-daemon --max-workers=1 --no-parallel "$TASK"

VARIANT="debug"
if [[ "$TASK" == *Release* || "$TASK" == *release* ]]; then
  VARIANT="release"
fi

APK="$(find build/outputs/apk/"$VARIANT" -maxdepth 1 -name '*.apk' -print -quit 2>/dev/null || true)"
if [[ -z "$APK" ]]; then
  echo "No $VARIANT APK found under build/outputs/apk/$VARIANT" >&2
  exit 1
fi

cp -f "$APK" Unexpected-Keyboard-Patched.apk
echo "Built: $APK"
echo "Copied to: $(pwd)/Unexpected-Keyboard-Patched.apk"
