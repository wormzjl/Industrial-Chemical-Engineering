# run.sh <save folder> <island> <name> [-D options]: one saved job through today's solver with the probe's sampler.
# ARGS=java-sur.args runs the build that carries the pressure-flow model. Output: tmp/engine-probe/out/<name>.txt
J="${JAVA_BIN:-/c/Program Files/Java/jdk-21.0.11/bin}"; W=tmp/engine-probe; D=$1; I=$2; N=$3; shift 3; mkdir -p $W/out
timeout ${LIMIT:-300} "$J/java" -Xmx2500m -Ddata=$D/data -Disland=$I "$@" @$W/${ARGS:-java.args} com.wormzjl.icheme.runtime.fluid.Probe > $W/out/$N.txt 2>&1
grep -h 'PROBE RESULT\|PROBE FLOWS\|PROBE COPIES\|PROBE job\|PROBE SURROGATE\|Exception\|no job' $W/out/$N.txt | cut -c1-1100 | sed "s/^/$N: /"
