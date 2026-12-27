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

echo "Devices:"
adb devices
serials=$(adb devices | awk 'NR > 1 && $2 == "device" { print $1 }')
count=$(echo "$serials" | grep -c . || true)
if [ "$count" -ne 2 ]; then
  echo "::error::Expected 2 emulators, found $count"
  exit 1
fi

# adb answers 255 when a phone that just booted drops off for a moment
# ("device offline"); retry a command a few times before giving up.
adbr() {
  local serial="$1"; shift
  local try
  for try in 1 2 3 4 5; do
    if adb -s "$serial" "$@"; then
      return 0
    fi
    echo "::warning::adb -s $serial $* failed (try $try), waiting for the device"
    adb -s "$serial" wait-for-device || true
    sleep 3
  done
  adb -s "$serial" "$@"
}

# Both phones must be awake and unlocked, or an activity stops at STARTED
# instead of RESUMED. The runner only does this for the first phone.
prepare() {
  local serial="$1" power
  adbr "$serial" shell settings put global window_animation_scale 0
  adbr "$serial" shell settings put global transition_animation_scale 0
  adbr "$serial" shell settings put global animator_duration_scale 0
  adbr "$serial" shell svc power stayon true
  adbr "$serial" shell input keyevent KEYCODE_WAKEUP
  adbr "$serial" shell wm dismiss-keyguard
  adbr "$serial" shell input keyevent 82
  for _ in $(seq 1 30); do
    # Read the whole dump first: with pipefail, grep -q closing the pipe
    # early would fail adb with SIGPIPE on the long dumps of newer Androids.
    power=$(adbr "$serial" shell dumpsys power | tr -d '\r')
    if grep -qE '^ *mWakefulness(Raw)?=Awake' <<<"$power"; then
      return 0
    fi
    sleep 1
  done
  echo "::error::$serial did not wake up"
  adb -s "$serial" shell dumpsys power | grep -i wakefulness || true
  return 1
}
for serial in $serials; do
  prepare "$serial"
done

# Install and run the instrumented tests on each phone separately, so a
# failure names the phone and no device is silently left out.
app_apk=$(ls android/app/build/outputs/apk/debug/*-debug.apk)
test_apk=$(ls android/app/build/outputs/apk/androidTest/debug/*-debug-androidTest.apk)
status=0
for serial in $serials; do
  echo "::group::Instrumented tests on $serial"
  adbr "$serial" install -r -t "$app_apk"
  adbr "$serial" install -r -t "$test_apk"
  out=$(adb -s "$serial" shell am instrument -w -r \
    -e serverUrl http://10.0.2.2:8080 \
    org.vetalguru.babylog.test/androidx.test.runner.AndroidJUnitRunner)
  echo "$out" | grep -E "INSTRUMENTATION_STATUS: (class|test)=|^OK|FAILURES|Tests run" || true
  echo "::endgroup::"
  if echo "$out" | tr -d '\r' | grep -qE '^OK \([1-9][0-9]* tests?\)'; then
    echo "$serial: $(echo "$out" | tr -d '\r' | grep -E '^OK')"
  else
    echo "::error::Instrumented tests failed on $serial"
    echo "$out" | tail -40
    status=1
  fi
done
if [ "$status" -ne 0 ]; then
  exit "$status"
fi

# Two phones, one household (TwoPhoneSyncTest): A records offline and
# syncs, B gets A's records and adds its own, A gets B's (phases 1 to 3);
# A starts a walk, B stops it, A sees it stopped (phases 4 to 6);
# B sends a photo, A gets its file (phases 7 and 8);
# A records growth and a vaccine, B gets them (phases 9 and 10);
# B gives a medicine, A gets it (phases 11 and 12);
# both leave the server and go on through a folder on a WebDAV server, as
# on a NAS: A connects it, B joins with A's code, A gets B's records and
# photo (phases 13 to 15).
first=$(echo "$serials" | sed -n 1p)
second=$(echo "$serials" | sed -n 2p)
run_phase() {
  local serial="$1" phase="$2" out code
  echo "::group::Two-phone sync, phase $phase on $serial"
  out=$(adb -s "$serial" shell am instrument -w -r \
    -e serverUrl http://10.0.2.2:8080 -e phase "$phase" \
    -e class "org.vetalguru.babylog.TwoPhoneSyncTest" \
    org.vetalguru.babylog.test/androidx.test.runner.AndroidJUnitRunner)
  echo "$out" | grep -E "INSTRUMENTATION_STATUS: test=|^OK|FAILURES|Tests run" || true
  echo "::endgroup::"
  # Fifteen tests in the class; fourteen are skipped (other phases), one must pass.
  if ! echo "$out" | tr -d '\r' | grep -qE '^OK \(15 tests\)'; then
    echo "::error::Two-phone sync phase $phase failed on $serial"
    echo "$out" | tail -60
    exit 1
  fi
  # A skipped test counts as OK too, so check that this phase really ran:
  # its last status code must be 0 (passed), not -4 (assumption failed).
  code=$(echo "$out" | tr -d '\r' | awk -v p="phase${phase}_" '
    /^INSTRUMENTATION_STATUS: test=/ { t = substr($0, index($0, "=") + 1) }
    /^INSTRUMENTATION_STATUS_CODE: / { if (index(t, p) == 1) c = $2 }
    END { print c }')
  if [ "$code" != "0" ]; then
    echo "::error::Two-phone sync phase $phase did not run on $serial (status code '$code')"
    echo "$out" | tail -60
    exit 1
  fi
  echo "phase $phase on $serial: passed"
}
run_phase "$first" 1
run_phase "$second" 2
run_phase "$first" 3
run_phase "$first" 4
run_phase "$second" 5
run_phase "$first" 6
run_phase "$second" 7
run_phase "$first" 8
run_phase "$first" 9
run_phase "$second" 10
run_phase "$second" 11
run_phase "$first" 12
run_phase "$first" 13
run_phase "$second" 14
run_phase "$first" 15
echo "Two-phone sync: OK"
