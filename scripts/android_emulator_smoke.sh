#!/usr/bin/env bash
set -uo pipefail
PACKAGE="com.example.globaltv"
ACTIVITY="com.example.globaltv/.MainActivity"
OUT="emulator_stream_test.txt"
: > "$OUT"
adb install -r app/build/outputs/apk/debug/app-debug.apk >> "$OUT" 2>&1 || exit 1
adb shell am force-stop "$PACKAGE" >> "$OUT" 2>&1 || true
adb shell am start -n "$ACTIVITY" >> "$OUT" 2>&1
sleep 12
adb shell pidof "$PACKAGE" >> "$OUT" 2>&1 || exit 1
adb shell uiautomator dump /sdcard/globaltv-catalog.xml >/dev/null 2>&1 || true
adb pull /sdcard/globaltv-catalog.xml globaltv-catalog.xml >> "$OUT" 2>&1 || true
adb shell screencap -p /sdcard/globaltv-catalog.png
adb pull /sdcard/globaltv-catalog.png globaltv-catalog.png >> "$OUT" 2>&1 || true
if [ -f globaltv-catalog.xml ] && grep -Eq 'CCTV-1|中国大陆IP专区|普通Wi-Fi直连' globaltv-catalog.xml; then
  echo "CATALOG_UI=PASS" | tee -a "$OUT"
else
  echo "CATALOG_UI=NOT_CONFIRMED" | tee -a "$OUT"
fi

tests=(
  "NHK World|https://masterpl.hls.nhkworld.jp/hls/w/live/smarttv.m3u8"
  "France 24 English|https://live.france24.com/hls/live/2037218-b/F24_EN_HI_HLS/master_2300.m3u8"
  "DW English|https://dwamdstream102.akamaized.net/hls/live/2015525/dwstream102/master.m3u8"
  "Arirang TV|https://amdlive-ch01-ctnd-com.akamaized.net/arirang_1ch/smil:arirang_1ch.smil/playlist.m3u8"
  "Al Jazeera English|https://live-hls-apps-aje-fa.getaj.net/AJE/index.m3u8"
  "ABC News Australia|https://abc-news-dmd-streams-1.akamaized.net/out/v1/701126012d044971b3fa89406a440133/index.m3u8"
  "ABP News India|https://abpmitv.akamaized.net/hls/live/2042842/abpnews/master.m3u8"
  "CGTN English|https://hlspackager.akamaized.net/live/DB/CGTN_ENGLISH/HLS/CGTN_ENGLISH.m3u8"
)
passed=0
failed=0
for spec in "\${tests[@]}"; do
  name="$(printf '%s' "$spec" | cut -d'|' -f1)"
  url="$(printf '%s' "$spec" | cut -d'|' -f2-)"
  echo "TEST_START=$name" | tee -a "$OUT"
  adb shell am force-stop "$PACKAGE" >/dev/null 2>&1 || true
  adb shell am start -n "$ACTIVITY" --es test_url "$url" >> "$OUT" 2>&1 || true
  result="FAIL"
  for attempt in $(seq 1 18); do
    sleep 1
    adb shell uiautomator dump /sdcard/globaltv-state.xml >/dev/null 2>&1 || true
    adb pull /sdcard/globaltv-state.xml globaltv-state.xml >/dev/null 2>&1 || true
    if [ -f globaltv-state.xml ] && grep -q "正在播放" globaltv-state.xml; then
      result="PASS"; break
    fi
    if [ -f globaltv-state.xml ] && grep -q "播放失败" globaltv-state.xml; then
      result="FAIL"; break
    fi
  done
  if [ "$result" = "PASS" ]; then passed=$((passed + 1)); else failed=$((failed + 1)); fi
  echo "TEST_RESULT=$name:$result" | tee -a "$OUT"
done

echo "TEST_START=CCTV-1 official page" | tee -a "$OUT"
adb shell am force-stop "$PACKAGE" >/dev/null 2>&1 || true
adb shell am start -n "$ACTIVITY" --es test_url "web:https://tv.cctv.com/live/cctv1/index.shtml" >> "$OUT" 2>&1 || true
sleep 20
adb shell uiautomator dump /sdcard/cctv-page.xml >/dev/null 2>&1 || true
adb pull /sdcard/cctv-page.xml cctv-page.xml >> "$OUT" 2>&1 || true
if [ -f cctv-page.xml ] && grep -Eq '央视官方页面已加载|CCTV-1|正在直播|央视网' cctv-page.xml; then
  echo "TEST_RESULT=CCTV-1 official page:PAGE_LOADED" | tee -a "$OUT"
else
  echo "TEST_RESULT=CCTV-1 official page:NOT_CONFIRMED" | tee -a "$OUT"
fi
adb shell screencap -p /sdcard/cctv-page.png
adb pull /sdcard/cctv-page.png cctv-page.png >> "$OUT" 2>&1 || true
echo "SUMMARY_DIRECT_PLAYBACK_PASS=$passed" | tee -a "$OUT"
echo "SUMMARY_DIRECT_PLAYBACK_FAIL=$failed" | tee -a "$OUT"
adb logcat -d -v time > globaltv-logcat.txt
if grep -q "FATAL EXCEPTION" globaltv-logcat.txt; then
  echo "FATAL_EXCEPTION=FOUND" | tee -a "$OUT"
  exit 1
fi
echo "FATAL_EXCEPTION=NONE" | tee -a "$OUT"
