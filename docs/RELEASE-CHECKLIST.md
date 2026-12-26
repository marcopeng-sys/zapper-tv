# v0.1.0-rc.2 release candidate

- Independent package org.nativetv.player, versionCode 2, Android API26+.
- Same public RC1 signing certificate; no private or local developer signing key in this repository.
- No channel catalog, accounts, real broadcaster streaming links, private server addresses, credentials or private project history in this repository or APK.
- No built-in stream acquisition or automatic channel probing. Only silent original local demo on clean installation.
- Bounded same-channel HLS recovery, single isolated playback worker, confirmed retirement or worker process exit before opening another session.
- No native process termination outside app-owned playback worker; decoder compatibility outside isolated Android 9 emulator is not guaranteed.
- Local M3U import and file-based updates; remote catalog URL input deferred.
- Source license MIT. Pre-release, not a final stable distribution.
- No GitHub Actions runs or paid service used. Exact Android9/API28 runtime evidence:
  - RC1 to RC2 in-place package update succeeded, synthetic last-good catalog SHA256 unchanged (one upgrade PASS).
  - 21 release smoke assertions: exact APK hash, branding, no autoplay, synthetic local video, D-pad/fullscreen, mute OSD, menu refresh and invalid file rollback.
  - 25 isolated worker assertions: actual blocked native input setup caused close deadline, app-owned worker exit confirmed by Binder, new PID and latest local playback restored, UI survived, pause/switch/caption/mute, single native session.
  - 12 actual native loopback HTTPS HLS assertions: actual synthetic media segments, buffering IPC, sustained 20.114 sec stall, one bounded fresh same-channel reopen and first-frame recovery after verified previous retirement, preserved mute/UI PID.
  - 58 exact runtime PASS + upgrade PASS. No broadcaster stream used. No physical OEM box RC2 test claimed.
  - Exact APK SHA256 8a5a570a3540e5cc668187ac8c1704c70e3c1ff4d701658b0c1da13bb003b33a; size 4,645,508 bytes.
  - Public signing cert SHA256 46a21cdb3f1773cd96f8f2da564b17cf8c9ba71e0c2a372654412d650389e4bf.
  - Synthetic integration fixture public CA added only to a disposable writable-system emulator. Production trust policy unchanged.

