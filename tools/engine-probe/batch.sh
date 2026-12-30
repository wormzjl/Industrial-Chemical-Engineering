# batch.sh <label> <parallel> [-D options]: every job of jobs.txt (or JOBS) through the probe; the summary lines go to tmp/engine-probe/res/<label>.txt
L=$1; N=$2; shift 2; mkdir -p tmp/engine-probe/res
cat ${JOBS:-tools/engine-probe/jobs.txt} | xargs -P $N -L 1 bash -c 'bash tools/engine-probe/run.sh $0 $1 '$L'-$2 '"$*"' | sed "s/^/$3 /"' > tmp/engine-probe/res/$L.txt
