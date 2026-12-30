# cases.sh: the 29 held-job cases (22 under src/test/resources/fluid/jobs, 7 dear ones in tools/held-job-cases/hard) through any build of the probe.
#   cases.sh setup                          copies the tracked cases into tmp/replay-cases/ and compiles their runner (tools/held-job-cases/SolveCase.java) and the timed one
#                                           (TimedCase.java). Run build.sh first.
#   cases.sh run <label> <args> [-D...]     every case in one JVM, ends shown; <args> is java.args (the build's solver).
#                                           Output: tmp/replay-cases/out/all-<label>.txt. LIMIT: seconds (3000). At most three side by side.
#   cases.sh one <label> <args> <case> [-D...]   one case, by name.
#   cases.sh time <label> <args>            wall time and every counter of each case, one JVM, after a warm-up: tmp/replay-cases/out/time-<label>.txt. Alone on the machine. Read with work-fit.mjs.
# Compare runs with cases-compare.mjs.
set -u
J="${JAVA_BIN:-/c/Program Files/Java/jdk-21.0.11/bin}"; R=tmp/replay-cases; W=tmp/engine-probe; what=$1; shift
case $what in
setup)
  mkdir -p $R/cases $R/hard $R/classes $R/out
  cp src/test/resources/fluid/jobs/*.json $R/cases/; cp tools/held-job-cases/hard/*.json $R/hard/
  CP=$(cat $W/classpath.txt)
  printf '%s\n' -cp "\"$CP\"" -d $R/classes -nowarn -encoding UTF-8 -proc:none tools/held-job-cases/SolveCase.java tools/engine-probe/TimedCase.java src/test/java/com/wormzjl/icheme/runtime/fluid/SolverJobText.java > $R/javac.args
  "$J/javac" @$R/javac.args || exit 1
  printf '%s\n' -cp "\"$R/classes;$CP\"" > $R/java.args
  echo "$(ls $R/cases | wc -l) cases, $(ls $R/hard | wc -l) hard ones";;
run)
  L=$1; A=$2; shift 2
  timeout ${LIMIT:-3000} "$J/java" -Xmx2500m -Dshow=true "$@" @$R/$A com.wormzjl.icheme.runtime.fluid.SolveCase $R/cases/*.json $R/hard/*.json > $R/out/all-$L.txt 2>&1
  echo "$L: $(grep -c '^SOLVE.*solved' $R/out/all-$L.txt) solved of $(grep -c '^SOLVE' $R/out/all-$L.txt)";;
one)
  L=$1; A=$2; C=$3; shift 3; F=$R/cases/$C.json; [ -f $F ] || F=$R/hard/$C.json
  timeout ${LIMIT:-600} "$J/java" -Xmx2500m -Dshow=true "$@" @$R/$A com.wormzjl.icheme.runtime.fluid.SolveCase $F > $R/out/$C-$L.txt 2>&1
  grep -h '^SOLVE' $R/out/$C-$L.txt | cut -c1-200;;
time)
  L=$1; A=$2; shift 2
  "$J/java" -Xms4g -Xmx4g "$@" @$R/$A com.wormzjl.icheme.runtime.fluid.TimedCase $R/cases/*.json $R/hard/*.json > $R/out/time-$L.txt 2>&1; tail -1 $R/out/time-$L.txt | cut -c1-200;;
*) echo "setup, run, one or time"; exit 2;;
esac
