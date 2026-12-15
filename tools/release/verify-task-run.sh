#!/usr/bin/env bash
set -euo pipefail

apk=${1:?Pass a signed Mika Fork APK}
arm64_apk=${2:?Pass the signed ARM64 APK}
test_apk=${3:?Pass the forkRelease instrumentation APK}
python3 - "$apk" "$arm64_apk" <<'VERIFY_DEX'
import hashlib
import re
import sys
import zipfile

def dex_digests(path):
    with zipfile.ZipFile(path) as apk:
        return {
            name: hashlib.sha256(apk.read(name)).hexdigest()
            for name in apk.namelist() if re.fullmatch(r"classes[0-9]*[.]dex", name)
        }

universal = dex_digests(sys.argv[1])
if not universal or universal != dex_digests(sys.argv[2]):
    sys.exit("ARM64 and universal APKs have different DEX contents")
print("ARM64 and universal APKs have identical DEX contents")
VERIFY_DEX
signer="$ANDROID_HOME/build-tools/35.0.0/apksigner"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
fingerprint() {
    "$signer" verify --print-certs "$1" | sed -n 's/^Signer #1 certificate SHA-256 digest: //p'
}
expected="$(fingerprint "$apk")"
test -n "$expected"
test "$(fingerprint "$arm64_apk")" = "$expected"
test "$(fingerprint "$test_apk")" = "$expected"

test "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" = 36
adb install "$apk"
adb install "$test_apk"
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
if ! timeout 150 adb shell am instrument -w \
    -e class com.wangzan101.mika.task.TaskStartupDeviceTest,com.wangzan101.mika.ui.MikaVoiceCallDeviceTest,com.wangzan101.mika.memory.PersonalMemoryDeviceTest \
    com.wangzan101.mika.fork.test/androidx.test.runner.AndroidJUnitRunner | tee "$work/result.log" ||
    ! tr -d '\r' < "$work/result.log" | grep -Fx 'OK (4 tests)'; then
    adb logcat -b crash -d
    exit 1
fi
