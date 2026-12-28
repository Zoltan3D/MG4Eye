#!/bin/sh
# Ubuntu packages: libandroid-23-java libandroid-json-java libgles2-mesa-dev libegl1-mesa-dev openjdk-21-jdk gcc python3-opencv
set -e
here=$(cd "$(dirname "$0")" && pwd); root=$here/../..; b=${SIM_BUILD:-/tmp/mosaic_sim}; out=${1:-$b/shots}
mkdir -p "$b/gen/android/opengl" "$b/cams" "$b/classes" "$out"
cd "$here"
[ -f "$b/cams/cam3.uyvy" ] || { gcc -O3 -march=native -ffast-math scene.c -o "$b/scene" -lm; python3 calib.py "$b/calib.bin"; "$b/scene" "$b/calib.bin" "$b/cams"; }
[ -f "$b/libglshim.so" ] || { python3 gen_gles.py "$b/gen"; j=$(dirname "$(dirname "$(readlink -f "$(command -v javac)")")"); gcc -O2 -shared -fPIC -I"$j/include" -I"$j/include/linux" "$b/gen/glshim.c" -o "$b/libglshim.so" -lEGL -lGLESv2; }
f=/usr/share/fonts/truetype/google-fonts/apache/robotostatic
cp=/usr/share/java/com.android.json-android-10.0.0.jar:/usr/lib/android-sdk/platforms/android-23/android.jar
javac -nowarn -proc:none -d "$b/classes" -cp "$cp" -sourcepath "shim:$b/gen:src:$root/app/src/main/java" shim/android/*/*.java shim/android/content/res/*.java src/com/drivehub/kamera/birdseye/MosaicSim.java
EGL_PLATFORM=surfaceless LIBGL_ALWAYS_SOFTWARE=1 java -Djava.library.path="$b" -Dfont="${FONT:-$b/r.ttf}" -DfontStrong="${FONT_STRONG:-$b/m.ttf}" -cp "$b/classes:$cp" com.drivehub.kamera.birdseye.MosaicSim "$b" "$root/app/src/main/assets" "$out"
