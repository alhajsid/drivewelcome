#!/bin/bash
# DriveWelcome build helper (sandbox toolchain quirks baked in)
set -e
cd "$(dirname "$0")"
source ~/workspace/toolchains/env.sh
export GRADLE_USER_HOME=$HOME/workspace/toolchains/gradle-home
export GRADLE_OPTS="-Xmx768m -XX:MaxMetaspaceSize=512m -Djava.net.preferIPv4Stack=true"
exec ./gradlew "$@" --no-daemon
