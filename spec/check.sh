#!/usr/bin/env bash
# Runs the TLA+ model checker (TLC) on every specification in spec/.
set -euo pipefail

DIR="$(cd "$(dirname "$0")" && pwd)"
TOOLS="$DIR/.tools"
JAR="$TOOLS/tla2tools.jar"
VERSION="v1.8.0"
URL="https://github.com/tlaplus/tlaplus/releases/download/${VERSION}/tla2tools.jar"
SHA256="9b36e67cd0e1200c7c9cb7cb33ee3b23ace9df55d15e90a9a939f04a5a771ea1"

mkdir -p "$TOOLS"
if [ ! -f "$JAR" ]; then
  echo "Downloading TLA+ tools (${VERSION})..."
  curl -fsSL "$URL" -o "$JAR.tmp"
  if command -v sha256sum >/dev/null 2>&1; then
    actual="$(sha256sum "$JAR.tmp" | awk '{print $1}')"
  else
    actual="$(shasum -a 256 "$JAR.tmp" | awk '{print $1}')"
  fi
  if [ "$actual" != "$SHA256" ]; then
    rm -f "$JAR.tmp"
    echo "SHA-256 mismatch for tla2tools.jar: expected $SHA256, got $actual" >&2
    exit 1
  fi
  mv "$JAR.tmp" "$JAR"
fi

specs=("$@")
if [ "${#specs[@]}" -eq 0 ]; then
  for cfg in "$DIR"/*.cfg; do
    specs+=("$(basename "$cfg" .cfg)")
  done
fi

for name in "${specs[@]}"; do
  echo "==> Checking ${name}.tla"
  java -XX:+UseParallelGC -cp "$JAR" tlc2.TLC \
    -workers auto \
    -metadir "$DIR/states/$name" \
    -cleanup \
    -config "$DIR/${name}.cfg" \
    "$DIR/${name}.tla"
done
