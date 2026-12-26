# Zapper TV · v0.1.0-rc.2

**Public pre-release · v0.1.0-rc.2.** A lightweight native Android TV and TV-box player for your own authorized M3U playlists and local media. It contains no channel subscriptions, broadcaster playlists, accounts or service credentials. The only included playable item is an original silent 720p test pattern.

![Zapper TV Android 9 demo](docs/zapper-local-demo.png)

[Download the latest pre-release APK](https://github.com/marcopeng-sys/zapper-tv/releases/tag/v0.1.0-rc.2) · [Mute OSD screenshot](docs/zapper-mute-osd.png)

## English

### Features

- Native Android MediaPlayer + SurfaceView, landscape TV interface and D-pad navigation; native playback runs in a dedicated process so an unresponsive decoder does not block the main UI.
- Bounded automatic same-channel live HLS reconnect after prolonged buffering; latest request wins and app-owned playback worker may restart on unacknowledged teardown.
- Import UTF-8 HTTPS M3U files; 2 MiB/5,000-entry limit for the app-specific file, validation and last-good rollback.
- Browse while playing, categories from M3U metadata, favorites, selected-channel descriptions.
- Resume last successfully viewed channel (optional, next launch); failed resume is guarded.
- Adjustable 0/3/5% TV-safe fit, native source captions when the player exposes a supported track.
- Auto/low/high quality on supported HLS master manifests; unavailable variants retain Auto. Advertised bandwidth is not measured video bitrate.
- Top-right actual resolution and aggregate app/device RX; temporary playback failure gray indicator with retry; app-only persistent mute OSD.
- No telemetry, built-in streams, automatic channel probes or background catalog downloads. Playback contacts only the source you choose (or your prior successfully viewed source when resume is enabled); selecting a quality may inspect that source's HLS master metadata.

### Install and import

Android 8.0+ (API 26; target 35). TV launcher included. The app has no native ABI library, so ARMv7/ARM64/x86 Android can install it if the OS is supported. Decoder and stream-format support depend on the particular Android device. The public RC APK uses the same independent release-candidate certificate as RC1; an in-place upgrade preserves app data. Local self-builds use separate test keys.

1. Install the candidate APK through your device's normal authorized installation route. Open **Zapper TV**. The first launch contains only a local silent test pattern; select it with OK to test the decoder.
2. Obtain your own M3U playlist from a publisher or another source you have rights to use. For an online M3U, download the file with your browser or a trusted authorized tool; this candidate does not subscribe to remote URLs.
3. Menu → **Import authorized M3U playlist** and choose the local document. If the box lacks a document picker, use the app-specific file method below.
4. For recurring updates without rebuilding the APK, copy the current UTF-8 M3U to the app-specific file:
   ```sh
   adb push channels.m3u /sdcard/Android/data/org.nativetv.player/files/channels.m3u
   ```
   Launch the app once to create the directory, then use Menu → **Refresh channel list · channels.m3u**. A valid refresh replaces the catalog without stopping the current video; failed validation preserves the last-good catalog. Use ADB only on devices you own or manage.
5. Enter a channel with OK. Remote playlist URL registration and scheduled refresh are intentionally deferred to a later phase. A self-hosted catalog can already be downloaded and imported as a file without modifying the APK.

List entries must be HTTPS URLs with no embedded URL username/password or fragment. For the strict refresh file use a single #EXTM3U header, unique stream URLs, UTF-8 text, no HLS segment-manifest directives. See [example file](docs/example.m3u) for placeholders, not working channels. Avoid importing confidential URLs into screenshots, logs or shared files.

| Remote key | Action |
|---|---|
| Up/Down | Browse rows; display list overlay in fullscreen |
| OK | Play highlighted item |
| Left/Right | Previous/next in fullscreen; page through list when open |
| Back | Hide list overlay; normal back at other places |
| Menu | Catalog import/refresh, favorites, fit, captions, quality, playback |
| # (or red) | Favorite selected row; actual playing channel in fullscreen |
| * | Cycle Auto / Data saver / Quality |
| 0 | App-only mute or unmute; persistent mute icon |

### Limits / security

The player does not provide or verify the legality of streaming services. Use only media you are authorized to access. No proxy setup, access bypass, DRM bypass, geoblocking evasion, header spoofing, automatic audio transcription or translation. Native Android decoding and subtitle exposure vary by OEM firmware. Low/high HLS quality is limited to safe same-origin, self-contained advertised variants; alternate audio or unsupported source falls back honestly. Per-device RX includes other apps when UID counters are unavailable. A grey row reflects a temporary actual playback failure, not a permanent verdict. Full UI is currently English with bilingual mute OSD; no claim of complete Chinese localization.

## 中文说明

这是面向 Android 电视和电视盒子的原生播放器候选版。**不内置任何电视台、直播源、账号、订阅或私人配置**，只含无声合成测试图。适合拥有合法播放权限的用户自备节目列表，不能绕过源站限制。

- 原生硬件能力取决于盒子系统与解码器；支持遥控器、频道分类、收藏、全屏频道切换、描述、画面适配、字幕、码率偏好、实际分辨率与接收速率、静音 OSD。
- 初次打开只显示无声测试图，按 OK 播放。准备自己的 UTF-8 M3U（远程订阅可先用浏览器下载成文件），菜单选择 Import authorized M3U playlist。
- 无文件选择器的盒子：先打开应用创建目录，再用上面的 ADB 命令把文件复制成 `channels.m3u`，菜单 Refresh。更新节目不需要重新编译 APK；验证失败保留上次有效列表。
- 仅接受 HTTPS 频道地址，不支持明文 HTTP、URL 用户名密码或 HLS 分片列表。严格导入上限 2 MiB / 5,000 条。
- 全屏 ↑↓ 呼出列表，上下选择，OK 播放，左/右换台；列表打开时左/右翻页。# 收藏，* 码率偏好，0 静音。静音持续显示，解除后短暂提示。
- 播放器在独立进程运行；长时间缓冲可自动有限次重连同频道，原生销毁卡住时只重启本应用播放进程，不重启盒子或系统媒体服务。
- 可关闭上次频道自动恢复；默认仅在有历史成功播放记录时恢复。没有频道自动探测或后台订阅。未来可独立增加经用户明确授权的 HTTPS M3U URL 拉取功能。

## Build and verify

Toolchain requirements: JDK 17+ (candidate built with JDK 21), Android SDK platform 35, Android build-tools with aapt2/d8/zipalign/apksigner (35.0.0 recommended), ffmpeg with libx264 and mov_text, zip, openssl (for throwaway HLS fixture public certificate), Python optional only for audit tools. No Gradle, downloaded dependency libraries, external media or paid CI required. Set ANDROID_SDK_ROOT and optionally BUILD_TOOLS and ANDROID_JAR then run:

```sh
./build.sh
```

Outputs the locally test-signed APK and a separate instrumentation APK. Script generates original silent synthetic video and bilingual caption fixtures, plus local throwaway test certificates. None of the generated signing material belongs in a repository. Rebuilds are functionally reproducible with the same tooling; exact hashes change with generated key/tool differences and archive timestamps.

For an isolated emulator, disable external networking, install both APKs, and run:
```sh
adb install -r dist/Zapper-TV-v0.1.0-rc.2.apk
adb install -r build/test/instrumentation.apk
adb shell pm clear org.nativetv.player
adb shell am instrument -w org.nativetv.player.catalogtest/.CatalogRuntimeTest
```
The clear command is only for an isolated test install; do not apply it to a user's configured player. The test fixture contains synthetic loopback TLS endpoints and example.invalid placeholders only. Tests never require a real broadcaster stream.

## License

MIT licensed, see [LICENSE](LICENSE) and [dependency/provenance notes](docs/DEPENDENCIES.md). The RC APK has a separate candidate signing identity.


## Release 2: resilient native playback

- A dedicated non-exported :playback service owns one native MediaPlayer and Surface.
- Session/connection generations suppress stale callbacks; channel changes and app exit explicitly cancel stale retries.
- A 20-second sustained HLS buffering event can trigger a bounded same-channel reconnect (up to two attempts with delays). An unacknowledged player close can restart **only the app's own playback process**, with Binder death confirmation and a rolling restart budget, leaving the UI intact.
- The app never restarts Android's media service or the device, and cannot guarantee that vendor-native codec resources are reclaimed by worker exit. Native decoder behavior and network recovery vary by OEM firmware and source.
- Upgrade RC1 directly; package ID and published RC signing certificate are unchanged.

The original synthetic screenshots remain representative of the unchanged UI. Exact RC2 Android 9 emulator gate completed **58 PASS assertions** (21 smoke, 25 worker isolation, 12 actual synthetic HTTPS HLS), plus signed RC1→RC2 in-place upgrade preserving the catalog. Exact RC2 verification results are in the release checklist and evidence logs. No actual broadcaster channel was used. For the separate HLS integration test, only a disposable writable-system Android9 emulator is used: install the generated throwaway public fixture CA from build/test/ca-name into the emulator system trust directory after adb root/remount, never a real device; run .IsolatedHlsRuntimeTest. Production APK trust policy is unchanged.

- [Actual first launch](docs/zapper-first-launch.png)
- [Actual local 720p demo](docs/zapper-local-demo.png)
- [Actual fullscreen mute OSD](docs/zapper-mute-osd.png)
- [RC2 release checklist](docs/RELEASE-CHECKLIST.md)
- [RC2 UI smoke](docs/android9-rc2-release-smoke.log) · [worker recovery](docs/android9-rc2-worker.log) · [HLS recovery](docs/android9-rc2-hls.log) · [upgrade](docs/android9-rc2-upgrade.log)
- [Privacy audit](docs/privacy-audit.txt)

Signing note: this release uses the same independent RC certificate as RC1. Installing debug builds signed by another key may require a separate installation procedure; preserve local playlists before uninstalling.
