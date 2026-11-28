#!/usr/bin/env bash
# Compiles and runs the Minecraft-independent core tests. Needs only a JDK (21+) - no Gradle, no network.
# Usage: scripts/test-core.sh   (run from anywhere; it cd's to the repo root)
set -euo pipefail
cd "$(dirname "$0")/.."
OUT="$(mktemp -d)"
trap 'rm -rf "$OUT"' EXIT
javac -Xlint:all -Werror --release 21 -d "$OUT" \
  $(find src/main/java/dev/reverie/core -name '*.java') \
  $(find core-tests -name '*.java')
java -cp "$OUT" dev.reverie.core.CoreTests
