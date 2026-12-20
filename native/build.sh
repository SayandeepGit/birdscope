#!/usr/bin/env bash
set -euo pipefail
T="$ANDROID_HOME/build-tools/36.0.0"
J="$ANDROID_HOME/platforms/android-36/android.jar"
mkdir -p build/{gen,classes,dex} res/{drawable-nodpi,mipmap-xxxhdpi} output
cp launcher.png res/drawable-nodpi/mark.png
cp launcher.png res/mipmap-xxxhdpi/bird.png
"$T/aapt2" compile --dir res -o build/res.zip
"$T/aapt2" link -I "$J" --manifest AndroidManifest.xml -A assets --java build/gen -o build/base.apk build/res.zip
javac -encoding UTF-8 -source 8 -target 8 -bootclasspath "$J" -d build/classes *.java build/gen/com/birdscope/app/R.java
jar cf build/classes.jar -C build/classes .
"$T/d8" --min-api 24 --lib "$J" --output build/dex build/classes.jar
zip -q -j -0 build/base.apk build/dex/classes.dex
"$T/zipalign" -P 16 -f 4 build/base.apk output/BirdScope-2.0.0-unsigned.apk
"$T/aapt" dump badging output/*.apk | head -30 || true
cp Sign-BirdScope.cmd output/
(cd output && sha256sum *.apk > SHA256SUMS && cat SHA256SUMS)
