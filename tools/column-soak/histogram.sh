#!/bin/bash
# usage: histogram.sh <game folder> <tick>: once the soak has written that tick, a class histogram of the live heap (a full collection) and the heap's size.
D=$1; J="/c/Program Files/Java/jdk-21.0.11/bin"
until [ -f $D/soak-islands.csv ] && [ "$(tail -c 4000 $D/soak-islands.csv | tail -1 | cut -d, -f1)" -ge "$2" ] 2>/dev/null; do grep -q "^exit" $1.log 2>/dev/null && { echo "run ended"; exit 1; }; sleep 2; done
P=$(powershell -NoProfile -Command "(Get-CimInstance Win32_Process -Filter \"Name='java.exe'\" | Where-Object { \$_.CommandLine -match '$(basename $1).soak.jfr' -and \$_.CommandLine -match 'StartFlightRecording' } | Select-Object -First 1).ProcessId" | tr -d '\r')
[ -z "$P" ] && P=$("$J/jcmd" | grep -i "devlaunch" | head -1 | cut -d' ' -f1)
"$J/jcmd" $P GC.class_histogram > $D/histo-$2.txt; "$J/jcmd" $P GC.heap_info > $D/heap-$2.txt; "$J/jcmd" $P Thread.print | grep '^"' | sed 's/".*//;s/"//' | wc -l >> $D/heap-$2.txt
head -30 $D/histo-$2.txt; tail -1 $D/histo-$2.txt; cat $D/heap-$2.txt
