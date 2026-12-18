#!/bin/dash
set -e
cd /workspace/glassdemo
SDK=/opt/android/sdk
BT=$SDK/build-tools/34.0.0
ANDROID_JAR=$SDK/platforms/android-34/android.jar
OUT=build
rm -rf $OUT
mkdir -p $OUT/classes $OUT/gen $OUT/apk

echo "== javac =="
javac --release 8 -encoding UTF-8 -Xlint:-options \
  -cp "$ANDROID_JAR" -d $OUT/classes \
  $(find src/main/java -name '*.java')

echo "== d8 =="
java -cp /opt/android/cmdline-tools/latest/lib/r8.jar com.android.tools.r8.D8 \
  --min-api 31 --lib $ANDROID_JAR --output $OUT \
  $(find $OUT/classes -name '*.class')

echo "== aapt2 compile =="
/usr/bin/aapt2 compile --dir src/main/res -o $OUT/res.zip

echo "== aapt2 link =="
/usr/bin/aapt2 link -I $ANDROID_JAR \
  --manifest src/main/AndroidManifest.xml \
  --java $OUT/gen \
  -o $OUT/apk/base.apk \
  $OUT/res.zip

echo "== add classes.dex =="
cp $OUT/classes.dex $OUT/apk/classes.dex
(cd $OUT/apk && zip -q -u base.apk classes.dex)

echo "== zipalign + sign =="
cp $OUT/apk/base.apk $OUT/apk/aligned.apk
$BT/apksigner sign --ks lib/debug.keystore --ks-pass pass:android --key-pass pass:android \
  --out $OUT/GlassDemo-signed.apk $OUT/apk/aligned.apk
$BT/apksigner verify --print-certs $OUT/GlassDemo-signed.apk | head -5
ls -la $OUT/GlassDemo-signed.apk
echo "DONE: $OUT/GlassDemo-signed.apk"
