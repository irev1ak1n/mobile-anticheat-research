X=$((889*32767/1080)); Y=$((1638*32767/2340)); P=org.example.touchprobe/.ProbeActivity
cfg() { am start -f 0x10008000 -n dev.rapidfire/.benchmark.BenchmarkActivity --ez customTarget false --ei mode 0 --ei pressMs 8 --ei intervalMs 17 --ei batch 0 >/dev/null 2>&1; sleep 3; }
for r in 1 2 3; do for s in false true; do cfg; am start -f 0x10008000 -n $P --es label s_$s$r --ez sensitive $s >/dev/null; sleep 2; sh /data/local/tmp/drag.sh 400 800 400 800; sleep 1; sh /data/local/tmp/hold.sh $X $Y 2; sleep 1; input keyevent HOME; sleep 2
f=/data/data/org.example.touchprobe/files/s_$s$r.csv; echo "sensitive=$s run $r: injected DOWN=$(grep ACTION_DOWN $f | grep -c ',0x1002,') real-finger DOWN=$(grep ACTION_DOWN $f | grep -vc ',0x1002,')"; done; done
dumpsys accessibility | grep -E "Bound serv"
