# GlobalTV 1.2.1 channel catalogue

## Catalogue size and grouping

The bundled M3U now contains 124 entries after removing endpoints that failed the cloud manifest/segment probe and adding five provincial broadcaster official portal entries:

- 20 official CCTV web-player entries and 5 provincial broadcaster official portal entries in **中国大陆IP专区（海外可能需中国大陆VPN）**. These open CCTV's own public live pages in the built-in Android WebView, rather than using an unofficial restream.
- 99 international / free-to-view links in **普通Wi-Fi直连** country groups. These are public HLS endpoints from station/CDN feeds and community-submitted public IPTV listings.

The CCTV official live guide lists CCTV-1 through CCTV-17, CCTV-5+, and the CCTV-4 Europe/America feeds:
https://tv.cctv.com/live/

CCTV's official site pages are the playback surface for that group. Availability may still depend on location, the embedded player, and Android System WebView version. If a page opens but its video area is blank, update Android System WebView or install/use the official CCTV Video (央视频) client supported by the projector.

## Access labels

- **中国大陆IP专区**: official Mainland China channel pages. From outside Mainland China, some feeds or sports/live events may require a Mainland China IP route. The app does not provide or circumvent VPN access.
- **普通Wi-Fi直连**: public international stream URLs that do not require a custom playlist. This does not mean every URL is accessible from every country or ISP; Mainland China networks may restrict access to some overseas services.

## Stream source and legal notes

A portion of the international catalogue is derived from the iptv-org public playlist project. Its README says it stores no video files and accepts user-submitted links believed by maintainers to have been intentionally made public by copyright holders:
https://github.com/iptv-org/iptv#legal

That statement is not a guarantee that every channel owner has granted global redistribution rights. The application only links to public endpoints, does not host or re-stream video, and omits pay-TV / DRM unlock functionality. If a channel is unavailable, geo-blocked, or its owner objects, remove the entry.

## Validation

The first 150-entry cloud probe found 101 direct endpoints with a parseable playlist and retrievable media segment, plus 18 CCTV pages reachable; the failing direct endpoints were removed. A second 121-entry probe found 99 direct streams still passing, 2 direct entries failing (removed), 18 CCTV pages reachable, and CCTV-9/14 timing out. All 20 CCTV official pages remain in the app. Five additional official station portal entries were added for Beijing, Jiangsu, Shanghai and Guangdong stations; these are official web entry pages, not verified raw HLS streams. The remaining 99 direct sources are not guaranteed to play in every region.

The workflow runs scripts/validate_streams.py to check each link for:
1. HTTP reachability;
2. valid HLS #EXTM3U manifest for direct streams;
3. retrieval of one media segment where the manifest exposes one;
4. page reachability for official CCTV web-player entries.

The Android 9 emulator smoke test then uses ExoPlayer to try representative direct streams and checks that they reach STATE_READY; it also checks that the official CCTV-1 web page loads in WebView. Results are uploaded as the GlobalTV-v1.2.0-validation-report artifact.

These are point-in-time checks from GitHub's cloud network, not a guarantee of operation on every projector, ISP, or country.
