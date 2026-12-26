# Dependencies and provenance

Zapper TV source and original project artwork are licensed under MIT (see LICENSE).

Runtime dependencies: the Android framework SDK APIs (MediaPlayer, SurfaceView, UI, Java networking and storage). The APK has no third-party bundled code/native libraries, browser engine, codec binary, SDK JAR, broadcast feed, externally supplied music or media, or private credentials. Android system codecs are device components, not redistributed. VLC and Kodi fallback intents target optionally installed apps which are not included and retain their own licenses/trademarks.

Build-only tools: OpenJDK (GPLv2 with Classpath Exception), Android SDK/build-tools (their applicable SDK/tool terms), ffmpeg (LGPL/GPL depending on build) with libx264 (GPL terms for that tooling), and zip. They are separately obtained and run locally; none is linked into or redistributed with the app/source. The included video is generated from a synthetic test pattern filter with zero audio tracks; test video/subtitle sources are likewise synthetic original fixtures. No third-party broadcasts, broadcaster lists or protected media are bundled. This is engineering provenance, not a legal opinion.

External media/playlist rights remain with their owners. No endorsement, redistribution permission, or rights to external playlist services are implied.
