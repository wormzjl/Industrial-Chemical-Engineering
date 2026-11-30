#!/usr/bin/env bash
# One seed of one line, alone on one thread, with the hold trace probe applied. Usage: run-seed.sh <name> <line> <seed> <island> <from> [node]
# line: bundled | coking | cold. Writes $OUT/<name>-report.txt, -trace.txt and -gradle.txt; OUT defaults to tmp/hold-classes of the worktree.
# Optional environment: DUMP (failure ordinals to dump), NULLTOL, FAILED, BRIEF, PASSES (see README).
set -u; cd "$(dirname "$0")/../../.."; name=$1 line=$2 seed=$3 island=$4 from=$5 node=${6:-}
OUT="${OUT:-$PWD/tmp/hold-classes}"; mkdir -p "$OUT"; FORMS=tools/unified-thermo-port-forms
case $line in
  bundled) h=$FORMS/hold-fuzz-bundled; extra="";;
  coking) h=$FORMS/hold-fuzz-bundled; extra="-PholdFuzzHot=true -PholdFuzzCoking=true -PholdFuzzSlices=240";;
  cold) h=$FORMS/hold-fuzz-cold; extra="-PholdFuzzCold=true";;
esac
./gradlew --no-configuration-cache --init-script "$h/hold-fuzz.init.gradle" test --tests '*HoldFuzzTest' \
  -PholdFuzzSeeds=$seed -PholdFuzzThreads=1 -PholdFuzzCounters=true -PholdFuzzDefaults=false -PholdFuzzVerbose=true \
  -PholdFuzzOut="$OUT/$name-report.txt" -PholdFuzzTrace="$OUT/$name-trace.txt" -PholdFuzzTraceIsland=$island -PholdFuzzTraceFrom=$from \
  ${node:+-PholdFuzzTraceNode=$node} ${DUMP:+-PholdFuzzTraceDump=$DUMP} ${NULLTOL:+-PholdFuzzTraceNullTol=$NULLTOL} ${FAILED:+-PholdFuzzTraceFailedLimit=$FAILED} ${BRIEF:+-PholdFuzzTraceBrief=$BRIEF} ${PASSES:+-PholdFuzzTracePassLimit=$PASSES} ${JACOBIAN:+-PholdFuzzTraceJacobian=$JACOBIAN} $extra --offline --console=plain > "$OUT/$name-gradle.txt" 2>&1
echo "exit=$?" | tee -a "$OUT/$name-gradle.txt"
