#!/bin/bash
# 稳定性测试：脏数据 / 畸形页面 / 超大页面 / JSON 模糊 / 重复一致性
set -e
JDK=/tmp/jdk-17.0.21.1+2
AJ=/tmp/sdk/android-35/android.jar
[ -x $JDK/bin/javac ] || { echo "先跑 android/setup_sdk.sh 装 JDK"; exit 1; }
SRC=android/src/com/kebiao/app
OUT=/tmp/kbstress
rm -rf $OUT && mkdir -p $OUT
$JDK/bin/javac -nowarn -encoding UTF-8 -cp "$AJ" -d $OUT \
  $SRC/HtmlImporter.java $SRC/TimeMap.java $SRC/JsonImporter.java $SRC/ListImporter.java $SRC/SchoolData.java \
  $SRC/SchoolPresets.java $SRC/ImportQA.java $SRC/CourseKey.java $SRC/GluedImporter.java \
  $SRC/Dict.java $SRC/RoomRule.java $SRC/Ics.java $SRC/Consistency.java $SRC/Store.java \
  tests/StressTest.java
cd tests
echo "—— 常规内存 ——"
$JDK/bin/java -Xss8m -cp "$OUT:$AJ" com.kebiao.app.StressTest
echo
echo "—— 低内存手机（堆限制 96MB）——"
$JDK/bin/java -Xss8m -Xmx96m -cp "$OUT:$AJ" com.kebiao.app.StressTest

# 安装包完整性（存在就查）
APK=../课表.apk
if [ -f "$APK" ]; then
  echo
  echo "—— 安装包完整性 ——"
  BT=/tmp/sdk/android-14
  $BT/aapt2 dump badging "$APK" | head -1
  $BT/zipalign -c -v 4 "$APK" >/dev/null && echo "PASS  zipalign 对齐正常"
  $BT/apksigner verify "$APK" && echo "PASS  签名校验通过"
  unzip -t "$APK" >/dev/null && echo "PASS  压缩包结构完整"
fi
