#!/usr/bin/env bash
# Gradle, one at a time: two builds at once start two daemons and this laptop runs out of memory.
# Usage, from Git Bash: scripts/gradle.sh :core:test
set -u
cd "$(dirname "$0")/.."
export JAVA_HOME="${JAVA_HOME_STUDIO:-C:/Program Files/Android/Android Studio/jbr}"
lock=.gradle/build.lock
mkdir -p .gradle
until mkdir "$lock" 2>/dev/null; do
    owner=$(cat "$lock/pid" 2>/dev/null || true)
    # The owner died without letting go.
    if [ -n "$owner" ] && ! kill -0 "$owner" 2>/dev/null; then rm -rf "$lock"; continue; fi
    sleep 3
done
echo $$ > "$lock/pid"
trap 'rm -rf "$lock"' EXIT
./gradlew "$@" --console=plain
