#!/usr/bin/env bash
# Compiles the probe with the mod's science sources (javac, no Gradle) into tmp/amine-probe/classes and runs it.
# Usage, from the repository root: bash tools/amine-absorption/probe/run.sh t1 | t2 <candidate> [all] | t3 <candidate> | t4 | scan <candidate> | grid <candidate> | edge <candidate> | heat <candidate> | whole
# PROBE_OPTS="-Dpairs=<file of records/pairs>" lays a pair library over the method; -Damines=<folder of records> reads other
# amine records, -Damines=bundled the shipped ones. t2, scan, grid and edge run their three amines side by side (one verdict line each).
set -e
mkdir -p tmp/amine-probe/classes
cache="$HOME/.gradle/caches/modules-2/files-2.1"
jars=$(find "$cache/com.google.code.gson/gson" "$cache/org.ejml" "$cache/org.jetbrains/annotations" -name '*.jar' ! -name '*sources*' | while read -r j; do cygpath -m "$j"; done | tr '\n' ';')
if [ ! -f tmp/amine-probe/classes/AmineProbe.class ] || [ tools/amine-absorption/probe/AmineProbe.java -nt tmp/amine-probe/classes/AmineProbe.class ]; then
  javac -encoding UTF-8 -nowarn -proc:none -d tmp/amine-probe/classes -sourcepath src/main/java -cp "$jars" tools/amine-absorption/probe/AmineProbe.java
fi
probe() { MSYS2_ARG_CONV_EXCL='*' java -Xmx2g $PROBE_OPTS $EXTRA -cp "tmp/amine-probe/classes;src/main/resources;$jars" AmineProbe "$@"; }
if [ "$1" = t2 ] || [ "$1" = scan ] || [ "$1" = grid ] || [ "$1" = edge ]; then
  part="tmp/amine-probe/part-$2-$$"
  for a in 0 1 2; do EXTRA="-Damine=$a" probe "$@" > "$part-$a.txt" 2>&1 & done
  wait
  cat "$part"-[012].txt
  rm "$part"-[012].txt
else
  probe "$@"
fi
