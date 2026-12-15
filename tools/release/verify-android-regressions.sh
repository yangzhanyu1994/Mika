#!/usr/bin/env bash
set -euo pipefail
runner=${1:?Pass the instrumented package/runner}
parent=${RUNNER_TEMP:-/tmp}
result=$(mktemp "$parent/mika-regressions.XXXXXX")
trap 'rm -f "$result"' EXIT
classes=com.wangzan101.mika.ui.BackupRestoredDialogTest,com.wangzan101.mika.ui.ScheduleEditDeviceTest,com.wangzan101.mika.ui.ChatAttachmentsTest#busyComposerStopRemainsClickableWithADraft
if ! timeout 180 adb shell am instrument -w -e class "$classes" "$runner" | tee "$result" ||
    ! tr -d '\r' < "$result" | grep -Fx 'OK (5 tests)'; then
    adb logcat -b crash -d
    exit 1
fi
