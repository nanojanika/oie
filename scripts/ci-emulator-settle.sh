#!/bin/sh
set -u

adb wait-for-device

i=0
until adb shell pm path android >/dev/null 2>&1; do
  i=$((i + 1))
  if [ "$i" -ge 90 ]; then echo "::error::the package service did not come up"; exit 1; fi
  sleep 2
done

adb shell settings put global hide_error_dialogs 1
adb shell settings put secure anr_show_background 0 || true

focus() { adb shell dumpsys window 2>/dev/null | grep -E "mCurrentFocus" | head -1; }

attempt=0
while focus | grep -q -E "Not Responding|isn't responding|has stopped|keeps stopping|Error"; do
  attempt=$((attempt + 1))
  if [ "$attempt" -gt 5 ]; then
    echo "::error::a system dialog still holds the window focus: $(focus)"
    exit 1
  fi
  echo "Closing a system dialog (attempt $attempt): $(focus)"
  adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS >/dev/null 2>&1 || true
  adb shell input keyevent KEYCODE_BACK
  sleep 2
done

adb shell input keyevent KEYCODE_HOME
sleep 2
echo "Window focus before the tests: $(focus)"
