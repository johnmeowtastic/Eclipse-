#!/usr/bin/env bash
# Builds and tests ONLY the pure-Java core (no Minecraft, no network, just a JDK 21).
# Output: build/core/eclipse-core.jar
set -euo pipefail
cd "$(dirname "$0")"
out=build/core/classes
rm -rf build/core && mkdir -p "$out"
javac --release 21 -d "$out" $(find src/main/java/dev/eclipse/core src/test -name '*.java')
java -cp "$out" dev.eclipse.CoreSelfTest
jar --create --file build/core/eclipse-core.jar -C "$out" dev/eclipse/core
echo "built build/core/eclipse-core.jar"
