D=/dev/input/event2
X=$1; Y=$2; T=$3
sendevent $D 3 47 0; sendevent $D 3 57 77; sendevent $D 3 53 $X; sendevent $D 3 54 $Y; sendevent $D 3 58 400; sendevent $D 3 48 6; sendevent $D 1 330 1; sendevent $D 0 0 0
sleep $T
sendevent $D 3 57 -1; sendevent $D 1 330 0; sendevent $D 0 0 0
