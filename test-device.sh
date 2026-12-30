#!/usr/bin/env bash
# Runs regression tests with Android's real JSON/graphics classes. No APK installation.
set -euo pipefail
cd "$(dirname "$0")"
if [[ -n "${JAVA_HOME:-}" ]]; then export PATH="$JAVA_HOME/bin:$PATH"; fi
sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}}"
bt="$sdk/build-tools/36.0.0"
jar="$sdk/platforms/android-36/android.jar"
adb_cmd=("$sdk/platform-tools/adb")
if [[ -n "${1:-${ANDROID_SERIAL:-}}" ]]; then adb_cmd+=(-s "${1:-$ANDROID_SERIAL}"); fi
./build.sh
mkdir -p out/tests/classes
javac -nowarn -source 8 -target 8 -cp "$jar:out/classes" -d out/tests/classes tests/*.java
"$bt/d8" --lib "$jar" --output out/tests/tests.jar out/tests/classes/com/fireframe/home/*.class
"${adb_cmd[@]}" push out/tests/tests.jar /data/local/tmp/fireframe-regression.jar
"${adb_cmd[@]}" push out/fireframe.apk /data/local/tmp/fireframe-regression-app.apk
"${adb_cmd[@]}" push tests/fixtures/iran-guide.html /data/local/tmp/fireframe-guide-fixture.html
for test_class in MaintenanceBackupTest SportsMatchTest CustomUpgradeTest PersianDateTest; do
  "${adb_cmd[@]}" shell "CLASSPATH=/data/local/tmp/fireframe-regression.jar:/data/local/tmp/fireframe-regression-app.apk app_process /system/bin com.fireframe.home.$test_class"
done
"${adb_cmd[@]}" shell 'CLASSPATH=/data/local/tmp/fireframe-regression.jar:/data/local/tmp/fireframe-regression-app.apk app_process /system/bin com.fireframe.home.IranGuideParserTest /data/local/tmp/fireframe-guide-fixture.html'
