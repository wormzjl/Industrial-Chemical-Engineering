# build.sh: compiles the probe twice into tmp/engine-probe/. Run it from the repository root, after `testClasses`.
#   classes/      the probe alone, on the build's own solver classes
#   classes-sur/  the probe, the pressure-flow model (Surrogate.java) and the two solver files that carry its hooks (patch.cjs)
# The classpath is read from tmp/engine-probe/classpath.txt: the test runtime classpath on one line, ';' between entries.
set -e
J="${JAVA_BIN:-/c/Program Files/Java/jdk-21.0.11/bin}"; W=tmp/engine-probe; H=tools/engine-probe
CP=$(cat $W/classpath.txt); mkdir -p $W/classes $W/classes-sur $W/patch
mkdir -p $W/patch/com/wormzjl/icheme/science/fluid/network; node $H/patch.cjs
S=$W/patch/com/wormzjl/icheme/science/fluid/network
printf '%s\n' -cp "\"$CP\"" -d $W/classes -nowarn -encoding UTF-8 -proc:none $H/Probe.java > $W/javac.args
printf '%s\n' -cp "\"$CP\"" -d $W/classes-sur -nowarn -encoding UTF-8 -proc:none $H/Surrogate.java $S/PassiveStepSolver.java $S/StartSeeds.java $S/ConservativeTransport.java $H/Probe.java > $W/javac-sur.args
printf '%s\n' -cp "\"$W/classes;$CP\"" > $W/java.args
printf '%s\n' -cp "\"$W/classes-sur;$CP\"" > $W/java-sur.args
"$J/javac" @$W/javac.args; "$J/javac" @$W/javac-sur.args; echo built
