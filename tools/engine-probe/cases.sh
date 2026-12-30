# cases.sh: the 29 held-job cases of the first review (tools/held-job-cases, branch claude/gallant-bouman-9fcf9d) through any build of the probe.
#   cases.sh setup                          copies the cases and their runner out of that branch's git objects into tmp/replay-cases/ and compiles the runner. Run build.sh first.
#   cases.sh run <label> <args> [-D...]     every case in one JVM, ends shown; <args> is java.args (today's solver) or java-sur.args (the build with the model).
#                                           Output: tmp/replay-cases/out/all-<label>.txt. LIMIT: seconds (3000). At most three side by side.
#   cases.sh one <label> <args> <case> [-D...]   one case, by name.
# Compare runs with cases-compare.mjs. When the cases are on this branch (tools/held-job-cases), this script goes and that tool's run.sh takes its place.
set -u
J="${JAVA_BIN:-/c/Program Files/Java/jdk-21.0.11/bin}"; R=tmp/replay-cases; W=tmp/engine-probe; B="${CASES_BRANCH:-claude/gallant-bouman-9fcf9d}"; what=$1; shift
case $what in
setup)
  mkdir -p $R/src $R/cases $R/hard $R/classes $R/out
  git show $B:tools/held-job-cases/SolveCase.java > $R/src/SolveCase.java
  git show $B:src/test/java/com/wormzjl/icheme/runtime/fluid/SolverJobText.java > $R/src/SolverJobText.java
  for f in $(git ls-tree --name-only $B src/test/resources/fluid/jobs/); do git show $B:$f > $R/cases/$(basename $f); done
  for f in $(git ls-tree --name-only $B tools/held-job-cases/hard/); do git show $B:$f > $R/hard/$(basename $f); done
  CP=$(cat $W/classpath.txt)
  printf '%s\n' -cp "\"$CP\"" -d $R/classes -nowarn -encoding UTF-8 -proc:none $R/src/SolveCase.java $R/src/SolverJobText.java > $R/javac.args
  "$J/javac" @$R/javac.args || exit 1
  printf '%s\n' -cp "\"$R/classes;$CP\"" > $R/java.args
  printf '%s\n' -cp "\"$W/classes-sur;$R/classes;$CP\"" > $R/java-sur.args
  echo "$(ls $R/cases | wc -l) cases, $(ls $R/hard | wc -l) hard ones";;
run)
  L=$1; A=$2; shift 2
  timeout ${LIMIT:-3000} "$J/java" -Xmx2500m -Dshow=true "$@" @$R/$A com.wormzjl.icheme.runtime.fluid.SolveCase $R/cases/*.json $R/hard/*.json > $R/out/all-$L.txt 2>&1
  echo "$L: $(grep -c '^SOLVE.*solved' $R/out/all-$L.txt) solved of $(grep -c '^SOLVE' $R/out/all-$L.txt)";;
one)
  L=$1; A=$2; C=$3; shift 3; F=$R/cases/$C.json; [ -f $F ] || F=$R/hard/$C.json
  timeout ${LIMIT:-600} "$J/java" -Xmx2500m -Dshow=true "$@" @$R/$A com.wormzjl.icheme.runtime.fluid.SolveCase $F > $R/out/$C-$L.txt 2>&1
  grep -h '^SOLVE' $R/out/$C-$L.txt | cut -c1-200;;
*) echo "setup, run or one"; exit 2;;
esac
