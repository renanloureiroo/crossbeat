#!/usr/bin/env bash
# Posts CB-AND #NNNN test notifications on the Android phone over adb
# (contracts/session-report.md, research.md R11). The total sent is the value of
# --android-sent.
#
# Usage:
#   tools/android-notify.sh <interval-minutes> <count> [first-seq]
#       Posts from the Mac; the phone must stay on adb for the whole run.
#   tools/android-notify.sh --detach <interval-minutes> <count> [first-seq]
#       Starts the loop on the phone itself and returns. The cable can be unplugged:
#       the phone posts on its own and logs each post to /data/local/tmp/cb-and.log.
#   tools/android-notify.sh --status
#       Shows the phone-side log and the total posted so far (phone on adb again).
#   tools/android-notify.sh --stop
#       Stops a detached loop.
#
# The watch is usually on adb too: point at the phone with ANDROID_SERIAL, e.g.
#   ANDROID_SERIAL=<phone-serial> tools/android-notify.sh --detach 10 24
#
# Detached mode: the phone's shell `sleep` does not count time while the phone is
# suspended, so posts can drift later than the interval. The count is what matters
# for SC-003; the real time of each post is in the log.
set -euo pipefail

REMOTE_DIR=/data/local/tmp
REMOTE_SCRIPT=$REMOTE_DIR/cb-and.sh
REMOTE_LOG=$REMOTE_DIR/cb-and.log

require_device() {
  if ! adb get-state >/dev/null 2>&1; then
    echo "error: no adb device (set ANDROID_SERIAL when more than one is connected)" >&2
    exit 1
  fi
}

post_cmd() { # $1 = seq
  local tag title
  tag=$(printf "cband%04d" "$1")
  title=$(printf "CB-AND #%04d" "$1")
  echo "cmd notification post -t '$title' $tag 'Crossbeat test notification'"
}

case "${1:-}" in
  --status)
    require_device
    adb shell "cat $REMOTE_LOG 2>/dev/null || echo 'no log'"
    echo "total sent: $(adb shell "grep -c ' sent ' $REMOTE_LOG 2>/dev/null || echo 0" | tr -d '\r')"
    exit 0
    ;;
  --stop)
    require_device
    adb shell "pkill -f '[c]b-and.sh' && echo stopped || echo 'not running'"
    exit 0
    ;;
  --detach)
    shift
    if [[ $# -lt 2 ]]; then
      echo "usage: $0 --detach <interval-minutes> <count> [first-seq]" >&2
      exit 2
    fi
    require_device
    interval_s=$(awk "BEGIN { printf \"%d\", $1 * 60 }")
    count=$2
    first=${3:-1}
    tmp=$(mktemp)
    cat > "$tmp" <<REMOTE
#!/system/bin/sh
i=0
while [ \$i -lt $count ]; do
  seq=\$(( $first + i ))
  tag=\$(printf "cband%04d" \$seq)
  title=\$(printf "CB-AND #%04d" \$seq)
  if cmd notification post -t "\$title" "\$tag" "Crossbeat test notification" >/dev/null 2>&1; then
    echo "\$(date '+%Y-%m-%dT%H:%M:%S%z') sent \$title"
  else
    echo "\$(date '+%Y-%m-%dT%H:%M:%S%z') FAILED \$title"
  fi
  i=\$(( i + 1 ))
  [ \$i -lt $count ] && sleep $interval_s
done
echo "\$(date '+%Y-%m-%dT%H:%M:%S%z') done"
REMOTE
    adb push "$tmp" "$REMOTE_SCRIPT" >/dev/null
    rm -f "$tmp"
    adb shell "pkill -f '[c]b-and.sh'; true"
    adb shell "chmod 755 $REMOTE_SCRIPT && setsid nohup sh $REMOTE_SCRIPT > $REMOTE_LOG 2>&1 < /dev/null &"
    sleep 2
    echo "started on the phone: $count notifications every $1 min, from #$(printf "%04d" "$first")"
    adb shell "cat $REMOTE_LOG"
    exit 0
    ;;
esac

if [[ $# -lt 2 ]]; then
  echo "usage: $0 [--detach] <interval-minutes> <count> [first-seq] | --status | --stop" >&2
  exit 2
fi

interval_min=$1
count=$2
first=${3:-1}
interval_s=$(awk "BEGIN { printf \"%d\", $interval_min * 60 }")
require_device

sent=0
trap 'echo "total sent: $sent (first #$(printf "%04d" "$first"))"' EXIT

for ((i = 0; i < count; i++)); do
  seq=$((first + i))
  if adb shell "$(post_cmd "$seq")" >/dev/null; then
    sent=$((sent + 1))
    echo "$(date '+%Y-%m-%dT%H:%M:%S%z') sent $(printf "CB-AND #%04d" "$seq")"
  else
    echo "$(date '+%Y-%m-%dT%H:%M:%S%z') FAILED $(printf "CB-AND #%04d" "$seq")" >&2
  fi
  if ((i < count - 1)); then
    sleep "$interval_s"
  fi
done
