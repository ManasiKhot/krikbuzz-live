#!/bin/sh
# First run on macOS: sh start.sh
set -eu
cd "$(dirname "$0")/backend"
if [ "$(uname -s)" = "Darwin" ]; then
    JAVA_HOME=$(/usr/libexec/java_home -F -v 21 2>/dev/null || true)
    if [ -z "$JAVA_HOME" ] || [ ! -x "$JAVA_HOME/bin/javac" ]; then
        echo 'Please install Temurin JDK 21 for macOS. On an M1 choose Apple Silicon (aarch64), JDK, .pkg.'
        echo 'https://adoptium.net/temurin/releases/?version=21&os=mac&arch=aarch64'
        echo 'Then reopen Cursor and run sh start.sh again.'
        exit 1
    fi
    export JAVA_HOME
    PATH="$JAVA_HOME/bin:$PATH"
    export PATH
fi
if ! command -v java >/dev/null 2>&1; then
    echo 'Install a Java 21 JDK first, then run sh start.sh again.'
    exit 1
fi
echo "Starting Krikbuzz Live. On first run, Maven will download dependencies."
echo "After Spring Boot starts, visit http://localhost:${PORT:-8080}"
exec sh ./mvnw spring-boot:run
