D=/dev/input/event2; H=/data/local/tmp/hold.sh; X=$((889*32767/1080)); Y=$((1638*32767/2340))
PROBE=org.example.touchprobe/.ProbeActivity
cfg() { am start -f 0x10008000 -n dev.rapidfire/.benchmark.BenchmarkActivity --ez customTarget false --ei mode 0 --ei pressMs $1 --ei intervalMs $2 --ei batch 0 >/dev/null 2>&1; sleep 2; }
probe() { am start -f 0x10008000 -n $PROBE --es label $1 --ez verify ${2:-false} >/dev/null 2>&1; sleep 2; }
fin() { sleep 1; input keyevent HOME; sleep 2; }
e() { sendevent $D $1 $2 $3; }
down() { e 3 47 $1; e 3 57 $((100+$1)); e 3 53 $(($2*32767/1080)); e 3 54 $(($3*32767/2340)); e 3 58 400; e 3 48 6; [ $1 = 0 ] && e 1 330 1; e 0 0 0; }
move() { e 3 47 $1; e 3 53 $(($2*32767/1080)); e 3 54 $(($3*32767/2340)); e 0 0 0; }
up() { e 3 47 $1; e 3 57 -1; [ "$2" = last ] && e 1 330 0; e 0 0 0; }
taps() { i=0; while [ $i -lt $1 ]; do down 0 $((500+i%7)) $((1000+i%5)); sleep 0.03; up 0 last; sleep 0.07; i=$((i+1)); done; }
for c in "max 1 0 10" "g120 8 17 20" "g60 17 34 20" "i100 20 100 60"; do set -- $c; cfg $2 $3; probe app_$1; sh $H $X $Y $4; fin; done
cfg 8 17; probe app_verify true; sh $H $X $Y 3; fin
probe ctl_overlay true; taps 100; fin
probe ctl_underoverlay true; down 0 864 1500; up 0 last; fin
cfg 8 17; probe mt_fingerfirst; down 0 300 1000; sleep 1; down 1 889 1638; sleep 2; move 0 320 1020; sleep 1; up 1; sleep 1; move 0 340 1040; up 0 last; fin
cfg 8 17; probe mt_triggerfirst; down 0 889 1638; sleep 1; down 1 300 1000; sleep 1; i=0; while [ $i -lt 40 ]; do move 1 $((300+i*5)) 1000; i=$((i+1)); done; sleep 1; up 1; sleep 1; up 0 last; fin
cat /data/data/org.example.touchprobe/files/env.txt
am start -f 0x10008000 -n org.example.touchprobe.query/org.example.touchprobe.ProbeActivity >/dev/null; sleep 3; echo ======; cat /data/data/org.example.touchprobe.query/files/env.txt
settings put secure enabled_accessibility_services '""'; sleep 2; probe ctl_noservice true; taps 100; fin; echo ===== off; cat /data/data/org.example.touchprobe/files/env.txt | head -8
settings put secure enabled_accessibility_services dev.rapidfire/dev.rapidfire.FireService
cp /data/data/org.example.touchprobe/files/*.csv /sdcard/Download/; wc -l /sdcard/Download/*.csv
