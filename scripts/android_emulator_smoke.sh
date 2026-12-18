#!/usr/bin/env bash
set -uo pipefail
PACKAGE="com.example.globaltv"
ACTIVITY="com.example.globaltv/.MainActivity"
OUT="emulator_stream_test.txt"
: > "$OUT"
adb install -r app/build/outputs/apk/debug/app-debug.apk >> "$OUT" 2>&1 || exit 1

# Confirm the bundled catalogue and its two route groups.
adb shell am force-stop "$PACKAGE" </dev/null >> "$OUT" 2>&1 || true
adb shell am start -n "$ACTIVITY" </dev/null >> "$OUT" 2>&1 || exit 1
sleep 8
adb shell pidof "$PACKAGE" </dev/null >> "$OUT" 2>&1 || exit 1
timeout 6s adb shell uiautomator dump /sdcard/globaltv-catalog.xml </dev/null >/dev/null 2>&1 || true
timeout 6s adb pull /sdcard/globaltv-catalog.xml globaltv-catalog.xml </dev/null >> "$OUT" 2>&1 || true
timeout 6s adb shell screencap -p /sdcard/globaltv-catalog.png </dev/null >/dev/null 2>&1 || true
timeout 6s adb pull /sdcard/globaltv-catalog.png globaltv-catalog.png </dev/null >> "$OUT" 2>&1 || true
if [ -f globaltv-catalog.xml ] && grep -Eq 'CCTV-1|中国大陆IP专区|普通Wi-Fi直连' globaltv-catalog.xml; then
  echo "CATALOG_UI=PASS" | tee -a "$OUT"
else
  echo "CATALOG_UI=NOT_CONFIRMED" | tee -a "$OUT"
fi

passed=0
failed=0
while IFS='|' read -r name url; do
  [ -z "$name" ] && continue
  file="$(printf '%s' "$name" | tr ' ' '_')"
  echo "TEST_START=$name" | tee -a "$OUT"
  adb shell am force-stop "$PACKAGE" </dev/null >/dev/null 2>&1 || true
  adb logcat -c </dev/null >/dev/null 2>&1 || true
  adb shell am start -n "$ACTIVITY" --es test_url "$url" </dev/null >> "$OUT" 2>&1 || true
  sleep 10
  adb logcat -d -s GlobalTVPlayback:I GlobalTVPlayback:E </dev/null > "playback-$file.log" 2>&1 || true
  if grep -q "PLAYBACK_READY:" "playback-$file.log"; then
    result="PLAYBACK_READY"
    passed=$((passed + 1))
  elif grep -q "PLAYBACK_ERROR:" "playback-$file.log"; then
    result="PLAYER_ERROR"
    failed=$((failed + 1))
  else
    result="NO_READY_WITHIN_10S"
    failed=$((failed + 1))
  fi
  cat "playback-$file.log" >> "$OUT"
  echo "TEST_RESULT=$name:$result" | tee -a "$OUT"
done <<'CHANNELS'
NHK World|https://masterpl.hls.nhkworld.jp/hls/w/live/smarttv.m3u8
DW English|https://dwamdstream102.akamaized.net/hls/live/2015525/dwstream102/master.m3u8
Arirang TV|https://amdlive-ch01-ctnd-com.akamaized.net/arirang_1ch/smil:arirang_1ch.smil/playlist.m3u8
CGTN English|https://hlspackager.akamaized.net/live/DB/CGTN_ENGLISH/HLS/CGTN_ENGLISH.m3u8
Al Jazeera English|https://live-hls-apps-aje-fa.getaj.net/AJE/index.m3u8
CHANNELS

echo "TEST_START=CCTV-1 official page" | tee -a "$OUT"
adb shell am force-stop "$PACKAGE" </dev/null >/dev/null 2>&1 || true
adb logcat -c </dev/null >/dev/null 2>&1 || true
adb shell am start -n "$ACTIVITY" --es test_url "web:https://tv.cctv.com/live/cctv1/index.shtml" </dev/null >> "$OUT" 2>&1 || true
sleep 15
adb logcat -d -s GlobalTVPlayback:I GlobalTVPlayback:E </dev/null > cctv-webview.log 2>&1 || true
if grep -q "WEB_PAGE_LOADED:" cctv-webview.log; then
  echo "TEST_RESULT=CCTV-1 official page:PAGE_LOADED" | tee -a "$OUT"
else
  echo "TEST_RESULT=CCTV-1 official page:NOT_CONFIRMED" | tee -a "$OUT"
fi
cat cctv-webview.log >> "$OUT"
adb shell screencap -p /sdcard/cctv-page.png </dev/null >/dev/null 2>&1 || true
adb pull /sdcard/cctv-page.png cctv-page.png </dev/null >> "$OUT" 2>&1 || true
echo "SUMMARY_DIRECT_PLAYBACK_PASS=$passed" | tee -a "$OUT"
echo "SUMMARY_DIRECT_PLAYBACK_FAIL_OR_UNCONFIRMED=$failed" | tee -a "$OUT"
adb logcat -d -v time </dev/null > globaltv-logcat.txt
if grep -q "FATAL EXCEPTION" globaltv-logcat.txt; then
  echo "FATAL_EXCEPTION=FOUND" | tee -a "$OUT"
  exit 1
fi
echo "FATAL_EXCEPTION=NONE" | tee -a "$OUT"
