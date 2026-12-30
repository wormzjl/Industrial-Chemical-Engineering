# answers.sh: the answers to a failed pass, counted and taken out (answers.cjs), on the 29 cases and the 19 jobs. From the repository root, after `testClasses`, build.sh and `cases.sh setup`.
#   answers.sh build                       the scratch copy, its classes and the two argument files
#   answers.sh run <label> [-Dout=a,b]     every case (three JVMs) and every job; SUBSET=<names> only those cases, JOBS=<file> only those jobs
# Output: tmp/replay-cases/out/all-<label>.txt, tmp/engine-probe/out/<label>-<job>.txt, res/<label>.txt. Read with answers.mjs.
set -u
J="${JAVA_BIN:-/c/Program Files/Java/jdk-21.0.11/bin}"; W=tmp/engine-probe; R=tmp/replay-cases; what=$1; shift
case $what in
build)
  node tools/engine-probe/answers.cjs && mkdir -p $W/answers/classes; CP=$(cat $W/classpath.txt)
  printf '%s\n' -cp "\"$CP\"" -d $W/answers/classes -nowarn -encoding UTF-8 -proc:none $W/answers/src/PassiveStepSolver.java > $W/answers/javac.args
  "$J/javac" @$W/answers/javac.args || exit 1
  printf '%s\n' -cp "\"$R/classes;$W/answers/classes;$CP\"" > $R/java-answers.args; printf '%s\n' -cp "\"$W/classes;$W/answers/classes;$CP\"" > $W/java-answers.args; echo built;;
run)
  L=$1; shift; i=0; names=${SUBSET:-$(ls $R/cases $R/hard | grep '\.json$' | sed 's/\.json//')}
  for g in 0 1 2; do f=""; i=0; for c in $names; do [ $((i % 3)) = $g ] && { [ -f $R/cases/$c.json ] && f="$f $R/cases/$c.json" || f="$f $R/hard/$c.json"; }; i=$((i+1)); done
    [ -z "$f" ] || timeout ${LIMIT:-1500} "$J/java" -Xmx2500m -Dshow=true "$@" @$R/java-answers.args com.wormzjl.icheme.runtime.fluid.SolveCase $f > $R/out/part$g-$L.txt 2>&1 & done; wait
  cat $R/out/part[012]-$L.txt > $R/out/all-$L.txt; rm $R/out/part[012]-$L.txt
  echo "$L cases: $(grep -c '^SOLVE.*solved' $R/out/all-$L.txt) solved of $(grep -c '^SOLVE' $R/out/all-$L.txt)"
  ARGS=java-answers.args LIMIT=600 bash tools/engine-probe/batch.sh $L 3 -Dstate=true "$@"; echo "$L jobs: $(grep -c 'PROBE RESULT' $W/res/$L.txt)";;
*) echo "build or run"; exit 2;;
esac
