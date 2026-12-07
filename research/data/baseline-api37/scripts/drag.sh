# drag.sh x1 y1 x2 y2 (screen px, 1080x2340)
D=/dev/input/event2; sx() { echo $(($1*32767/1080)); }; sy() { echo $(($1*32767/2340)); }
sendevent $D 3 47 0; sendevent $D 3 57 78; sendevent $D 3 53 $(sx $1); sendevent $D 3 54 $(sy $2); sendevent $D 3 58 400; sendevent $D 1 330 1; sendevent $D 0 0 0
i=1; while [ $i -le 10 ]; do sendevent $D 3 53 $(sx $(($1+($3-$1)*i/10))); sendevent $D 3 54 $(sy $(($2+($4-$2)*i/10))); sendevent $D 0 0 0; i=$((i+1)); done
sendevent $D 3 57 -1; sendevent $D 1 330 0; sendevent $D 0 0 0
