#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
export JAVA_HOME=/usr/lib/jvm/temurin-17-jdk-amd64
export PATH="$JAVA_HOME/bin:$PATH"
export ANDROID_HOME="$HOME/Android/Sdk" ANDROID_SDK_ROOT="$HOME/Android/Sdk"
sdk="$PWD/.sdk/ATAK-CIV-5.6.0-SDK"
test -s "$sdk/main.jar"
if [[ ! -e "$ANDROID_HOME/platforms/android-36" ]]; then
    zip="$HOME/Downloads/platform-36_r02.zip"
    echo "2c1a80dd4d9f7d0e6dd336ec603d9b5c55a6f576  $zip" | sha1sum -c -
    unzip -nq "$zip" -d "$ANDROID_HOME/platforms"
fi
test -s "$ANDROID_HOME/platforms/android-36/android.jar"
sed -i "s|^sdk.dir=.*|sdk.dir=$ANDROID_HOME|" local.properties
gradle=("$HOME"/.gradle/wrapper/dists/gradle-8.14.3-bin/*/gradle-8.14.3/bin/gradle)
mkdir -p build
"$gradle" --no-daemon --max-workers=3 -Psdk.path="$sdk" -Pandroid.builder.sdkDownload=false "$@" 2>&1 | tee build/desktop-gradle.log
