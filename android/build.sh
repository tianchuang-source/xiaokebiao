#!/bin/bash
set -e
JDK=/tmp/jdk-17.0.21.1+2
SDK=/tmp/sdk
BT=$SDK/android-14
AJ=$SDK/android-35/android.jar
PDF=$SDK/pdfbox_aar/classes.jar
OUT=build
rm -rf $OUT
mkdir -p $OUT/gen $OUT/classes $OUT/dex

echo "== aapt2 compile"
$BT/aapt2 compile --dir res -o $OUT/res.zip

echo "== aapt2 link"
$BT/aapt2 link -o $OUT/base.apk -I $AJ \
  --manifest AndroidManifest.xml -R $OUT/res.zip \
  --java $OUT/gen -A assets \
  --min-sdk-version 21 --target-sdk-version 34 --auto-add-overlay

echo "== javac"
find src $OUT/gen -name "*.java" > $OUT/sources.txt
$JDK/bin/javac -nowarn -source 8 -target 8 -bootclasspath "$AJ" -cp "$AJ:$PDF" -d $OUT/classes @$OUT/sources.txt

echo "== d8"
find $OUT/classes -name "*.class" > $OUT/classes.txt
$BT/d8 --lib "$AJ" --min-api 21 --output $OUT/dex @$OUT/classes.txt "$PDF"

echo "== package"
cp $OUT/base.apk $OUT/app.apk
(cd $OUT/dex && zip -q -u ../app.apk classes.dex)
$BT/zipalign -f 4 $OUT/app.apk $OUT/aligned.apk

if [ ! -f keystore.jks ]; then
  $JDK/bin/keytool -genkeypair -keystore keystore.jks -alias kebiao -keyalg RSA -keysize 2048 \
    -validity 10000 -storepass kebiao123 -keypass kebiao123 \
    -dname "CN=Kebiao, OU=App, O=Kebiao, L=Beijing, S=Beijing, C=CN" 2>/dev/null
fi

JAVA_HOME=$JDK $BT/apksigner sign --ks keystore.jks --ks-pass pass:kebiao123 --key-pass pass:kebiao123 \
  --v1-signing-enabled true --v2-signing-enabled true \
  --out 课表.apk $OUT/aligned.apk

# 签名校验：必须通过，否则装机会报“解析软件包出现问题”
JAVA_HOME=$JDK $BT/apksigner verify 课表.apk || { echo "!! 签名校验失败，停止"; exit 1; }

# 交付物直接落到项目目录，避免误拿未签名的 build/app.apk
cp -f 课表.apk ../课表.apk
echo "== 已输出 $(cd .. && pwd)/课表.apk"

echo "== done"
ls -lh 课表.apk
JAVA_HOME=$JDK $BT/apksigner verify --print-certs 课表.apk | head -5
