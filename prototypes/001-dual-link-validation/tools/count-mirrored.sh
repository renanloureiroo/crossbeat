#!/usr/bin/env bash
# Counts the CB Notifier notifications that are in the Galaxy Watch notification panel
# (research.md R11, hardware result of 2026-11-27). Mirrored phone notifications on the
# Galaxy Watch live in Samsung's own panel, outside the Android notification system, so
# the watch app cannot count them; the panel can be listed over adb instead.
#
# Usage: ANDROID_SERIAL=<watch> tools/count-mirrored.sh
# The result is the value of --android-received in tools/analyze.py.
#
# Only the CB Notifier panel is counted; nothing about other apps is printed or saved.
# The CB-AND notifications must not be dismissed on the phone or the watch during the
# session, and the panel must start the session without any of them.
set -euo pipefail

PKG=dev.crossbeat.notifier
dump=$(adb shell dumpsys activity service com.samsung.android.wearable.sysui 2>/dev/null) || {
  echo "error: could not read the watch panel (is the watch on adb?)" >&2
  exit 1
}
count=$(printf '%s\n' "$dump" | grep -E "Child, .*panelId=.*packageName=$PKG," | grep -oE "id=\[[0-9]+/[0-9]+\]" | sort -u | wc -l | tr -d ' ')
echo "CB Notifier notifications in the watch panel: $count"
