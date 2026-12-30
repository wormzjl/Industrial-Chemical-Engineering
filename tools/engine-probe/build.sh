# build.sh: compiles the probe into tmp/engine-probe/classes/, on the build's own solver classes. Run it from the repository root, after `testClasses`.
# The classpath is read from tmp/engine-probe/classpath.txt: the test runtime classpath on one line, ';' between entries.
set -e
J="${JAVA_BIN:-/c/Program Files/Java/jdk-21.0.11/bin}"; W=tmp/engine-probe; H=tools/engine-probe
CP=$(cat $W/classpath.txt); mkdir -p $W/classes
printf '%s\n' -cp "\"$CP\"" -d $W/classes -nowarn -encoding UTF-8 -proc:none $H/Probe.java > $W/javac.args
printf '%s\n' -cp "\"$W/classes;$CP\"" > $W/java.args
"$J/javac" @$W/javac.args; echo built
