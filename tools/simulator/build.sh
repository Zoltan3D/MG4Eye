#!/bin/sh
# Builds one self-contained HTML page from the app's own Java sources.
set -e
here=$(cd "$(dirname "$0")" && pwd); root=$here/../..; b=${SIM_BUILD:-/tmp/mosaic_sim}; w=$(mktemp -d); P=com/drivehub/kamera; J=$root/app/src/main/java
[ -d "$b/gen" ] || { echo "Run tools/mosaic_sim/run.sh first"; exit 1; }
cd "$here"; mkdir "$w/c"
javac --release 8 -XDstringConcat=inline -nowarn -proc:none -d "$w/c" -cp /usr/share/java/com.android.json-android-10.0.0.jar:/usr/lib/android-sdk/platforms/android-23/android.jar -sourcepath "../mosaic_sim/shim:$b/gen:$J" $J/$P/birdseye/MosaicRenderer.java $J/$P/mosaic/MosaicChrome.java $J/$P/mosaic/MosaicController.java $J/$P/mosaic/Alignment.java $J/$P/parking/PdcGeometry.java $J/$P/log/DriveLog.java $J/$P/guard/ApproachWatch.java $J/$P/tow/TrailerEstimate.java 2>/dev/null
python3 translate.py "$w/c" "$w/app.js" $P/birdseye/MosaicRenderer $P/mosaic/MosaicChrome $P/mosaic/MosaicController $P/parking/PdcGeometry $P/park/ParkSpot $P/log/DriveLog "$P/log/DriveLog\$Sample" $P/guard/AbsenceReport $P/guard/ApproachWatch "$P/mosaic/VideosPanel\$Clip" "$P/birdseye/MosaicRenderer\$Plan" $P/parking/PdcSnapshot $P/parking/PdcDistanceTable $P/steering/SteeringModel $P/mosaic/Opt $P/mosaic/Tune $P/mosaic/Alignment $P/tow/TrailerEstimate $P/tow/TrailerModel $P/birdseye/BirdseyeCarColor > "$w/lib.txt"
python3 carpack.py ../../app/src/main/assets/mg4/model3d/car.meshbin "$w/car.json"
python3 windows.py ../../app/src/main/res "$w/win.json" >> "$w/lib.txt"
python3 - "$w" "$b/calib.bin" "$1" <<'P'
import sys,base64
w,cal,out=sys.argv[1:]
r=lambda p:open(p,encoding='utf-8').read()
b=lambda p:base64.b64encode(open(p,'rb').read()).decode()
P='../../app/src/main/assets/mg4/model3d/paints/'
data='const DATA={cal:"%s",paints:%s,car:%s,win:%s};'%(b(cal),__import__('json').dumps({n:b(P+n+'.png') for n in 'dover_white andes_grey pebble_black diamond_red fizzy_orange piccadilly_blue cosmic_silver hunter_green'.split()}),r(w+'/car.json'),r(w+'/win.json'))
js='\n'.join([r('runtime.js'),r(w+'/app.js'),data,r('town.js'),r('main.js'),r('windows.js')]).replace('</script','<\\/script')
open(out,'w',encoding='utf-8').write(r('page.html').replace('/*SCRIPT*/',js))
P
rm -rf "$w"
