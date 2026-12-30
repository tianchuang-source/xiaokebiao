#!/bin/bash
# 在电脑上跑解析器回归测试（不需要手机 / 安卓模拟器）
set -e
JDK=/tmp/jdk-17.0.21.1+2
AJ=/tmp/sdk/android-35/android.jar
[ -x $JDK/bin/javac ] || { echo "先跑 android/setup_sdk.sh 装 JDK"; exit 1; }
SRC=android/src/com/kebiao/app
OUT=/tmp/kbtest
rm -rf $OUT && mkdir -p $OUT
$JDK/bin/javac -nowarn -encoding UTF-8 -cp "$AJ" -d $OUT \
  $SRC/HtmlImporter.java $SRC/JsonImporter.java $SRC/ListImporter.java $SRC/SchoolPresets.java $SRC/SchoolData.java \
  $SRC/ImportQA.java $SRC/CourseKey.java $SRC/GluedImporter.java $SRC/Dict.java $SRC/RoomRule.java $SRC/Ics.java $SRC/Consistency.java $SRC/Store.java $SRC/Version.java $SRC/TimeMap.java \
  tests/TestRunner.java
cd tests && $JDK/bin/java -cp "$OUT:$AJ" com.kebiao.app.TestRunner fixtures
