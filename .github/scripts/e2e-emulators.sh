#!/usr/bin/env bash
# Runs inside reactivecircus/android-emulator-runner, after it booted the
# first emulator (emulator-5554): boots a second one on port 5556 from the
# same system image, then runs the instrumented tests on both phones
# against the server container on the host (10.0.2.2 from the emulators).
#
# Usage: e2e-emulators.sh <api-level> <target> <arch>
set -euo pipefail

api="$1"; target="$2"; arch="$3"
sdk="${ANDROID_HOME:-$ANDROID_SDK_ROOT}"

echo no | "$sdk/cmdline-tools/latest/bin/avdmanager" create avd --force \
  -n second -k "system-images;android-$api;$target;$arch" -d pixel_6

"$sdk/emulator/emulator" -avd second -port 5556 -no-window -no-audio \
  -no-boot-anim -no-snapshot -gpu swiftshader_indirect > /tmp/emulator-2.log 2>&1 &

adb -s emulator-5556 wait-for-device
for _ in $(seq 1 120); do
  if [ "$(adb -s emulator-5556 shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ]; then
    break
  fi
  sleep 5
done
adb -s emulator-5556 shell getprop sys.boot_completed | grep -q 1 || { tail -50 /tmp/emulator-2.log; exit 1; }
adb -s emulator-5556 shell settings put global window_animation_scale 0
adb -s emulator-5556 shell settings put global transition_animation_scale 0
adb -s emulator-5556 shell settings put global animator_duration_scale 0

echo "Devices:"
adb devices

cd android
# connectedDebugAndroidTest runs the tests on every connected device.
./gradlew connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.serverUrl=http://10.0.2.2:8080
