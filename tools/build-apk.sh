#!/usr/bin/env bash
# Build from the project root on Linux using an existing JDK/SDK or mise + Android CLI.
set -euo pipefail
cd "$(dirname "$0")/.."

if [[ -z ${JAVA_HOME:-} ]] && command -v javac >/dev/null; then
    JAVA_HOME=$(dirname "$(dirname "$(readlink -f "$(command -v javac)")")")
fi
if [[ -z ${JAVA_HOME:-} || ! -x "$JAVA_HOME/bin/javac" ]] ||
    ! "$JAVA_HOME/bin/javac" -version 2>&1 | grep -Eq '^javac 17([.]|$)'; then
    command -v mise >/dev/null || { echo "JDK 17 or mise is required." >&2; exit 1; }
    mise install java@17
    JAVA_HOME=$(mise where java@17)
fi
export JAVA_HOME
export PATH="$JAVA_HOME/bin:$PATH"
export ANDROID_HOME="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}}"
tools="$ANDROID_HOME/build-tools/35.0.0"
if [[ ! -f "$ANDROID_HOME/platforms/android-35/android.jar" || ! -x "$tools/apksigner" || ! -x "$ANDROID_HOME/platform-tools/adb" ]]; then
    mkdir -p "$ANDROID_HOME"
    manager="$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager"
    if [[ ! -x "$manager" ]]; then manager=$(command -v sdkmanager || true); fi
    if [[ -n "$manager" ]]; then
        "$manager" --sdk_root="$ANDROID_HOME" 'platforms;android-35' 'build-tools;35.0.0' platform-tools
    else
        android --sdk="$ANDROID_HOME" sdk install platforms/android-35 build-tools/35.0.0 platform-tools
    fi
fi

./gradlew --no-daemon :app:assembleDebug :app:testDebugUnitTest
apk="$PWD/app/build/outputs/apk/debug/app-debug.apk"
test -s "$apk"
"$tools/apksigner" verify --verbose "$apk"
"$tools/aapt" dump badging "$apk" | grep "^package: name='studio.bw.camera'"
sha256sum "$apk"
