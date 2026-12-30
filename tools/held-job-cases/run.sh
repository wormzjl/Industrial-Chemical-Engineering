# run.sh cut <data folder> <island> <case file> "<what it is>" [-Dcap=... -Dports=<port>=<kg/s>,... -Dticks=... -Dothers=true]
# run.sh solve [-Dcap=... -Dshow=true -Dstep=<s>] <case file>...
#   FIRST=<classes folder>: other solver classes, ahead of the worktree's own
# One JVM of at most 2.5 GB: run at most three side by side. Run build.sh first.
set -uo pipefail
J="${JDK21:-/c/Program Files/Java/jdk-21.0.11}/bin"; O=tmp/held-job-cases; P=com.wormzjl.icheme.runtime.fluid; what=$1; shift
D=(); A=(); for a in "$@"; do case $a in -D*) D+=("$a");; *) A+=("$a");; esac; done
case $what in cut) main=CutJob;; solve) main=SolveCase;; *) echo "cut or solve"; exit 2;; esac
C=(); [ -n "${FIRST:-}" ] && C=(-cp "$FIRST;$O/classes;$(cat $O/classpath.txt)")
timeout "${LIMIT:-280}" "$J/java" -Xmx2500m ${D[@]+"${D[@]}"} @$O/java.args ${C[@]+"${C[@]}"} $P.$main "${A[@]}" 2>&1 | grep -E '^(CASE|PLAN|SOLVE|  pipe|  node|Exception|Caused)|^	at com'
exit "${PIPESTATUS[0]}"
