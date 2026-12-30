# build.sh: compiles the worktree and this tool (CutJob, SolveCase) into tmp/held-job-cases/. Run from the worktree root; stops on any error.
set -euo pipefail
J="${JDK21:-/c/Program Files/Java/jdk-21.0.11}/bin"; T=tools/held-job-cases; O=tmp/held-job-cases
mkdir -p $O; rm -rf $O/classes; mkdir $O/classes
./gradlew --init-script $T/classpath.init.gradle heldJobClasspath --offline --max-workers=4 --console=plain > $O/build.txt 2>&1 || { tail -20 $O/build.txt; exit 1; }
printf -- '-cp\n"%s"\n-d\n%s\n-nowarn\n-encoding\nUTF-8\n-proc:none\n%s\n%s\n' "$(cat $O/classpath.txt)" $O/classes $T/CutJob.java $T/SolveCase.java > $O/javac.args
"$J/javac" @$O/javac.args > $O/javac.txt 2>&1 || { cat $O/javac.txt; exit 1; }
printf -- '-cp\n"%s"\n' "$O/classes;$(cat $O/classpath.txt)" > $O/java.args
echo "built on $(git log -1 --format=%h)"
