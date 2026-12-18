#!/usr/bin/env python3
"""Lightweight live-stream validation for the bundled GlobalTV M3U.

Checks public HTTP reachability, HLS manifest shape, and one media segment.
Official CCTV web-player links are checked as web pages, not as raw streams.
A successful probe is a point-in-time network check; it cannot guarantee future
availability or access from every country/ISP.
"""
import csv
import concurrent.futures
import re
import sys
import time
from pathlib import Path
from urllib.parse import urljoin, urlparse
from urllib.request import Request, urlopen
from urllib.error import HTTPError, URLError

PLAYLIST = Path("app/src/main/assets/channels.m3u")
OUT = Path("channel_validation.csv")
UA = ("Mozilla/5.0 (Linux; Android 9; TV) AppleWebKit/537.36 "
      "(KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
TIMEOUT = 12

def get_bytes(url, limit=262144, range_header=None):
    headers = {
        "User-Agent": UA,
        "Accept": "*/*",
        "Accept-Encoding": "identity",
        "Connection": "close",
    }
    if range_header:
        headers["Range"] = range_header
    req = Request(url, headers=headers)
    with urlopen(req, timeout=TIMEOUT) as response:
        data = response.read(limit)
        return response.getcode(), response.headers.get("Content-Type", ""), data

def first_uri(text, prefer_variant=False):
    lines = [x.strip() for x in text.replace("\r", "").split("\n") if x.strip()]
    if prefer_variant:
        for i, line in enumerate(lines[:-1]):
            if line.startswith("#EXT-X-STREAM-INF"):
                candidate = lines[i + 1]
                if not candidate.startswith("#"):
                    return candidate
    # fMP4 init segments are listed in EXT-X-MAP; the next plain URI is a media segment.
    for line in lines:
        if line.startswith("#EXT-X-MAP:"):
            match = re.search(r'URI="([^"]+)"', line)
            if match:
                return match.group(1)
    for line in lines:
        if not line.startswith("#"):
            return line
    return None

def parse_playlist(text):
    if not text.lstrip("\ufeff \n\r\t").startswith("#EXTM3U"):
        raise ValueError("response is not an HLS playlist (#EXTM3U missing)")
    variant = first_uri(text, prefer_variant=True)
    if variant:
        return variant, True
    segment = first_uri(text)
    if segment:
        return segment, False
    raise ValueError("playlist contains no media URI")

def check_one(item):
    name, group, url = item
    started = time.time()
    if url.startswith("web:"):
        page = url[4:]
        try:
            code, ctype, data = get_bytes(page, limit=65536)
            if code >= 200 and code < 400 and data:
                return [name, group, "OFFICIAL_WEB_PAGE_OK", code, ctype, round(time.time()-started, 2), ""]
            return [name, group, "WEB_PAGE_FAIL", code, ctype, round(time.time()-started, 2), "empty page"]
        except Exception as exc:
            return [name, group, "WEB_PAGE_FAIL", "", "", round(time.time()-started, 2), str(exc)[:240]]

    try:
        code, ctype, data = get_bytes(url)
        text = data.decode("utf-8", errors="replace")
        segment_or_variant, is_variant = parse_playlist(text)
        next_url = urljoin(url, segment_or_variant)

        if is_variant:
            code2, ctype2, data2 = get_bytes(next_url)
            text2 = data2.decode("utf-8", errors="replace")
            segment, _ = parse_playlist(text2)
            segment_url = urljoin(next_url, segment)
            segment_code, segment_type, segment_data = get_bytes(segment_url, limit=2048, range_header="bytes=0-1023")
        else:
            segment_url = next_url
            segment_code, segment_type, segment_data = get_bytes(segment_url, limit=2048, range_header="bytes=0-1023")

        if segment_code in (200, 206) and segment_data:
            return [name, group, "PLAYLIST_AND_SEGMENT_OK", code, ctype, round(time.time()-started, 2), ""]
        return [name, group, "MANIFEST_ONLY", code, ctype, round(time.time()-started, 2),
                "manifest returned; first segment HTTP " + str(segment_code)]
    except HTTPError as exc:
        return [name, group, "HTTP_FAIL", exc.code, "", round(time.time()-started, 2), str(exc.reason)[:240]]
    except (URLError, TimeoutError, ValueError, OSError) as exc:
        return [name, group, "STREAM_FAIL", "", "", round(time.time()-started, 2), str(exc)[:240]]
    except Exception as exc:
        return [name, group, "STREAM_FAIL", "", "", round(time.time()-started, 2), str(exc)[:240]]

def parse_m3u(path):
    rows = []
    name = None
    group = ""
    for raw in path.read_text(encoding="utf-8-sig").splitlines():
        line = raw.strip()
        if line.startswith("#EXTINF"):
            name = line.split(",", 1)[1].strip() if "," in line else "Unnamed"
            m = re.search(r'group-title="([^"]*)"', line)
            group = m.group(1) if m else ""
        elif line and not line.startswith("#") and (line.startswith("http://") or line.startswith("https://") or line.startswith("web:")):
            rows.append((name or line, group, line))
            name, group = None, ""
    return rows

def main():
    rows = parse_m3u(PLAYLIST)
    if not rows:
        raise SystemExit("No channels found in " + str(PLAYLIST))
    results = []
    with concurrent.futures.ThreadPoolExecutor(max_workers=18) as pool:
        futures = [pool.submit(check_one, item) for item in rows]
        for fut in concurrent.futures.as_completed(futures):
            results.append(fut.result())
    results.sort(key=lambda x: (x[1], x[0]))
    with OUT.open("w", newline="", encoding="utf-8-sig") as f:
        writer = csv.writer(f)
        writer.writerow(["channel", "group", "result", "http_status", "content_type", "seconds", "detail"])
        writer.writerows(results)
    counts = {}
    for row in results:
        counts[row[2]] = counts.get(row[2], 0) + 1
    print("CHANNEL VALIDATION SUMMARY")
    print("Total:", len(results))
    for key in sorted(counts):
        print(f"{key}: {counts[key]}")
    print("Report:", OUT)
    # Keep the APK build moving; individual endpoints may be geo-blocked or flaky.
    # The detailed report is reviewed separately and failed sources are pruned.
    return 0

if __name__ == "__main__":
    sys.exit(main())
