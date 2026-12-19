#!/bin/bash
# 重新搭编译环境：JDK17 + build-tools 34 + platform-35 + PDFBox-Android
set -e
mkdir -p /tmp/tools && cd /tmp/tools
[ -f jdk.tar.gz ] || curl -sL -o jdk.tar.gz "https://api.adoptium.net/v3/binary/latest/17/ga/linux/x64/jdk/hotspot/normal/eclipse"
[ -d jdk-17.0.21.1+2 ] || tar xzf jdk.tar.gz
[ -f bt.zip ] || curl -sL -o bt.zip https://dl.google.com/android/repository/build-tools_r34-linux.zip
[ -d bt ] || unzip -q -o bt.zip -d bt
[ -f sdkp/android-35/android.jar ] || { [ -f pf.zip ] || curl -sL -o pf.zip https://dl.google.com/android/repository/platform-35_r02.zip; unzip -q -o pf.zip -d sdkp; }
[ -f pdfbox.aar ] || curl -sL -o pdfbox.aar "https://repo1.maven.org/maven2/com/tom-roush/pdfbox-android/2.0.27.0/pdfbox-android-2.0.27.0.aar"
mkdir -p /tmp/sdk/android-35 /tmp/sdk/pdfbox_aar
[ -f /tmp/sdk/android-35/android.jar ] || cp sdkp/android-35/android.jar /tmp/sdk/android-35/
[ -f /tmp/sdk/pdfbox_aar/classes.jar ] || unzip -o -q pdfbox.aar classes.jar -d /tmp/sdk/pdfbox_aar
ln -sfn /tmp/tools/bt/android-14 /tmp/sdk/android-14
ln -sfn /tmp/tools/jdk-17.0.21.1+2 /tmp/jdk-17.0.21.1+2
echo "环境就绪"; /tmp/jdk-17.0.21.1+2/bin/javac -version
