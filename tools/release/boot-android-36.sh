#!/usr/bin/env bash
# Source in the calling Actions step; its shell owns emulator cleanup.
set -euo pipefail
sudo chmod a+rw /dev/kvm
export ANDROID_USER_HOME="$RUNNER_TEMP/mika-android"
export ANDROID_EMULATOR_HOME="$ANDROID_USER_HOME"
export ANDROID_AVD_HOME="$ANDROID_USER_HOME/avd"
mkdir -p "$ANDROID_AVD_HOME"
IMAGE="system-images;android-36;google_apis;x86_64"
sdkmanager "emulator" "$IMAGE"
avdmanager create avd -n mika-art -k "$IMAGE" -p "$ANDROID_AVD_HOME/mika-art.avd" --force <<< no
test -s "$ANDROID_AVD_HOME/mika-art.avd/config.ini"
if [[ ! -s "$ANDROID_AVD_HOME/mika-art.ini" ]]; then
  printf 'avd.ini.encoding=UTF-8\npath=%s\ntarget=android-36\n' "$ANDROID_AVD_HOME/mika-art.avd" > "$ANDROID_AVD_HOME/mika-art.ini"
fi
"$ANDROID_HOME/emulator/emulator" -avd mika-art -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect > "$RUNNER_TEMP/mika-emulator.log" 2>&1 &
emulator_pid=$!
trap 'kill "$emulator_pid" 2>/dev/null || true' EXIT
adb start-server
if ! timeout 230 bash -c '
  until [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d "\r")" = 1 ]; do
    kill -0 "$1" 2>/dev/null || exit 1
    sleep 2
  done' _ "$emulator_pid"; then
  tail -100 "$RUNNER_TEMP/mika-emulator.log"
  exit 1
fi
