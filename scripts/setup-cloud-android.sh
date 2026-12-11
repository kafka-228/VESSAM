#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/.."
source scripts/android-env.sh

mkdir -p "$VESSAM_ANDROID_TOOLS" "$ANDROID_HOME" "$ANDROID_USER_HOME" "$GRADLE_USER_HOME"
downloads=$(mktemp -d)
trap 'rm -rf "$downloads"' EXIT

if [[ ! -x "$JAVA_HOME/bin/javac" ]]; then
    jdk_release='https://github.com/adoptium/temurin17-binaries/releases/download/jdk-17.0.19%2B10'
    jdk_archive='OpenJDK17U-jdk_x64_linux_hotspot_17.0.19_10.tar.gz'
    curl -fsSL --retry 2 "$jdk_release/$jdk_archive" -o "$downloads/$jdk_archive"
    curl -fsSL --retry 2 "$jdk_release/$jdk_archive.sha256.txt" -o "$downloads/$jdk_archive.sha256.txt"
    (cd "$downloads" && sha256sum -c "$jdk_archive.sha256.txt")
    mkdir -p "$downloads/jdk17"
    tar -xzf "$downloads/$jdk_archive" --strip-components=1 -C "$downloads/jdk17"
    mv "$downloads/jdk17" "$JAVA_HOME"
fi

if [[ ! -x "$ANDROID_HOME/cmdline-tools/19.0/bin/sdkmanager" ]]; then
    curl -fsSL --retry 2 'https://dl.google.com/android/repository/commandlinetools-linux-13114758_latest.zip' -o "$downloads/sdk.zip"
    (cd "$downloads" && printf '%s  sdk.zip\n' 5fdcc763663eefb86a5b8879697aa6088b041e70 | sha1sum -c -)
    unzip -q "$downloads/sdk.zip" -d "$downloads"
    mkdir -p "$ANDROID_HOME/cmdline-tools"
    mv "$downloads/cmdline-tools" "$ANDROID_HOME/cmdline-tools/19.0"
fi

# The sdkmanager exit code is authoritative when yes receives SIGPIPE.
(set +o pipefail; yes 2>/dev/null | sdkmanager --sdk_root="$ANDROID_HOME" --licenses >/dev/null)
sdkmanager --sdk_root="$ANDROID_HOME" 'platforms;android-35' 'build-tools;35.0.0' 'platform-tools'
./gradlew --no-daemon --version
