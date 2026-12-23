#!/bin/bash
set -eu
cd "$(dirname "$0")/.."
export PATH="${JAVA_HOME:-/usr/lib/jvm/temurin-17-jdk-amd64}/bin:$PATH"
cache=${GRADLE_USER_HOME:-$HOME/.gradle}/caches/modules-2/files-2.1
cpj=$(echo "$cache"/junit/junit/4.13.2/*/*.jar):$(echo "$cache"/org.hamcrest/hamcrest-core/1.3/*/*.jar)
mkdir -p build/classes build/test
javac --release 17 -d build/classes $(find core/src/main -name '*.java')
javac --release 17 -cp "build/classes:$cpj" -d build/test $(find core/src/test -name '*.java')
classes=$(find core/src/test/java -name '*Test.java'|sed -e 's@core/src/test/java/@@;s@/@.@g;s@.java$@@')
java -Djava.awt.headless=true -cp "build/classes:build/test:$cpj:app/src/main/assets:core/src/test/resources" org.junit.runner.JUnitCore ${@:-$classes}
