#!/usr/bin/env bash
set -uo pipefail
PACKAGE="com.example.globaltv"
ACTIVITY="com.example.globaltv/.MainActivity"
OUT="emulator_stream_test.txt"
: > "$OUT"
adb install -r app/build/outputs/apk/debug/app-debug.apk >> "$OUT" 2>&1 || exit 1

# Confirm the bundled catalogue loads and the two access groups are shown.
adb shell am force-stop "$PACKAGE" >> "$OUT" 2>&1 || true
adb shell am start -n "$ACTIVITY" >> "$OUT" 2>&1 || exit 1
sleep 10
adb shell pidof "$PACKAGE" >> "$OUT" 2>&1 || exit 1
timeout 6s adb shell uiautomator dump /sdcard/globaltv-catalog.xml >/dev/null 2>&1 || true
timeout 6s adb pull /sdcard/globaltv-catalog.xml globaltv-catalog.xml >> "$OUT" 2>&1 || true
timeout 6s adb shell screencap -p /sdcard/globaltv-catalog.png >/dev/null 2>&1 || true
timeout 6s adb pull /sdcard/globaltv-catalog.png globaltv-catalog.png >> "$OUT" 2>&1 || true
if [ -f globaltv-catalog.xml ] && grep -Eq 'CCTV-1|中国大陆IP专区|普通Wi-Fi直连' globaltv-catalog.xml; then
  echo "CATALOG_UI=PASS" | tee -a "$OUT"
else
  echo "CATALOG_UI=NOT_CONFIRMED" | tee -a "$OUT"
fi

passed=0
failed=0
while IFS='|' read -r name url; do
  [ -z "$name" ] && continue
  echo "TEST_START=$name" | tee -a "$OUT"
  timeout 5s adb shell am force-stop "$PACKAGE" </dev/null >/dev/null 2>&1 || true
  timeout 5s adb shell am start -n "$ACTIVITY" --es test_url "$url" >> "$OUT" 2>&1 </dev/null || true
  result="NO_READY_WITHIN_TIMEOUT"
  for attempt in 1 2 3 4 5 6 7 8 9 10; do
    sleep 1
    timeout 5s adb shell uiautomator dump /sdcard/globaltv-state.xml </dev/null >/dev/null 2>&1 || continue
    timeout 4s adb pull /sdcard/globaltv-state.xml globaltv-state.xml </dev/null >/dev/null 2>&1 || continue
    if [ -f globaltv-state.xml ] && grep -q "正在播放" globaltv-state.xml; then
      result="PLAYBACK_READY"
      break
    fi
    if [ -f globaltv-state.xml ] && grep -q "播放失败" globaltv-state.xml; then
      result="PLAYER_ERROR"
      break
    fi
  done
  if [ "$result" = "PLAYBACK_READY" ]; then passed=$((passed + 1)); else failed=$((failed + 1)); fi
  echo "TEST_RESULT=$name:$result" | tee -a "$OUT"
done <<'CHANNELS'
NHK World|https://masterpl.hls.nhkworld.jp/hls/w/live/smarttv.m3u8
DW English|https://dwamdstream102.akamaized.net/hls/live/2015525/dwstream102/master.m3u8
Arirang TV|https://amdlive-ch01-ctnd-com.akamaized.net/arirang_1ch/smil:arirang_1ch.smil/playlist.m3u8
CGTN English|https://hlspackager.akamaized.net/live/DB/CGTN_ENGLISH/HLS/CGTN_ENGLISH.m3u8
Al Jazeera English|https://live-hls-apps-aje-fa.getaj.net/AJE/index.m3u8
CHANNELS

echo "TEST_START=CCTV-1 official page" | tee -a "$OUT"
timeout 5s adb shell am force-stop "$PACKAGE" >/dev/null 2>&1 || true
timeout 5s adb shell am start -n "$ACTIVITY" --es test_url "web:https://tv.cctv.com/live/cctv1/index.shtml" >> "$OUT" 2>&1 || true
sleep 12
timeout 6s adb shell uiautomator dump /sdcard/cctv-page.xml >/dev/null 2>&1 || true
timeout 6s adb pull /sdcard/cctv-page.xml cctv-page.xml >> "$OUT" 2>&1 || true
if [ -f cctv-page.xml ] && grep -Eq '央视官方页面已加载|CCTV-1|正在直播|央视网' cctv-page.xml; then
  echo "TEST_RESULT=CCTV-1 official page:PAGE_LOADED" | tee -a "$OUT"
else
  echo "TEST_RESULT=CCTV-1 official page:NOT_CONFIRMED" | tee -a "$OUT"
fi
timeout 6s adb shell screencap -p /sdcard/cctv-page.png >/dev/null 2>&1 || true
timeout 6s adb pull /sdcard/cctv-page.png cctv-page.png >> "$OUT" 2>&1 || true

echo "SUMMARY_DIRECT_PLAYBACK_PASS=$passed" | tee -a "$OUT"
echo "SUMMARY_DIRECT_PLAYBACK_NOT_CONFIRMED=$failed" | tee -a "$OUT"
adb logcat -d -v time > globaltv-logcat.txt
if grep -q "FATAL EXCEPTION" globaltv-logcat.txt; then
  echo "FATAL_EXCEPTION=FOUND" | tee -a "$OUT"
  exit 1
fi
echo "FATAL_EXCEPTION=NONE" | tee -a "$OUT"
