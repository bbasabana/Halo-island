#!/bin/sh
# Lance Gradle avec le Java d'Android Studio : ./dev.sh testDebugUnitTest assembleRelease
export JAVA_HOME="${JAVA_HOME:-/Applications/Android Studio.app/Contents/jbr/Contents/Home}"
cd "$(dirname "$0")" && exec ./gradlew "$@"
