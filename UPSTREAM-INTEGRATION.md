# FireFrame 1.5.0 integration

The custom launcher includes upstream `dyascj/FireFrame` 1.5.0 through commit `163d7c5`, merged into the existing custom history. The installed custom version is `2.1.0-rc.1` (code 42). Its application ID remains `com.fireframe.weather`, its Java/resource namespace remains `com.fireframe.home`, and it uses the existing local signing key.

Upstream boot/crash recovery, prepared Home overlays, wallpaper decoding/slideshows, appearance settings, night mode, dock sizing/alignment/styles, icon processing, folders and HDMI input discovery are retained. The custom Home/Apps/Sports/Settings navigation, seven-day weather and regional holidays, native IPTV/SportsHub integration, provider selections and maintenance remain in place. Extended upstream controls are under Settings → Advanced settings.

A one-time, idempotent preference migration translates legacy icon and hidden-app settings only when the corresponding upstream settings are absent. It keeps existing app order, favourites, weather location and sports preferences. Compact cards and the existing visible forecast/date are preserved as upgrade defaults. An older maintenance backup can be restored and migrated again.

The forecast card owns weather display/location rather than duplicating an inline upstream weather feed. Night mode's button appears beside the clock. Full settings pages and restore dialogs use opaque backgrounds to avoid overlapping text; remote focus has a visible outline and compact names can wrap. The mirror tile follows dock label settings. Newer Android versions receive the network-state permission required by the existing daily guide job.

Automatic/manual APK updates stay disabled until a signed custom release source is configured. The resource points to this fork, never the original project's incompatible APK feed.

Validation on the integration build:

- `test.sh`: 544 upstream Java checks.
- `test-device.sh`: 74 custom checks on Fire TV (18 maintenance, 32 sports contracts, 14 migration, 10 parser checks).
- Startup and screen navigation on an isolated Android 36.1 emulator; daily-job permission checked in the packaged APK.
- Fire TV startup; seven-day forecast/holiday colors; Apps/favourites/hidden filters; move-and-cancel; sports tabs; native IMD SportsHub launch and Back return; advanced settings; night mode; separate dock tiles, label-on-focus and scrolling; maintenance backup/restore.
- Pre-upgrade preferences are compared with a post-restore export, including dock order and weather/sports settings. The companion retains two playlists and 394 channels.

The box has no exposed HDMI input ports, and its Home accessibility service was not enabled before this update; those hardware/service paths were not enabled or claimed as device-tested. Their upstream logic is retained and covered where possible by the Java checks. No currently watchable fixture was available for an event-to-channel playback test; the signed SportsHub request and return path were verified.

Run custom regression classes with `./test-device.sh [adb-serial]`. `test-upstream-device.sh` preserves upstream's original device-test script as a reference; its stock-layout expectations are not a test of this customized UI. Private settings backups, screenshots, the old installed APK and detailed logs stay outside Git under the parent workspace's backups directory.
