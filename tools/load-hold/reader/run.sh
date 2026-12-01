#!/usr/bin/env bash
# Compiles and runs one reader class on a copied save's data folder, with plain java (no Gradle).
# Usage: bash tools/load-hold/reader/run.sh <main checkout with build/> <scratch folder under tmp/> <Class> <data folder> [args...]
set -euo pipefail
M="$1"; OUT="$2"; CLASS="$3"; DATA="$4"; shift 4
HERE="$(cd "$(dirname "$0")" && pwd)"; JAVA="${JAVA_HOME:-/c/Program Files/Java/jdk-21.0.11}/bin"
mkdir -p "$OUT/out"
{ printf '%s;%s;%s' "$(cygpath -w "$M/build/classes/java/main")" "$(cygpath -w "$M/build/resources/main")" "$(cygpath -w "$M"/build/moddev/artifacts/neoforge-*-merged.jar)"
  tr -d '\r' < "$M/build/moddev/clientLegacyClasspath.txt" | while read -r l; do [ -n "$l" ] && printf ';%s' "$l"; done; } > "$OUT/cp.txt"
"$JAVA/javac" -nowarn -cp "$(cat "$OUT/cp.txt")" -d "$OUT/out" "$HERE"/*.java
"$JAVA/java" -Xmx2g -cp "$(cygpath -w "$OUT/out");$(cat "$OUT/cp.txt")" "com.wormzjl.icheme.runtime.fluid.$CLASS" "$(cygpath -w "$DATA")" "$@"
