#!/usr/bin/env bash
# Usage: watch-device-tests.sh <output dir> <Gradle log> <seconds a test may run>
# Writes the state of the app in the emulator, twice, when one device test runs longer than that.
set -u

out=$1
gradle_log=$2
limit=$3
interval=${WATCH_INTERVAL:-10}
app=de.lemke.oneurl.debug
adb="$ANDROID_HOME/platform-tools/adb"
mkdir -p "$out"

tests_started() { grep -qs '^Running instrumentation' "$gradle_log"; }

guest() { timeout -k 5 45 "$adb" -e shell "$@" 2>&1; }

last_test_event() {
  timeout 15 "$adb" -e logcat -d -s TestRunner:I 2> /dev/null | tr -d '\r' | grep -E 'TestRunner: (started|finished):' | tail -n 1
}

# `adb root` restarts adbd and ends the instrumentation that runs over it, so root comes from `su`.
dump() {
  local dir="$out/sample-$1" pid
  mkdir -p "$dir"
  pid=$(guest pidof "$app" | tr -d '\r')
  { date -u; echo "$2"; echo "app pid: $pid"; guest nproc; } > "$dir/test.txt"
  guest su 0 debuggerd -j "$pid" > "$dir/app-java-stacks.txt"
  guest su 0 debuggerd -b "$pid" > "$dir/app-native-stacks.txt"
  guest su 0 kill -3 "$pid" > "$dir/app-sigquit.txt"
  sleep 3
  guest "su 0 sh -c 'cat \$(ls -t /data/anr/* | head -n 1)'" >> "$dir/app-sigquit.txt"
  guest "su 0 debuggerd -b \$(pidof keystore2)" > "$dir/keystore2-stacks.txt"
  guest top -H -b -n 1 -p "$pid" > "$dir/app-threads-cpu.txt"
  guest dumpsys activity top > "$dir/activity-top.txt"
  guest dumpsys window > "$dir/window.txt"
  timeout -k 5 45 "$adb" -e logcat -d > "$dir/logcat.txt" 2>&1
  timeout -k 5 45 "$adb" -e exec-out screencap -p > "$dir/screen.png" 2> /dev/null
}

running=""
since=$SECONDS
while sleep "$interval"; do
  tests_started || continue
  event=$(last_test_event)
  [ -n "$event" ] || event=$running
  if [ "$event" != "$running" ]; then
    running=$event
    since=$SECONDS
  fi
  [[ "$running" == *'TestRunner: started:'* ]] && [ $((SECONDS - since)) -ge "$limit" ] || continue
  dump 1 "$running"
  sleep "$interval"
  dump 2 "$running"
  echo "::warning::Device test runs longer than $limit s: ${running##*started: }"
  exit 0
done
