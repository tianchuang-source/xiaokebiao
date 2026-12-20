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
  $SRC/HtmlImporter.java $SRC/JsonImporter.java $SRC/ListImporter.java $SRC/SchoolData.java \
  $SRC/SchoolPresets.java $SRC/ImportQA.java $SRC/CourseKey.java $SRC/GluedImporter.java \
  $SRC/Dict.java $SRC/RoomRule.java $SRC/Ics.java $SRC/Consistency.java $SRC/Store.java \
  tests/StressTest.java
cd tests && $JDK/bin/java -Xss8m -cp "$OUT:$AJ" com.kebiao.app.StressTest
